package org.opentenancy.tenancy;

import static org.opentenancy.jooq.Tables.APP_USER;
import static org.opentenancy.jooq.Tables.CONTACT;
import static org.opentenancy.jooq.Tables.DOCUMENT;
import static org.opentenancy.jooq.Tables.HANDOVER_ITEM;
import static org.opentenancy.jooq.Tables.HANDOVER_KEY;
import static org.opentenancy.jooq.Tables.HANDOVER_METER_READING;
import static org.opentenancy.jooq.Tables.HANDOVER_PARTICIPANT;
import static org.opentenancy.jooq.Tables.HANDOVER_PROTOCOL;
import static org.opentenancy.jooq.Tables.HANDOVER_ROOM;
import static org.opentenancy.jooq.Tables.LEASE;
import static org.opentenancy.jooq.Tables.LEASE_PARTY;
import static org.opentenancy.jooq.Tables.LEASE_UNIT;
import static org.opentenancy.jooq.Tables.ORGANIZATION;
import static org.opentenancy.jooq.Tables.PROPERTY;
import static org.opentenancy.jooq.Tables.TICKET;
import static org.opentenancy.jooq.Tables.UNIT;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.opentenancy.shared.address.Address;
import org.opentenancy.tenancy.HandoverProtocol.Condition;
import org.opentenancy.tenancy.HandoverProtocol.HandoverKey;
import org.opentenancy.tenancy.HandoverProtocol.Item;
import org.opentenancy.tenancy.HandoverProtocol.KeyType;
import org.opentenancy.tenancy.HandoverProtocol.Kind;
import org.opentenancy.tenancy.HandoverProtocol.MeterEntry;
import org.opentenancy.tenancy.HandoverProtocol.Participant;
import org.opentenancy.tenancy.HandoverProtocol.Role;
import org.opentenancy.tenancy.HandoverProtocol.Room;
import org.opentenancy.tenancy.HandoverProtocol.Status;
import org.jooq.DSLContext;
import org.jooq.Record1;
import org.jooq.Record;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Repository;

/** Handover protocols (requirement 020). Requires the tenant to be bound (row-level security). */
@Repository
class HandoverRepository {

    private final DSLContext dsl;

    HandoverRepository(DSLContext dsl) {
        this.dsl = dsl;
    }

    /** What a protocol needs from its lease. */
    record LeaseFacts(long leaseId, String reference, long propertyId, boolean propertyArchived, LocalDate startDate,
            LocalDate endDate, boolean activated, List<String> unitTypes) {
    }

    /** The editable parts of a draft. */
    record Draft(LocalDate date, String remarks, Address forwardingAddress, List<Participant> participants,
            List<Room> rooms, Map<Long, MeterValue> meters, List<HandoverKey> keys) {

        @Override
        public String toString() {
            return "Draft[date=" + date + ", redacted]";
        }
    }

    record MeterValue(BigDecimal value, String notReadableNote, Long meterReadingId) {
    }

    record Summary(long id, Kind kind, LocalDate date, Status status, Long documentId, Instant completedAt,
            int defects, int version) {
    }

    record Tenant(long contactId, String name) {

        @Override
        public String toString() {
            return "Tenant[contactId=" + contactId + ", redacted]";
        }
    }

    Optional<LeaseFacts> lease(long leaseId) {
        Record lease = dsl.select(LEASE.ID, LEASE.REFERENCE, LEASE.PROPERTY_ID, PROPERTY.ARCHIVED_AT, LEASE.START_DATE,
                        LEASE.END_DATE, LEASE.ACTIVATED_AT)
                .from(LEASE).join(PROPERTY).on(PROPERTY.ID.eq(LEASE.PROPERTY_ID))
                .where(LEASE.ID.eq(leaseId)).fetchOne();
        if (lease == null) {
            return Optional.empty();
        }
        List<String> types = dsl.select(UNIT.TYPE).from(LEASE_UNIT).join(UNIT).on(UNIT.ID.eq(LEASE_UNIT.UNIT_ID))
                .where(LEASE_UNIT.LEASE_ID.eq(leaseId)).orderBy(UNIT.NAME).fetch(Record1::value1);
        return Optional.of(new LeaseFacts(leaseId, lease.get(LEASE.REFERENCE), lease.get(LEASE.PROPERTY_ID),
                lease.get(PROPERTY.ARCHIVED_AT) != null, lease.get(LEASE.START_DATE), lease.get(LEASE.END_DATE),
                lease.get(LEASE.ACTIVATED_AT) != null, types));
    }

