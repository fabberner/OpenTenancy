package org.opentenancy.tickets;

import static org.opentenancy.jooq.Tables.APP_USER;
import static org.opentenancy.jooq.Tables.BILL;
import static org.opentenancy.jooq.Tables.BUILDING;
import static org.opentenancy.jooq.Tables.COMPONENT;
import static org.opentenancy.jooq.Tables.CONTACT;
import static org.opentenancy.jooq.Tables.DOCUMENT;
import static org.opentenancy.jooq.Tables.HANDOVER_ITEM;
import static org.opentenancy.jooq.Tables.HANDOVER_PROTOCOL;
import static org.opentenancy.jooq.Tables.HANDOVER_ROOM;
import static org.opentenancy.jooq.Tables.LEASE;
import static org.opentenancy.jooq.Tables.LEASE_UNIT;
import static org.opentenancy.jooq.Tables.PROPERTY;
import static org.opentenancy.jooq.Tables.TICKET;
import static org.opentenancy.jooq.Tables.TICKET_DOCUMENT;
import static org.opentenancy.jooq.Tables.TICKET_EVENT;
import static org.opentenancy.jooq.Tables.UNIT;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.opentenancy.jooq.tables.AppUser;
import org.opentenancy.jooq.tables.Building;
import org.opentenancy.jooq.tables.Contact;
import org.opentenancy.shared.api.PageQuery;
import org.opentenancy.shared.api.PageResponse;
import org.opentenancy.shared.api.SortOptions;
import org.jooq.Condition;
import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.Record;
import org.jooq.Record1;
import org.jooq.SelectOnConditionStep;
import org.jooq.SortField;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Repository;

/**
 * Tickets and their history (requirement 018). Requires the tenant to be bound (row-level security). Reads names of
 * places, contacts and users and the sum of linked bills from the tables of the other modules.
 */
@Repository
class TicketRepository {

    private static final char LIKE_ESCAPE = '\\';
    /** Key of the advisory lock that serializes ticket numbers within an organization. */
    private static final int NUMBER_LOCK = 18;
    private static final AppUser ASSIGNEE = APP_USER.as("assignee");
    private static final AppUser AUTHOR = APP_USER.as("author");
    private static final Contact REPORTER = CONTACT.as("reporter");
    private static final Contact VENDOR = CONTACT.as("vendor");
    private static final Building UNIT_BUILDING = BUILDING.as("unit_building");
    private static final Field<Integer> PRIORITY_RANK = DSL.case_(TICKET.PRIORITY)
            .when("URGENT", 4).when("HIGH", 3).when("NORMAL", 2).else_(1);
    private static final Field<Integer> CLOSED_RANK = DSL.when(TICKET.STATUS.in("DONE", "CANCELLED"), 1).else_(0);
    private static final Field<Integer> BILL_COUNT = DSL.field(DSL.selectCount().from(BILL)
            .where(BILL.TICKET_ID.eq(TICKET.ID), BILL.STATUS.ne("VOID"))).as("bill_count");
    private static final Field<BigDecimal> BILL_TOTAL = DSL.field(DSL.select(DSL.coalesce(DSL.sum(BILL.GROSS_AMOUNT),
            BigDecimal.ZERO)).from(BILL).where(BILL.TICKET_ID.eq(TICKET.ID), BILL.STATUS.ne("VOID")))
            .as("bill_total");
    private static final SortOptions SORT = SortOptions.of(Map.of(
            "number", TICKET.NUMBER,
            "reportedAt", TICKET.REPORTED_AT,
            "priority", PRIORITY_RANK), "number", TICKET.ID);

    private final DSLContext dsl;

    TicketRepository(DSLContext dsl) {
        this.dsl = dsl;
    }

    /** A ticket with the names of what it refers to and the sum of its valid bills. */
    record TicketView(long id, int number, long propertyId, String propertyName, boolean propertyArchived,
            Long buildingId, String buildingName, Long unitId, String unitName, Long componentId,
            String componentName, String title, String description, TicketPriority priority, TicketStatus status,
            Long reportedByContactId, String reportedByName, LocalDate reportedAt, Long assigneeId,
            String assigneeName, Long vendorContactId, String vendorName, BigDecimal costLimit, Instant orderedAt,
            Instant doneAt, int billCount, BigDecimal billTotal, TicketSource source, int version) {

        String reference() {
            return reference(number);
        }

        static String reference(int number) {
            return "T-%06d".formatted(number);
        }

        @Override
        public String toString() {
            return "TicketView[id=" + id + ", status=" + status + ", redacted]";
        }
    }

