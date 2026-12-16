package org.opentenancy.tickets;

import static org.opentenancy.jooq.Tables.APP_USER;
import static org.opentenancy.jooq.Tables.BUILDING;
import static org.opentenancy.jooq.Tables.COMPONENT;
import static org.opentenancy.jooq.Tables.CONTACT;
import static org.opentenancy.jooq.Tables.DOCUMENT;
import static org.opentenancy.jooq.Tables.INSPECTION;
import static org.opentenancy.jooq.Tables.INSPECTION_EVENT;
import static org.opentenancy.jooq.Tables.ORGANIZATION;
import static org.opentenancy.jooq.Tables.PROPERTY;
import static org.opentenancy.jooq.Tables.SERVICE_CONTRACT;
import static org.opentenancy.jooq.Tables.TICKET;
import static org.opentenancy.jooq.Tables.UNIT;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.opentenancy.jooq.tables.Contact;
import org.opentenancy.shared.api.PageQuery;
import org.opentenancy.shared.api.PageResponse;
import org.opentenancy.shared.api.SortOptions;
import org.jooq.Condition;
import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.Record;
import org.jooq.SelectOnConditionStep;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Repository;

/** Inspections and their events (requirement 175). Requires the tenant to be bound. */
@Repository
class InspectionRepository {

    enum Status {
        OVERDUE,
        DUE,
        PLANNED,
        WITHOUT_PROOF
    }

    enum EventKind {
        DONE,
        ORDERED
    }

    enum Result {
        OK,
        DEFECTS
    }

    /** The changeable data of an inspection. */
    record InspectionData(long propertyId, Long buildingId, Long unitId, Long componentId, String kind, String name,
            int intervalMonths, int leadDays, String legalBasis, LocalDate lastDate, Long responsibleUserId,
            Long responsibleContactId, Long serviceContractId, String notes) {
    }

    /** The last completion: date, result and whether it has a proof document. */
    record LastDone(LocalDate date, Result result, Long documentId) {
    }

    record InspectionView(long id, InspectionData data, String propertyName, String place, String componentName,
            String responsibleName, Long contractorId, String contractorName, LocalDate plannedOn, LastDone lastDone,
            int version) {

        /** Last inspection plus interval; never inspected: the day it was planned. */
        LocalDate due() {
            return data.lastDate() == null ? plannedOn : data.lastDate().plusMonths(data.intervalMonths());
        }

        Status status(LocalDate today) {
            LocalDate due = due();
            if (due.isBefore(today)) {
                return Status.OVERDUE;
            }
            return today.isBefore(due.minusDays(data.leadDays())) ? Status.PLANNED : Status.DUE;
        }

        /** Completed at least once, the last time without a proof document. */
        boolean withoutProof() {
            return lastDone != null && lastDone.documentId() == null;
        }

        @Override
        public String toString() {
            return "InspectionView[id=" + id + ", redacted]";
        }
    }

    record Event(long id, EventKind kind, LocalDate date, Result result, String note, Long documentId,
            String documentName, Long ticketId, Integer ticketNumber, String createdBy) {
    }

    record Filter(Long propertyId, String kind, Status status, Long responsibleUserId, LocalDate today) {
    }

    /** The kind filter value for own inspections without catalogue key (requirement 221). */
    static final String OWN_KIND = "OWN";
    private static final Contact RESPONSIBLE_CONTACT = CONTACT.as("responsible_contact");
    private static final Contact CONTRACT_PROVIDER = CONTACT.as("contract_provider");
    private static final Field<LocalDate> PLANNED_ON = DSL.field("{0}::date", LocalDate.class,
            INSPECTION.CREATED_AT).as("planned_on");
    /** The due date in SQL (as {@link InspectionView#due()}). */
    private static final Field<LocalDate> DUE = DSL.field(
            "coalesce({0} + make_interval(months => {1}), {2}::date)", LocalDate.class, INSPECTION.LAST_DATE,
            INSPECTION.INTERVAL_MONTHS, INSPECTION.CREATED_AT);
    private static final Field<String> PLACE = DSL.coalesce(UNIT.NAME, BUILDING.NAME).as("inspection_place");
    private static final Field<String> RESPONSIBLE = DSL.coalesce(APP_USER.DISPLAY_NAME,
            RESPONSIBLE_CONTACT.DISPLAY_NAME, CONTRACT_PROVIDER.DISPLAY_NAME).as("responsible_name");

    private static final SortOptions SORT = SortOptions.of(Map.of(
            "due", DUE,
            "name", DSL.lower(INSPECTION.NAME),
            "property", DSL.lower(PROPERTY.NAME)), "due", INSPECTION.ID);

    private final DSLContext dsl;

    InspectionRepository(DSLContext dsl) {
        this.dsl = dsl;
    }

