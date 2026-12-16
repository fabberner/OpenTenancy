package org.opentenancy.processes;

import static org.opentenancy.jooq.Tables.APP_USER;
import static org.opentenancy.jooq.Tables.DEPOSIT;
import static org.opentenancy.jooq.Tables.DOCUMENT;
import static org.opentenancy.jooq.Tables.HANDOVER_PROTOCOL;
import static org.opentenancy.jooq.Tables.LEASE;
import static org.opentenancy.jooq.Tables.LETTER;
import static org.opentenancy.jooq.Tables.LETTER_TEMPLATE;
import static org.opentenancy.jooq.Tables.PROCESS;
import static org.opentenancy.jooq.Tables.PROCESS_SCHEDULE;
import static org.opentenancy.jooq.Tables.PROCESS_STEP;
import static org.opentenancy.jooq.Tables.PROPERTY;
import static org.opentenancy.jooq.Tables.SALE;
import static org.opentenancy.jooq.Tables.TICKET;
import static org.opentenancy.jooq.Tables.UNIT;

import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.opentenancy.jooq.tables.AppUser;
import org.opentenancy.shared.api.PageQuery;
import org.opentenancy.shared.api.PageResponse;
import org.jooq.Condition;
import org.jooq.DSLContext;
import org.jooq.JSONB;
import org.jooq.Record;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/** Running and finished processes with their steps, and the schedules (requirement 062). */
@Repository
class ProcessRepository {

    private static final AppUser STARTER = APP_USER.as("starter");
    private static final AppUser ASSIGNEE = APP_USER.as("assignee");
    private static final AppUser COMPLETER = APP_USER.as("completer");

    private final DSLContext dsl;
    private final ObjectMapper json;

    ProcessRepository(DSLContext dsl, ObjectMapper json) {
        this.dsl = dsl;
        this.json = json;
    }

    record ProcessView(long id, String templateCode, String name, String objectType, long propertyId,
            String propertyName, Long unitId, String unitName, Long leaseId, String leaseReference, Long ticketId,
            Integer ticketNumber, Long saleId, LocalDate referenceDate, String status, String startedBy,
            Instant startedAt, Instant finishedAt, String cancelReason, Long scheduleId, List<StepView> steps,
            int version) {

        long done() {
            return steps.stream().filter(s -> "DONE".equals(s.status()) || "SKIPPED".equals(s.status())).count();
        }
    }

    record StepView(long id, long processId, int position, String title, String description, String actionKind,
            String actionParam, String referenceKind, int offsetDays, LocalDate dueDate, String assigneeRule,
            Long assigneeId, String assigneeName, boolean optional, boolean waits, String status, String completion,
            String completedBy, Instant completedAt, String skipReason, String resultType, Long resultId,
            Long taskId, int version) {

        boolean open() {
            return "OPEN".equals(status) || "WAITING".equals(status);
        }
    }

    record NewStep(int position, String title, String description, StepDefinition.Action action,
            String referenceKind, int offsetDays, LocalDate dueDate, String assigneeRule, Long assigneeId,
            boolean optional, boolean waits, String status) {
    }

    /**
     * {@code assigneeId}: only processes with a step still to do (open or waiting) assigned to this user
     * (requirement 221, decision 637).
     */
    record Filter(String status, String templateCode, Long propertyId, Long leaseId, Long unitId, Long ticketId,
            Long saleId, Long assigneeId) {

        Filter(String status, String templateCode, Long propertyId, Long leaseId, Long unitId, Long ticketId) {
            this(status, templateCode, propertyId, leaseId, unitId, ticketId, null, null);
        }

        Filter(String status, String templateCode, Long propertyId, Long leaseId, Long unitId, Long ticketId,
                Long saleId) {
            this(status, templateCode, propertyId, leaseId, unitId, ticketId, saleId, null);
        }
    }

    record Schedule(long id, long propertyId, String templateCode, LocalDate firstDate, int intervalMonths,
            boolean active, LocalDate lastStartedFor, int version) {
    }