    /** Tenants of the lease on the day (all tenants if none is valid then). */
    List<Tenant> tenants(long leaseId, LocalDate day) {
        List<? extends Record> parties = dsl.select(LEASE_PARTY.CONTACT_ID, LEASE_PARTY.VALID_FROM, LEASE_PARTY.VALID_TO,
                        CONTACT.KIND, CONTACT.FIRST_NAME, CONTACT.LAST_NAME, CONTACT.COMPANY_NAME)
                .from(LEASE_PARTY).join(CONTACT).on(CONTACT.ID.eq(LEASE_PARTY.CONTACT_ID))
                .where(LEASE_PARTY.LEASE_ID.eq(leaseId), LEASE_PARTY.ROLE.eq(PartyRole.TENANT.name()))
                .orderBy(LEASE_PARTY.ID).fetch();
        List<Tenant> current = new ArrayList<>();
        for (Record p : parties) {
            LocalDate from = p.get(LEASE_PARTY.VALID_FROM);
            LocalDate to = p.get(LEASE_PARTY.VALID_TO);
            if ((from == null || !from.isAfter(day)) && (to == null || !to.isBefore(day))) {
                current.add(tenant(p));
            }
        }
        return current.isEmpty() ? parties.stream().map(HandoverRepository::tenant).toList() : current;
    }

    /** The sender of letters: the sender name, else the organization name (requirement 019). */
    String organizationName() {
        return dsl.select(DSL.coalesce(ORGANIZATION.SENDER_NAME, ORGANIZATION.NAME)).from(ORGANIZATION)
                .fetchSingle().value1();
    }

    Optional<String> userName(long userId) {
        return dsl.select(APP_USER.DISPLAY_NAME).from(APP_USER).where(APP_USER.ID.eq(userId))
                .fetchOptional(Record1::value1);
    }

    List<Summary> list(long leaseId) {
        var defects = DSL.field(DSL.selectCount().from(HANDOVER_ITEM).join(HANDOVER_ROOM)
                .on(HANDOVER_ROOM.ID.eq(HANDOVER_ITEM.ROOM_ID))
                .where(HANDOVER_ROOM.PROTOCOL_ID.eq(HANDOVER_PROTOCOL.ID),
                        HANDOVER_ITEM.CONDITION.eq(Condition.DEFECT.name())));
        return dsl.select(HANDOVER_PROTOCOL.ID, HANDOVER_PROTOCOL.KIND, HANDOVER_PROTOCOL.PROTOCOL_DATE,
                        HANDOVER_PROTOCOL.STATUS, HANDOVER_PROTOCOL.DOCUMENT_ID, HANDOVER_PROTOCOL.COMPLETED_AT,
                        defects, HANDOVER_PROTOCOL.VERSION)
                .from(HANDOVER_PROTOCOL).where(HANDOVER_PROTOCOL.LEASE_ID.eq(leaseId))
                .orderBy(HANDOVER_PROTOCOL.PROTOCOL_DATE.desc(), HANDOVER_PROTOCOL.ID.desc())
                .fetch(r -> new Summary(r.value1(), Kind.valueOf(r.value2()), r.value3(), Status.valueOf(r.value4()),
                        r.value5(), r.value6() == null ? null : r.value6().toInstant(), r.value7(), r.value8()));
    }