    PageResponse<InspectionView> list(Filter filter, PageQuery query) {
        Condition where = conditions(filter, query);
        List<InspectionView> items = select().where(where).orderBy(SORT.orderBy(query.sort()))
                .limit(query.size()).offset(query.offset()).fetch(this::toView);
        int total = dsl.fetchCount(select().where(where));
        return PageResponse.of(withLastDone(items), query, total);
    }

    List<InspectionView> ofProperty(long propertyId) {
        return withLastDone(select().where(INSPECTION.PROPERTY_ID.eq(propertyId))
                .orderBy(DUE, INSPECTION.ID).fetch(this::toView));
    }

    List<InspectionView> all() {
        return select().orderBy(INSPECTION.ID).fetch(this::toView);
    }

    Optional<InspectionView> find(long id) {
        return withLastDone(select().where(INSPECTION.ID.eq(id)).fetch(this::toView)).stream().findFirst();
    }

    private Condition conditions(Filter filter, PageQuery query) {
        List<Condition> conditions = new ArrayList<>();
        if (filter.propertyId() != null) {
            conditions.add(INSPECTION.PROPERTY_ID.eq(filter.propertyId()));
        }
        if (OWN_KIND.equals(filter.kind())) {
            // Requirement 221: own inspections have no catalogue key.
            conditions.add(INSPECTION.KIND.isNull());
        } else if (filter.kind() != null) {
            conditions.add(INSPECTION.KIND.eq(filter.kind()));
        }
        if (filter.responsibleUserId() != null) {
            conditions.add(INSPECTION.RESPONSIBLE_USER_ID.eq(filter.responsibleUserId()));
        }
        if (filter.status() != null) {
            LocalDate today = filter.today();
            conditions.add(switch (filter.status()) {
                case OVERDUE -> DUE.lt(today);
                case DUE -> DUE.ge(today).and(DSL.field("{0} - {1}", LocalDate.class, DUE, INSPECTION.LEAD_DAYS)
                        .le(today));
                case PLANNED -> DSL.field("{0} - {1}", LocalDate.class, DUE, INSPECTION.LEAD_DAYS).gt(today);
                case WITHOUT_PROOF -> DSL.field(DSL.select(INSPECTION_EVENT.DOCUMENT_ID).from(INSPECTION_EVENT)
                        .where(INSPECTION_EVENT.INSPECTION_ID.eq(INSPECTION.ID), INSPECTION_EVENT.KIND.eq("DONE"))
                        .orderBy(INSPECTION_EVENT.EVENT_DATE.desc(), INSPECTION_EVENT.ID.desc()).limit(1))
                        .isNull().and(DSL.exists(DSL.selectOne().from(INSPECTION_EVENT).where(
                                INSPECTION_EVENT.INSPECTION_ID.eq(INSPECTION.ID),
                                INSPECTION_EVENT.KIND.eq("DONE"))));
            });
        }
        String pattern = query.containsPattern();
        if (pattern != null) {
            conditions.add(DSL.or(INSPECTION.NAME.likeIgnoreCase(pattern, '\\'),
                    PROPERTY.NAME.likeIgnoreCase(pattern, '\\'), COMPONENT.NAME.likeIgnoreCase(pattern, '\\'),
                    INSPECTION.LEGAL_BASIS.likeIgnoreCase(pattern, '\\')));
        }
        return DSL.and(conditions);
    }

    private SelectOnConditionStep<Record> select() {
        return dsl.select(INSPECTION.fields())
                .select(PROPERTY.NAME, PLACE, COMPONENT.NAME, RESPONSIBLE, PLANNED_ON, SERVICE_CONTRACT.CONTACT_ID,
                        CONTRACT_PROVIDER.DISPLAY_NAME, RESPONSIBLE_CONTACT.DISPLAY_NAME)
                .from(INSPECTION)
                .join(PROPERTY).on(PROPERTY.ID.eq(INSPECTION.PROPERTY_ID))
                .leftJoin(BUILDING).on(BUILDING.ID.eq(INSPECTION.BUILDING_ID))
                .leftJoin(UNIT).on(UNIT.ID.eq(INSPECTION.UNIT_ID))
                .leftJoin(COMPONENT).on(COMPONENT.ID.eq(INSPECTION.COMPONENT_ID))
                .leftJoin(APP_USER).on(APP_USER.ID.eq(INSPECTION.RESPONSIBLE_USER_ID))
                .leftJoin(RESPONSIBLE_CONTACT).on(RESPONSIBLE_CONTACT.ID.eq(INSPECTION.RESPONSIBLE_CONTACT_ID))
                .leftJoin(SERVICE_CONTRACT).on(SERVICE_CONTRACT.ID.eq(INSPECTION.SERVICE_CONTRACT_ID))
                .leftJoin(CONTRACT_PROVIDER).on(CONTRACT_PROVIDER.ID.eq(SERVICE_CONTRACT.CONTACT_ID));
    }

