package org.opentenancy.accounting;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/**
 * The part of a bill that falls into a billing period (requirement 012, decision 38): service period principle by
 * days; a bill without service period counts fully in the period that contains its invoice date. Rounded per bill to
 * cents, HALF_UP (decision 46).
 */
final class PeriodShare {

    private PeriodShare() {
    }

    /**
     * @param amount the apportionable amount of the bill
     * @param serviceFrom first day of the service period, or {@code null}
     * @param serviceTo last day of the service period, or {@code null}
     * @param invoiceDate used if the bill has no service period
     * @param periodFrom first day of the billing period
     * @param periodTo last day of the billing period
     */
    static BigDecimal of(BigDecimal amount, LocalDate serviceFrom, LocalDate serviceTo, LocalDate invoiceDate,
            LocalDate periodFrom, LocalDate periodTo) {
        if (serviceFrom == null || serviceTo == null) {
            boolean inside = !invoiceDate.isBefore(periodFrom) && !invoiceDate.isAfter(periodTo);
            return inside ? amount.setScale(2, RoundingMode.HALF_UP) : BigDecimal.ZERO.setScale(2);
        }
        long overlap = overlapDays(serviceFrom, serviceTo, periodFrom, periodTo);
        if (overlap == 0) {
            return BigDecimal.ZERO.setScale(2);
        }
        long serviceDays = days(serviceFrom, serviceTo);
        if (overlap == serviceDays) {
            return amount.setScale(2, RoundingMode.HALF_UP);
        }
        return amount.multiply(BigDecimal.valueOf(overlap))
                .divide(BigDecimal.valueOf(serviceDays), 2, RoundingMode.HALF_UP);
    }

    /** Days of both periods together, both ends included; 0 if they do not overlap. */
    static long overlapDays(LocalDate fromA, LocalDate toA, LocalDate fromB, LocalDate toB) {
        LocalDate from = fromA.isAfter(fromB) ? fromA : fromB;
        LocalDate to = toA.isBefore(toB) ? toA : toB;
        return from.isAfter(to) ? 0 : days(from, to);
    }

    /** Number of days from {@code from} to {@code to}, both included. */
    static long days(LocalDate from, LocalDate to) {
        return ChronoUnit.DAYS.between(from, to) + 1;
    }
}
