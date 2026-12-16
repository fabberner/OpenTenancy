package org.opentenancy.notifications;

import static org.opentenancy.jooq.Tables.TASK;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import org.opentenancy.accounting.StatementDeadlineQuery;
import org.opentenancy.accounting.StatementDeadlineQuery.StatementDeadline;
import org.opentenancy.shared.jobs.NightlyJob;
import org.opentenancy.shared.jobs.OperatingProblem;
import org.opentenancy.shared.security.Permission;
import org.jooq.DSLContext;
import org.jooq.Record;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * The daily occasions (requirement 144, decision 380), at 6:00 before the summary: tasks due tomorrow, tasks that
 * became overdue yesterday, and statement deadlines four weeks ahead. Each is written once per recipient, record and
 * day, so running the job again notifies nobody twice; days missed while the application was off are made up for
 * (requirement 208).
 */
@Component
class DailyOccasions implements NightlyJob {

    /** How long before the deadline of a utility statement its responsible users are reminded. */
    static final int STATEMENT_WEEKS = 4;

    private final NotificationService notifications;
    private final StatementDeadlineQuery deadlines;
    private final DSLContext dsl;
    private final String cron;

    DailyOccasions(NotificationService notifications, StatementDeadlineQuery deadlines, DSLContext dsl,
            @Value("${app.notifications.occasions-cron:0 0 6 * * *}") String cron) {
        this.notifications = notifications;
        this.deadlines = deadlines;
        this.dsl = dsl;
        this.cron = cron;
    }

    @Override
    public String name() {
        return "notification-occasions";
    }

    @Override
    public String cron() {
        return cron;
    }

    @Override
    public OperatingProblem problem() {
        return OperatingProblem.REMINDERS;
    }

    @Override
    @Transactional
    public Outcome run(Due due) {
        LocalDate today = due.days().getLast();
        int written = 0;
        for (LocalDate day : due.days()) {
            // A missed "due tomorrow" only while the task is not overdue yet: then it has its own notification.
            if (!day.plusDays(1).isBefore(today)) {
                written += tasks(NotificationKind.TASK_DUE, day.plusDays(1), day);
            }
            written += tasks(NotificationKind.TASK_OVERDUE, day.minusDays(1), day);
        }
        return Outcome.of(written + statementDeadlines(due.days()));
    }

    /** Utility statements due four weeks from one of the days and not sent yet: the responsible of the property. */
    int statementDeadlines(List<LocalDate> days) {
        int written = 0;
        for (StatementDeadline deadline : deadlines.deadlines()) {
            LocalDate day = deadline.deadline().minusWeeks(STATEMENT_WEEKS);
            if (!deadline.done() && days.contains(day)) {
                written += notifications.notifyOnce(NotificationKind.STATEMENT_DEADLINE, deadline.propertyId(),
                        Map.of("date", deadline.deadline().toString()),
                        notifications.responsibleOr(deadline.propertyId(), Permission.STATEMENT_PREPARE), day);
            }
        }
        return written;
    }

    /** Open tasks due on the day: to their assignee, else to the responsible of their property. */
    private int tasks(NotificationKind kind, LocalDate due, LocalDate day) {
        int written = 0;
        for (Record task : dsl.select(TASK.ID, TASK.ASSIGNEE_ID, TASK.PROPERTY_ID).from(TASK)
                .where(TASK.DUE_DATE.eq(due), TASK.STATUS.notIn("DONE", "CANCELLED"))
                .fetch()) {
            Long assignee = task.get(TASK.ASSIGNEE_ID);
            List<Long> recipients = assignee != null ? List.of(assignee)
                    : notifications.responsibleOr(task.get(TASK.PROPERTY_ID), Permission.TASK_WRITE);
            written += notifications.notifyOnce(kind, task.get(TASK.ID), Map.of(), recipients, day);
        }
        return written;
    }
}
