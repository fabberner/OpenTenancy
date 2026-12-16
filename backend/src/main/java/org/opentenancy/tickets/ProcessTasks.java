package org.opentenancy.tickets;

import java.time.Clock;
import java.time.LocalDate;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * The tasks of process steps (requirement 062, ADR-030): each open step is a task of kind PROCESS_STEP with the step
 * title, the process object and the step's deadline and assignee. Completing the task completes the step (the task
 * service publishes {@code ProcessStepTaskDone}); the process closes or moves the task when the step changes.
 */
@Component
public class ProcessTasks {

    /** Source key prefix; the nightly reconciliation leaves these tasks alone. */
    static final String KEY = "process-step:";

    private final TaskRepository tasks;
    private final Clock clock;

    ProcessTasks(TaskRepository tasks, Clock clock) {
        this.tasks = tasks;
        this.clock = clock;
    }

    /** The assignee rule RESPONSIBLE: the user responsible for the property, if any and active. */
    @Transactional(readOnly = true)
    public Long responsibleUser(long propertyId) {
        return tasks.activeAssignee(null, propertyId).orElse(null);
    }

    /**
     * The assignee of a step (requirement 222, L15): the preferred user if active, else the property's responsible user
     * if active, else nobody – as for generated tasks.
     */
    @Transactional(readOnly = true)
    public Long assignee(Long preferred, long propertyId) {
        return tasks.activeAssignee(preferred, propertyId).orElse(null);
    }

    @Transactional
    public long open(long stepId, String title, LocalDate dueDate, Long assigneeId, long propertyId, Long unitId,
            Long leaseId, Long ticketId) {
        String subject = title.length() > 200 ? title.substring(0, 200) : title;
        return tasks.insertStepTask(stepId, subject, dueDate, assigneeId, propertyId, unitId, leaseId, ticketId);
    }

    @Transactional
    public void move(long stepId, LocalDate dueDate) {
        tasks.moveStepTask(stepId, dueDate);
    }

    /** Gives the open task of a step to another user or nobody. */
    @Transactional
    public void reassign(long stepId, Long assigneeId) {
        tasks.reassignStepTask(stepId, assigneeId);
    }

    /** Done (the step is done) or cancelled (skipped or the process cancelled). */
    @Transactional
    public void close(long stepId, boolean done, Long userId) {
        tasks.closeStepTask(stepId, done ? TaskStatus.DONE : TaskStatus.CANCELLED, userId, clock.instant());
    }
}
