package org.opentenancy.condominium;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.opentenancy.condominium.BudgetCalculator.Key;
import org.opentenancy.condominium.BudgetCalculator.Line;
import org.opentenancy.condominium.BudgetCalculator.Result;
import org.opentenancy.condominium.BudgetCalculator.UnitAmount;
import org.opentenancy.condominium.BudgetCalculator.UnitInput;
import org.junit.jupiter.api.Test;

/** Hand-calculated budgets (requirement 029; reference example "WEG Ahornweg 5" of {@code phase-6.md}). */
class BudgetCalculatorTest {

    private static final List<UnitInput> AHORNWEG = List.of(
            new UnitInput(1, BigDecimal.valueOf(300), BigDecimal.valueOf(90)),
            new UnitInput(2, BigDecimal.valueOf(250), BigDecimal.valueOf(75)),
            new UnitInput(3, BigDecimal.valueOf(250), BigDecimal.valueOf(75)),
            new UnitInput(4, BigDecimal.valueOf(200), BigDecimal.valueOf(60)));

    @Test
    void referenceBudget() {
        // Operating costs 7,200 by MEA (W1 2,160 / W2 1,800 / W3 1,800 / W4 1,440), management fee 1,200 per unit
        // (300 each), reserve 3,600 by MEA (1,080 / 900 / 900 / 720): 3,540 / 3,000 / 3,000 / 2,460 a year,
        // 295.00 / 250.00 / 250.00 / 205.00 a month.
        Result result = BudgetCalculator.calculate(List.of(
                new Line(1, new BigDecimal("2400.00"), Key.CO_OWNERSHIP_SHARE),
                new Line(2, new BigDecimal("3600.00"), Key.CO_OWNERSHIP_SHARE),
                new Line(3, new BigDecimal("1200.00"), Key.CO_OWNERSHIP_SHARE),
                new Line(4, new BigDecimal("1200.00"), Key.UNITS),
                new Line(5, new BigDecimal("3600.00"), Key.CO_OWNERSHIP_SHARE)), AHORNWEG);

        Map<Long, UnitAmount> units = byUnit(result);
        assertThat(units.get(1L).monthly()).isEqualByComparingTo("295.00");
        assertThat(units.get(2L).monthly()).isEqualByComparingTo("250.00");
        assertThat(units.get(3L).monthly()).isEqualByComparingTo("250.00");
        assertThat(units.get(4L).monthly()).isEqualByComparingTo("205.00");
        assertThat(units.get(1L).yearTotal()).isEqualByComparingTo("3540.00");
        assertThat(units.get(1L).lines().get(4L)).isEqualByComparingTo("300");
        assertThat(units.get(4L).lines().get(5L)).isEqualByComparingTo("720");
        assertThat(result.monthlyTotal()).isEqualByComparingTo("1000.00");
        assertThat(result.yearTotal()).isEqualByComparingTo("12000.00");
        assertThat(result.warnings()).isEmpty();
    }

    @Test
    void monthlyAmountsAreRoundedAndTheDifferenceStaysWithTheCommunity() {
        // 1,000.00 by three equal shares: 333.3333 a year → 27.7778 → 27.78 a month, 333.36 a year each;
        // the community collects 1,000.08 (0.08 more than planned).
        Result result = BudgetCalculator.calculate(List.of(new Line(1, new BigDecimal("1000.00"),
                Key.CO_OWNERSHIP_SHARE)), List.of(
                        new UnitInput(1, BigDecimal.ONE, null), new UnitInput(2, BigDecimal.ONE, null),
                        new UnitInput(3, BigDecimal.ONE, null)));

        assertThat(byUnit(result).get(1L).monthly()).isEqualByComparingTo("27.78");
        assertThat(byUnit(result).get(1L).yearTotal()).isEqualByComparingTo("333.36");
        assertThat(result.yearTotal()).isEqualByComparingTo("1000.08");
    }

    @Test
    void areaKeyAndMissingBasis() {
        // Garden 600.00 by area: W1 90/300 = 180.00 → 15.00 a month; W4 60/300 = 120.00 → 10.00.
        // A line by area without any area cannot be distributed.
        Result result = BudgetCalculator.calculate(List.of(new Line(1, new BigDecimal("600.00"), Key.AREA)),
                AHORNWEG);
        assertThat(byUnit(result).get(1L).monthly()).isEqualByComparingTo("15.00");
        assertThat(byUnit(result).get(4L).monthly()).isEqualByComparingTo("10.00");

        Result missing = BudgetCalculator.calculate(List.of(new Line(7, new BigDecimal("600.00"), Key.AREA)),
                List.of(new UnitInput(1, BigDecimal.ONE, null)));
        assertThat(missing.warnings()).extracting(BudgetCalculator.Warning::lineId).containsExactly(7L);
        assertThat(missing.yearTotal()).isEqualByComparingTo("0");
    }

    private static Map<Long, UnitAmount> byUnit(Result result) {
        return result.units().stream().collect(Collectors.toMap(UnitAmount::unitId, u -> u));
    }
}
