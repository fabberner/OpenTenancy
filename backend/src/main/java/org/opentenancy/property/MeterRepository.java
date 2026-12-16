package org.opentenancy.property;

import static org.opentenancy.jooq.Tables.BUILDING;
import static org.opentenancy.jooq.Tables.LEASE;
import static org.opentenancy.jooq.Tables.LEASE_UNIT;
import static org.opentenancy.jooq.Tables.METER;
import static org.opentenancy.jooq.Tables.METER_READING;
import static org.opentenancy.jooq.Tables.PROPERTY;
import static org.opentenancy.jooq.Tables.UNIT;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.opentenancy.jooq.tables.Building;
import org.opentenancy.jooq.tables.MeterReading;
import org.jooq.Condition;
import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.Record1;
import org.jooq.Record;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Repository;

/**
 * Meters and readings (requirement 013). Requires the tenant to be bound (row-level security); audit fields and
 * version: ADR-013.
 */
@Repository
class MeterRepository {

    private static final Building UNIT_BUILDING = BUILDING.as("unit_building");
    private static final MeterReading LAST = METER_READING.as("last_reading");

    /** The property of a meter, via its building or the building of its unit. */
    private static final Field<Long> PROPERTY_OF_METER = DSL.coalesce(BUILDING.PROPERTY_ID,
            UNIT_BUILDING.PROPERTY_ID);
    private static final Field<String> PLACE_OF_METER = DSL.coalesce(UNIT.NAME, BUILDING.NAME);
    private static final Field<Long> PROPERTY_ID = PROPERTY_OF_METER.as("meter_property_id");
    private static final Field<String> PLACE = PLACE_OF_METER.as("place");

    private final DSLContext dsl;

    MeterRepository(DSLContext dsl) {
        this.dsl = dsl;
    }

    record MeterView(long id, long propertyId, Long buildingId, Long unitId, String place, String officialId,
            MeterType type, MeasurementUnit measurementUnit, LocalDate installationDate, LocalDate calibratedUntil,
            Long replacedByMeterId, LocalDate removedDate, LocalDate lastReadingDate, BigDecimal lastReadingValue,
            boolean readByService, int version) {
    }

    record MeterData(Long buildingId, Long unitId, String officialId, MeterType type, MeasurementUnit measurementUnit,
            LocalDate installationDate, LocalDate calibratedUntil, boolean readByService) {
    }

    record ReadingView(long id, long meterId, LocalDate readingDate, BigDecimal value, String reader,
            ReadingReason reason, String comment, Long documentId, boolean estimated, String estimateReason,
            String readerType, Long portalRequestId, int version) {

        @Override
        public String toString() {
            return "ReadingView[id=" + id + ", meterId=" + meterId + ", redacted]";
        }
    }

    /** {@code estimated}: the value was estimated by hand for a failed device, with a reason (§ 9a HeizkostenV). */
    record ReadingData(LocalDate readingDate, BigDecimal value, String reader, ReadingReason reason,
            String comment, boolean estimated, String estimateReason) {

        ReadingData(LocalDate readingDate, BigDecimal value, String reader, ReadingReason reason, String comment) {
            this(readingDate, value, reader, reason, comment, false, null);
        }

        @Override
        public String toString() {
            return "ReadingData[readingDate=" + readingDate + ", redacted]";
        }
    }

    // Meters

    List<MeterView> meters(long propertyId) {
        return select().where(PROPERTY_OF_METER.eq(propertyId))
                .orderBy(DSL.lower(PLACE_OF_METER), METER.TYPE, METER.REMOVED_DATE.desc().nullsFirst(), METER.ID)
                .fetch(MeterRepository::toView);
    }

    Optional<MeterView> find(long meterId) {
        return select().where(METER.ID.eq(meterId)).fetchOptional(MeterRepository::toView);
    }

    /** Meters in use in the units of a lease, for move-in and move-out readings. */
    List<MeterView> metersOfLease(long leaseId) {
        return select().where(METER.UNIT_ID.in(DSL.select(LEASE_UNIT.UNIT_ID).from(LEASE_UNIT)
                .where(LEASE_UNIT.LEASE_ID.eq(leaseId))), METER.REMOVED_DATE.isNull())
                .orderBy(DSL.lower(PLACE_OF_METER), METER.TYPE, METER.ID)
                .fetch(MeterRepository::toView);
    }

