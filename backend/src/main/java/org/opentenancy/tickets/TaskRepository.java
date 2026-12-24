package org.opentenancy.tickets;

import static org.opentenancy.jooq.Tables.APP_USER;
import static org.opentenancy.jooq.Tables.COMPONENT;
import static org.opentenancy.jooq.Tables.CONTACT;
import static org.opentenancy.jooq.Tables.LEASE;
import static org.opentenancy.jooq.Tables.LEASE_UNIT;
import static org.opentenancy.jooq.Tables.PROCESS_STEP;
import static org.opentenancy.jooq.Tables.PROPERTY;
import static org.opentenancy.jooq.Tables.TASK;
import static org.opentenancy.jooq.Tables.TICKET;
import static org.opentenancy.jooq.Tables.UNIT;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.opentenancy.jooq.tables.AppUser;
import org.opentenancy.shared.api.PageQuery;
import org.opentenancy.shared.api.PageResponse;
import org.opentenancy.shared.api.SortOptions;
import org.opentenancy.tickets.TaskGenerator.Desired;
import org.jooq.Condition;
import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.Record1;
import org.jooq.Record2;
import org.jooq.Record;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Repository;

/** Tasks (requirement 017). Requires the tenant to be bound (row-level security). */
@Repository
class TaskRepository {

    private static final char LIKE_ESCAPE = '\\';
    private static final AppUser ASSIGNEE = APP_USER.as("assignee");
    private static final SortOptions SORT = SortOptions.of(Map.of(
            "dueDate", TASK.DUE_DATE,
            "doneAt", TASK.DONE_AT,
            "title", DSL.lower(TASK.TITLE)), "dueDate", TASK.ID);

    private final DSLContext dsl;

    TaskRepository(DSLContext dsl) {
        this.dsl = dsl;
    }

    /** A task with the names of the objects it refers to. */
    record TaskView(long id, TaskType type, String title, String description, LocalDate dueDate, TaskStatus status,
            Long assigneeId, String assigneeName, Instant doneAt, boolean autoClosed, Long propertyId,
            String propertyName, Long unitId, String unitName, Long leaseId, String leaseReference, Long contactId,
            String contactName, Long componentId, String componentName, Long ticketId, Integer ticketNumber,
            String source, TaskKind kind, String subject, Long portalRequestId, Long processId, Long inspectionId,
            int version) {

        @Override
        public String toString() {
            return "TaskView[id=" + id + ", status=" + status + ", redacted]";
        }
    }

    /** The fields users enter. */
    record TaskData(TaskType type, String title, String description, LocalDate dueDate, Long assigneeId,
            Long propertyId, Long unitId, Long leaseId, Long contactId, Long ticketId) {

        @Override
        public String toString() {
            return "TaskData[type=" + type + ", dueDate=" + dueDate + ", redacted]";
        }
    }

    enum Scope {
        MINE,
        UNASSIGNED,
        ALL
    }

    enum Due {
        OVERDUE,
        SOON
    }

    /**
     * {@code unitId}: tasks of the unit and of the leases covering it (requirement 058). {@code status}: only this
     * status instead of open/closed (board columns, requirement 094); {@code doneSince}: only tasks done from this
     * instant on.
     */
    record Filter(boolean open, Scope scope, Long userId, Due due, LocalDate today, TaskType type, Long propertyId,
            Long unitId, Long leaseId, Long contactId, Long ticketId, TaskStatus status, Instant doneSince) {
    }

    /** A generated task as stored, for the reconciliation with the desired ones. */
    record Generated(long id, String sourceKey, TaskStatus status, String subject, boolean autoClosed) {
    }