    /** The fields users enter. */
    record TicketData(long propertyId, Long buildingId, Long unitId, Long componentId, String title,
            String description, TicketPriority priority, Long reportedByContactId, LocalDate reportedAt,
            Long assigneeId, Long vendorContactId, BigDecimal costLimit) {

        @Override
        public String toString() {
            return "TicketData[propertyId=" + propertyId + ", priority=" + priority + ", redacted]";
        }
    }

    /**
     * {@code open}: true only open, false only closed, null all. {@code assigneeId}: only tickets of this user;
     * {@code unassigned}: true only tickets without assignee (requirement 221).
     */
    record Filter(Boolean open, TicketStatus status, TicketPriority priority, Long propertyId, Long unitId,
            Long vendorContactId, Instant doneSince, Long assigneeId, Boolean unassigned) {
    }

    /** An entry of the history; {@code fromPortal}: written by the reporter in the portal (requirement 027). */
    record EventView(long id, TicketEventType type, String text, String oldValue, String newValue, Long documentId,
            Instant createdAt, String authorName, boolean visibleToReporter, boolean fromPortal) {

        @Override
        public String toString() {
            return "EventView[id=" + id + ", type=" + type + ", redacted]";
        }
    }

    PageResponse<TicketView> list(Filter filter, PageQuery query) {
        List<Condition> conditions = new ArrayList<>();
        if (filter.open() != null) {
            conditions.add(filter.open() ? CLOSED_RANK.eq(0) : CLOSED_RANK.eq(1));
        }
        if (filter.status() != null) {
            conditions.add(TICKET.STATUS.eq(filter.status().name()));
        }
        if (filter.doneSince() != null) {
            conditions.add(TICKET.DONE_AT.ge(filter.doneSince().atOffset(java.time.ZoneOffset.UTC)));
        }
        if (filter.priority() != null) {
            conditions.add(TICKET.PRIORITY.eq(filter.priority().name()));
        }
        if (filter.propertyId() != null) {
            conditions.add(TICKET.PROPERTY_ID.eq(filter.propertyId()));
        }
        if (filter.unitId() != null) {
            conditions.add(TICKET.UNIT_ID.eq(filter.unitId()));
        }
        if (filter.vendorContactId() != null) {
            conditions.add(TICKET.VENDOR_CONTACT_ID.eq(filter.vendorContactId()));
        }
        if (filter.assigneeId() != null) {
            conditions.add(TICKET.ASSIGNEE_ID.eq(filter.assigneeId()));
        }
        if (Boolean.TRUE.equals(filter.unassigned())) {
            conditions.add(TICKET.ASSIGNEE_ID.isNull());
        }
        String pattern = query.containsPattern();
        if (pattern != null) {
            Condition text = DSL.or(TICKET.TITLE.likeIgnoreCase(pattern, LIKE_ESCAPE),
                    TICKET.DESCRIPTION.likeIgnoreCase(pattern, LIKE_ESCAPE),
                    DSL.inline("T-").concat(DSL.lpad(TICKET.NUMBER.cast(String.class), 6, "0"))
                            .likeIgnoreCase(pattern, LIKE_ESCAPE));
            conditions.add(text);
        }
        Condition where = DSL.and(conditions);
        List<SortField<?>> order = query.sort() == null
                ? List.of(CLOSED_RANK.asc(), PRIORITY_RANK.desc(), TICKET.REPORTED_AT.asc(), TICKET.ID.asc())
                : SORT.orderBy(query.sort());
        List<TicketView> items = select().where(where).orderBy(order).limit(query.size()).offset(query.offset())
                .fetch(TicketRepository::toView);
        return PageResponse.of(items, query, dsl.fetchCount(TICKET, where));
    }

    Optional<TicketView> find(long id) {
        return select().where(TICKET.ID.eq(id)).fetchOptional(TicketRepository::toView);
    }