    long insertProcess(String templateCode, String name, String objectType, long propertyId, Long unitId,
            Long leaseId, Long ticketId, Long saleId, LocalDate referenceDate, Long startedBy, Instant startedAt,
            Long scheduleId) {
        return dsl.insertInto(PROCESS)
                .set(PROCESS.TEMPLATE_CODE, templateCode)
                .set(PROCESS.NAME, name)
                .set(PROCESS.OBJECT_TYPE, objectType)
                .set(PROCESS.PROPERTY_ID, propertyId)
                .set(PROCESS.UNIT_ID, unitId)
                .set(PROCESS.LEASE_ID, leaseId)
                .set(PROCESS.TICKET_ID, ticketId)
                .set(PROCESS.SALE_ID, saleId)
                .set(PROCESS.REFERENCE_DATE, referenceDate)
                .set(PROCESS.STARTED_BY, startedBy)
                .set(PROCESS.STARTED_AT, startedAt.atOffset(ZoneOffset.UTC))
                .set(PROCESS.SCHEDULE_ID, scheduleId)
                .returning(PROCESS.ID).fetchSingle(PROCESS.ID);
    }

    long insertStep(long processId, NewStep s) {
        return dsl.insertInto(PROCESS_STEP)
                .set(PROCESS_STEP.PROCESS_ID, processId)
                .set(PROCESS_STEP.POSITION, s.position())
                .set(PROCESS_STEP.TITLE, s.title().length() > 200 ? s.title().substring(0, 200) : s.title())
                .set(PROCESS_STEP.DESCRIPTION, s.description())
                .set(PROCESS_STEP.ACTION, s.action() == null || s.action().kind() == null ? null
                        : JSONB.valueOf(json.writeValueAsString(s.action())))
                .set(PROCESS_STEP.REFERENCE_KIND, s.referenceKind())
                .set(PROCESS_STEP.OFFSET_DAYS, s.offsetDays())
                .set(PROCESS_STEP.DUE_DATE, s.dueDate())
                .set(PROCESS_STEP.ASSIGNEE_RULE, s.assigneeRule())
                .set(PROCESS_STEP.ASSIGNEE_ID, s.assigneeId())
                .set(PROCESS_STEP.OPTIONAL, s.optional())
                .set(PROCESS_STEP.WAITS, s.waits())
                .set(PROCESS_STEP.STATUS, s.status())
                .returning(PROCESS_STEP.ID).fetchSingle(PROCESS_STEP.ID);
    }

    Optional<ProcessView> find(long id) {
        return processes(PROCESS.ID.eq(id)).stream().findFirst();
    }

    /** Processes of an object; a property shows those of its leases, units and tickets too. */
    List<ProcessView> ofObject(Filter filter) {
        List<Condition> conditions = conditions(filter);
        return processes(DSL.and(conditions));
    }

    PageResponse<ProcessView> page(Filter filter, PageQuery query) {
        Condition condition = DSL.and(conditions(filter));
        String pattern = query.containsPattern();
        if (pattern != null) {
            condition = condition.and(PROCESS.NAME.likeIgnoreCase(pattern, '\\')
                    .or(PROPERTY.NAME.likeIgnoreCase(pattern, '\\')).or(LEASE.REFERENCE.likeIgnoreCase(pattern, '\\')));
        }
        List<Long> ids = dsl.select(PROCESS.ID).from(PROCESS)
                .join(PROPERTY).on(PROPERTY.ID.eq(PROCESS.PROPERTY_ID))
                .leftJoin(LEASE).on(LEASE.ID.eq(PROCESS.LEASE_ID))
                .where(condition).orderBy(PROCESS.STARTED_AT.desc(), PROCESS.ID.desc())
                .limit(query.size()).offset(query.offset()).fetch(PROCESS.ID);
        int total = dsl.fetchCount(DSL.selectOne().from(PROCESS).join(PROPERTY).on(PROPERTY.ID.eq(PROCESS.PROPERTY_ID))
                .leftJoin(LEASE).on(LEASE.ID.eq(PROCESS.LEASE_ID)).where(condition));
        Map<Long, ProcessView> loaded = new HashMap<>();
        processes(PROCESS.ID.in(ids)).forEach(p -> loaded.put(p.id(), p));
        return PageResponse.of(ids.stream().map(loaded::get).toList(), query, total);
    }

