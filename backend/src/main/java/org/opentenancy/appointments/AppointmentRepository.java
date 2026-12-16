package org.opentenancy.appointments;

import static org.opentenancy.jooq.Tables.APPOINTMENT;
import static org.opentenancy.jooq.Tables.APPOINTMENT_OFFER;
import static org.opentenancy.jooq.Tables.APPOINTMENT_PARTICIPANT;
import static org.opentenancy.jooq.Tables.APPOINTMENT_SLOT;
import static org.opentenancy.jooq.Tables.APP_USER;
import static org.opentenancy.jooq.Tables.BUILDING;
import static org.opentenancy.jooq.Tables.CALENDAR_FEED;
import static org.opentenancy.jooq.Tables.COMMUNITY;
import static org.opentenancy.jooq.Tables.CONTACT;
import static org.opentenancy.jooq.Tables.FIND_CALENDAR_FEED;
import static org.opentenancy.jooq.Tables.INSPECTION;
import static org.opentenancy.jooq.Tables.LEASE;
import static org.opentenancy.jooq.Tables.LEASE_PARTY;
import static org.opentenancy.jooq.Tables.LEASE_UNIT;
import static org.opentenancy.jooq.Tables.MEETING;
import static org.opentenancy.jooq.Tables.ORGANIZATION;
import static org.opentenancy.jooq.Tables.PROPERTY;
import static org.opentenancy.jooq.Tables.TASK;
import static org.opentenancy.jooq.Tables.UNIT;

import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.jooq.Condition;
import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.Record;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Repository;

/** Appointments, offers of time slots and calendar feeds (requirement 177). Requires the tenant to be bound. */
@Repository
class AppointmentRepository {

    enum Status {
        PLANNED,
        CANCELLED
    }

    enum OfferStatus {
        OPEN,
        BOOKED,
        WITHDRAWN
    }

    /** What an appointment belongs to; all optional. */
    record Links(Long propertyId, Long unitId, Long leaseId, Long ticketId, Long inspectionId,
            Long handoverProtocolId, Long portalRequestId) {

        static final Links NONE = new Links(null, null, null, null, null, null, null);
    }

    record AppointmentData(String title, Instant startsAt, Instant endsAt, boolean allDay, String place, String note,
            Links links) {

        @Override
        public String toString() {
            return "AppointmentData[redacted]";
        }
    }

    /** A staff user or a contact taking part; name and email for display and invitations. */
    record Participant(Long userId, Long contactId, String name, String email, Instant invitedAt) {

        @Override
        public String toString() {
            return "Participant[userId=" + userId + ", contactId=" + contactId + ", redacted]";
        }
    }

    record Appointment(long id, UUID uid, AppointmentData data, Status status, int sequence, String propertyName,
            List<Participant> participants, int version) {

        @Override
        public String toString() {
            return "Appointment[id=" + id + ", status=" + status + ", redacted]";
        }
    }

    record Slot(long id, Instant startsAt, Instant endsAt, Long appointmentId) {
    }

    record Offer(long id, String title, String place, String note, OfferStatus status, long leaseId,
            Long propertyId, Links links, Long staffUserId, List<Slot> slots, int version) {

        @Override
        public String toString() {
            return "Offer[id=" + id + ", status=" + status + ", redacted]";
        }
    }

    private final DSLContext dsl;

    AppointmentRepository(DSLContext dsl) {
        this.dsl = dsl;
    }

    // Appointments

    List<Appointment> between(Instant from, Instant to, Long userId, Long propertyId) {
        List<Condition> conditions = new ArrayList<>();
        conditions.add(APPOINTMENT.STARTS_AT.lt(utc(to)));
        conditions.add(APPOINTMENT.ENDS_AT.ge(utc(from)));
        if (userId != null) {
            conditions.add(DSL.exists(DSL.selectOne().from(APPOINTMENT_PARTICIPANT).where(
                    APPOINTMENT_PARTICIPANT.APPOINTMENT_ID.eq(APPOINTMENT.ID),
                    APPOINTMENT_PARTICIPANT.USER_ID.eq(userId))));
        }
        if (propertyId != null) {
            conditions.add(APPOINTMENT.PROPERTY_ID.eq(propertyId));
        }
        return fetch(DSL.and(conditions));
    }

