package org.opentenancy.tickets;

import java.time.Clock;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Map;

import org.opentenancy.shared.api.FieldValidationException;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * The review task of a request from the portal (requirement 059, decision 171): one task for the user responsible
 * for the property, unassigned without one; it closes when the request is decided or withdrawn. Approving can add
 * follow-up tasks (requirement 151, decision 400): ordinary tasks linked to the request, which stays "in progress"
 * until they are done.
 */
@Component
public class RequestTasks {

    private static final int DEFAULT_DAYS = 7;

    private final TaskRepository tasks;
    private final Clock clock;

    RequestTasks(TaskRepository tasks, Clock clock) {
        this.tasks = tasks;
        this.clock = clock;
    }

    /** Opens the task; {@code subject} names the requester and the type, never the request's data. */
    @Transactional
    public long open(long requestId, String subject, Long propertyId, Long leaseId, long contactId) {
        Long assignee = propertyId == null ? null : tasks.responsibleUser(propertyId).orElse(null);
        String shortened = subject.length() > 200 ? subject.substring(0, 200) : subject;
        return tasks.insertRequestTask(requestId, shortened, TaskService.PORTAL_REQUEST_KEY + "request:" + requestId,
                assignee, propertyId, leaseId, contactId, LocalDate.now(clock));
    }

    /** Closes the open tasks of the request; {@code userId} is null when the requester withdrew it. */
    @Transactional
    public void close(long requestId, Long userId) {
        tasks.closeRequestTasks(requestId, userId, clock.instant());
    }

    /** A follow-up task chosen when approving; without assignee the property's responsible user, due in 7 days. */
    public record FollowUp(String title, Long assigneeId, LocalDate dueDate) {

        @Override
        public String toString() {
            return "FollowUp[dueDate=" + dueDate + ", redacted]";
        }
    }

    /** A follow-up task as shown on the request. */
    public record FollowUpTask(long id, String title, LocalDate dueDate, boolean done, Long assigneeId,
            String assigneeName) {

        @Override
        public String toString() {
            return "FollowUpTask[id=" + id + ", done=" + done + ", redacted]";
        }
    }

    /** Creates the follow-up tasks of an approved request. */
    @Transactional
    public void followUps(long requestId, List<FollowUp> followUps, Long propertyId, Long leaseId, long contactId) {
        Long responsible = propertyId == null ? null : tasks.responsibleUser(propertyId).orElse(null);
        LocalDate today = LocalDate.now(clock);
        for (int i = 0; i < followUps.size(); i++) {
            FollowUp followUp = followUps.get(i);
            String title = followUp.title() == null ? "" : followUp.title().strip();
            if (title.isEmpty()) {
                throw new FieldValidationException("followUps[" + i + "].title", "NotBlank");
            }
            if (followUp.assigneeId() != null && !tasks.userExists(followUp.assigneeId())) {
                throw new FieldValidationException("followUps[" + i + "].assigneeId", "UserExists");
            }
            tasks.insertFollowUp(requestId, title, followUp.assigneeId() != null ? followUp.assigneeId() : responsible,
                    followUp.dueDate() != null ? followUp.dueDate() : today.plusDays(DEFAULT_DAYS), propertyId,
                    leaseId, contactId);
        }
    }

    @Transactional(readOnly = true)
    public List<FollowUpTask> followUpsOf(long requestId) {
        return tasks.followUps(requestId);
    }

    @Transactional(readOnly = true)
    public Map<Long, Integer> openFollowUps(Collection<Long> requestIds) {
        return tasks.openFollowUps(requestIds);
    }
}
