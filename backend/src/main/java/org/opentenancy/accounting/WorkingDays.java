package org.opentenancy.accounting;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.YearMonth;

import org.opentenancy.shared.time.GermanHolidays;

/**
 * Working days for due dates (decision 23): Monday to Friday without the nationwide public holidays in Germany.
 * State holidays are not considered; Saturday does not count as a working day for rent payments (BGH).
 */
final class WorkingDays {

    private WorkingDays() {
    }

    /** The third working day of the month, when the rent is due (§ 556b BGB). */
    static LocalDate thirdWorkingDay(YearMonth month) {
        return nthWorkingDay(month, 3, true);
    }

    /**
     * The n-th working day of the month (requirement 066): Monday to Friday, without the nationwide German holidays
     * if {@code germanHolidays}.
     */
    static LocalDate nthWorkingDay(YearMonth month, int n, boolean germanHolidays) {
        LocalDate day = month.atDay(1);
        int count = 0;
        while (true) {
            boolean working = germanHolidays ? isWorkingDay(day) : isWeekday(day);
            if (working && ++count == n) {
                return day;
            }
            day = day.plusDays(1);
        }
    }

    private static boolean isWeekday(LocalDate day) {
        return day.getDayOfWeek() != DayOfWeek.SATURDAY && day.getDayOfWeek() != DayOfWeek.SUNDAY;
    }

    static boolean isWorkingDay(LocalDate day) {
        DayOfWeek weekday = day.getDayOfWeek();
        return weekday != DayOfWeek.SATURDAY && weekday != DayOfWeek.SUNDAY && !isNationwideHoliday(day);
    }

    static boolean isNationwideHoliday(LocalDate day) {
        return GermanHolidays.isNationwideHoliday(day);
    }

    static LocalDate easterSunday(int year) {
        return GermanHolidays.easterSunday(year);
    }
}