    long insert(MeterData data) {
        return dsl.insertInto(METER)
                .set(METER.BUILDING_ID, data.buildingId())
                .set(METER.UNIT_ID, data.unitId())
                .set(METER.OFFICIAL_ID, data.officialId())
                .set(METER.TYPE, data.type().name())
                .set(METER.MEASUREMENT_UNIT, data.measurementUnit().name())
                .set(METER.INSTALLATION_DATE, data.installationDate())
                .set(METER.CALIBRATED_UNTIL, data.calibratedUntil())
                .set(METER.READ_BY_SERVICE, data.readByService())
                .returning(METER.ID).fetchSingle(METER.ID);
    }

    boolean update(long meterId, int expectedVersion, MeterData data) {
        return dsl.update(METER)
                .set(METER.BUILDING_ID, data.buildingId())
                .set(METER.UNIT_ID, data.unitId())
                .set(METER.OFFICIAL_ID, data.officialId())
                .set(METER.TYPE, data.type().name())
                .set(METER.MEASUREMENT_UNIT, data.measurementUnit().name())
                .set(METER.INSTALLATION_DATE, data.installationDate())
                .set(METER.CALIBRATED_UNTIL, data.calibratedUntil())
                .set(METER.READ_BY_SERVICE, data.readByService())
                .where(METER.ID.eq(meterId), METER.VERSION.eq(expectedVersion))
                .execute() == 1;
    }

    boolean markReplaced(long meterId, int expectedVersion, long newMeterId, LocalDate date) {
        return dsl.update(METER).set(METER.REPLACED_BY_METER_ID, newMeterId).set(METER.REMOVED_DATE, date)
                .where(METER.ID.eq(meterId), METER.VERSION.eq(expectedVersion)).execute() == 1;
    }

    boolean delete(long meterId, int expectedVersion) {
        return dsl.deleteFrom(METER).where(METER.ID.eq(meterId), METER.VERSION.eq(expectedVersion)).execute() == 1;
    }

    boolean replacedBySomething(long meterId) {
        return dsl.fetchExists(METER, METER.REPLACED_BY_METER_ID.eq(meterId));
    }

    // Readings

    List<ReadingView> readings(long meterId) {
        return dsl.selectFrom(METER_READING).where(METER_READING.METER_ID.eq(meterId))
                .orderBy(METER_READING.READING_DATE.desc())
                .fetch(r -> new ReadingView(r.getId(), r.getMeterId(), r.getReadingDate(), r.getValue(),
                        r.getReader(), ReadingReason.valueOf(r.getReason()), r.getComment(), r.getDocumentId(),
                        r.getEstimated(), r.getEstimateReason(), r.getReaderType(), r.getPortalRequestId(),
                        r.getVersion()));
    }

    /** A reading reported by a tenant and approved (requirement 060), with its photo and request. */
    long insertTenantReading(long meterId, LocalDate date, BigDecimal value, String reader, ReadingReason reason,
            String comment, Long documentId, long requestId) {
        return dsl.insertInto(METER_READING)
                .set(METER_READING.METER_ID, meterId)
                .set(METER_READING.READING_DATE, date)
                .set(METER_READING.VALUE, value)
                .set(METER_READING.READER, reader)
                .set(METER_READING.READER_TYPE, "TENANT_PORTAL")
                .set(METER_READING.REASON, reason.name())
                .set(METER_READING.COMMENT, comment)
                .set(METER_READING.DOCUMENT_ID, documentId)
                .set(METER_READING.PORTAL_REQUEST_ID, requestId)
                .set(METER_READING.ESTIMATED, false)
                .returning(METER_READING.ID).fetchSingle(METER_READING.ID);
    }

    Optional<ReadingView> findReading(long meterId, long readingId) {
        return readings(meterId).stream().filter(r -> r.id() == readingId).findFirst();
    }

