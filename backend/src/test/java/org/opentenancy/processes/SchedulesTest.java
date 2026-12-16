package org.opentenancy.processes;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;

import org.junit.jupiter.api.Test;

/** Dates of yearly and half-yearly schedules (requirement 062, decision 185). */
class SchedulesTest {

    @Test
    void theFirstDateComesFirstThenEveryInterval() {
        LocalDate first = LocalDate.of(2026, 12, 31);
        assertThat(Schedules.next(first, 12, null)).isEqualTo(first);
        assertThat(Schedules.next(first, 12, first)).isEqualTo(LocalDate.of(2027, 12, 31));
        assertThat(Schedules.next(LocalDate.of(2027, 3, 15), 6, LocalDate.of(2027, 3, 15)))
                .isEqualTo(LocalDate.of(2027, 9, 15));
    }
}