    /** Inserts the ticket with the next number of the organization. */
    long insert(TicketData d) {
        return insert(d, TicketSource.STAFF);
    }

    long insert(TicketData d, TicketSource source) {
        dsl.select(DSL.field("pg_advisory_xact_lock({0}, current_tenant_id()::integer)", Object.class,
                DSL.inline(NUMBER_LOCK))).fetch();
        int number = dsl.select(DSL.coalesce(DSL.max(TICKET.NUMBER), 0)).from(TICKET).fetchSingle().value1() + 1;
        return dsl.insertInto(TICKET)
                .set(TICKET.NUMBER, number)
                .set(TICKET.PROPERTY_ID, d.propertyId())
                .set(TICKET.BUILDING_ID, d.buildingId())
                .set(TICKET.UNIT_ID, d.unitId())
                .set(TICKET.COMPONENT_ID, d.componentId())
                .set(TICKET.TITLE, d.title())
                .set(TICKET.DESCRIPTION, d.description())
                .set(TICKET.PRIORITY, d.priority().name())
                .set(TICKET.REPORTED_BY_CONTACT_ID, d.reportedByContactId())
                .set(TICKET.REPORTED_AT, d.reportedAt())
                .set(TICKET.ASSIGNEE_ID, d.assigneeId())
                .set(TICKET.VENDOR_CONTACT_ID, d.vendorContactId())
                .set(TICKET.COST_LIMIT, d.costLimit())
                .set(TICKET.SOURCE, source.name())
                .returning(TICKET.ID).fetchSingle(TICKET.ID);
    }

    boolean update(long id, int expectedVersion, TicketData d) {
        return dsl.update(TICKET)
                .set(TICKET.PROPERTY_ID, d.propertyId())
                .set(TICKET.BUILDING_ID, d.buildingId())
                .set(TICKET.UNIT_ID, d.unitId())
                .set(TICKET.COMPONENT_ID, d.componentId())
                .set(TICKET.TITLE, d.title())
                .set(TICKET.DESCRIPTION, d.description())
                .set(TICKET.PRIORITY, d.priority().name())
                .set(TICKET.REPORTED_BY_CONTACT_ID, d.reportedByContactId())
                .set(TICKET.REPORTED_AT, d.reportedAt())
                .set(TICKET.ASSIGNEE_ID, d.assigneeId())
                .set(TICKET.VENDOR_CONTACT_ID, d.vendorContactId())
                .set(TICKET.COST_LIMIT, d.costLimit())
                .where(TICKET.ID.eq(id), TICKET.VERSION.eq(expectedVersion)).execute() == 1;
    }

    boolean setStatus(long id, int expectedVersion, TicketStatus status, Instant doneAt) {
        return dsl.update(TICKET)
                .set(TICKET.STATUS, status.name())
                .set(TICKET.DONE_AT, utc(doneAt))
                .where(TICKET.ID.eq(id), TICKET.VERSION.eq(expectedVersion)).execute() == 1;
    }

    /** Records the order: contractor, cost limit and time; an order of a new ticket starts the work. */
    boolean order(long id, int expectedVersion, long vendorContactId, BigDecimal costLimit, Instant orderedAt,
            TicketStatus status) {
        return dsl.update(TICKET)
                .set(TICKET.VENDOR_CONTACT_ID, vendorContactId)
                .set(TICKET.COST_LIMIT, costLimit)
                .set(TICKET.ORDERED_AT, utc(orderedAt))
                .set(TICKET.STATUS, status.name())
                .where(TICKET.ID.eq(id), TICKET.VERSION.eq(expectedVersion)).execute() == 1;
    }

    /** A move-out defect of a completed protocol that has no ticket yet. */
    record Defect(long itemId, long propertyId, Long unitId, String room, String item, String note,
            LocalDate date) {

        @Override
        public String toString() {
            return "Defect[itemId=" + itemId + ", redacted]";
        }
    }

    /** Empty if the protocol does not exist; otherwise whether it is a completed move-out protocol. */
    Optional<Boolean> completedMoveOut(long protocolId) {
        return dsl.select(HANDOVER_PROTOCOL.KIND, HANDOVER_PROTOCOL.STATUS).from(HANDOVER_PROTOCOL)
                .where(HANDOVER_PROTOCOL.ID.eq(protocolId))
                .fetchOptional(r -> "MOVE_OUT".equals(r.value1()) && "COMPLETED".equals(r.value2()));
    }