    private InspectionView toView(Record r) {
        Long contractorId = r.get(INSPECTION.RESPONSIBLE_CONTACT_ID) != null ? r.get(INSPECTION.RESPONSIBLE_CONTACT_ID)
                : r.get(SERVICE_CONTRACT.CONTACT_ID);
        String contractorName = r.get(INSPECTION.RESPONSIBLE_CONTACT_ID) != null
                ? r.get(RESPONSIBLE_CONTACT.DISPLAY_NAME) : r.get(CONTRACT_PROVIDER.DISPLAY_NAME);
        return new InspectionView(r.get(INSPECTION.ID), data(r), r.get(PROPERTY.NAME), r.get(PLACE),
                r.get(COMPONENT.NAME), r.get(RESPONSIBLE), contractorId, contractorName, r.get(PLANNED_ON), null,
                r.get(INSPECTION.VERSION));
    }

    /** Adds the last completion of each inspection. */
    private List<InspectionView> withLastDone(List<InspectionView> views) {
        if (views.isEmpty()) {
            return views;
        }
        Map<Long, LastDone> last = new HashMap<>();
        dsl.select(INSPECTION_EVENT.INSPECTION_ID, INSPECTION_EVENT.EVENT_DATE, INSPECTION_EVENT.RESULT,
                        INSPECTION_EVENT.DOCUMENT_ID)
                .from(INSPECTION_EVENT)
                .where(INSPECTION_EVENT.INSPECTION_ID.in(views.stream().map(InspectionView::id).toList()),
                        INSPECTION_EVENT.KIND.eq("DONE"))
                .orderBy(INSPECTION_EVENT.EVENT_DATE, INSPECTION_EVENT.ID)
                .forEach(r -> last.put(r.value1(), new LastDone(r.value2(), Result.valueOf(r.value3()),
                        r.value4())));
        return views.stream().map(v -> new InspectionView(v.id(), v.data(), v.propertyName(), v.place(),
                v.componentName(), v.responsibleName(), v.contractorId(), v.contractorName(), v.plannedOn(),
                last.get(v.id()), v.version())).toList();
    }

    private static InspectionData data(Record r) {
        return new InspectionData(r.get(INSPECTION.PROPERTY_ID), r.get(INSPECTION.BUILDING_ID),
                r.get(INSPECTION.UNIT_ID), r.get(INSPECTION.COMPONENT_ID), r.get(INSPECTION.KIND),
                r.get(INSPECTION.NAME), r.get(INSPECTION.INTERVAL_MONTHS), r.get(INSPECTION.LEAD_DAYS),
                r.get(INSPECTION.LEGAL_BASIS), r.get(INSPECTION.LAST_DATE), r.get(INSPECTION.RESPONSIBLE_USER_ID),
                r.get(INSPECTION.RESPONSIBLE_CONTACT_ID), r.get(INSPECTION.SERVICE_CONTRACT_ID),
                r.get(INSPECTION.NOTES));
    }

    long insert(InspectionData d) {
        return dsl.insertInto(INSPECTION).set(values(d)).returning(INSPECTION.ID).fetchSingle(INSPECTION.ID);
    }

    boolean update(long id, int version, InspectionData d) {
        return dsl.update(INSPECTION).set(values(d)).where(INSPECTION.ID.eq(id), INSPECTION.VERSION.eq(version))
                .execute() == 1;
    }

    boolean delete(long id, int version) {
        return dsl.deleteFrom(INSPECTION).where(INSPECTION.ID.eq(id), INSPECTION.VERSION.eq(version)).execute() == 1;
    }

    private static Map<Field<?>, Object> values(InspectionData d) {
        Map<Field<?>, Object> values = new HashMap<>();
        values.put(INSPECTION.PROPERTY_ID, d.propertyId());
        values.put(INSPECTION.BUILDING_ID, d.buildingId());
        values.put(INSPECTION.UNIT_ID, d.unitId());
        values.put(INSPECTION.COMPONENT_ID, d.componentId());
        values.put(INSPECTION.KIND, d.kind());
        values.put(INSPECTION.NAME, d.name());
        values.put(INSPECTION.INTERVAL_MONTHS, d.intervalMonths());
        values.put(INSPECTION.LEAD_DAYS, d.leadDays());
        values.put(INSPECTION.LEGAL_BASIS, d.legalBasis());
        values.put(INSPECTION.LAST_DATE, d.lastDate());
        values.put(INSPECTION.RESPONSIBLE_USER_ID, d.responsibleUserId());
        values.put(INSPECTION.RESPONSIBLE_CONTACT_ID, d.responsibleContactId());
        values.put(INSPECTION.SERVICE_CONTRACT_ID, d.serviceContractId());
        values.put(INSPECTION.NOTES, d.notes());
        return values;
    }