    long insertReading(long meterId, ReadingData data) {
        return dsl.insertInto(METER_READING)
                .set(METER_READING.METER_ID, meterId)
                .set(METER_READING.READING_DATE, data.readingDate())
                .set(METER_READING.VALUE, data.value())
                .set(METER_READING.READER, data.reader())
                .set(METER_READING.REASON, data.reason().name())
                .set(METER_READING.COMMENT, data.comment())
                .set(METER_READING.ESTIMATED, data.estimated())
                .set(METER_READING.ESTIMATE_REASON, data.estimated() ? data.estimateReason() : null)
                .returning(METER_READING.ID).fetchSingle(METER_READING.ID);
    }

    boolean updateReading(long readingId, int expectedVersion, ReadingData data) {
        return dsl.update(METER_READING)
                .set(METER_READING.READING_DATE, data.readingDate())
                .set(METER_READING.VALUE, data.value())
                .set(METER_READING.READER, data.reader())
                .set(METER_READING.REASON, data.reason().name())
                .set(METER_READING.COMMENT, data.comment())
                .set(METER_READING.ESTIMATED, data.estimated())
                .set(METER_READING.ESTIMATE_REASON, data.estimated() ? data.estimateReason() : null)
                .where(METER_READING.ID.eq(readingId), METER_READING.VERSION.eq(expectedVersion))
                .execute() == 1;
    }

    void setReadingDocument(long readingId, long documentId) {
        dsl.update(METER_READING).set(METER_READING.DOCUMENT_ID, documentId)
                .where(METER_READING.ID.eq(readingId)).execute();
    }

    boolean deleteReading(long readingId, int expectedVersion) {
        return dsl.deleteFrom(METER_READING)
                .where(METER_READING.ID.eq(readingId), METER_READING.VERSION.eq(expectedVersion))
                .execute() == 1;
    }

    boolean readingOn(long meterId, LocalDate date) {
        return dsl.fetchExists(METER_READING, METER_READING.METER_ID.eq(meterId), METER_READING.READING_DATE.eq(date));
    }

    /** Readings of the meter before and after the date, ignoring the reading {@code exceptId}. */
    Optional<BigDecimal> valueBefore(long meterId, LocalDate date, Long exceptId) {
        return neighbour(meterId, METER_READING.READING_DATE.lt(date), exceptId, true);
    }

    Optional<BigDecimal> valueAfter(long meterId, LocalDate date, Long exceptId) {
        return neighbour(meterId, METER_READING.READING_DATE.gt(date), exceptId, false);
    }

    /** Meters of the unit and type with their readings, for consumption (including replaced ones). */
    List<Consumption.MeterReadings> consumptionData(long unitId, MeterType type) {
        return dsl.selectFrom(METER).where(METER.UNIT_ID.eq(unitId), METER.TYPE.eq(type.name()))
                .orderBy(METER.ID)
                .fetch(m -> new Consumption.MeterReadings(m.getId(), m.getOfficialId(), m.getInstallationDate(),
                        m.getRemovedDate(),
                        dsl.select(METER_READING.READING_DATE, METER_READING.VALUE).from(METER_READING)
                                .where(METER_READING.METER_ID.eq(m.getId()))
                                .fetch(r -> new Consumption.Reading(r.value1(), r.value2()))));
    }

    /** One meter with its readings, e.g. the heat meter of the hot water preparation (requirement 028). */
    List<Consumption.MeterReadings> consumptionDataOfMeter(long meterId) {
        return dsl.selectFrom(METER).where(METER.ID.eq(meterId))
                .fetch(m -> new Consumption.MeterReadings(m.getId(), m.getOfficialId(), m.getInstallationDate(),
                        m.getRemovedDate(),
                        dsl.select(METER_READING.READING_DATE, METER_READING.VALUE).from(METER_READING)
                                .where(METER_READING.METER_ID.eq(m.getId()))
                                .fetch(r -> new Consumption.Reading(r.value1(), r.value2()))));
    }

    /** Whether a reading of the unit's meters of the type between the days was estimated by hand (§ 9a HeizkostenV). */
    boolean estimatedReadings(long unitId, MeterType type, LocalDate from, LocalDate to) {
        return dsl.fetchExists(DSL.selectOne().from(METER_READING).join(METER).on(METER.ID.eq(METER_READING.METER_ID))
                .where(METER.UNIT_ID.eq(unitId), METER.TYPE.eq(type.name()), METER_READING.ESTIMATED.isTrue(),
                        METER_READING.READING_DATE.between(from, to)));
    }