    /** Defects of the protocol without ticket; the place is the lease's first unit. */
    List<Defect> openDefects(long protocolId) {
        var firstUnit = DSL.field(DSL.select(DSL.min(LEASE_UNIT.UNIT_ID)).from(LEASE_UNIT)
                .where(LEASE_UNIT.LEASE_ID.eq(LEASE.ID)));
        return dsl.select(HANDOVER_ITEM.ID, LEASE.PROPERTY_ID, firstUnit, HANDOVER_ROOM.NAME, HANDOVER_ITEM.NAME,
                        HANDOVER_ITEM.NOTE, HANDOVER_PROTOCOL.PROTOCOL_DATE)
                .from(HANDOVER_ITEM)
                .join(HANDOVER_ROOM).on(HANDOVER_ROOM.ID.eq(HANDOVER_ITEM.ROOM_ID))
                .join(HANDOVER_PROTOCOL).on(HANDOVER_PROTOCOL.ID.eq(HANDOVER_ROOM.PROTOCOL_ID))
                .join(LEASE).on(LEASE.ID.eq(HANDOVER_PROTOCOL.LEASE_ID))
                .where(HANDOVER_PROTOCOL.ID.eq(protocolId), HANDOVER_ITEM.CONDITION.eq("DEFECT"),
                        DSL.notExists(DSL.selectOne().from(TICKET).where(TICKET.HANDOVER_ITEM_ID.eq(HANDOVER_ITEM.ID))))
                .orderBy(HANDOVER_ROOM.SORT_ORDER, HANDOVER_ITEM.SORT_ORDER)
                .fetch(r -> new Defect(r.value1(), r.value2(), r.value3(), r.value4(), r.value5(), r.value6(),
                        r.value7()));
    }

    void linkHandoverItem(long ticketId, long itemId) {
        dsl.update(TICKET).set(TICKET.HANDOVER_ITEM_ID, itemId).where(TICKET.ID.eq(ticketId)).execute();
    }

    /** The reporter agreed to pass the contact details to the contractor (requirement 184). */
    void setContactConsent(long id) {
        dsl.update(TICKET).set(TICKET.CONTACT_CONSENT, true).where(TICKET.ID.eq(id)).execute();
    }

    // History

    void addEvent(long ticketId, TicketEventType type, String text, String oldValue, String newValue,
            Long documentId) {
        addEvent(ticketId, type, text, oldValue, newValue, documentId, false, null);
    }

    /** An entry the reporter sees in the portal if {@code visibleToReporter}; {@code portalAccountId}: its author. */
    void addEvent(long ticketId, TicketEventType type, String text, String oldValue, String newValue,
            Long documentId, boolean visibleToReporter, Long portalAccountId) {
        dsl.insertInto(TICKET_EVENT)
                .set(TICKET_EVENT.TICKET_ID, ticketId)
                .set(TICKET_EVENT.TYPE, type.name())
                .set(TICKET_EVENT.TEXT, text)
                .set(TICKET_EVENT.OLD_VALUE, truncate(oldValue))
                .set(TICKET_EVENT.NEW_VALUE, truncate(newValue))
                .set(TICKET_EVENT.DOCUMENT_ID, documentId)
                .set(TICKET_EVENT.VISIBLE_TO_REPORTER, visibleToReporter)
                .set(TICKET_EVENT.PORTAL_ACCOUNT_ID, portalAccountId)
                .execute();
    }