    long insert(long leaseId, Kind kind, LocalDate date) {
        return dsl.insertInto(HANDOVER_PROTOCOL)
                .set(HANDOVER_PROTOCOL.LEASE_ID, leaseId)
                .set(HANDOVER_PROTOCOL.KIND, kind.name())
                .set(HANDOVER_PROTOCOL.PROTOCOL_DATE, date)
                .returning(HANDOVER_PROTOCOL.ID).fetchSingle(HANDOVER_PROTOCOL.ID);
    }

    /** The protocol with its parts; meters only as stored (the service adds the lease's meters). */
    Optional<HandoverProtocol> find(long id) {
        Record p = dsl.select(HANDOVER_PROTOCOL.fields()).select(LEASE.REFERENCE, LEASE.PROPERTY_ID,
                        PROPERTY.ARCHIVED_AT)
                .from(HANDOVER_PROTOCOL).join(LEASE).on(LEASE.ID.eq(HANDOVER_PROTOCOL.LEASE_ID))
                .join(PROPERTY).on(PROPERTY.ID.eq(LEASE.PROPERTY_ID))
                .where(HANDOVER_PROTOCOL.ID.eq(id)).fetchOne();
        if (p == null) {
            return Optional.empty();
        }
        List<Participant> participants = dsl.selectFrom(HANDOVER_PARTICIPANT)
                .where(HANDOVER_PARTICIPANT.PROTOCOL_ID.eq(id)).orderBy(HANDOVER_PARTICIPANT.SORT_ORDER)
                .fetch(r -> new Participant(r.getContactId(), r.getName(), Role.valueOf(r.getRole()),
                        r.getSignature(), r.getSignedAt() == null ? null : r.getSignedAt().toInstant()));
        Map<Long, List<Item>> items = new LinkedHashMap<>();
        dsl.select(HANDOVER_ITEM.fields()).select(TICKET.ID).from(HANDOVER_ITEM)
                .join(HANDOVER_ROOM).on(HANDOVER_ROOM.ID.eq(HANDOVER_ITEM.ROOM_ID))
                .leftJoin(TICKET).on(TICKET.HANDOVER_ITEM_ID.eq(HANDOVER_ITEM.ID))
                .where(HANDOVER_ROOM.PROTOCOL_ID.eq(id))
                .orderBy(HANDOVER_ITEM.SORT_ORDER, HANDOVER_ITEM.ID)
                .forEach(r -> items.computeIfAbsent(r.get(HANDOVER_ITEM.ROOM_ID), k -> new ArrayList<>())
                        .add(new Item(r.get(HANDOVER_ITEM.ID), r.get(HANDOVER_ITEM.NAME),
                                Condition.valueOf(r.get(HANDOVER_ITEM.CONDITION)), r.get(HANDOVER_ITEM.NOTE),
                                Arrays.asList(r.get(HANDOVER_ITEM.PHOTO_IDS)), r.get(TICKET.ID))));
        List<Room> rooms = dsl.selectFrom(HANDOVER_ROOM).where(HANDOVER_ROOM.PROTOCOL_ID.eq(id))
                .orderBy(HANDOVER_ROOM.SORT_ORDER).fetch(r -> new Room(r.getName(),
                        List.copyOf(items.getOrDefault(r.getId(), List.of()))));
        List<MeterEntry> meters = dsl.selectFrom(HANDOVER_METER_READING)
                .where(HANDOVER_METER_READING.PROTOCOL_ID.eq(id)).orderBy(HANDOVER_METER_READING.ID)
                .fetch(r -> new MeterEntry(r.getMeterId(), null, null, null, null, null, null, r.getValue(),
                        r.getNotReadableNote(), r.getMeterReadingId()));
        List<HandoverKey> keys = dsl.selectFrom(HANDOVER_KEY).where(HANDOVER_KEY.PROTOCOL_ID.eq(id))
                .orderBy(HANDOVER_KEY.SORT_ORDER)
                .fetch(r -> new HandoverKey(KeyType.valueOf(r.getType()), r.getCount(), r.getNote()));
        Address forwarding = p.get(HANDOVER_PROTOCOL.FORWARDING_STREET) == null ? null
                : new Address(p.get(HANDOVER_PROTOCOL.FORWARDING_STREET),
                        p.get(HANDOVER_PROTOCOL.FORWARDING_HOUSE_NUMBER), p.get(HANDOVER_PROTOCOL.FORWARDING_SUPPLEMENT),
                        p.get(HANDOVER_PROTOCOL.FORWARDING_ZIP_CODE), p.get(HANDOVER_PROTOCOL.FORWARDING_CITY),
                        p.get(HANDOVER_PROTOCOL.FORWARDING_COUNTRY_CODE));
        OffsetDateTime completed = p.get(HANDOVER_PROTOCOL.COMPLETED_AT);
        return Optional.of(new HandoverProtocol(id, p.get(HANDOVER_PROTOCOL.LEASE_ID), p.get(LEASE.REFERENCE),
                p.get(LEASE.PROPERTY_ID), p.get(PROPERTY.ARCHIVED_AT) != null,
                Kind.valueOf(p.get(HANDOVER_PROTOCOL.KIND)), p.get(HANDOVER_PROTOCOL.PROTOCOL_DATE),
                Status.valueOf(p.get(HANDOVER_PROTOCOL.STATUS)), p.get(HANDOVER_PROTOCOL.REMARKS), forwarding,
                p.get(HANDOVER_PROTOCOL.SIGNED_ON_PAPER), p.get(HANDOVER_PROTOCOL.DOCUMENT_ID),
                completed == null ? null : completed.toInstant(), participants, rooms, meters, keys,
                p.get(HANDOVER_PROTOCOL.VERSION)));
    }

