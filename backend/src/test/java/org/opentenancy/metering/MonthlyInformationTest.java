package org.opentenancy.metering;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.List;

import org.opentenancy.metering.MeteringRepository.ConsumptionValue;
import org.opentenancy.metering.MeteringRepository.UnitMonth;
import org.junit.jupiter.api.Test;

/** The monthly information (§ 6a HeizkostenV, requirement 183, decision 524) with a hand-calculated example. */
class MonthlyInformationTest {

    private static final YearMonth NOVEMBER = YearMonth.of(2026, 11);

    private static UnitMonth month(YearMonth period, MeteredService service, UnitOfMeasure unit, String amount,
            String benchmark) {
        return new UnitMonth(period, new ConsumptionValue(service, unit, amount == null ? null : new BigDecimal(amount),
                false, false, false, List.of(), benchmark == null ? null : new BigDecimal(benchmark)));
    }

    /**
     * Heating November 2026: 412.5 kWh. October 2026: 275 kWh → (412.5 − 275) ÷ 275 = +50 %. November 2025: 450 kWh →
     * (412.5 − 450) ÷ 450 = −8.33 % → −8 %. Average user 500 kWh → (412.5 − 500) ÷ 500 = −17.5 % → −18 % (half up).
     */
    @Test
    void comparesWithPreviousMonthPreviousYearAndTheAverageUser() {
        MonthlyInformation information = MonthlyInformation.of(NOVEMBER, List.of(
                month(NOVEMBER.minusYears(1), MeteredService.HEATING, UnitOfMeasure.KWH, "450", "520"),
                month(NOVEMBER.minusMonths(1), MeteredService.HEATING, UnitOfMeasure.KWH, "275", "300"),
                month(NOVEMBER, MeteredService.HEATING, UnitOfMeasure.KWH, "412.5", "500"),
                month(NOVEMBER, MeteredService.COLD_WATER, UnitOfMeasure.M3, "3.20", null)));

        assertThat(information.lines()).hasSize(2);
        MonthlyInformation.Line heating = information.lines().getFirst();
        assertThat(heating.service()).isEqualTo(MeteredService.HEATING);
        assertThat(heating.amount()).isEqualByComparingTo("412.5");
        assertThat(heating.previousMonth()).isEqualByComparingTo("275");
        assertThat(heating.changeToPreviousMonth()).isEqualTo(50);
        assertThat(heating.previousYear()).isEqualByComparingTo("450");
        assertThat(heating.changeToPreviousYear()).isEqualTo(-8);
        assertThat(heating.benchmark()).isEqualByComparingTo("500");
        assertThat(heating.changeToBenchmark()).isEqualTo(-18);

        MonthlyInformation.Line water = information.lines().get(1);
        assertThat(water.service()).isEqualTo(MeteredService.COLD_WATER);
        assertThat(water.previousMonth()).isNull();
        assertThat(water.changeToPreviousMonth()).isNull();
        assertThat(water.changeToBenchmark()).isNull();
    }

    @Test
    void faultyAndUnconvertedValuesAreNamed() {
        UnitMonth faulty = new UnitMonth(NOVEMBER, new ConsumptionValue(MeteredService.HOT_WATER, UnitOfMeasure.KWH,
                null, false, false, true, List.of("IMPLAUSIBLE_VALUES"), null));
        UnitMonth units = month(NOVEMBER, MeteredService.HEATING, UnitOfMeasure.HCU, "84", null);
        // Units of heat cost allocators are not compared with kWh of other months.
        UnitMonth kwhBefore = month(NOVEMBER.minusMonths(1), MeteredService.HEATING, UnitOfMeasure.KWH, "200", null);

        MonthlyInformation information = MonthlyInformation.of(NOVEMBER, List.of(kwhBefore, faulty, units));

        MonthlyInformation.Line heating = information.lines().getFirst();
        assertThat(heating.notConverted()).isTrue();
        assertThat(heating.previousMonth()).isNull();
        MonthlyInformation.Line hotWater = information.lines().get(1);
        assertThat(hotWater.errors()).isTrue();
        assertThat(hotWater.amount()).isNull();
        assertThat(hotWater.remarkCodes()).containsExactly("IMPLAUSIBLE_VALUES");
    }

    @Test
    void aMonthWithoutDataIsEmpty() {
        assertThat(MonthlyInformation.of(NOVEMBER, List.of(month(NOVEMBER.minusMonths(1), MeteredService.HEATING,
                UnitOfMeasure.KWH, "1", null))).empty()).isTrue();
        assertThat(MonthlyInformation.change(new BigDecimal("10"), BigDecimal.ZERO)).isNull();
    }
}