    /** The history, newest first. */
    List<EventView> events(long ticketId) {
        return dsl.select(TICKET_EVENT.fields()).select(AUTHOR.DISPLAY_NAME)
                .from(TICKET_EVENT)
                .leftJoin(AUTHOR).on(AUTHOR.ID.eq(TICKET_EVENT.CREATED_BY))
                .where(TICKET_EVENT.TICKET_ID.eq(ticketId))
                .orderBy(TICKET_EVENT.CREATED_AT.desc(), TICKET_EVENT.ID.desc())
                .fetch(r -> new EventView(r.get(TICKET_EVENT.ID), TicketEventType.valueOf(r.get(TICKET_EVENT.TYPE)),
                        r.get(TICKET_EVENT.TEXT), r.get(TICKET_EVENT.OLD_VALUE), r.get(TICKET_EVENT.NEW_VALUE),
                        r.get(TICKET_EVENT.DOCUMENT_ID), r.get(TICKET_EVENT.CREATED_AT).toInstant(),
                        r.get(AUTHOR.DISPLAY_NAME), r.get(TICKET_EVENT.VISIBLE_TO_REPORTER),
                        r.get(TICKET_EVENT.PORTAL_ACCOUNT_ID) != null));
    }

    /** Tickets the contact reported, newest first (portal, requirement 027). */
    List<TicketView> reportedBy(long contactId) {
        return select().where(TICKET.REPORTED_BY_CONTACT_ID.eq(contactId))
                .orderBy(TICKET.REPORTED_AT.desc(), TICKET.ID.desc())
                .fetch(TicketRepository::toView);
    }

    /** Tickets of a unit, open first, then the newest (owner portal, requirement 058). */
    List<TicketView> ofUnit(long unitId, int limit) {
        return select().where(TICKET.UNIT_ID.eq(unitId))
                .orderBy(CLOSED_RANK, TICKET.REPORTED_AT.desc(), TICKET.ID.desc()).limit(limit)
                .fetch(TicketRepository::toView);
    }

    /** IDs of the tickets the contact reported. */
    List<Long> idsReportedBy(long contactId) {
        return dsl.select(TICKET.ID).from(TICKET).where(TICKET.REPORTED_BY_CONTACT_ID.eq(contactId)).fetch(TICKET.ID);
    }

    /** Damage reports of the contact from the portal since the instant (rate limit, requirement 027). */
    int countPortalReportsSince(long contactId, Instant since) {
        return dsl.fetchCount(TICKET, TICKET.REPORTED_BY_CONTACT_ID.eq(contactId),
                TICKET.SOURCE.eq(TicketSource.PORTAL.name()), TICKET.CREATED_AT.ge(utc(since)));
    }

    // Checks and names

    /** Empty if the property does not exist (in this organization); otherwise whether it is archived. */
    Optional<Boolean> propertyArchived(long propertyId) {
        return dsl.select(PROPERTY.ARCHIVED_AT).from(PROPERTY).where(PROPERTY.ID.eq(propertyId))
                .fetchOptional(r -> r.value1() != null);
    }

    boolean buildingOfProperty(long buildingId, long propertyId) {
        return dsl.fetchExists(BUILDING, BUILDING.ID.eq(buildingId), BUILDING.PROPERTY_ID.eq(propertyId));
    }

    /** The building of the unit if it belongs to the property. */
    Optional<Long> buildingOfUnit(long unitId, long propertyId) {
        return dsl.select(UNIT.BUILDING_ID).from(UNIT).join(BUILDING).on(BUILDING.ID.eq(UNIT.BUILDING_ID))
                .where(UNIT.ID.eq(unitId), BUILDING.PROPERTY_ID.eq(propertyId)).fetchOptional(Record1::value1);
    }

    /** Building and unit of a component, empty if it does not exist. */
    Optional<ComponentPlace> componentPlace(long componentId) {
        return dsl.select(COMPONENT.BUILDING_ID, COMPONENT.UNIT_ID, UNIT.BUILDING_ID).from(COMPONENT)
                .leftJoin(UNIT).on(UNIT.ID.eq(COMPONENT.UNIT_ID))
                .where(COMPONENT.ID.eq(componentId))
                .fetchOptional(r -> new ComponentPlace(r.value1() != null ? r.value1() : r.value3(), r.value2()));
    }

    record ComponentPlace(long buildingId, Long unitId) {
    }

    Optional<String> contactName(long contactId) {
        return dsl.select(CONTACT.DISPLAY_NAME).from(CONTACT).where(CONTACT.ID.eq(contactId))
                .fetchOptional(Record1::value1);
    }

