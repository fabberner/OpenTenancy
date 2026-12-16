package org.opentenancy.tenancy;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;

/** Dates and amounts of rent increases (requirement 010, §§ 557a, 557b, 558, 558b BGB). Pure calculation. */
final class RentIncreaseRules {

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    private RentIncreaseRules() {
    }

    /** Index rent: the changed rent is owed from the start of the month after next following receipt (§ 557b (3)). */
    static LocalDate indexEffectiveDate(LocalDate receivedDate) {
        return YearMonth.from(receivedDate).plusMonths(2).atDay(1);
    }

    /** Index rent: base rent changed in proportion to the index, rounded HALF_UP to cents. */
    static BigDecimal indexRent(BigDecimal baseRent, BigDecimal oldIndex, BigDecimal newIndex) {
        return baseRent.multiply(newIndex).divide(oldIndex, 2, RoundingMode.HALF_UP);
    }

    /** Comparative rent: owed from the start of the third calendar month after receipt (§ 558b (1)). */
    static LocalDate comparativeEffectiveDate(LocalDate receivedDate) {
        return YearMonth.from(receivedDate).plusMonths(3).atDay(1);
    }

    /** Comparative rent: the tenant may consent until the end of the second calendar month after receipt (§ 558b (2)). */
    static LocalDate consentDeadline(LocalDate receivedDate) {
        return YearMonth.from(receivedDate).plusMonths(2).atEndOfMonth();
    }

    /** Comparative rent: the declaration is possible at the earliest one year after the last increase took effect. */
    static LocalDate earliestComparativeDeclaration(LocalDate lastIncrease) {
        return lastIncrease.plusYears(1);
    }

    /** Comparative rent: the new rent takes effect at the earliest 15 months after the last increase (§ 558 (1)). */
    static LocalDate earliestComparativeEffect(LocalDate lastIncrease) {
        return lastIncrease.plusMonths(15);
    }

    /** Index and stepped rent: the rent stays unchanged for at least one year (§§ 557a (2), 557b (2)). */
    static LocalDate earliestIndexEffect(LocalDate lastChange) {
        return lastChange.plusYears(1);
    }

    /**
     * Capping limit (§ 558 (3)): within three years the rent may rise by at most the limit (20 % or 15 %), increases
     * by modernization (§ 559) not counted.
     *
     * @param rentThreeYearsBefore base rent valid three years before the effective date
     * @param modernizationIncreases sum of base rent increases by modernization within these three years
     */
    static BigDecimal cappedRent(BigDecimal rentThreeYearsBefore, int limitPercent,
            BigDecimal modernizationIncreases) {
        return rentThreeYearsBefore.multiply(HUNDRED.add(BigDecimal.valueOf(limitPercent)))
                .divide(HUNDRED, 2, RoundingMode.HALF_UP).add(modernizationIncreases);
    }
}