    PageResponse<TaskView> list(Filter filter, PageQuery query) {
        List<Condition> conditions = new ArrayList<>();
        if (filter.status() != null) {
            conditions.add(TASK.STATUS.eq(filter.status().name()));
        } else {
            conditions.add(filter.open()
                    ? TASK.STATUS.in(TaskStatus.ACTIVE_NAMES)
                    : TASK.STATUS.notIn(TaskStatus.ACTIVE_NAMES));
        }
        if (filter.doneSince() != null) {
            conditions.add(TASK.DONE_AT.ge(filter.doneSince().atOffset(ZoneOffset.UTC)));
        }
        if (filter.scope() == Scope.MINE) {
            conditions.add(TASK.ASSIGNEE_ID.eq(filter.userId()));
        } else if (filter.scope() == Scope.UNASSIGNED) {
            conditions.add(TASK.ASSIGNEE_ID.isNull());
        }
        if (filter.due() == Due.OVERDUE) {
            conditions.add(TASK.DUE_DATE.lt(filter.today()));
        } else if (filter.due() == Due.SOON) {
            conditions.add(TASK.DUE_DATE.le(filter.today().plusDays(14)));
        }
        if (filter.type() != null) {
            conditions.add(TASK.TYPE.eq(filter.type().name()));
        }
        if (filter.propertyId() != null) {
            conditions.add(TASK.PROPERTY_ID.eq(filter.propertyId()));
        }
        if (filter.unitId() != null) {
            conditions.add(TASK.UNIT_ID.eq(filter.unitId()).or(TASK.LEASE_ID.in(DSL.select(LEASE_UNIT.LEASE_ID)
                    .from(LEASE_UNIT).where(LEASE_UNIT.UNIT_ID.eq(filter.unitId())))));
        }
        if (filter.leaseId() != null) {
            conditions.add(TASK.LEASE_ID.eq(filter.leaseId()));
        }
        if (filter.contactId() != null) {
            conditions.add(TASK.CONTACT_ID.eq(filter.contactId()));
        }
        if (filter.ticketId() != null) {
            conditions.add(TASK.TICKET_ID.eq(filter.ticketId()));
        }
        String pattern = query.containsPattern();
        if (pattern != null) {
            conditions.add(DSL.or(TASK.TITLE.likeIgnoreCase(pattern, LIKE_ESCAPE),
                    TASK.SUBJECT.likeIgnoreCase(pattern, LIKE_ESCAPE),
                    TASK.DESCRIPTION.likeIgnoreCase(pattern, LIKE_ESCAPE)));
        }
        Condition where = DSL.and(conditions);
        boolean active = filter.status() != null ? filter.status().active() : filter.open();
        String sort = query.sort() != null ? query.sort() : active ? "dueDate" : "doneAt,desc";
        List<TaskView> items = select().where(where).orderBy(SORT.orderBy(sort))
                .limit(query.size()).offset(query.offset()).fetch(TaskRepository::toView);
        return PageResponse.of(items, query, dsl.fetchCount(TASK, where));
    }

    Optional<TaskView> find(long id) {
        return select().where(TASK.ID.eq(id)).fetchOptional(TaskRepository::toView);
    }

    long insert(TaskData data) {
        return dsl.insertInto(TASK)
                .set(TASK.TYPE, data.type().name())
                .set(TASK.TITLE, data.title())
                .set(TASK.DESCRIPTION, data.description())
                .set(TASK.DUE_DATE, data.dueDate())
                .set(TASK.ASSIGNEE_ID, data.assigneeId())
                .set(TASK.PROPERTY_ID, data.propertyId())
                .set(TASK.UNIT_ID, data.unitId())
                .set(TASK.LEASE_ID, data.leaseId())
                .set(TASK.CONTACT_ID, data.contactId())
                .set(TASK.TICKET_ID, data.ticketId())
                .returning(TASK.ID).fetchSingle(TASK.ID);
    }

    /** Changes the editable fields; generated tasks keep their title and references. */
    boolean update(long id, int expectedVersion, TaskData data, boolean generated) {
        var update = dsl.update(TASK)
                .set(TASK.DESCRIPTION, data.description())
                .set(TASK.DUE_DATE, data.dueDate())
                .set(TASK.ASSIGNEE_ID, data.assigneeId());
        if (!generated) {
            update = update.set(TASK.TYPE, data.type().name())
                    .set(TASK.TITLE, data.title())
                    .set(TASK.PROPERTY_ID, data.propertyId())
                    .set(TASK.UNIT_ID, data.unitId())
                    .set(TASK.LEASE_ID, data.leaseId())
                    .set(TASK.CONTACT_ID, data.contactId())
                    .set(TASK.TICKET_ID, data.ticketId());
        }
        return update.where(TASK.ID.eq(id), TASK.VERSION.eq(expectedVersion)).execute() == 1;
    }

