package org.opentenancy.tickets;

import java.util.List;

/**
 * Status of a task (requirement 017). In progress and waiting (requirement 094) count as not done, like open: they
 * keep their due date, count for the badge and are closed automatically when the reason of a generated task is gone.
 */
enum TaskStatus {
    OPEN,
    IN_PROGRESS,
    WAITING,
    DONE,
    CANCELLED;

    /** The names of the statuses that are not done, for queries. */
    static final List<String> ACTIVE_NAMES = List.of(OPEN.name(), IN_PROGRESS.name(), WAITING.name());

    boolean active() {
        return this == OPEN || this == IN_PROGRESS || this == WAITING;
    }
}
