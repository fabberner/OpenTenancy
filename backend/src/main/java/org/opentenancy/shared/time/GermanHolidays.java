package org.opentenancy.shared.time;

import java.time.LocalDate;
import java.time.MonthDay;
import java.util.Set;

/**
 * The nationwide public holidays in Germany (decision 23): New Year, Good Friday, Easter Monday, Labour Day, Ascension,
 * Whit Monday, German Unity Day, Christmas. Holidays of single states are not considered. Used for the rent due date
 * (§ 556b BGB) and the notice deadline (§ 573c BGB, requirement 171).
 */
public final class GermanHolidays {

    private static final Set<MonthDay> FIXED_HOLIDAYS = Set.of(
            MonthDay.of(1, 1),    // New Year's Day
            MonthDay.of(5, 1),    // Labour Day
            MonthDay.of(10, 3),   // German Unity Day
            MonthDay.of(12, 25),  // Christmas Day
            MonthDay.of(12, 26)); // Second day of Christmas

    private GermanHolidays() {
    }

    public static boolean isNationwideHoliday(LocalDate day) {
        if (FIXED_HOLIDAYS.contains(MonthDay.from(day))) {
            return true;
        }
        LocalDate easter = easterSunday(day.getYear());
        return day.equals(easter.minusDays(2))      // Good Friday
                || day.equals(easter.plusDays(1))   // Easter Monday
                || day.equals(easter.plusDays(39))  // Ascension Day
                || day.equals(easter.plusDays(50)); // Whit Monday
    }

    /** Easter Sunday of the Gregorian calendar (anonymous Gregorian algorithm). */
    public static LocalDate easterSunday(int year) {
        int a = year % 19;
        int b = year / 100;
        int c = year % 100;
        int d = b / 4;
        int e = b % 4;
        int f = (b + 8) / 25;
        int g = (b - f + 1) / 3;
        int h = (19 * a + b - d - g + 15) % 30;
        int i = c / 4;
        int k = c % 4;
        int l = (32 + 2 * e + 2 * i - h - k) % 7;
        int m = (a + 11 * h + 22 * l) / 451;
        int month = (h + l - 7 * m + 114) / 31;
        int dayOfMonth = (h + l - 7 * m + 114) % 31 + 1;
        return LocalDate.of(year, month, dayOfMonth);
    }
}
