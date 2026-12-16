package org.opentenancy.property;

import static org.opentenancy.jooq.Tables.BUILDING;
import static org.opentenancy.jooq.Tables.LEASE;
import static org.opentenancy.jooq.Tables.LEASE_PARTY;
import static org.opentenancy.jooq.Tables.LEASE_UNIT;
import static org.opentenancy.jooq.Tables.METER;
import static org.opentenancy.jooq.Tables.PORTAL_REQUEST;
import static org.opentenancy.jooq.Tables.READING_REQUEST;
import static org.opentenancy.jooq.Tables.UNIT;

import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.jooq.Condition;
import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.Record;
import org.jooq.SelectOnConditionStep;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Repository;

/** Reading requests and their progress per unit (requirement 060, decision 183). */
@Repository
class ReadingRequestRepository {

    /** The reading request a reported reading belongs to, from the data of the portal request. */
    private static final Field<String> REQUEST_OF_READINGS = DSL.field("{0} ->> 'readingRequestId'", String.class,
            PORTAL_REQUEST.PAYLOAD);

    private final DSLContext dsl;

    ReadingRequestRepository(DSLContext dsl) {
        this.dsl = dsl;
    }

    record ReadingRequestView(long id, long propertyId, Long buildingId, String buildingName, LocalDate readingDate,
            LocalDate deadline, String reason, String status, Instant remindedAt, int version) {
    }

    /** A unit with meters the tenants report, its current lease and how far its readings are. */
    record UnitProgress(long unitId, String unitName, Long leaseId, Progress progress) {
    }

    enum Progress {
        MISSING,
        REPORTED,
        APPROVED,
        REJECTED,
        NO_LEASE
    }

    long insert(long propertyId, Long buildingId, LocalDate readingDate, LocalDate deadline, String reason) {
        return dsl.insertInto(READING_REQUEST)
                .set(READING_REQUEST.PROPERTY_ID, propertyId)
                .set(READING_REQUEST.BUILDING_ID, buildingId)
                .set(READING_REQUEST.READING_DATE, readingDate)
                .set(READING_REQUEST.DEADLINE, deadline)
                .set(READING_REQUEST.REASON, reason)
                .returning(READING_REQUEST.ID).fetchSingle(READING_REQUEST.ID);
    }

    Optional<ReadingRequestView> find(long id) {
        return select().where(READING_REQUEST.ID.eq(id)).fetchOptional(ReadingRequestRepository::toView);
    }

    List<ReadingRequestView> ofProperty(long propertyId) {
        return select().where(READING_REQUEST.PROPERTY_ID.eq(propertyId))
                .orderBy(READING_REQUEST.READING_DATE.desc(), READING_REQUEST.ID.desc())
                .fetch(ReadingRequestRepository::toView);
    }

    /** Whether the reading request is open and concerns a unit of the lease. */
    boolean openFor(long id, long leaseId) {
        return dsl.fetchExists(DSL.selectOne().from(READING_REQUEST)
                .join(LEASE).on(LEASE.PROPERTY_ID.eq(READING_REQUEST.PROPERTY_ID))
                .where(READING_REQUEST.ID.eq(id), READING_REQUEST.STATUS.eq("OPEN"), LEASE.ID.eq(leaseId),
                        READING_REQUEST.BUILDING_ID.isNull().or(DSL.exists(DSL.selectOne().from(LEASE_UNIT)
                                .join(UNIT).on(UNIT.ID.eq(LEASE_UNIT.UNIT_ID))
                                .where(LEASE_UNIT.LEASE_ID.eq(LEASE.ID),
                                        UNIT.BUILDING_ID.eq(READING_REQUEST.BUILDING_ID))))));
    }

    boolean setReminded(long id, int version, Instant at) {
        return dsl.update(READING_REQUEST).set(READING_REQUEST.REMINDED_AT, at.atOffset(ZoneOffset.UTC))
                .where(READING_REQUEST.ID.eq(id), READING_REQUEST.VERSION.eq(version)).execute() == 1;
    }

    boolean close(long id, int version) {
        return dsl.update(READING_REQUEST).set(READING_REQUEST.STATUS, "CLOSED")
                .where(READING_REQUEST.ID.eq(id), READING_REQUEST.VERSION.eq(version)).execute() == 1;
    }