    /**
     * The planned appointments of an object that start at {@code now} or later (requirement 216); every link set in
     * {@code links} must match.
     */
    List<Appointment> upcoming(Links links, Instant now) {
        List<Condition> conditions = new ArrayList<>();
        conditions.add(APPOINTMENT.STATUS.eq(Status.PLANNED.name()));
        conditions.add(APPOINTMENT.STARTS_AT.ge(utc(now)));
        linked(conditions, APPOINTMENT.PROPERTY_ID, links.propertyId());
        linked(conditions, APPOINTMENT.UNIT_ID, links.unitId());
        linked(conditions, APPOINTMENT.LEASE_ID, links.leaseId());
        linked(conditions, APPOINTMENT.TICKET_ID, links.ticketId());
        linked(conditions, APPOINTMENT.INSPECTION_ID, links.inspectionId());
        linked(conditions, APPOINTMENT.HANDOVER_PROTOCOL_ID, links.handoverProtocolId());
        linked(conditions, APPOINTMENT.PORTAL_REQUEST_ID, links.portalRequestId());
        return fetch(DSL.and(conditions));
    }

    private static void linked(List<Condition> conditions, Field<Long> link, Long id) {
        if (id != null) {
            conditions.add(link.eq(id));
        }
    }

    /** Appointments of an object, e.g. of a ticket. */
    List<Appointment> of(Field<Long> link, long id) {
        return fetch(link.eq(id));
    }

    Optional<Appointment> find(long id) {
        return fetch(APPOINTMENT.ID.eq(id)).stream().findFirst();
    }

    private List<Appointment> fetch(Condition condition) {
        List<Record> rows = dsl.select(APPOINTMENT.fields()).select(PROPERTY.NAME).from(APPOINTMENT)
                .leftJoin(PROPERTY).on(PROPERTY.ID.eq(APPOINTMENT.PROPERTY_ID))
                .where(condition).orderBy(APPOINTMENT.STARTS_AT, APPOINTMENT.ID)
                .fetch().stream().toList();
        List<Long> ids = rows.stream().map(r -> r.get(APPOINTMENT.ID)).toList();
        Map<Long, List<Participant>> participants = new HashMap<>();
        dsl.select(APPOINTMENT_PARTICIPANT.APPOINTMENT_ID, APPOINTMENT_PARTICIPANT.USER_ID,
                        APPOINTMENT_PARTICIPANT.CONTACT_ID, DSL.coalesce(APP_USER.DISPLAY_NAME, CONTACT.DISPLAY_NAME),
                        DSL.coalesce(APP_USER.EMAIL, CONTACT.EMAIL), APPOINTMENT_PARTICIPANT.INVITED_AT)
                .from(APPOINTMENT_PARTICIPANT)
                .leftJoin(APP_USER).on(APP_USER.ID.eq(APPOINTMENT_PARTICIPANT.USER_ID))
                .leftJoin(CONTACT).on(CONTACT.ID.eq(APPOINTMENT_PARTICIPANT.CONTACT_ID))
                .where(APPOINTMENT_PARTICIPANT.APPOINTMENT_ID.in(ids)).orderBy(APPOINTMENT_PARTICIPANT.ID)
                .forEach(r -> participants.computeIfAbsent(r.value1(), k -> new ArrayList<>()).add(new Participant(
                        r.value2(), r.value3(), r.value4(), r.value5(),
                        r.value6() == null ? null : r.value6().toInstant())));
        return rows.stream().map(r -> {
            long id = r.get(APPOINTMENT.ID);
            return new Appointment(id, r.get(APPOINTMENT.UID), data(r), Status.valueOf(r.get(APPOINTMENT.STATUS)),
                    r.get(APPOINTMENT.SEQUENCE), r.get(PROPERTY.NAME), participants.getOrDefault(id, List.of()),
                    r.get(APPOINTMENT.VERSION));
        }).toList();
    }

