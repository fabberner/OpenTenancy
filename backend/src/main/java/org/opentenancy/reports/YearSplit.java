package org.opentenancy.reports;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Splits an amount over the calendar years of a service period by days (requirement 068: cost development by
 * service period, decision 225). The last year takes the rounding remainder, so the parts add up to the amount.
 */
final class YearSplit {

    private YearSplit() {
    }

    /** Without a service period, the whole amount falls into the year of {@code fallback} (the invoice date). */
    static Map<Integer, BigDecimal> split(BigDecimal amount, LocalDate from, LocalDate to, LocalDate fallback) {
        Map<Integer, BigDecimal> parts = new LinkedHashMap<>();
        if (from == null || to == null || from.getYear() == to.getYear()) {
            parts.put((from == null ? fallback : from).getYear(), amount);
            return parts;
        }
        long totalDays = ChronoUnit.DAYS.between(from, to) + 1;
        BigDecimal rest = amount;
        for (int year = from.getYear(); year <= to.getYear(); year++) {
            if (year == to.getYear()) {
                parts.put(year, rest);
                break;
            }
            LocalDate start = year == from.getYear() ? from : LocalDate.of(year, 1, 1);
            LocalDate end = LocalDate.of(year, 12, 31);
            long days = ChronoUnit.DAYS.between(start, end) + 1;
            BigDecimal part = amount.multiply(BigDecimal.valueOf(days))
                    .divide(BigDecimal.valueOf(totalDays), 2, RoundingMode.HALF_UP);
            parts.put(year, part);
            rest = rest.subtract(part);
        }
        return parts;
    }
}
