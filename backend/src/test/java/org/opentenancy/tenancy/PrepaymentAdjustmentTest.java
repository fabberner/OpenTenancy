package org.opentenancy.tenancy;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.List;

import org.junit.jupiter.api.Test;

/** New prepayments after a statement (requirement 016, § 560 BGB). */
class PrepaymentAdjustmentTest {

    private static final RentComponent BASE = component(RentComponentType.BASE_RENT, "750.00");

    @Test
    void replacesThePrepaymentAndKeepsTheOtherComponents() {
        List<RentComponent> components = PrepaymentAdjustment.components(
                List.of(BASE, component(RentComponentType.UTILITY_PREPAYMENT, "150.00")), new BigDecimal("160.00"));

        assertThat(components).containsExactly(BASE, component(RentComponentType.UTILITY_PREPAYMENT, "160.00"));
    }

    @Test
    void splitsInTheRatioOfUtilityAndHeatingPrepayments() {
        // 100.00 utility + 50.00 heating; new 180.00: heating 180 × 50/150 = 60.00, utility 120.00.
        List<RentComponent> components = PrepaymentAdjustment.components(List.of(BASE,
                component(RentComponentType.UTILITY_PREPAYMENT, "100.00"),
                component(RentComponentType.HEATING_PREPAYMENT, "50.00")), new BigDecimal("180.00"));

        assertThat(components).containsExactly(BASE, component(RentComponentType.UTILITY_PREPAYMENT, "120.00"),
                component(RentComponentType.HEATING_PREPAYMENT, "60.00"));
    }

    @Test
    void zeroRemovesThePrepayments() {
        assertThat(PrepaymentAdjustment.components(
                List.of(BASE, component(RentComponentType.UTILITY_PREPAYMENT, "150.00")), BigDecimal.ZERO))
                .containsExactly(BASE);
    }

    @Test
    void laterRentStepsTakeTheNewPrepayments() {
        // Requirement 222, decision 641. Step from 1 Mar 2028: 830.00 + 150.00 utility + 70.00 heating. The statement
        // adjusts the prepayments from 1 Sep 2028 to 253.00: heating 253.00 × 70 / 220 = 80.50, utility 172.50.
        List<RentComponent> replaced = List.of(component(RentComponentType.BASE_RENT, "830.00"),
                component(RentComponentType.UTILITY_PREPAYMENT, "150.00"),
                component(RentComponentType.HEATING_PREPAYMENT, "70.00"));
        List<RentComponent> adjusted = PrepaymentAdjustment.components(replaced, new BigDecimal("253.00"));
        assertThat(adjusted).containsExactly(component(RentComponentType.BASE_RENT, "830.00"),
                component(RentComponentType.UTILITY_PREPAYMENT, "172.50"),
                component(RentComponentType.HEATING_PREPAYMENT, "80.50"));
        // Sep 2028: 830.00 + 253.00 = 1,083.00.
        assertThat(total(adjusted)).isEqualByComparingTo("1083.00");

        // The step from 1 Mar 2029 had the old prepayments: 860.00 + 172.50 + 80.50 = 1,113.00 instead of 1,080.00.
        List<RentComponent> step = List.of(component(RentComponentType.BASE_RENT, "860.00"),
                component(RentComponentType.UTILITY_PREPAYMENT, "150.0"),
                component(RentComponentType.HEATING_PREPAYMENT, "70.00"));
        List<RentComponent> carried = PrepaymentAdjustment.carried(step, replaced, adjusted).orElseThrow();
        assertThat(carried).containsExactly(component(RentComponentType.BASE_RENT, "860.00"),
                component(RentComponentType.UTILITY_PREPAYMENT, "172.50"),
                component(RentComponentType.HEATING_PREPAYMENT, "80.50"));
        assertThat(total(carried)).isEqualByComparingTo("1113.00");
    }

    @Test
    void aLaterTermWithOwnPrepaymentsStays() {
        List<RentComponent> replaced = List.of(component(RentComponentType.BASE_RENT, "830.00"),
                component(RentComponentType.UTILITY_PREPAYMENT, "150.00"),
                component(RentComponentType.HEATING_PREPAYMENT, "70.00"));
        List<RentComponent> adjusted = PrepaymentAdjustment.components(replaced, new BigDecimal("253.00"));
        List<RentComponent> own = List.of(component(RentComponentType.BASE_RENT, "860.00"),
                component(RentComponentType.UTILITY_PREPAYMENT, "160.00"),
                component(RentComponentType.HEATING_PREPAYMENT, "70.00"));

        assertThat(PrepaymentAdjustment.carried(own, replaced, adjusted)).isEmpty();
    }

    private static BigDecimal total(List<RentComponent> components) {
        return components.stream().map(RentComponent::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private static RentComponent component(RentComponentType type, String amount) {
        return new RentComponent(type, new BigDecimal(amount), null);
    }
}