    private static AppointmentData data(Record r) {
        return new AppointmentData(r.get(APPOINTMENT.TITLE), r.get(APPOINTMENT.STARTS_AT).toInstant(),
                r.get(APPOINTMENT.ENDS_AT).toInstant(), r.get(APPOINTMENT.ALL_DAY), r.get(APPOINTMENT.PLACE),
                r.get(APPOINTMENT.NOTE), new Links(r.get(APPOINTMENT.PROPERTY_ID), r.get(APPOINTMENT.UNIT_ID),
                r.get(APPOINTMENT.LEASE_ID), r.get(APPOINTMENT.TICKET_ID), r.get(APPOINTMENT.INSPECTION_ID),
                r.get(APPOINTMENT.HANDOVER_PROTOCOL_ID), r.get(APPOINTMENT.PORTAL_REQUEST_ID)));
    }

    long insert(AppointmentData d) {
        return dsl.insertInto(APPOINTMENT).set(values(d)).returning(APPOINTMENT.ID).fetchSingle(APPOINTMENT.ID);
    }

    boolean update(long id, int version, AppointmentData d) {
        return dsl.update(APPOINTMENT).set(values(d)).set(APPOINTMENT.SEQUENCE, APPOINTMENT.SEQUENCE.plus(1))
                .where(APPOINTMENT.ID.eq(id), APPOINTMENT.VERSION.eq(version)).execute() == 1;
    }

    boolean cancel(long id, int version) {
        return dsl.update(APPOINTMENT).set(APPOINTMENT.STATUS, Status.CANCELLED.name())
                .set(APPOINTMENT.SEQUENCE, APPOINTMENT.SEQUENCE.plus(1))
                .where(APPOINTMENT.ID.eq(id), APPOINTMENT.VERSION.eq(version)).execute() == 1;
    }

    private static Map<Field<?>, Object> values(AppointmentData d) {
        Map<Field<?>, Object> values = new HashMap<>();
        values.put(APPOINTMENT.TITLE, d.title());
        values.put(APPOINTMENT.STARTS_AT, utc(d.startsAt()));
        values.put(APPOINTMENT.ENDS_AT, utc(d.endsAt()));
        values.put(APPOINTMENT.ALL_DAY, d.allDay());
        values.put(APPOINTMENT.PLACE, d.place());
        values.put(APPOINTMENT.NOTE, d.note());
        values.put(APPOINTMENT.PROPERTY_ID, d.links().propertyId());
        values.put(APPOINTMENT.UNIT_ID, d.links().unitId());
        values.put(APPOINTMENT.LEASE_ID, d.links().leaseId());
        values.put(APPOINTMENT.TICKET_ID, d.links().ticketId());
        values.put(APPOINTMENT.INSPECTION_ID, d.links().inspectionId());
        values.put(APPOINTMENT.HANDOVER_PROTOCOL_ID, d.links().handoverProtocolId());
        values.put(APPOINTMENT.PORTAL_REQUEST_ID, d.links().portalRequestId());
        return values;
    }

    /** Replaces the participants; those already invited keep their invitation time. */
    void replaceParticipants(long appointmentId, List<Long> userIds, List<Long> contactIds) {
        Map<Long, OffsetDateTime> invited = new HashMap<>();
        dsl.select(APPOINTMENT_PARTICIPANT.CONTACT_ID, APPOINTMENT_PARTICIPANT.INVITED_AT)
                .from(APPOINTMENT_PARTICIPANT)
                .where(APPOINTMENT_PARTICIPANT.APPOINTMENT_ID.eq(appointmentId),
                        APPOINTMENT_PARTICIPANT.CONTACT_ID.isNotNull())
                .forEach(r -> invited.put(r.value1(), r.value2()));
        dsl.deleteFrom(APPOINTMENT_PARTICIPANT).where(APPOINTMENT_PARTICIPANT.APPOINTMENT_ID.eq(appointmentId))
                .execute();
        for (Long userId : userIds) {
            dsl.insertInto(APPOINTMENT_PARTICIPANT).set(APPOINTMENT_PARTICIPANT.APPOINTMENT_ID, appointmentId)
                    .set(APPOINTMENT_PARTICIPANT.USER_ID, userId).execute();
        }
        for (Long contactId : contactIds) {
            dsl.insertInto(APPOINTMENT_PARTICIPANT).set(APPOINTMENT_PARTICIPANT.APPOINTMENT_ID, appointmentId)
                    .set(APPOINTMENT_PARTICIPANT.CONTACT_ID, contactId)
                    .set(APPOINTMENT_PARTICIPANT.INVITED_AT, invited.get(contactId)).execute();
        }
    }