    /** Running processes a signal may concern. */
    List<ProcessView> runningFor(Long propertyId, Long unitId, Long leaseId, Long ticketId, Long saleId) {
        List<Condition> any = new ArrayList<>();
        if (leaseId != null) {
            any.add(PROCESS.LEASE_ID.eq(leaseId));
        }
        if (ticketId != null) {
            any.add(PROCESS.TICKET_ID.eq(ticketId));
        }
        if (unitId != null) {
            any.add(PROCESS.UNIT_ID.eq(unitId));
        }
        if (propertyId != null) {
            any.add(PROCESS.PROPERTY_ID.eq(propertyId).and(PROCESS.OBJECT_TYPE.in("PROPERTY", "OWNERSHIP_CHANGE")));
        }
        if (saleId != null) {
            any.add(PROCESS.SALE_ID.eq(saleId));
        }
        if (any.isEmpty()) {
            return List.of();
        }
        return processes(PROCESS.STATUS.eq("RUNNING").and(DSL.or(any)));
    }

    boolean runningWithTemplate(String code) {
        return dsl.fetchExists(PROCESS, PROCESS.TEMPLATE_CODE.eq(code), PROCESS.STATUS.eq("RUNNING"));
    }

    void setStep(long stepId, String status, String completion, Long completedBy, Instant completedAt,
            String skipReason, String resultType, Long resultId) {
        dsl.update(PROCESS_STEP)
                .set(PROCESS_STEP.STATUS, status)
                .set(PROCESS_STEP.COMPLETION, completion)
                .set(PROCESS_STEP.COMPLETED_BY, completedBy)
                .set(PROCESS_STEP.COMPLETED_AT, completedAt == null ? null : completedAt.atOffset(ZoneOffset.UTC))
                .set(PROCESS_STEP.SKIP_REASON, skipReason)
                .set(PROCESS_STEP.RESULT_TYPE, resultType)
                .set(PROCESS_STEP.RESULT_ID, resultId)
                .where(PROCESS_STEP.ID.eq(stepId)).execute();
    }

    void openStep(long stepId) {
        dsl.update(PROCESS_STEP).set(PROCESS_STEP.STATUS, "OPEN").where(PROCESS_STEP.ID.eq(stepId)).execute();
    }

    void setStepTask(long stepId, long taskId) {
        dsl.update(PROCESS_STEP).set(PROCESS_STEP.TASK_ID, taskId).where(PROCESS_STEP.ID.eq(stepId)).execute();
    }

    void setStepDue(long stepId, LocalDate due) {
        dsl.update(PROCESS_STEP).set(PROCESS_STEP.DUE_DATE, due).where(PROCESS_STEP.ID.eq(stepId)).execute();
    }

    void setStepAssignee(long stepId, String rule, Long assigneeId) {
        dsl.update(PROCESS_STEP).set(PROCESS_STEP.ASSIGNEE_RULE, rule).set(PROCESS_STEP.ASSIGNEE_ID, assigneeId)
                .where(PROCESS_STEP.ID.eq(stepId)).execute();
    }

    void setReferenceDate(long processId, LocalDate date) {
        dsl.update(PROCESS).set(PROCESS.REFERENCE_DATE, date).where(PROCESS.ID.eq(processId)).execute();
    }

    void finish(long processId, String status, Instant at, String cancelReason) {
        dsl.update(PROCESS).set(PROCESS.STATUS, status).set(PROCESS.FINISHED_AT, at.atOffset(ZoneOffset.UTC))
                .set(PROCESS.CANCEL_REASON, cancelReason).where(PROCESS.ID.eq(processId)).execute();
    }

    // Schedules

    List<Schedule> schedules(Long propertyId) {
        Condition condition = propertyId == null ? DSL.noCondition() : PROCESS_SCHEDULE.PROPERTY_ID.eq(propertyId);
        return dsl.selectFrom(PROCESS_SCHEDULE).where(condition).orderBy(PROCESS_SCHEDULE.ID)
                .fetch(r -> new Schedule(r.getId(), r.getPropertyId(), r.getTemplateCode(), r.getFirstDate(),
                        r.getIntervalMonths(), r.getActive(), r.getLastStartedFor(), r.getVersion()));
    }

    long insertSchedule(long propertyId, String templateCode, LocalDate firstDate, int intervalMonths) {
        return dsl.insertInto(PROCESS_SCHEDULE)
                .set(PROCESS_SCHEDULE.PROPERTY_ID, propertyId)
                .set(PROCESS_SCHEDULE.TEMPLATE_CODE, templateCode)
                .set(PROCESS_SCHEDULE.FIRST_DATE, firstDate)
                .set(PROCESS_SCHEDULE.INTERVAL_MONTHS, intervalMonths)
                .returning(PROCESS_SCHEDULE.ID).fetchSingle(PROCESS_SCHEDULE.ID);
    }

