package org.opentenancy.tickets;

/** Kind of work of a task (domain model, formerly ReminderType). */
enum TaskType {
    SEND_BILL,
    REMINDER,
    CALL,
    MAINTENANCE,
    DEADLINE
}
