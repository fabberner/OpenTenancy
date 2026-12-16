package org.opentenancy.property;

import static org.opentenancy.jooq.Tables.LEASE;
import static org.opentenancy.jooq.Tables.LEASE_UNIT;
import static org.opentenancy.jooq.Tables.METER;
import static org.opentenancy.jooq.Tables.METER_READING;
import static org.opentenancy.jooq.Tables.PROPERTY;
import static org.opentenancy.jooq.Tables.READING_REQUEST;
import static org.opentenancy.jooq.Tables.UNIT;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.opentenancy.property.ReadingPlausibility.Check;
import org.opentenancy.property.ReadingPlausibility.Reading;
import org.jooq.DSLContext;
import org.jooq.Record1;
import org.jooq.impl.DSL;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * The meters tenants report (requirement 060, decision 179): meters in use in the units of their leases, except those
 * read by a metering service; the plausibility of a reported value; open reading requests. The caller checks that the
 * leases belong to the portal user. Requires the tenant to be bound.
 */
@Component
public class TenantMeters {

    private final DSLContext dsl;
    private final Clock clock;

    TenantMeters(DSLContext dsl, Clock clock) {
        this.dsl = dsl;
        this.clock = clock;
    }

    /** A meter a tenant may report, with its last reading. */
    public record TenantMeter(long meterId, long leaseId, long unitId, String unitName, String officialId,
            String type, String measurementUnit, int decimals, LocalDate lastReadingDate,
            BigDecimal lastReadingValue) {
    }

    /** The plausibility of a value (codes of refusals, level OK, HIGH, LOW or NO_HISTORY, factor). */
    public record Plausibility(List<String> errors, String level, BigDecimal factor, LocalDate lastReadingDate,
            BigDecimal lastReadingValue) {

        public boolean refused() {
            return !errors.isEmpty();
        }

        public boolean unusual() {
            return "HIGH".equals(level) || "LOW".equals(level);
        }
    }

    /** An open reading request concerning a lease. */
    public record OpenReadingRequest(long id, long leaseId, String propertyName, LocalDate readingDate,
            LocalDate deadline, String reason) {
    }

    @Transactional(readOnly = true)
    public List<TenantMeter> ofLeases(Collection<Long> leaseIds) {
        return dsl.select(METER.ID, LEASE_UNIT.LEASE_ID, UNIT.ID, UNIT.NAME, METER.OFFICIAL_ID, METER.TYPE,
                        METER.MEASUREMENT_UNIT)
                .from(METER)
                .join(UNIT).on(UNIT.ID.eq(METER.UNIT_ID))
                .join(LEASE_UNIT).on(LEASE_UNIT.UNIT_ID.eq(UNIT.ID))
                .where(LEASE_UNIT.LEASE_ID.in(leaseIds), METER.REMOVED_DATE.isNull(), METER.READ_BY_SERVICE.isFalse())
                .orderBy(DSL.lower(UNIT.NAME), METER.TYPE, METER.ID)
                .fetch(r -> {
                    Optional<Reading> last = readings(r.value1()).stream().findFirst();
                    MeasurementUnit unit = MeasurementUnit.valueOf(r.value7());
                    return new TenantMeter(r.value1(), r.value2(), r.value3(), r.value4(), r.value5(), r.value6(),
                            r.value7(), ReadingPlausibility.decimals(unit), last.map(Reading::date).orElse(null),
                            last.map(Reading::value).orElse(null));
                });
    }

    /** The plausibility of a value for a meter of the lease; 404 if the meter is not one the tenant reports. */
    @Transactional(readOnly = true)
    public Plausibility check(long leaseId, long meterId, LocalDate date, BigDecimal value) {
        TenantMeter meter = ofLeases(List.of(leaseId)).stream().filter(m -> m.meterId() == meterId).findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        List<Reading> readings = readings(meterId);
        Check check = ReadingPlausibility.check(readings, date, value,
                MeasurementUnit.valueOf(meter.measurementUnit()), earliest(leaseId), LocalDate.now(clock));
        return new Plausibility(check.errors(), check.level().name(), check.factor(), meter.lastReadingDate(),
                meter.lastReadingValue());
    }

    /** Open reading requests of the properties (or buildings) of the leases, by deadline. */
    @Transactional(readOnly = true)
    public List<OpenReadingRequest> openRequests(Collection<Long> leaseIds) {
        return dsl.selectDistinct(READING_REQUEST.ID, LEASE.ID, PROPERTY.NAME, READING_REQUEST.READING_DATE,
                        READING_REQUEST.DEADLINE, READING_REQUEST.REASON)
                .from(READING_REQUEST)
                .join(PROPERTY).on(PROPERTY.ID.eq(READING_REQUEST.PROPERTY_ID))
                .join(LEASE).on(LEASE.PROPERTY_ID.eq(READING_REQUEST.PROPERTY_ID))
                .where(LEASE.ID.in(leaseIds), READING_REQUEST.STATUS.eq("OPEN"),
                        READING_REQUEST.BUILDING_ID.isNull().or(DSL.exists(DSL.selectOne().from(LEASE_UNIT)
                                .join(UNIT).on(UNIT.ID.eq(LEASE_UNIT.UNIT_ID))
                                .where(LEASE_UNIT.LEASE_ID.eq(LEASE.ID),
                                        UNIT.BUILDING_ID.eq(READING_REQUEST.BUILDING_ID)))))
                .orderBy(READING_REQUEST.DEADLINE, READING_REQUEST.ID)
                .fetch(r -> new OpenReadingRequest(r.value1(), r.value2(), r.value3(), r.value4(), r.value5(),
                        r.value6()));
    }

    /** Stored readings of the meter, newest first. */
    List<Reading> readings(long meterId) {
        return dsl.select(METER_READING.READING_DATE, METER_READING.VALUE).from(METER_READING)
                .where(METER_READING.METER_ID.eq(meterId))
                .orderBy(METER_READING.READING_DATE.desc())
                .fetch(r -> new Reading(r.value1(), r.value2()));
    }

    /** The first day a tenant of the lease may report: the move-in date, else the lease start. */
    LocalDate earliest(long leaseId) {
        return dsl.select(DSL.coalesce(LEASE.MOVE_IN_DATE, LEASE.START_DATE)).from(LEASE)
                .where(LEASE.ID.eq(leaseId)).fetchOptional(Record1::value1).orElse(null);
    }
}