    boolean deleteSchedule(long id) {
        return dsl.deleteFrom(PROCESS_SCHEDULE).where(PROCESS_SCHEDULE.ID.eq(id)).execute() == 1;
    }

    void setLastStartedFor(long scheduleId, LocalDate date) {
        dsl.update(PROCESS_SCHEDULE).set(PROCESS_SCHEDULE.LAST_STARTED_FOR, date)
                .where(PROCESS_SCHEDULE.ID.eq(scheduleId)).execute();
    }

    // Objects

    record ObjectFacts(long propertyId, String propertyName, boolean archived, Long unitId, LocalDate leaseStart,
            LocalDate leaseEnd, LocalDate ticketDate, LocalDate transfer, LocalDate contract, LocalDate landRegister) {

        ObjectFacts(long propertyId, String propertyName, boolean archived, Long unitId, LocalDate leaseStart,
                LocalDate leaseEnd, LocalDate ticketDate) {
            this(propertyId, propertyName, archived, unitId, leaseStart, leaseEnd, ticketDate, null, null, null);
        }
    }

    Optional<ObjectFacts> lease(long leaseId) {
        return dsl.select(LEASE.PROPERTY_ID, PROPERTY.NAME, PROPERTY.ARCHIVED_AT, LEASE.START_DATE,
                        DSL.coalesce(LEASE.MOVE_OUT_DATE, LEASE.END_DATE))
                .from(LEASE).join(PROPERTY).on(PROPERTY.ID.eq(LEASE.PROPERTY_ID)).where(LEASE.ID.eq(leaseId))
                .fetchOptional(r -> new ObjectFacts(r.value1(), r.value2(), r.value3() != null, null, r.value4(),
                        r.value5(), null));
    }

    /**
     * What already happened on a lease, for the "already done" check of the start dialog (requirement 062): action
     * kinds, with the parameter as {@code KIND:param} where it matters.
     */
    Set<String> leaseDone(long leaseId) {
        Set<String> done = new HashSet<>();
        if (dsl.fetchExists(LEASE, LEASE.ID.eq(leaseId), LEASE.ACTIVATED_AT.isNotNull())) {
            done.add("ACTIVATE_LEASE");
        }
        dsl.select(DEPOSIT.RECEIVED_DATE, DEPOSIT.RETURNED_DATE).from(DEPOSIT).where(DEPOSIT.LEASE_ID.eq(leaseId))
                .fetchOptional().ifPresent(r -> {
                    if (r.value1() != null) {
                        done.add("DEPOSIT:received");
                    }
                    if (r.value2() != null) {
                        done.add("DEPOSIT:returned");
                    }
                });
        dsl.select(HANDOVER_PROTOCOL.KIND).from(HANDOVER_PROTOCOL)
                .where(HANDOVER_PROTOCOL.LEASE_ID.eq(leaseId), HANDOVER_PROTOCOL.STATUS.eq("COMPLETED"))
                .forEach(r -> done.add("HANDOVER:" + r.value1()));
        dsl.selectDistinct(DOCUMENT.CATEGORY).from(DOCUMENT).where(DOCUMENT.LEASE_ID.eq(leaseId))
                .forEach(r -> done.add("UPLOAD_DOCUMENT:" + r.value1()));
        dsl.select(LETTER_TEMPLATE.CODE).from(LETTER).join(LETTER_TEMPLATE).on(LETTER_TEMPLATE.ID.eq(LETTER.TEMPLATE_ID))
                .where(LETTER.LEASE_ID.eq(leaseId), LETTER.TICKET_ID.isNull(), LETTER_TEMPLATE.CODE.isNotNull())
                .forEach(r -> done.add("WRITE_LETTER:" + r.value1()));
        return done;
    }

    Optional<ObjectFacts> unit(long unitId) {
        return dsl.select(PROPERTY.ID, PROPERTY.NAME, PROPERTY.ARCHIVED_AT).from(UNIT)
                .join(org.opentenancy.jooq.Tables.BUILDING)
                .on(org.opentenancy.jooq.Tables.BUILDING.ID.eq(UNIT.BUILDING_ID))
                .join(PROPERTY).on(PROPERTY.ID.eq(org.opentenancy.jooq.Tables.BUILDING.PROPERTY_ID))
                .where(UNIT.ID.eq(unitId))
                .fetchOptional(r -> new ObjectFacts(r.value1(), r.value2(), r.value3() != null, unitId, null, null,
                        null));
    }