    boolean setStatus(long id, Integer expectedVersion, TaskStatus status, Instant doneAt, Long doneBy,
            boolean autoClosed) {
        Condition version = expectedVersion == null ? DSL.noCondition() : TASK.VERSION.eq(expectedVersion);
        return dsl.update(TASK)
                .set(TASK.STATUS, status.name())
                .set(TASK.DONE_AT, doneAt == null ? null : doneAt.atOffset(ZoneOffset.UTC))
                .set(TASK.DONE_BY, doneBy)
                .set(TASK.AUTO_CLOSED, autoClosed)
                .where(TASK.ID.eq(id), version).execute() == 1;
    }

    // Generated tasks

    Map<String, Generated> generated() {
        Map<String, Generated> tasks = new HashMap<>();
        dsl.select(TASK.ID, TASK.SOURCE_KEY, TASK.STATUS, TASK.SUBJECT, TASK.AUTO_CLOSED).from(TASK)
                .where(TASK.SOURCE.eq("GENERATED"))
                .forEach(r -> tasks.put(r.value2(), new Generated(r.value1(), r.value2(),
                        TaskStatus.valueOf(r.value3()), r.value4(), r.value5())));
        return tasks;
    }

    /** A new generated task goes to the property's responsible user, if active (decision 74), else to nobody. */
    void insertGenerated(Desired d) {
        // Requirement 175: the responsible user of an inspection, if active, before the property's.
        dsl.insertInto(TASK)
                .set(TASK.ASSIGNEE_ID, activeAssigneeField(d.assigneeId(), d.propertyId()))
                .set(TASK.TYPE, d.type().name())
                .set(TASK.DUE_DATE, d.dueDate())
                .set(TASK.PROPERTY_ID, d.propertyId())
                .set(TASK.UNIT_ID, d.unitId())
                .set(TASK.LEASE_ID, d.leaseId())
                .set(TASK.COMPONENT_ID, d.componentId())
                .set(TASK.SERVICE_CONTRACT_ID, d.serviceContractId())
                .set(TASK.INSPECTION_ID, d.inspectionId())
                .set(TASK.SOURCE, "GENERATED")
                .set(TASK.KIND, d.kind().name())
                .set(TASK.SUBJECT, d.subject())
                .set(TASK.SOURCE_KEY, d.sourceKey())
                .execute();
    }

    /** A task for one user about something that happened, e.g. a finished bulk run; stored once per source key. */
    void insertNotice(TaskKind kind, String subject, String sourceKey, long assigneeId, LocalDate dueDate) {
        dsl.insertInto(TASK)
                .set(TASK.ASSIGNEE_ID, assigneeId)
                .set(TASK.TYPE, TaskType.REMINDER.name())
                .set(TASK.DUE_DATE, dueDate)
                .set(TASK.SOURCE, "GENERATED")
                .set(TASK.KIND, kind.name())
                .set(TASK.SUBJECT, subject)
                .set(TASK.SOURCE_KEY, sourceKey)
                .onConflictDoNothing()
                .execute();
    }

    /** Closes the open notice tasks whose source key starts with the prefix (e.g. a solved backup problem). */
    void closeNotices(String sourceKeyPrefix, java.time.Instant at) {
        dsl.update(TASK)
                .set(TASK.STATUS, TaskStatus.DONE.name())
                .set(TASK.DONE_AT, at.atOffset(java.time.ZoneOffset.UTC))
                .where(TASK.SOURCE_KEY.startsWith(sourceKeyPrefix), TASK.STATUS.in(TaskStatus.ACTIVE_NAMES))
                .execute();
    }

    /** The process step a task belongs to (requirement 062), or null. */
    Long processStep(long taskId) {
        return dsl.select(TASK.PROCESS_STEP_ID).from(TASK).where(TASK.ID.eq(taskId)).fetchOne(TASK.PROCESS_STEP_ID);
    }

    /** The task of a process step (requirement 062); returns its ID. */
    long insertStepTask(long stepId, String subject, LocalDate dueDate, Long assigneeId, long propertyId,
            Long unitId, Long leaseId, Long ticketId) {
        return dsl.insertInto(TASK)
                .set(TASK.ASSIGNEE_ID, assigneeId)
                .set(TASK.TYPE, TaskType.DEADLINE.name())
                .set(TASK.DUE_DATE, dueDate)
                .set(TASK.SOURCE, "GENERATED")
                .set(TASK.KIND, TaskKind.PROCESS_STEP.name())
                .set(TASK.SUBJECT, subject)
                .set(TASK.SOURCE_KEY, ProcessTasks.KEY + stepId)
                .set(TASK.PROPERTY_ID, propertyId)
                .set(TASK.UNIT_ID, leaseId == null ? unitId : null)
                .set(TASK.LEASE_ID, leaseId)
                .set(TASK.TICKET_ID, ticketId)
                .set(TASK.PROCESS_STEP_ID, stepId)
                .returning(TASK.ID).fetchSingle(TASK.ID);
    }

