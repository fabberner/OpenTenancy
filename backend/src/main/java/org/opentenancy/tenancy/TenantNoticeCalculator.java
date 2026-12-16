package org.opentenancy.tenancy;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.YearMonth;

import org.opentenancy.shared.time.GermanHolidays;

/**
 * The end of a lease after a tenant's notice of termination (requirement 171, decision 457). Not legal advice: the
 * result is a suggestion the user checks.
 * <ul>
 * <li>Residential (§ 573c (1) BGB): three months; a notice received by the third working day of a month counts for
 * that month, the lease ends at the end of the second following month; received later, one month more. A shorter
 * period agreed in the lease applies, a longer one does not (§ 573c (4) BGB).</li>
 * <li>Commercial: the period agreed in the lease with the same deadline; without one no suggestion (§ 580a BGB
 * depends on the contract).</li>
 * <li>Working days for the deadline are Monday to Saturday without the nationwide holidays (BGH VIII ZR 206/04); if
 * the third working day is a Saturday, the deadline is the next working day (§ 193 BGB).</li>
 * <li>Fixed term or waiver of ordinary termination: no suggestion.</li>
 * </ul>
 */
final class TenantNoticeCalculator {

    /** The statutory notice period of a residential tenant in months. */
    static final int RESIDENTIAL_MONTHS = 3;

    /** Why there is or is not a suggestion. */
    enum Basis {
        /** § 573c BGB with three months. */
        RESIDENTIAL,
        /** § 573c BGB with the shorter period of the lease. */
        RESIDENTIAL_AGREED,
        /** The period agreed in a commercial lease. */
        COMMERCIAL_AGREED,
        /** Commercial lease without an agreed period: the user enters the date. */
        COMMERCIAL_UNKNOWN,
        /** Fixed-term lease (§ 575 BGB): no ordinary notice. */
        FIXED_TERM,
        /** Mutual waiver of ordinary termination agreed. */
        WAIVER
    }

    /**
     * The result: the suggested end (empty without a suggestion), the deadline of the receipt month, the period in
     * months and whether the notice was received in time for the receipt month.
     */
    record Notice(LocalDate endDate, LocalDate deadline, int months, boolean inTime, Basis basis) {
    }

    private TenantNoticeCalculator() {
    }

    static Notice calculate(LocalDate receivedOn, boolean commercial, Integer agreedMonths, boolean fixedTerm,
            boolean waiver) {
        YearMonth month = YearMonth.from(receivedOn);
        LocalDate deadline = deadline(month);
        boolean inTime = !receivedOn.isAfter(deadline);
        if (fixedTerm) {
            return new Notice(null, deadline, 0, inTime, Basis.FIXED_TERM);
        }
        if (waiver) {
            return new Notice(null, deadline, 0, inTime, Basis.WAIVER);
        }
        int months;
        Basis basis;
        if (commercial) {
            if (agreedMonths == null || agreedMonths < 1) {
                return new Notice(null, deadline, 0, inTime, Basis.COMMERCIAL_UNKNOWN);
            }
            months = agreedMonths;
            basis = Basis.COMMERCIAL_AGREED;
        } else if (agreedMonths != null && agreedMonths >= 1 && agreedMonths < RESIDENTIAL_MONTHS) {
            months = agreedMonths;
            basis = Basis.RESIDENTIAL_AGREED;
        } else {
            months = RESIDENTIAL_MONTHS;
            basis = Basis.RESIDENTIAL;
        }
        // The receipt month counts as the first month of the period when the notice is in time.
        YearMonth last = month.plusMonths(inTime ? months - 1L : months);
        return new Notice(last.atEndOfMonth(), deadline, months, inTime, basis);
    }

    /** The third working day of the month (Monday to Saturday without holidays), moved off a Saturday. */
    static LocalDate deadline(YearMonth month) {
        LocalDate day = month.atDay(1);
        int count = 0;
        while (true) {
            if (day.getDayOfWeek() != DayOfWeek.SUNDAY && !GermanHolidays.isNationwideHoliday(day) && ++count == 3) {
                break;
            }
            day = day.plusDays(1);
        }
        while (day.getDayOfWeek() == DayOfWeek.SATURDAY || day.getDayOfWeek() == DayOfWeek.SUNDAY
                || GermanHolidays.isNationwideHoliday(day)) {
            day = day.plusDays(1);
        }
        return day;
    }
}