    /** Replaces the draft's data and parts; false if the version differs. */
    boolean saveDraft(long id, int expectedVersion, Draft d) {
        Address a = d.forwardingAddress();
        boolean updated = dsl.update(HANDOVER_PROTOCOL)
                .set(HANDOVER_PROTOCOL.PROTOCOL_DATE, d.date())
                .set(HANDOVER_PROTOCOL.REMARKS, d.remarks())
                .set(HANDOVER_PROTOCOL.FORWARDING_STREET, a == null ? null : a.street())
                .set(HANDOVER_PROTOCOL.FORWARDING_HOUSE_NUMBER, a == null ? null : a.houseNumber())
                .set(HANDOVER_PROTOCOL.FORWARDING_SUPPLEMENT, a == null ? null : a.addressSupplement())
                .set(HANDOVER_PROTOCOL.FORWARDING_ZIP_CODE, a == null ? null : a.zipCode())
                .set(HANDOVER_PROTOCOL.FORWARDING_CITY, a == null ? null : a.city())
                .set(HANDOVER_PROTOCOL.FORWARDING_COUNTRY_CODE, a == null ? null : a.countryCode())
                .where(HANDOVER_PROTOCOL.ID.eq(id), HANDOVER_PROTOCOL.VERSION.eq(expectedVersion))
                .execute() == 1;
        if (!updated) {
            return false;
        }
        replaceParts(id, d);
        return true;
    }

