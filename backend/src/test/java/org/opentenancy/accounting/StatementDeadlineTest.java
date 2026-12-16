package org.opentenancy.accounting;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;

import org.opentenancy.accounting.StatementSendingService.DeadlineState;
import org.junit.jupiter.api.Test;

/** The statement deadline of § 556 (3) BGB (requirement 016, decision 48). */
class StatementDeadlineTest {

    @Test
    void deadlineIsTwelveMonthsAfterThePeriod() {
        // Period 2027 → deadline 31 December 2028.
        assertThat(StatementSendingService.deadline(LocalDate.of(2027, 12, 31))).isEqualTo(LocalDate.of(2028, 12, 31));
        assertThat(StatementSendingService.deadline(LocalDate.of(2027, 6, 30))).isEqualTo(LocalDate.of(2028, 6, 30));
    }

    @Test
    void warnsThreeMonthsBeforeAndMarksMissedDeadlines() {
        LocalDate deadline = LocalDate.of(2028, 12, 31);
        assertThat(StatementSendingService.state(LocalDate.of(2028, 9, 29), deadline, false))
                .isEqualTo(DeadlineState.OPEN);
        // Three months before: 30 September.
        assertThat(StatementSendingService.state(LocalDate.of(2028, 9, 30), deadline, false))
                .isEqualTo(DeadlineState.DUE_SOON);
        assertThat(StatementSendingService.state(LocalDate.of(2028, 12, 31), deadline, false))
                .isEqualTo(DeadlineState.DUE_SOON);
        // Sent on 2 January 2029: too late.
        assertThat(StatementSendingService.state(LocalDate.of(2029, 1, 2), deadline, false))
                .isEqualTo(DeadlineState.MISSED);
        assertThat(StatementSendingService.state(LocalDate.of(2029, 1, 2), deadline, true))
                .isEqualTo(DeadlineState.DONE);
    }
}
