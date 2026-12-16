package org.opentenancy.tickets;

import java.time.Clock;
import java.time.LocalDate;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * The tasks of backup problems (requirement 083): one task of kind BACKUP per problem and active administrator,
 * opened when the problem starts and closed when it is solved. The nightly reconciliation leaves them alone.
 * Requires the organization to be bound.
 */
@Component
public class BackupTasks {

    /** Source key prefix: {@code backup:<alert>:<user>}. */
    static final String KEY = "backup:";

    private final TaskRepository tasks;
    private final Clock clock;

    BackupTasks(TaskRepository tasks, Clock clock) {
        this.tasks = tasks;
        this.clock = clock;
    }

    /** {@code subject} names the problem in the organization's language, never paths or credentials. */
    @Transactional
    public void open(long alertId, String subject, long assigneeId) {
        tasks.insertNotice(TaskKind.BACKUP, subject, KEY + alertId + ":" + assigneeId, assigneeId,
                LocalDate.now(clock));
    }

    /** The problem is solved: its open tasks are done. */
    @Transactional
    public void close(long alertId) {
        tasks.closeNotices(KEY + alertId + ":", clock.instant());
    }
}