    void markInvited(long appointmentId, long contactId, Instant at) {
        dsl.update(APPOINTMENT_PARTICIPANT).set(APPOINTMENT_PARTICIPANT.INVITED_AT, utc(at))
                .where(APPOINTMENT_PARTICIPANT.APPOINTMENT_ID.eq(appointmentId),
                        APPOINTMENT_PARTICIPANT.CONTACT_ID.eq(contactId)).execute();
    }

    boolean contactExists(long contactId) {
        return dsl.fetchExists(CONTACT, CONTACT.ID.eq(contactId));
    }

    boolean userExists(long userId) {
        return dsl.fetchExists(APP_USER, APP_USER.ID.eq(userId));
    }

    /** The property of a lease (first unit), to place appointments and offers of a lease. */
    Optional<Long> propertyOfLease(long leaseId) {
        return dsl.select(BUILDING.PROPERTY_ID).from(LEASE_UNIT).join(UNIT).on(UNIT.ID.eq(LEASE_UNIT.UNIT_ID))
                .join(BUILDING).on(BUILDING.ID.eq(UNIT.BUILDING_ID)).where(LEASE_UNIT.LEASE_ID.eq(leaseId))
                .limit(1).fetchOptional(BUILDING.PROPERTY_ID);
    }

    /** The tenants of a lease (contacts), to notify them of offers. */
    List<Long> tenantsOf(long leaseId) {
        return dsl.select(LEASE_PARTY.CONTACT_ID).from(LEASE_PARTY).where(LEASE_PARTY.LEASE_ID.eq(leaseId))
                .fetch(LEASE_PARTY.CONTACT_ID);
    }

    String organizationName() {
        return dsl.select(ORGANIZATION.NAME).from(ORGANIZATION)
                .where(ORGANIZATION.ID.eq(DSL.field("current_tenant_id()", Long.class))).fetchOne(ORGANIZATION.NAME);
    }

    // Offers and slots

    long insertOffer(String title, String place, String note, long leaseId, Long propertyId, Links links,
            Long staffUserId) {
        return dsl.insertInto(APPOINTMENT_OFFER).set(APPOINTMENT_OFFER.TITLE, title)
                .set(APPOINTMENT_OFFER.PLACE, place).set(APPOINTMENT_OFFER.NOTE, note)
                .set(APPOINTMENT_OFFER.LEASE_ID, leaseId).set(APPOINTMENT_OFFER.PROPERTY_ID, propertyId)
                .set(APPOINTMENT_OFFER.TICKET_ID, links.ticketId())
                .set(APPOINTMENT_OFFER.HANDOVER_PROTOCOL_ID, links.handoverProtocolId())
                .set(APPOINTMENT_OFFER.PORTAL_REQUEST_ID, links.portalRequestId())
                .set(APPOINTMENT_OFFER.STAFF_USER_ID, staffUserId)
                .returning(APPOINTMENT_OFFER.ID).fetchSingle(APPOINTMENT_OFFER.ID);
    }

    void insertSlot(long offerId, Instant start, Instant end) {
        dsl.insertInto(APPOINTMENT_SLOT).set(APPOINTMENT_SLOT.OFFER_ID, offerId)
                .set(APPOINTMENT_SLOT.STARTS_AT, utc(start)).set(APPOINTMENT_SLOT.ENDS_AT, utc(end)).execute();
    }