    /** Moves the due date of the open task of a step. */
    void moveStepTask(long stepId, LocalDate dueDate) {
        dsl.update(TASK).set(TASK.DUE_DATE, dueDate)
                .where(TASK.PROCESS_STEP_ID.eq(stepId), TASK.STATUS.in(TaskStatus.ACTIVE_NAMES)).execute();
    }

    /** Gives the open task of a step to another user or nobody. */
    void reassignStepTask(long stepId, Long assigneeId) {
        dsl.update(TASK).set(TASK.ASSIGNEE_ID, assigneeId)
                .where(TASK.PROCESS_STEP_ID.eq(stepId), TASK.STATUS.in(TaskStatus.ACTIVE_NAMES)).execute();
    }

    /** Closes the open task of a step: done when the step is done, cancelled when skipped or cancelled. */
    void closeStepTask(long stepId, TaskStatus status, Long userId, java.time.Instant at) {
        dsl.update(TASK)
                .set(TASK.STATUS, status.name())
                .set(TASK.DONE_AT, at.atOffset(ZoneOffset.UTC))
                .set(TASK.DONE_BY, userId)
                .set(TASK.AUTO_CLOSED, userId == null)
                .where(TASK.PROCESS_STEP_ID.eq(stepId), TASK.STATUS.in(TaskStatus.ACTIVE_NAMES))
                .execute();
    }

    /** The review task of a request from the portal (requirement 059); returns its ID. */
    long insertRequestTask(long requestId, String subject, String sourceKey, Long assigneeId, Long propertyId,
            Long leaseId, long contactId, LocalDate dueDate) {
        return dsl.insertInto(TASK)
                .set(TASK.ASSIGNEE_ID, assigneeId)
                .set(TASK.TYPE, TaskType.REMINDER.name())
                .set(TASK.DUE_DATE, dueDate)
                .set(TASK.SOURCE, "GENERATED")
                .set(TASK.KIND, TaskKind.PORTAL_REQUEST.name())
                .set(TASK.SUBJECT, subject)
                .set(TASK.SOURCE_KEY, sourceKey)
                .set(TASK.PROPERTY_ID, propertyId)
                .set(TASK.LEASE_ID, leaseId)
                .set(TASK.CONTACT_ID, contactId)
                .set(TASK.PORTAL_REQUEST_ID, requestId)
                .returning(TASK.ID).fetchSingle(TASK.ID);
    }

    /** Closes the open review task of a request (decided or withdrawn); its follow-up tasks stay. */
    void closeRequestTasks(long requestId, Long userId, java.time.Instant at) {
        dsl.update(TASK)
                .set(TASK.STATUS, TaskStatus.DONE.name())
                .set(TASK.DONE_AT, at.atOffset(ZoneOffset.UTC))
                .set(TASK.DONE_BY, userId)
                .set(TASK.AUTO_CLOSED, userId == null)
                .where(TASK.PORTAL_REQUEST_ID.eq(requestId), TASK.KIND.eq(TaskKind.PORTAL_REQUEST.name()),
                        TASK.STATUS.in(TaskStatus.ACTIVE_NAMES))
                .execute();
    }

    /** A follow-up task of an approved request (requirement 151): an ordinary task linked to the request. */
    long insertFollowUp(long requestId, String title, Long assigneeId, LocalDate dueDate, Long propertyId,
            Long leaseId, long contactId) {
        return dsl.insertInto(TASK)
                .set(TASK.TYPE, TaskType.REMINDER.name())
                .set(TASK.TITLE, title)
                .set(TASK.DUE_DATE, dueDate)
                .set(TASK.ASSIGNEE_ID, assigneeId)
                .set(TASK.PROPERTY_ID, propertyId)
                .set(TASK.LEASE_ID, leaseId)
                .set(TASK.CONTACT_ID, contactId)
                .set(TASK.PORTAL_REQUEST_ID, requestId)
                .returning(TASK.ID).fetchSingle(TASK.ID);
    }