    /** Records a completion and moves the last date forward (never back). */
    void complete(long id, LocalDate date, Result result, String note, Long documentId, Long ticketId) {
        dsl.insertInto(INSPECTION_EVENT).set(INSPECTION_EVENT.INSPECTION_ID, id)
                .set(INSPECTION_EVENT.KIND, EventKind.DONE.name()).set(INSPECTION_EVENT.EVENT_DATE, date)
                .set(INSPECTION_EVENT.RESULT, result.name()).set(INSPECTION_EVENT.NOTE, note)
                .set(INSPECTION_EVENT.DOCUMENT_ID, documentId).set(INSPECTION_EVENT.TICKET_ID, ticketId).execute();
        dsl.update(INSPECTION).set(INSPECTION.LAST_DATE, DSL.greatest(DSL.coalesce(INSPECTION.LAST_DATE, date),
                DSL.val(date))).where(INSPECTION.ID.eq(id)).execute();
    }

    void ordered(long id, LocalDate date, Long ticketId, String note) {
        dsl.insertInto(INSPECTION_EVENT).set(INSPECTION_EVENT.INSPECTION_ID, id)
                .set(INSPECTION_EVENT.KIND, EventKind.ORDERED.name()).set(INSPECTION_EVENT.EVENT_DATE, date)
                .set(INSPECTION_EVENT.NOTE, note).set(INSPECTION_EVENT.TICKET_ID, ticketId).execute();
    }

    List<Event> events(long id) {
        return dsl.select(INSPECTION_EVENT.ID, INSPECTION_EVENT.KIND, INSPECTION_EVENT.EVENT_DATE,
                        INSPECTION_EVENT.RESULT, INSPECTION_EVENT.NOTE, INSPECTION_EVENT.DOCUMENT_ID,
                        DOCUMENT.FILE_NAME, INSPECTION_EVENT.TICKET_ID, TICKET.NUMBER, APP_USER.DISPLAY_NAME)
                .from(INSPECTION_EVENT)
                .leftJoin(DOCUMENT).on(DOCUMENT.ID.eq(INSPECTION_EVENT.DOCUMENT_ID))
                .leftJoin(TICKET).on(TICKET.ID.eq(INSPECTION_EVENT.TICKET_ID))
                .leftJoin(APP_USER).on(APP_USER.ID.eq(INSPECTION_EVENT.CREATED_BY))
                .where(INSPECTION_EVENT.INSPECTION_ID.eq(id))
                .orderBy(INSPECTION_EVENT.EVENT_DATE.desc(), INSPECTION_EVENT.ID.desc())
                .fetch(r -> new Event(r.value1(), EventKind.valueOf(r.value2()), r.value3(),
                        r.value4() == null ? null : Result.valueOf(r.value4()), r.value5(), r.value6(), r.value7(),
                        r.value8(), r.value9(), r.value10()));
    }

    boolean documentOfProperty(long documentId, long propertyId) {
        return dsl.fetchExists(DOCUMENT, DOCUMENT.ID.eq(documentId), DOCUMENT.PROPERTY_ID.eq(propertyId));
    }

    boolean isServiceProvider(long contactId) {
        return dsl.fetchExists(CONTACT, CONTACT.ID.eq(contactId), CONTACT.SERVICE_PROVIDER.isTrue());
    }

    boolean contractOfProperty(long contractId, long propertyId) {
        return dsl.fetchExists(SERVICE_CONTRACT, SERVICE_CONTRACT.ID.eq(contractId),
                SERVICE_CONTRACT.PROPERTY_ID.eq(propertyId));
    }

    boolean userExists(long userId) {
        return dsl.fetchExists(APP_USER, APP_USER.ID.eq(userId));
    }

    /** The building or unit of a component, to place the inspection with it. */
    Optional<ComponentPlace> componentPlace(long componentId) {
        return dsl.select(COMPONENT.BUILDING_ID, COMPONENT.UNIT_ID).from(COMPONENT).where(COMPONENT.ID.eq(componentId))
                .fetchOptional(r -> new ComponentPlace(r.value1(), r.value2()));
    }

    record ComponentPlace(Long buildingId, Long unitId) {
    }

    String propertyName(long propertyId) {
        return dsl.select(PROPERTY.NAME).from(PROPERTY).where(PROPERTY.ID.eq(propertyId)).fetchOne(PROPERTY.NAME);
    }

    String organizationName() {
        return dsl.select(ORGANIZATION.NAME).from(ORGANIZATION)
                .where(ORGANIZATION.ID.eq(DSL.field("current_tenant_id()", Long.class))).fetchOne(ORGANIZATION.NAME);
    }
}