    List<Offer> offers(Condition condition) {
        List<Record> rows = dsl.selectFrom(APPOINTMENT_OFFER).where(condition)
                .orderBy(APPOINTMENT_OFFER.CREATED_AT.desc()).fetch().stream().map(r -> (Record) r).toList();
        List<Long> ids = rows.stream().map(r -> r.get(APPOINTMENT_OFFER.ID)).toList();
        Map<Long, List<Slot>> slots = new HashMap<>();
        dsl.selectFrom(APPOINTMENT_SLOT).where(APPOINTMENT_SLOT.OFFER_ID.in(ids)).orderBy(APPOINTMENT_SLOT.STARTS_AT)
                .forEach(r -> slots.computeIfAbsent(r.getOfferId(), k -> new ArrayList<>()).add(new Slot(r.getId(),
                        r.getStartsAt().toInstant(), r.getEndsAt().toInstant(), r.getAppointmentId())));
        return rows.stream().map(r -> {
            long id = r.get(APPOINTMENT_OFFER.ID);
            return new Offer(id, r.get(APPOINTMENT_OFFER.TITLE), r.get(APPOINTMENT_OFFER.PLACE),
                    r.get(APPOINTMENT_OFFER.NOTE), OfferStatus.valueOf(r.get(APPOINTMENT_OFFER.STATUS)),
                    r.get(APPOINTMENT_OFFER.LEASE_ID), r.get(APPOINTMENT_OFFER.PROPERTY_ID),
                    new Links(r.get(APPOINTMENT_OFFER.PROPERTY_ID), null, r.get(APPOINTMENT_OFFER.LEASE_ID),
                            r.get(APPOINTMENT_OFFER.TICKET_ID), null, r.get(APPOINTMENT_OFFER.HANDOVER_PROTOCOL_ID),
                            r.get(APPOINTMENT_OFFER.PORTAL_REQUEST_ID)),
                    r.get(APPOINTMENT_OFFER.STAFF_USER_ID), slots.getOrDefault(id, List.of()),
                    r.get(APPOINTMENT_OFFER.VERSION));
        }).toList();
    }

    Optional<Offer> offer(long id) {
        return offers(APPOINTMENT_OFFER.ID.eq(id)).stream().findFirst();
    }

    /** Locks the offer row, so two tenants of a lease cannot book at the same time. */
    void lockOffer(long id) {
        dsl.select(APPOINTMENT_OFFER.ID).from(APPOINTMENT_OFFER).where(APPOINTMENT_OFFER.ID.eq(id)).forUpdate()
                .execute();
    }

    void setOfferStatus(long id, OfferStatus status) {
        dsl.update(APPOINTMENT_OFFER).set(APPOINTMENT_OFFER.STATUS, status.name())
                .where(APPOINTMENT_OFFER.ID.eq(id)).execute();
    }

    void bookSlot(long slotId, Long appointmentId) {
        dsl.update(APPOINTMENT_SLOT).set(APPOINTMENT_SLOT.APPOINTMENT_ID, appointmentId)
                .where(APPOINTMENT_SLOT.ID.eq(slotId)).execute();
    }

    // Calendar feed (ADR-052)

    void saveFeed(long userId, String tokenHash) {
        dsl.deleteFrom(CALENDAR_FEED).where(CALENDAR_FEED.USER_ID.eq(userId)).execute();
        dsl.insertInto(CALENDAR_FEED).set(CALENDAR_FEED.USER_ID, userId).set(CALENDAR_FEED.TOKEN_HASH, tokenHash)
                .execute();
    }

    boolean deleteFeed(long userId) {
        return dsl.deleteFrom(CALENDAR_FEED).where(CALENDAR_FEED.USER_ID.eq(userId)).execute() > 0;
    }

    Optional<Instant> feedCreated(long userId) {
        return dsl.select(CALENDAR_FEED.CREATED_AT).from(CALENDAR_FEED).where(CALENDAR_FEED.USER_ID.eq(userId))
                .fetchOptional(r -> r.value1().toInstant());
    }

    /** User and tenant of a feed token; works without tenant (SECURITY DEFINER function). */
    record FeedOwner(long userId, long tenantId) {
    }