    Optional<ObjectFacts> property(long propertyId) {
        return dsl.select(PROPERTY.ID, PROPERTY.NAME, PROPERTY.ARCHIVED_AT).from(PROPERTY)
                .where(PROPERTY.ID.eq(propertyId))
                .fetchOptional(r -> new ObjectFacts(r.value1(), r.value2(), r.value3() != null, null, null, null,
                        null));
    }

    Optional<ObjectFacts> ticket(long ticketId) {
        return dsl.select(TICKET.PROPERTY_ID, PROPERTY.NAME, PROPERTY.ARCHIVED_AT, TICKET.UNIT_ID, TICKET.REPORTED_AT)
                .from(TICKET).join(PROPERTY).on(PROPERTY.ID.eq(TICKET.PROPERTY_ID)).where(TICKET.ID.eq(ticketId))
                .fetchOptional(r -> new ObjectFacts(r.value1(), r.value2(), r.value3() != null, r.value4(), null,
                        null, r.value5()));
    }

    /** A sale (requirement 063): its property and dates. */
    Optional<ObjectFacts> sale(long saleId) {
        return dsl.select(SALE.PROPERTY_ID, PROPERTY.NAME, PROPERTY.ARCHIVED_AT, SALE.TRANSFER_DATE, SALE.CONTRACT_DATE,
                        SALE.LAND_REGISTER_DATE)
                .from(SALE).join(PROPERTY).on(PROPERTY.ID.eq(SALE.PROPERTY_ID)).where(SALE.ID.eq(saleId))
                .fetchOptional(r -> new ObjectFacts(r.value1(), r.value2(), r.value3() != null, null, null, null,
                        null, r.value4(), r.value5(), r.value6()));
    }

    private static List<Condition> conditions(Filter filter) {
        List<Condition> conditions = new ArrayList<>();
        if (filter.status() != null) {
            conditions.add(PROCESS.STATUS.eq(filter.status()));
        }
        if (filter.templateCode() != null) {
            conditions.add(PROCESS.TEMPLATE_CODE.eq(filter.templateCode()));
        }
        if (filter.propertyId() != null) {
            conditions.add(PROCESS.PROPERTY_ID.eq(filter.propertyId()));
        }
        if (filter.leaseId() != null) {
            conditions.add(PROCESS.LEASE_ID.eq(filter.leaseId()));
        }
        if (filter.unitId() != null) {
            // A unit shows its own processes and those of the leases covering it.
            conditions.add(PROCESS.UNIT_ID.eq(filter.unitId()).or(PROCESS.LEASE_ID.in(DSL.select(
                    org.opentenancy.jooq.Tables.LEASE_UNIT.LEASE_ID)
                    .from(org.opentenancy.jooq.Tables.LEASE_UNIT)
                    .where(org.opentenancy.jooq.Tables.LEASE_UNIT.UNIT_ID.eq(filter.unitId())))));
        }
        if (filter.ticketId() != null) {
            conditions.add(PROCESS.TICKET_ID.eq(filter.ticketId()));
        }
        if (filter.saleId() != null) {
            conditions.add(PROCESS.SALE_ID.eq(filter.saleId()));
        }
        if (filter.assigneeId() != null) {
            conditions.add(DSL.exists(DSL.selectOne().from(PROCESS_STEP).where(PROCESS_STEP.PROCESS_ID.eq(PROCESS.ID),
                    PROCESS_STEP.STATUS.in("OPEN", "WAITING"), PROCESS_STEP.ASSIGNEE_ID.eq(filter.assigneeId()))));
        }
        return conditions;
    }

    private List<ProcessView> processes(Condition condition) {
        var rows = dsl.select(PROCESS.fields()).select(PROPERTY.NAME, UNIT.NAME, LEASE.REFERENCE, TICKET.NUMBER,
                        STARTER.DISPLAY_NAME)
                .from(PROCESS)
                .join(PROPERTY).on(PROPERTY.ID.eq(PROCESS.PROPERTY_ID))
                .leftJoin(UNIT).on(UNIT.ID.eq(PROCESS.UNIT_ID))
                .leftJoin(LEASE).on(LEASE.ID.eq(PROCESS.LEASE_ID))
                .leftJoin(TICKET).on(TICKET.ID.eq(PROCESS.TICKET_ID))
                .leftJoin(STARTER).on(STARTER.ID.eq(PROCESS.STARTED_BY))
                .where(condition)
                .orderBy(PROCESS.STARTED_AT.desc(), PROCESS.ID.desc())
                .fetch();
        List<Long> ids = rows.stream().map(r -> r.get(PROCESS.ID)).toList();
        Map<Long, List<StepView>> steps = steps(ids);
        return rows.stream().map(r -> toProcess(r, steps.getOrDefault(r.get(PROCESS.ID), List.of()))).toList();
    }