    /** Writes the parts of a new protocol. */
    void replaceParts(long id, Draft d) {
        dsl.deleteFrom(HANDOVER_PARTICIPANT).where(HANDOVER_PARTICIPANT.PROTOCOL_ID.eq(id)).execute();
        dsl.deleteFrom(HANDOVER_ROOM).where(HANDOVER_ROOM.PROTOCOL_ID.eq(id)).execute();
        dsl.deleteFrom(HANDOVER_METER_READING).where(HANDOVER_METER_READING.PROTOCOL_ID.eq(id)).execute();
        dsl.deleteFrom(HANDOVER_KEY).where(HANDOVER_KEY.PROTOCOL_ID.eq(id)).execute();
        int order = 0;
        for (Participant p : d.participants()) {
            dsl.insertInto(HANDOVER_PARTICIPANT)
                    .set(HANDOVER_PARTICIPANT.PROTOCOL_ID, id)
                    .set(HANDOVER_PARTICIPANT.CONTACT_ID, p.contactId())
                    .set(HANDOVER_PARTICIPANT.NAME, p.name())
                    .set(HANDOVER_PARTICIPANT.ROLE, p.role().name())
                    .set(HANDOVER_PARTICIPANT.SIGNATURE, p.signature())
                    .set(HANDOVER_PARTICIPANT.SIGNED_AT, utc(p.signedAt()))
                    .set(HANDOVER_PARTICIPANT.SORT_ORDER, order++)
                    .execute();
        }
        order = 0;
        for (Room room : d.rooms()) {
            long roomId = dsl.insertInto(HANDOVER_ROOM)
                    .set(HANDOVER_ROOM.PROTOCOL_ID, id)
                    .set(HANDOVER_ROOM.NAME, room.name())
                    .set(HANDOVER_ROOM.SORT_ORDER, order++)
                    .returning(HANDOVER_ROOM.ID).fetchSingle(HANDOVER_ROOM.ID);
            int itemOrder = 0;
            for (Item item : room.items()) {
                dsl.insertInto(HANDOVER_ITEM)
                        .set(HANDOVER_ITEM.ROOM_ID, roomId)
                        .set(HANDOVER_ITEM.NAME, item.name())
                        .set(HANDOVER_ITEM.CONDITION, item.condition().name())
                        .set(HANDOVER_ITEM.NOTE, item.note())
                        .set(HANDOVER_ITEM.PHOTO_IDS, item.photoIds().toArray(Long[]::new))
                        .set(HANDOVER_ITEM.SORT_ORDER, itemOrder++)
                        .execute();
            }
        }
        d.meters().forEach((meterId, v) -> dsl.insertInto(HANDOVER_METER_READING)
                .set(HANDOVER_METER_READING.PROTOCOL_ID, id)
                .set(HANDOVER_METER_READING.METER_ID, meterId)
                .set(HANDOVER_METER_READING.VALUE, v.value())
                .set(HANDOVER_METER_READING.NOT_READABLE_NOTE, v.notReadableNote())
                .set(HANDOVER_METER_READING.METER_READING_ID, v.meterReadingId())
                .execute());
        order = 0;
        for (HandoverKey key : d.keys()) {
            dsl.insertInto(HANDOVER_KEY)
                    .set(HANDOVER_KEY.PROTOCOL_ID, id)
                    .set(HANDOVER_KEY.TYPE, key.type().name())
                    .set(HANDOVER_KEY.COUNT, key.count())
                    .set(HANDOVER_KEY.NOTE, key.note())
                    .set(HANDOVER_KEY.SORT_ORDER, order++)
                    .execute();
        }
    }

    boolean delete(long id, int expectedVersion) {
        return dsl.deleteFrom(HANDOVER_PROTOCOL)
                .where(HANDOVER_PROTOCOL.ID.eq(id), HANDOVER_PROTOCOL.VERSION.eq(expectedVersion),
                        HANDOVER_PROTOCOL.STATUS.eq(Status.DRAFT.name()))
                .execute() == 1;
    }

    /** Marks the protocol completed with its PDF; the signatures are deleted (decision 66). */
    boolean complete(long id, int expectedVersion, long documentId, boolean signedOnPaper, Instant now) {
        boolean updated = dsl.update(HANDOVER_PROTOCOL)
                .set(HANDOVER_PROTOCOL.STATUS, Status.COMPLETED.name())
                .set(HANDOVER_PROTOCOL.DOCUMENT_ID, documentId)
                .set(HANDOVER_PROTOCOL.SIGNED_ON_PAPER, signedOnPaper)
                .set(HANDOVER_PROTOCOL.COMPLETED_AT, utc(now))
                .where(HANDOVER_PROTOCOL.ID.eq(id), HANDOVER_PROTOCOL.VERSION.eq(expectedVersion),
                        HANDOVER_PROTOCOL.STATUS.eq(Status.DRAFT.name()))
                .execute() == 1;
        if (updated) {
            dsl.update(HANDOVER_PARTICIPANT).set(HANDOVER_PARTICIPANT.SIGNATURE, (byte[]) null)
                    .where(HANDOVER_PARTICIPANT.PROTOCOL_ID.eq(id)).execute();
        }
        return updated;
    }

