package org.opentenancy.tickets;

import static org.opentenancy.jooq.Tables.LEASE;
import static org.opentenancy.jooq.Tables.PROPERTY;
import static org.opentenancy.jooq.Tables.TASK;
import static org.opentenancy.jooq.Tables.TICKET;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import org.jooq.Condition;
import org.jooq.DSLContext;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Tickets and tasks for the dashboard (requirement 021), optionally of one property. */
@Component
public class OperationsQuery {

    /** Generated kinds that the dashboard lists from their own source (statement, lease end, consent deadline). */
    private static final List<String> LISTED_ELSEWHERE = List.of(TaskKind.STATEMENT_DEADLINE.name(),
            TaskKind.LEASE_END.name(), TaskKind.CONSENT_DEADLINE.name());

    private final DSLContext dsl;
    private final Clock clock;

    OperationsQuery(DSLContext dsl, Clock clock) {
        this.dsl = dsl;
        this.clock = clock;
    }

    /** Open tickets by status (NEW, IN_PROGRESS, WAITING) and the open urgent ones. */
    public record Tickets(Map<String, Integer> openByStatus, int urgent) {
    }

    /** My open tasks due today or overdue, all overdue open tasks, open unassigned tasks. */
    public record Tasks(int dueForMe, int overdue, int unassigned) {
    }

    /** An open task with a due date, for the deadline list. */
    public record TaskDeadline(long taskId, LocalDate dueDate, String title, String kind, String subject,
            Long propertyId, String propertyName, Long leaseId, String leaseReference) {
    }

    @Transactional(readOnly = true)
    public Tickets tickets(Long propertyId) {
        Condition open = TICKET.STATUS.notIn("DONE", "CANCELLED")
                .and(propertyId == null ? DSL.noCondition() : TICKET.PROPERTY_ID.eq(propertyId));
        Map<String, Integer> byStatus = new java.util.LinkedHashMap<>();
        for (String status : List.of("NEW", "IN_PROGRESS", "WAITING")) {
            byStatus.put(status, 0);
        }
        dsl.select(TICKET.STATUS, DSL.count()).from(TICKET).where(open).groupBy(TICKET.STATUS)
                .forEach(r -> byStatus.put(r.value1(), r.value2()));
        int urgent = dsl.fetchCount(TICKET, open.and(TICKET.PRIORITY.eq("URGENT")));
        return new Tickets(byStatus, urgent);
    }

    @Transactional(readOnly = true)
    public Tasks tasks(Long propertyId, long userId) {
        LocalDate today = LocalDate.now(clock);
        Condition open = TASK.STATUS.in(TaskStatus.ACTIVE_NAMES)
                .and(propertyId == null ? DSL.noCondition() : TASK.PROPERTY_ID.eq(propertyId));
        return new Tasks(
                dsl.fetchCount(TASK, open, TASK.ASSIGNEE_ID.eq(userId), TASK.DUE_DATE.le(today)),
                dsl.fetchCount(TASK, open, TASK.DUE_DATE.lt(today)),
                dsl.fetchCount(TASK, open, TASK.ASSIGNEE_ID.isNull()));
    }

    /** Open tasks due from today to {@code until}, without the generated ones listed from their own source. */
    @Transactional(readOnly = true)
    public List<TaskDeadline> deadlines(Long propertyId, LocalDate until) {
        LocalDate today = LocalDate.now(clock);
        return dsl.select(TASK.ID, TASK.DUE_DATE, TASK.TITLE, TASK.KIND, TASK.SUBJECT, TASK.PROPERTY_ID,
                        PROPERTY.NAME, TASK.LEASE_ID, LEASE.REFERENCE)
                .from(TASK)
                .leftJoin(PROPERTY).on(PROPERTY.ID.eq(TASK.PROPERTY_ID))
                .leftJoin(LEASE).on(LEASE.ID.eq(TASK.LEASE_ID))
                .where(TASK.STATUS.in(TaskStatus.ACTIVE_NAMES), TASK.DUE_DATE.between(today, until),
                        TASK.KIND.isNull().or(TASK.KIND.notIn(LISTED_ELSEWHERE)),
                        propertyId == null ? DSL.noCondition() : TASK.PROPERTY_ID.eq(propertyId))
                .orderBy(TASK.DUE_DATE, TASK.ID)
                .fetch(r -> new TaskDeadline(r.value1(), r.value2(), r.value3(), r.value4(), r.value5(),
                        r.value6(), r.value7(), r.value8(), r.value9()));
    }
}