    /**
     * The units of the request's property or building with meters tenants report, with the lease covering the reading
     * date (else today) and the state of their readings for this request.
     */
    List<UnitProgress> progress(ReadingRequestView request) {
        Condition scope = request.buildingId() == null
                ? BUILDING.PROPERTY_ID.eq(request.propertyId()) : UNIT.BUILDING_ID.eq(request.buildingId());
        LocalDate day = request.readingDate();
        var currentLease = DSL.select(LEASE.ID).from(LEASE).join(LEASE_UNIT).on(LEASE_UNIT.LEASE_ID.eq(LEASE.ID))
                .where(LEASE_UNIT.UNIT_ID.eq(UNIT.ID), LEASE.ACTIVATED_AT.isNotNull(), LEASE.START_DATE.le(day),
                        LEASE.END_DATE.isNull().or(LEASE.END_DATE.ge(day)))
                .orderBy(LEASE.START_DATE.desc()).limit(1).asField("lease_id");
        var units = dsl.select(UNIT.ID, UNIT.NAME, currentLease)
                .from(UNIT).join(BUILDING).on(BUILDING.ID.eq(UNIT.BUILDING_ID))
                .where(scope, DSL.exists(DSL.selectOne().from(METER).where(METER.UNIT_ID.eq(UNIT.ID),
                        METER.REMOVED_DATE.isNull(), METER.READ_BY_SERVICE.isFalse())))
                .orderBy(DSL.lower(UNIT.NAME), UNIT.ID)
                .fetch();
        Map<Long, String> statusByLease = new HashMap<>();
        dsl.select(PORTAL_REQUEST.LEASE_ID, PORTAL_REQUEST.STATUS).from(PORTAL_REQUEST)
                .where(PORTAL_REQUEST.TYPE.eq("METER_READING"), REQUEST_OF_READINGS.eq(String.valueOf(request.id())))
                .orderBy(PORTAL_REQUEST.SUBMITTED_AT)
                .forEach(r -> statusByLease.merge(r.value1(), r.value2(), ReadingRequestRepository::stronger));
        return units.stream().map(r -> {
            Long leaseId = r.get("lease_id", Long.class);
            Progress progress = leaseId == null ? Progress.NO_LEASE : switch (statusByLease.getOrDefault(leaseId,
                    "")) {
                case "APPROVED" -> Progress.APPROVED;
                case "REJECTED" -> Progress.REJECTED;
                case "SUBMITTED", "IN_REVIEW", "WAITING_FOR_REQUESTER" -> Progress.REPORTED;
                default -> Progress.MISSING;
            };
            return new UnitProgress(r.value1(), r.value2(), leaseId, progress);
        }).toList();
    }

    /** The current tenants of the leases. */
    Set<Long> tenants(Collection<Long> leaseIds, LocalDate today) {
        return Set.copyOf(dsl.selectDistinct(LEASE_PARTY.CONTACT_ID).from(LEASE_PARTY)
                .where(LEASE_PARTY.LEASE_ID.in(leaseIds), LEASE_PARTY.ROLE.eq("TENANT"),
                        LEASE_PARTY.VALID_FROM.isNull().or(LEASE_PARTY.VALID_FROM.le(today)),
                        LEASE_PARTY.VALID_TO.isNull().or(LEASE_PARTY.VALID_TO.ge(today)))
                .fetch(LEASE_PARTY.CONTACT_ID));
    }

    /** An approval counts more than an open report, which counts more than a rejection or withdrawal. */
    private static String stronger(String a, String b) {
        List<String> order = List.of("APPROVED", "SUBMITTED", "IN_REVIEW", "WAITING_FOR_REQUESTER", "REJECTED");
        int ia = order.indexOf(a);
        int ib = order.indexOf(b);
        if (ia < 0) {
            return b;
        }
        if (ib < 0) {
            return a;
        }
        return ia <= ib ? a : b;
    }

    private SelectOnConditionStep<Record> select() {
        return dsl.select(READING_REQUEST.fields()).select(BUILDING.NAME).from(READING_REQUEST)
                .leftJoin(BUILDING).on(BUILDING.ID.eq(READING_REQUEST.BUILDING_ID));
    }

    private static ReadingRequestView toView(Record r) {
        OffsetDateTime reminded = r.get(READING_REQUEST.REMINDED_AT);
        return new ReadingRequestView(r.get(READING_REQUEST.ID), r.get(READING_REQUEST.PROPERTY_ID),
                r.get(READING_REQUEST.BUILDING_ID), r.get(BUILDING.NAME), r.get(READING_REQUEST.READING_DATE),
                r.get(READING_REQUEST.DEADLINE), r.get(READING_REQUEST.REASON), r.get(READING_REQUEST.STATUS),
                reminded == null ? null : reminded.toInstant(), r.get(READING_REQUEST.VERSION));
    }
}
