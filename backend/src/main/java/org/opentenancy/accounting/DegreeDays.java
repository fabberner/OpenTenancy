package org.opentenancy.accounting;

import java.math.BigDecimal;
import java.math.MathContext;
import java.time.LocalDate;
import java.time.YearMonth;

/**
 * Degree days per month (Gradtagszahlen, § 9b (2) HeizkostenV, decision 99): the share of the yearly heating demand
 * that falls into a month, in per mille – January 170, February 150, March 130, April 80, May 40, June to August
 * 13⅓ each, September 30, October 80, November 120, December 160 (1,000 per year). A partial month counts by days.
 * Pure; exact thirds are kept by counting in thirds of per mille.
 */
final class DegreeDays {

    private static final MathContext PRECISION = MathContext.DECIMAL64;
    /** Thirds of per mille per month, January first (sum 3,000). */
    private static final int[] THIRDS = {510, 450, 390, 240, 120, 40, 40, 40, 90, 240, 360, 480};
    private static final BigDecimal THIRDS_PER_YEAR = BigDecimal.valueOf(3000);

    private DegreeDays() {
    }

    /** The share of a year's degree days from {@code from} to {@code to} (both included), e.g. 0.58333 for H1. */
    static BigDecimal share(LocalDate from, LocalDate to) {
        BigDecimal thirds = BigDecimal.ZERO;
        for (YearMonth month = YearMonth.from(from); !month.isAfter(YearMonth.from(to)); month = month.plusMonths(1)) {
            LocalDate start = month.atDay(1).isBefore(from) ? from : month.atDay(1);
            LocalDate end = month.atEndOfMonth().isAfter(to) ? to : month.atEndOfMonth();
            long days = PeriodShare.days(start, end);
            thirds = thirds.add(BigDecimal.valueOf(THIRDS[month.getMonthValue() - 1] * days)
                    .divide(BigDecimal.valueOf(month.lengthOfMonth()), PRECISION));
        }
        return thirds.divide(THIRDS_PER_YEAR, PRECISION);
    }
}
