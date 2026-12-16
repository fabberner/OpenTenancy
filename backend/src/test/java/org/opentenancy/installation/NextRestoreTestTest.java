package org.opentenancy.installation;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;

import org.junit.jupiter.api.Test;

/** The date of the next restore test on the status page: the first Sunday of a month (requirement 223, gap L64). */
class NextRestoreTestTest {

    @Test
    void theFirstSundayOfThisMonthWhileItIsAhead() {
        // Saturday 2027-01-02: the first Sunday of January is tomorrow.
        assertThat(BackupStatusController.nextRestoreTest(LocalDate.of(2027, 1, 2)))
                .isEqualTo(LocalDate.of(2027, 1, 3));
        // Friday 2027-01-01, a month that starts on a Friday.
        assertThat(BackupStatusController.nextRestoreTest(LocalDate.of(2027, 1, 1)))
                .isEqualTo(LocalDate.of(2027, 1, 3));
    }

    @Test
    void onTheDayAndAfterwardsTheFirstSundayOfTheNextMonth() {
        // Sunday 2027-01-03 is the test day itself: February 1st is a Monday, so the next is Sunday 2027-02-07.
        assertThat(BackupStatusController.nextRestoreTest(LocalDate.of(2027, 1, 3)))
                .isEqualTo(LocalDate.of(2027, 2, 7));
        // Wednesday 2026-12-16: January 2027 starts on a Friday → Sunday 2027-01-03.
        assertThat(BackupStatusController.nextRestoreTest(LocalDate.of(2026, 12, 16)))
                .isEqualTo(LocalDate.of(2027, 1, 3));
        // Sunday 2027-02-28, the last Sunday of February: March 2027 starts on a Monday → Sunday 2027-03-07.
        assertThat(BackupStatusController.nextRestoreTest(LocalDate.of(2027, 2, 28)))
                .isEqualTo(LocalDate.of(2027, 3, 7));
    }

    @Test
    void aMonthThatStartsOnASunday() {
        // August 2027 starts on a Sunday: on Saturday 2027-07-31 the next test is the next day.
        assertThat(BackupStatusController.nextRestoreTest(LocalDate.of(2027, 7, 31)))
                .isEqualTo(LocalDate.of(2027, 8, 1));
    }
}
