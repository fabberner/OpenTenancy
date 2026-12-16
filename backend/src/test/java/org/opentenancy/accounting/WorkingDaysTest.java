package org.opentenancy.accounting;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.YearMonth;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Due dates on the third working day (decision 23), checked against the calendar by hand. */
class WorkingDaysTest {

    @ParameterizedTest
    @CsvSource({
        "2024, 2024-03-31",
        "2026, 2026-04-05",
        "2027, 2027-03-28",
        "2028, 2028-04-16",
    })
    void easterSunday(int year, LocalDate expected) {
        assertThat(WorkingDays.easterSunday(year)).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource({
        // Fri 1 Jan is New Year's Day: Mon 4, Tue 5, Wed 6.
        "2027-01, 2027-01-06",
        // Fri 3 Apr Good Friday, Mon 6 Apr Easter Monday: Wed 1, Thu 2, Tue 7.
        "2026-04, 2026-04-07",
        // Mon 1 May Labour Day: Tue 2, Wed 3, Thu 4.
        "2028-05, 2028-05-04",
        // Mon 5 Jun Whit Monday: Thu 1, Fri 2, Tue 6.
        "2028-06, 2028-06-06",
        // Fri 3 Oct German Unity Day: Wed 1, Thu 2, Mon 6.
        "2025-10, 2025-10-06",
        // Saturdays do not count: Thu 1, Fri 2, Mon 5.
        "2026-10, 2026-10-05",
        "2026-12, 2026-12-03",
    })
    void thirdWorkingDaySkipsWeekendsAndNationwideHolidays(YearMonth month, LocalDate expected) {
        assertThat(WorkingDays.thirdWorkingDay(month)).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource({
        "2027-05-06, true",   // Ascension Day 2027 (Easter + 39)
        "2027-05-17, true",   // Whit Monday 2027 (Easter + 50)
        "2026-12-26, true",
        "2026-01-06, false",  // Epiphany is a state holiday only
        "2026-10-31, false",  // Reformation Day is a state holiday only
    })
    void nationwideHolidaysOnly(LocalDate day, boolean holiday) {
        assertThat(WorkingDays.isNationwideHoliday(day)).isEqualTo(holiday);
    }
}