    /** The follow-up tasks of a request, oldest first. */
    List<RequestTasks.FollowUpTask> followUps(long requestId) {
        return dsl.select(TASK.ID, TASK.TITLE, TASK.DUE_DATE, TASK.STATUS, TASK.ASSIGNEE_ID, ASSIGNEE.DISPLAY_NAME)
                .from(TASK).leftJoin(ASSIGNEE).on(ASSIGNEE.ID.eq(TASK.ASSIGNEE_ID))
                .where(TASK.PORTAL_REQUEST_ID.eq(requestId), TASK.KIND.isNull())
                .orderBy(TASK.ID)
                .fetch(r -> new RequestTasks.FollowUpTask(r.value1(), r.value2(), r.value3(),
                        !TaskStatus.ACTIVE_NAMES.contains(r.value4()), r.value5(), r.value6()));
    }

    /** The number of open follow-up tasks per request, for the list (requests without any are missing). */
    Map<Long, Integer> openFollowUps(java.util.Collection<Long> requestIds) {
        if (requestIds.isEmpty()) {
            return Map.of();
        }
        return dsl.select(TASK.PORTAL_REQUEST_ID, DSL.count()).from(TASK)
                .where(TASK.PORTAL_REQUEST_ID.in(requestIds), TASK.KIND.isNull(),
                        TASK.STATUS.in(TaskStatus.ACTIVE_NAMES))
                .groupBy(TASK.PORTAL_REQUEST_ID)
                .fetchMap(Record2::value1, Record2::value2);
    }

    /** An owner confirmed a subsidy end in the portal (requirement 048): a reminder to check it. */
    void insertOwnerConfirmation(String subject, String sourceKey, Long assigneeId, long propertyId, long unitId,
            LocalDate dueDate) {
        dsl.insertInto(TASK)
                .set(TASK.ASSIGNEE_ID, assigneeId)
                .set(TASK.TYPE, TaskType.REMINDER.name())
                .set(TASK.DUE_DATE, dueDate)
                .set(TASK.SOURCE, "GENERATED")
                .set(TASK.KIND, TaskKind.SUBSIDY_END_CONFIRMED_BY_OWNER.name())
                .set(TASK.SUBJECT, subject)
                .set(TASK.SOURCE_KEY, sourceKey)
                .set(TASK.PROPERTY_ID, propertyId)
                .set(TASK.UNIT_ID, unitId)
                .execute();
    }

    /**
     * The given user if active, else the property's responsible user if active, else nobody – the rule of generated
     * tasks, also used for process steps (requirement 222, L15).
     */
    Optional<Long> activeAssignee(Long preferred, long propertyId) {
        return dsl.select(activeAssigneeField(preferred, propertyId)).fetchOptional(Record1::value1);
    }

    private static Field<Long> activeAssigneeField(Long preferred, long propertyId) {
        Field<Long> propertyResponsible = DSL.field(DSL.select(PROPERTY.RESPONSIBLE_USER_ID).from(PROPERTY)
                .join(APP_USER).on(APP_USER.ID.eq(PROPERTY.RESPONSIBLE_USER_ID))
                .where(PROPERTY.ID.eq(propertyId), APP_USER.STATUS.eq("ACTIVE")));
        return preferred == null ? propertyResponsible
                : DSL.coalesce(DSL.field(DSL.select(APP_USER.ID).from(APP_USER)
                        .where(APP_USER.ID.eq(preferred), APP_USER.STATUS.eq("ACTIVE"))), propertyResponsible);
    }

    /** The user responsible for the property (decision 74), if any. */
    Optional<Long> responsibleUser(long propertyId) {
        return dsl.select(PROPERTY.RESPONSIBLE_USER_ID).from(PROPERTY).where(PROPERTY.ID.eq(propertyId))
                .fetchOptional(Record1::value1);
    }

    void updateSubject(long id, String subject) {
        dsl.update(TASK).set(TASK.SUBJECT, subject).where(TASK.ID.eq(id)).execute();
    }

    /** Open tasks: overdue or due today for the user, and unassigned ones (navigation badge). */
    int countDueFor(long userId, LocalDate today) {
        return dsl.fetchCount(TASK, TASK.STATUS.in(TaskStatus.ACTIVE_NAMES), TASK.ASSIGNEE_ID.eq(userId),
                TASK.DUE_DATE.le(today));
    }

