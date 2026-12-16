package org.opentenancy.notifications;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import org.opentenancy.accounting.StatementDeadlineQuery;
import org.opentenancy.accounting.StatementDeadlineQuery.StatementDeadline;
import org.opentenancy.shared.security.Permission;
import org.junit.jupiter.api.Test;

/** Statement deadlines four weeks ahead notify the responsible users once (requirement 144). */
class DailyOccasionsTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 3);

    @Test
    void remindsOfStatementDeadlinesFourWeeksAheadThatAreNotDone() {
        NotificationService notifications = mock(NotificationService.class);
        StatementDeadlineQuery deadlines = mock(StatementDeadlineQuery.class);
        when(deadlines.deadlines()).thenReturn(List.of(
                new StatementDeadline(1, "A", null, null, TODAY.plusWeeks(4), false),
                new StatementDeadline(2, "B", null, null, TODAY.plusWeeks(4), true),
                new StatementDeadline(3, "C", null, null, TODAY.plusWeeks(4).plusDays(1), false)));
        when(notifications.responsibleOr(1L, Permission.STATEMENT_PREPARE)).thenReturn(List.of(7L));
        DailyOccasions occasions = new DailyOccasions(notifications, deadlines, null, "-");

        occasions.statementDeadlines(List.of(TODAY));

        verify(notifications).notifyOnce(NotificationKind.STATEMENT_DEADLINE, 1L,
                Map.of("date", "2026-12-31"), List.of(7L), TODAY);
        verify(notifications, never()).notifyOnce(eq(NotificationKind.STATEMENT_DEADLINE), eq(2L), any(), any(),
                any());
        verify(notifications, never()).notifyOnce(eq(NotificationKind.STATEMENT_DEADLINE), eq(3L), any(), any(),
                any());
        verify(notifications, never()).responsibleOr(anyLong(), eq(Permission.TASK_WRITE));
    }

    @Test
    void remindsOfStatementDeadlinesOfDaysTheApplicationWasOff() {
        NotificationService notifications = mock(NotificationService.class);
        StatementDeadlineQuery deadlines = mock(StatementDeadlineQuery.class);
        LocalDate missed = TODAY.minusDays(2);
        when(deadlines.deadlines()).thenReturn(List.of(
                new StatementDeadline(1, "A", null, null, missed.plusWeeks(4), false),
                new StatementDeadline(2, "B", null, null, missed.plusWeeks(4).minusDays(1), false)));
        when(notifications.responsibleOr(1L, Permission.STATEMENT_PREPARE)).thenReturn(List.of(7L));
        DailyOccasions occasions = new DailyOccasions(notifications, deadlines, null, "-");

        occasions.statementDeadlines(List.of(missed, TODAY.minusDays(1), TODAY));

        verify(notifications).notifyOnce(NotificationKind.STATEMENT_DEADLINE, 1L, Map.of("date", "2026-12-29"),
                List.of(7L), missed);
        verify(notifications, never()).notifyOnce(eq(NotificationKind.STATEMENT_DEADLINE), eq(2L), any(), any(),
                any());
    }
}