    void setMeterReading(long protocolId, long meterId, long meterReadingId) {
        dsl.update(HANDOVER_METER_READING).set(HANDOVER_METER_READING.METER_READING_ID, meterReadingId)
                .where(HANDOVER_METER_READING.PROTOCOL_ID.eq(protocolId),
                        HANDOVER_METER_READING.METER_ID.eq(meterId))
                .execute();
    }

    /** Whether all documents are documents of the lease (photos of the protocol). */
    boolean documentsOfLease(java.util.Collection<Long> documentIds, long leaseId) {
        return documentIds.isEmpty() || dsl.fetchCount(DOCUMENT, DOCUMENT.ID.in(documentIds),
                DOCUMENT.LEASE_ID.eq(leaseId)) == documentIds.size();
    }

    boolean completedExists(long leaseId, Kind kind) {
        return dsl.fetchExists(HANDOVER_PROTOCOL, HANDOVER_PROTOCOL.LEASE_ID.eq(leaseId),
                HANDOVER_PROTOCOL.KIND.eq(kind.name()), HANDOVER_PROTOCOL.STATUS.eq(Status.COMPLETED.name()));
    }

    /** Sets the lease's handover dates that are still empty (decision 67). */
    void setLeaseDates(long leaseId, Kind kind, LocalDate date) {
        if (kind == Kind.MOVE_IN) {
            dsl.update(LEASE)
                    .set(LEASE.HANDOVER_OF_KEYS_DATE, DSL.coalesce(LEASE.HANDOVER_OF_KEYS_DATE, DSL.val(date)))
                    .set(LEASE.MOVE_IN_DATE, DSL.coalesce(LEASE.MOVE_IN_DATE, DSL.val(date)))
                    .where(LEASE.ID.eq(leaseId)).execute();
        } else {
            dsl.update(LEASE)
                    .set(LEASE.MOVE_OUT_DATE, DSL.coalesce(LEASE.MOVE_OUT_DATE, DSL.val(date)))
                    .set(LEASE.KEY_RETURN_DATE, DSL.coalesce(LEASE.KEY_RETURN_DATE, DSL.val(date)))
                    .where(LEASE.ID.eq(leaseId)).execute();
        }
    }

    /** Names of the leased units and the address of the property, for the PDF. */
    record Place(String propertyName, String street, String houseNumber, String zipCode, String city,
            List<String> units) {
    }

    Place place(long leaseId) {
        Record p = dsl.select(PROPERTY.NAME, PROPERTY.STREET, PROPERTY.HOUSE_NUMBER, PROPERTY.ZIP_CODE,
                        PROPERTY.CITY)
                .from(LEASE).join(PROPERTY).on(PROPERTY.ID.eq(LEASE.PROPERTY_ID)).where(LEASE.ID.eq(leaseId))
                .fetchSingle();
        List<String> units = dsl.select(UNIT.NAME).from(LEASE_UNIT).join(UNIT).on(UNIT.ID.eq(LEASE_UNIT.UNIT_ID))
                .where(LEASE_UNIT.LEASE_ID.eq(leaseId)).orderBy(UNIT.NAME).fetch(Record1::value1);
        return new Place(p.get(PROPERTY.NAME), p.get(PROPERTY.STREET), p.get(PROPERTY.HOUSE_NUMBER),
                p.get(PROPERTY.ZIP_CODE), p.get(PROPERTY.CITY), units);
    }

    private static Tenant tenant(Record r) {
        String name = "COMPANY".equals(r.get(CONTACT.KIND)) ? r.get(CONTACT.COMPANY_NAME)
                : (r.get(CONTACT.FIRST_NAME) == null ? "" : r.get(CONTACT.FIRST_NAME) + " ") + r.get(CONTACT.LAST_NAME);
        return new Tenant(r.get(LEASE_PARTY.CONTACT_ID), name);
    }

    private static OffsetDateTime utc(Instant instant) {
        return instant == null ? null : instant.atOffset(ZoneOffset.UTC);
    }
}