    int countUnassigned() {
        return dsl.fetchCount(TASK, TASK.STATUS.in(TaskStatus.ACTIVE_NAMES), TASK.ASSIGNEE_ID.isNull());
    }

    // Checks

    boolean userExists(long userId) {
        return dsl.fetchExists(APP_USER, APP_USER.ID.eq(userId));
    }

    boolean propertyExists(long id) {
        return dsl.fetchExists(PROPERTY, PROPERTY.ID.eq(id));
    }

    boolean leaseExists(long id) {
        return dsl.fetchExists(LEASE, LEASE.ID.eq(id));
    }

    boolean contactExists(long id) {
        return dsl.fetchExists(CONTACT, CONTACT.ID.eq(id));
    }

    /** The property of a ticket, so its follow-ups appear on the property page too. */
    Optional<Long> propertyOfTicket(long ticketId) {
        return dsl.select(TICKET.PROPERTY_ID).from(TICKET).where(TICKET.ID.eq(ticketId))
                .fetchOptional(Record1::value1);
    }

    /** The property of a lease or unit, so tasks of them appear on the property page too. */
    Optional<Long> propertyOfLease(long leaseId) {
        return dsl.select(LEASE.PROPERTY_ID).from(LEASE).where(LEASE.ID.eq(leaseId)).fetchOptional(Record1::value1);
    }

    private org.jooq.SelectOnConditionStep<Record> select() {
        return dsl.select(TASK.fields())
                .select(ASSIGNEE.DISPLAY_NAME, PROPERTY.NAME, UNIT.NAME, LEASE.REFERENCE, CONTACT.DISPLAY_NAME,
                        COMPONENT.NAME, TICKET.NUMBER, PROCESS_STEP.PROCESS_ID)
                .from(TASK)
                .leftJoin(ASSIGNEE).on(ASSIGNEE.ID.eq(TASK.ASSIGNEE_ID))
                .leftJoin(PROPERTY).on(PROPERTY.ID.eq(TASK.PROPERTY_ID))
                .leftJoin(UNIT).on(UNIT.ID.eq(TASK.UNIT_ID))
                .leftJoin(LEASE).on(LEASE.ID.eq(TASK.LEASE_ID))
                .leftJoin(CONTACT).on(CONTACT.ID.eq(TASK.CONTACT_ID))
                .leftJoin(COMPONENT).on(COMPONENT.ID.eq(TASK.COMPONENT_ID))
                .leftJoin(TICKET).on(TICKET.ID.eq(TASK.TICKET_ID))
                // The process of a step task, for the link back (requirement 062).
                .leftJoin(PROCESS_STEP).on(PROCESS_STEP.ID.eq(TASK.PROCESS_STEP_ID));
    }

    private static TaskView toView(Record r) {
        return new TaskView(r.get(TASK.ID), TaskType.valueOf(r.get(TASK.TYPE)), r.get(TASK.TITLE),
                r.get(TASK.DESCRIPTION), r.get(TASK.DUE_DATE), TaskStatus.valueOf(r.get(TASK.STATUS)),
                r.get(TASK.ASSIGNEE_ID), r.get(ASSIGNEE.DISPLAY_NAME),
                r.get(TASK.DONE_AT) == null ? null : r.get(TASK.DONE_AT).toInstant(), r.get(TASK.AUTO_CLOSED),
                r.get(TASK.PROPERTY_ID), r.get(PROPERTY.NAME), r.get(TASK.UNIT_ID), r.get(UNIT.NAME),
                r.get(TASK.LEASE_ID), r.get(LEASE.REFERENCE), r.get(TASK.CONTACT_ID), r.get(CONTACT.DISPLAY_NAME),
                r.get(TASK.COMPONENT_ID), r.get(COMPONENT.NAME), r.get(TASK.TICKET_ID), r.get(TICKET.NUMBER),
                r.get(TASK.SOURCE),
                r.get(TASK.KIND) == null ? null : TaskKind.valueOf(r.get(TASK.KIND)), r.get(TASK.SUBJECT),
                r.get(TASK.PORTAL_REQUEST_ID), r.get(PROCESS_STEP.PROCESS_ID), r.get(TASK.INSPECTION_ID),
                r.get(TASK.VERSION));
    }
}