    /** Empty if the user is not in this organization; the name may be empty if never shown. */
    Optional<Optional<String>> userName(long userId) {
        return dsl.select(APP_USER.DISPLAY_NAME).from(APP_USER).where(APP_USER.ID.eq(userId))
                .fetchOptional(r -> Optional.ofNullable(r.value1()));
    }

    private SelectOnConditionStep<Record> select() {
        return dsl.select(TICKET.fields())
                .select(PROPERTY.NAME, PROPERTY.ARCHIVED_AT, BUILDING.NAME, UNIT.NAME, COMPONENT.NAME,
                        REPORTER.DISPLAY_NAME, ASSIGNEE.DISPLAY_NAME, VENDOR.DISPLAY_NAME, BILL_COUNT, BILL_TOTAL)
                .from(TICKET)
                .join(PROPERTY).on(PROPERTY.ID.eq(TICKET.PROPERTY_ID))
                .leftJoin(UNIT).on(UNIT.ID.eq(TICKET.UNIT_ID))
                .leftJoin(UNIT_BUILDING).on(UNIT_BUILDING.ID.eq(UNIT.BUILDING_ID))
                .leftJoin(BUILDING).on(BUILDING.ID.eq(DSL.coalesce(TICKET.BUILDING_ID, UNIT_BUILDING.ID)))
                .leftJoin(COMPONENT).on(COMPONENT.ID.eq(TICKET.COMPONENT_ID))
                .leftJoin(REPORTER).on(REPORTER.ID.eq(TICKET.REPORTED_BY_CONTACT_ID))
                .leftJoin(ASSIGNEE).on(ASSIGNEE.ID.eq(TICKET.ASSIGNEE_ID))
                .leftJoin(VENDOR).on(VENDOR.ID.eq(TICKET.VENDOR_CONTACT_ID));
    }

    private static TicketView toView(Record r) {
        return new TicketView(r.get(TICKET.ID), r.get(TICKET.NUMBER), r.get(TICKET.PROPERTY_ID),
                r.get(PROPERTY.NAME), r.get(PROPERTY.ARCHIVED_AT) != null, r.get(TICKET.BUILDING_ID),
                r.get(BUILDING.NAME), r.get(TICKET.UNIT_ID), r.get(UNIT.NAME), r.get(TICKET.COMPONENT_ID),
                r.get(COMPONENT.NAME), r.get(TICKET.TITLE), r.get(TICKET.DESCRIPTION),
                TicketPriority.valueOf(r.get(TICKET.PRIORITY)), TicketStatus.valueOf(r.get(TICKET.STATUS)),
                r.get(TICKET.REPORTED_BY_CONTACT_ID), r.get(REPORTER.DISPLAY_NAME), r.get(TICKET.REPORTED_AT),
                r.get(TICKET.ASSIGNEE_ID), r.get(ASSIGNEE.DISPLAY_NAME), r.get(TICKET.VENDOR_CONTACT_ID),
                r.get(VENDOR.DISPLAY_NAME), r.get(TICKET.COST_LIMIT), instant(r.get(TICKET.ORDERED_AT)),
                instant(r.get(TICKET.DONE_AT)), r.get(BILL_COUNT), r.get(BILL_TOTAL),
                TicketSource.valueOf(r.get(TICKET.SOURCE)), r.get(TICKET.VERSION));
    }

    private static Instant instant(OffsetDateTime value) {
        return value == null ? null : value.toInstant();
    }

    private static OffsetDateTime utc(Instant value) {
        return value == null ? null : value.atOffset(ZoneOffset.UTC);
    }

    private static String truncate(String value) {
        return value == null || value.length() <= 200 ? value : value.substring(0, 200);
    }

    /** Whether the organization has the document (row-level security; a foreign key alone would not check it). */
    boolean documentExists(long documentId) {
        return dsl.fetchExists(DOCUMENT, DOCUMENT.ID.eq(documentId));
    }

    /** Lists a stored document with the ticket as well (requirement 170); nothing if it is linked already. */
    void linkDocument(long ticketId, long documentId) {
        dsl.insertInto(TICKET_DOCUMENT)
                .set(TICKET_DOCUMENT.TICKET_ID, ticketId)
                .set(TICKET_DOCUMENT.DOCUMENT_ID, documentId)
                .onConflictDoNothing()
                .execute();
    }
}