    Optional<FeedOwner> feedOwner(String tokenHash) {
        return dsl.selectFrom(FIND_CALENDAR_FEED(tokenHash))
                .fetchOptional(r -> new FeedOwner(r.getUserId(), r.getTenantId()));
    }

    void feedUsed(long userId, Instant at) {
        dsl.update(CALENDAR_FEED).set(CALENDAR_FEED.LAST_USED_AT, utc(at)).where(CALENDAR_FEED.USER_ID.eq(userId))
                .execute();
    }

    boolean userActive(long userId) {
        return dsl.fetchExists(APP_USER, APP_USER.ID.eq(userId), APP_USER.STATUS.eq("ACTIVE"));
    }

    /** An entry of the feed besides the appointments: what, when, about which property. */
    record DayEntry(String key, LocalDate day, String kind, String subject, String propertyName) {
    }

    /** Open tasks of the user with a due date in the range. */
    List<DayEntry> tasks(long userId, LocalDate from, LocalDate to) {
        return dsl.select(TASK.ID, TASK.DUE_DATE, TASK.KIND, DSL.coalesce(TASK.TITLE, TASK.SUBJECT), PROPERTY.NAME)
                .from(TASK).leftJoin(PROPERTY).on(PROPERTY.ID.eq(TASK.PROPERTY_ID))
                .where(TASK.ASSIGNEE_ID.eq(userId), TASK.STATUS.in("OPEN", "IN_PROGRESS", "WAITING"),
                        TASK.DUE_DATE.between(from, to))
                .fetch(r -> new DayEntry("task-" + r.value1(), r.value2(), r.value3() == null ? "TASK" : r.value3(),
                        r.value4(), r.value5()));
    }

    /** Inspections by their due date: of the responsible user, of a property, or all. */
    List<DayEntry> inspections(Long userId, Long propertyId, LocalDate from, LocalDate to) {
        Field<LocalDate> due = DSL.field("coalesce({0} + make_interval(months => {1}), {2}::date)", LocalDate.class,
                INSPECTION.LAST_DATE, INSPECTION.INTERVAL_MONTHS, INSPECTION.CREATED_AT);
        Condition owner = userId == null ? DSL.noCondition() : INSPECTION.RESPONSIBLE_USER_ID.eq(userId);
        Condition property = propertyId == null ? DSL.noCondition() : INSPECTION.PROPERTY_ID.eq(propertyId);
        return dsl.select(INSPECTION.ID, due, INSPECTION.NAME, PROPERTY.NAME).from(INSPECTION)
                .join(PROPERTY).on(PROPERTY.ID.eq(INSPECTION.PROPERTY_ID))
                .where(owner, property, due.between(from, to))
                .fetch(r -> new DayEntry("inspection-" + r.value1() + "-" + r.value2(), r.value2(), "INSPECTION",
                        r.value3(), r.value4()));
    }

    /** An owners' meeting with its time. */
    record MeetingEntry(long id, Instant startsAt, String place, String propertyName, boolean cancelled) {
    }

    List<MeetingEntry> meetings(Instant from, Instant to) {
        return dsl.select(MEETING.ID, MEETING.STARTS_AT, MEETING.PLACE, PROPERTY.NAME, MEETING.STATUS).from(MEETING)
                .join(COMMUNITY).on(COMMUNITY.ID.eq(MEETING.COMMUNITY_ID))
                .join(PROPERTY).on(PROPERTY.ID.eq(COMMUNITY.PROPERTY_ID))
                .where(MEETING.STARTS_AT.between(utc(from), utc(to)))
                .fetch(r -> new MeetingEntry(r.value1(), r.value2().toInstant(), r.value3(), r.value4(),
                        "CANCELLED".equals(r.value5())));
    }

    /** Lease reference for labels without names. */
    Optional<String> leaseReference(long leaseId) {
        return dsl.select(LEASE.REFERENCE).from(LEASE).where(LEASE.ID.eq(leaseId)).fetchOptional(LEASE.REFERENCE);
    }

    private static OffsetDateTime utc(Instant instant) {
        return instant.atOffset(ZoneOffset.UTC);
    }
}