    // Checks

    boolean existForUnit(long unitId) {
        return dsl.fetchExists(METER, METER.UNIT_ID.eq(unitId));
    }

    /** Meters of the building itself or of one of its units. */
    boolean existForBuilding(long buildingId) {
        return dsl.fetchExists(METER, DSL.or(METER.BUILDING_ID.eq(buildingId),
                METER.UNIT_ID.in(DSL.select(UNIT.ID).from(UNIT).where(UNIT.BUILDING_ID.eq(buildingId)))));
    }

    boolean existForProperty(long propertyId) {
        return dsl.fetchExists(DSL.selectOne().from(METER).leftJoin(BUILDING).on(BUILDING.ID.eq(METER.BUILDING_ID))
                .leftJoin(UNIT).on(UNIT.ID.eq(METER.UNIT_ID))
                .leftJoin(UNIT_BUILDING).on(UNIT_BUILDING.ID.eq(UNIT.BUILDING_ID))
                .where(PROPERTY_OF_METER.eq(propertyId)));
    }

    /** Empty if the property does not exist; otherwise whether it is archived. */
    Optional<Boolean> propertyArchived(long propertyId) {
        return dsl.select(PROPERTY.ARCHIVED_AT).from(PROPERTY).where(PROPERTY.ID.eq(propertyId))
                .fetchOptional(r -> r.value1() != null);
    }

    boolean buildingOfProperty(long buildingId, long propertyId) {
        return dsl.fetchExists(BUILDING, BUILDING.ID.eq(buildingId), BUILDING.PROPERTY_ID.eq(propertyId));
    }

    boolean unitOfProperty(long unitId, long propertyId) {
        return dsl.fetchExists(DSL.selectOne().from(UNIT).join(BUILDING).on(BUILDING.ID.eq(UNIT.BUILDING_ID))
                .where(UNIT.ID.eq(unitId), BUILDING.PROPERTY_ID.eq(propertyId)));
    }

    boolean leaseExists(long leaseId) {
        return dsl.fetchExists(LEASE, LEASE.ID.eq(leaseId));
    }

    private Optional<BigDecimal> neighbour(long meterId, Condition date, Long exceptId, boolean before) {
        Condition except = exceptId == null ? DSL.noCondition() : METER_READING.ID.ne(exceptId);
        return dsl.select(METER_READING.VALUE).from(METER_READING)
                .where(METER_READING.METER_ID.eq(meterId), date, except)
                .orderBy(before ? METER_READING.READING_DATE.desc() : METER_READING.READING_DATE.asc())
                .limit(1)
                .fetchOptional(Record1::value1);
    }

    private org.jooq.SelectOnConditionStep<Record> select() {
        return dsl.select(METER.fields()).select(PROPERTY_ID, PLACE, LAST.READING_DATE, LAST.VALUE)
                .from(METER)
                .leftJoin(BUILDING).on(BUILDING.ID.eq(METER.BUILDING_ID))
                .leftJoin(UNIT).on(UNIT.ID.eq(METER.UNIT_ID))
                .leftJoin(UNIT_BUILDING).on(UNIT_BUILDING.ID.eq(UNIT.BUILDING_ID))
                .leftJoin(LAST).on(LAST.ID.eq(DSL.select(METER_READING.ID).from(METER_READING)
                        .where(METER_READING.METER_ID.eq(METER.ID))
                        .orderBy(METER_READING.READING_DATE.desc()).limit(1).asField()));
    }

    private static MeterView toView(Record r) {
        return new MeterView(r.get(METER.ID), r.get(PROPERTY_ID), r.get(METER.BUILDING_ID), r.get(METER.UNIT_ID),
                r.get(PLACE), r.get(METER.OFFICIAL_ID), MeterType.valueOf(r.get(METER.TYPE)),
                MeasurementUnit.valueOf(r.get(METER.MEASUREMENT_UNIT)), r.get(METER.INSTALLATION_DATE),
                r.get(METER.CALIBRATED_UNTIL), r.get(METER.REPLACED_BY_METER_ID), r.get(METER.REMOVED_DATE),
                r.get(LAST.READING_DATE), r.get(LAST.VALUE), r.get(METER.READ_BY_SERVICE), r.get(METER.VERSION));
    }
}