    private Map<Long, List<StepView>> steps(Collection<Long> processIds) {
        Map<Long, List<StepView>> steps = new HashMap<>();
        if (processIds.isEmpty()) {
            return steps;
        }
        dsl.select(PROCESS_STEP.fields()).select(ASSIGNEE.DISPLAY_NAME, COMPLETER.DISPLAY_NAME)
                .from(PROCESS_STEP)
                .leftJoin(ASSIGNEE).on(ASSIGNEE.ID.eq(PROCESS_STEP.ASSIGNEE_ID))
                .leftJoin(COMPLETER).on(COMPLETER.ID.eq(PROCESS_STEP.COMPLETED_BY))
                .where(PROCESS_STEP.PROCESS_ID.in(processIds))
                .orderBy(PROCESS_STEP.POSITION)
                .forEach(r -> steps.computeIfAbsent(r.get(PROCESS_STEP.PROCESS_ID), k -> new ArrayList<>())
                        .add(toStep(r)));
        return steps;
    }

    private StepView toStep(Record r) {
        JSONB action = r.get(PROCESS_STEP.ACTION);
        String kind = null;
        String param = null;
        if (action != null) {
            JsonNode node = json.readTree(action.data());
            kind = node.hasNonNull("kind") ? node.get("kind").asString() : null;
            param = node.hasNonNull("param") ? node.get("param").asString() : null;
        }
        OffsetDateTime completed = r.get(PROCESS_STEP.COMPLETED_AT);
        return new StepView(r.get(PROCESS_STEP.ID), r.get(PROCESS_STEP.PROCESS_ID), r.get(PROCESS_STEP.POSITION),
                r.get(PROCESS_STEP.TITLE), r.get(PROCESS_STEP.DESCRIPTION), kind, param,
                r.get(PROCESS_STEP.REFERENCE_KIND), r.get(PROCESS_STEP.OFFSET_DAYS), r.get(PROCESS_STEP.DUE_DATE),
                r.get(PROCESS_STEP.ASSIGNEE_RULE), r.get(PROCESS_STEP.ASSIGNEE_ID), r.get(ASSIGNEE.DISPLAY_NAME),
                r.get(PROCESS_STEP.OPTIONAL), r.get(PROCESS_STEP.WAITS), r.get(PROCESS_STEP.STATUS),
                r.get(PROCESS_STEP.COMPLETION), r.get(COMPLETER.DISPLAY_NAME),
                completed == null ? null : completed.toInstant(), r.get(PROCESS_STEP.SKIP_REASON),
                r.get(PROCESS_STEP.RESULT_TYPE), r.get(PROCESS_STEP.RESULT_ID), r.get(PROCESS_STEP.TASK_ID),
                r.get(PROCESS_STEP.VERSION));
    }

    private static ProcessView toProcess(Record r, List<StepView> steps) {
        OffsetDateTime finished = r.get(PROCESS.FINISHED_AT);
        return new ProcessView(r.get(PROCESS.ID), r.get(PROCESS.TEMPLATE_CODE), r.get(PROCESS.NAME),
                r.get(PROCESS.OBJECT_TYPE), r.get(PROCESS.PROPERTY_ID), r.get(PROPERTY.NAME), r.get(PROCESS.UNIT_ID),
                r.get(UNIT.NAME), r.get(PROCESS.LEASE_ID), r.get(LEASE.REFERENCE), r.get(PROCESS.TICKET_ID),
                r.get(TICKET.NUMBER), r.get(PROCESS.SALE_ID), r.get(PROCESS.REFERENCE_DATE), r.get(PROCESS.STATUS),
                r.get(STARTER.DISPLAY_NAME), r.get(PROCESS.STARTED_AT).toInstant(),
                finished == null ? null : finished.toInstant(), r.get(PROCESS.CANCEL_REASON),
                r.get(PROCESS.SCHEDULE_ID), List.copyOf(steps), r.get(PROCESS.VERSION));
    }
}
