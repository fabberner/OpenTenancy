package org.opentenancy.metering;

import static org.opentenancy.jooq.Tables.BUILDING;
import static org.opentenancy.jooq.Tables.CONSUMPTION_INFORMATION;
import static org.opentenancy.jooq.Tables.CONTACT;
import static org.opentenancy.jooq.Tables.LEASE;
import static org.opentenancy.jooq.Tables.LEASE_PARTY;
import static org.opentenancy.jooq.Tables.LEASE_UNIT;
import static org.opentenancy.jooq.Tables.METERING_BILLING_UNIT;
import static org.opentenancy.jooq.Tables.METERING_RESIDENTIAL_UNIT;
import static org.opentenancy.jooq.Tables.METERING_SERVICE;
import static org.opentenancy.jooq.Tables.MONTHLY_CONSUMPTION;
import static org.opentenancy.jooq.Tables.PORTAL_ACCOUNT;
import static org.opentenancy.jooq.Tables.PROPERTY;
import static org.opentenancy.jooq.Tables.UNIT;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

import org.jooq.DSLContext;
import org.jooq.JSONB;
import org.jooq.Record;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

/** Accesses, billing and residential units, monthly consumption and sent information (requirement 183). */
@Repository
class MeteringRepository {

    private final DSLContext dsl;
    private final ObjectMapper json;

    MeteringRepository(DSLContext dsl, ObjectMapper json) {
        this.dsl = dsl;
        this.json = json;
    }

    // Accesses

    /** An access; {@code secret} is the stored (encrypted) secret, never sent out. */
    record ServiceRow(long id, String name, String baseUrl, AuthType authType, String username, String secret,
            String tokenUrl, String clientId, FileProfile fileProfile, Instant lastFetchAt, String lastProblem,
            int failures, int billingUnits, int unmapped, int version) {

        @Override
        public String toString() {
            return "ServiceRow[id=" + id + ", redacted]";
        }
    }

    /** The columns of a consumption file (decision 522); the benchmark is optional. */
    record FileProfile(String billingUnit, String residentialUnit, String month, String service, String amount,
            String unit, String benchmark) {
    }

    record ServiceData(String name, String baseUrl, AuthType authType, String username, String tokenUrl,
            String clientId) {

        @Override
        public String toString() {
            return "ServiceData[" + authType + ", redacted]";
        }
    }

    List<ServiceRow> services() {
        return selectServices().orderBy(METERING_SERVICE.NAME).fetch(this::toService);
    }

    Optional<ServiceRow> service(long id) {
        return selectServices().where(METERING_SERVICE.ID.eq(id)).fetchOptional(this::toService);
    }

    /** Accesses with a web service, for the nightly fetch. */
    List<ServiceRow> webServices() {
        return selectServices().where(METERING_SERVICE.AUTH_TYPE.ne(AuthType.FILE.name()))
                .orderBy(METERING_SERVICE.ID).fetch(this::toService);
    }

    long insertService(ServiceData data, String secret) {
        return dsl.insertInto(METERING_SERVICE)
                .set(METERING_SERVICE.NAME, data.name())
                .set(METERING_SERVICE.BASE_URL, data.baseUrl())
                .set(METERING_SERVICE.AUTH_TYPE, data.authType().name())
                .set(METERING_SERVICE.USERNAME, data.username())
                .set(METERING_SERVICE.SECRET, secret)
                .set(METERING_SERVICE.TOKEN_URL, data.tokenUrl())
                .set(METERING_SERVICE.CLIENT_ID, data.clientId())
                .returning(METERING_SERVICE.ID).fetchSingle(METERING_SERVICE.ID);
    }

    /** False on a version conflict; a null secret keeps the stored one. */
    boolean updateService(long id, int version, ServiceData data, String secret) {
        var update = dsl.update(METERING_SERVICE)
                .set(METERING_SERVICE.NAME, data.name())
                .set(METERING_SERVICE.BASE_URL, data.baseUrl())
                .set(METERING_SERVICE.AUTH_TYPE, data.authType().name())
                .set(METERING_SERVICE.USERNAME, data.username())
                .set(METERING_SERVICE.TOKEN_URL, data.tokenUrl())
                .set(METERING_SERVICE.CLIENT_ID, data.clientId());
        if (secret != null) {
            update = update.set(METERING_SERVICE.SECRET, secret);
        }
        if (data.authType() == AuthType.FILE) {
            update = update.setNull(METERING_SERVICE.SECRET);
        }
        return update.where(METERING_SERVICE.ID.eq(id), METERING_SERVICE.VERSION.eq(version)).execute() == 1;
    }

    boolean deleteService(long id, int version) {
        return dsl.deleteFrom(METERING_SERVICE)
                .where(METERING_SERVICE.ID.eq(id), METERING_SERVICE.VERSION.eq(version)).execute() == 1;
    }

    boolean nameTaken(String name, Long exceptId) {
        return dsl.fetchExists(METERING_SERVICE, DSL.lower(METERING_SERVICE.NAME).eq(name.toLowerCase(Locale.ROOT)),
                exceptId == null ? DSL.noCondition() : METERING_SERVICE.ID.ne(exceptId));
    }

    void saveProfile(long id, FileProfile profile) {
        dsl.update(METERING_SERVICE).set(METERING_SERVICE.FILE_PROFILE, JSONB.valueOf(json.writeValueAsString(profile)))
                .where(METERING_SERVICE.ID.eq(id)).execute();
    }

    /** Records a successful fetch. */
    void fetched(long id, Instant at) {
        dsl.update(METERING_SERVICE).set(METERING_SERVICE.LAST_FETCH_AT, at.atOffset(ZoneOffset.UTC))
                .setNull(METERING_SERVICE.LAST_PROBLEM).set(METERING_SERVICE.FAILURES, 0)
                .where(METERING_SERVICE.ID.eq(id)).execute();
    }

    /** Records a failed fetch and returns the number of failures in a row. */
    int failed(long id, String problem) {
        return dsl.update(METERING_SERVICE).set(METERING_SERVICE.LAST_PROBLEM, problem)
                .set(METERING_SERVICE.FAILURES, METERING_SERVICE.FAILURES.plus(1))
                .where(METERING_SERVICE.ID.eq(id)).returning(METERING_SERVICE.FAILURES)
                .fetchOptional(METERING_SERVICE.FAILURES).orElse(0);
    }

    private org.jooq.SelectJoinStep<Record> selectServices() {
        var units = DSL.select(DSL.count()).from(METERING_BILLING_UNIT)
                .where(METERING_BILLING_UNIT.METERING_SERVICE_ID.eq(METERING_SERVICE.ID)).asField("billing_units");
        var unmapped = DSL.select(DSL.count()).from(METERING_RESIDENTIAL_UNIT)
                .join(METERING_BILLING_UNIT).on(METERING_BILLING_UNIT.ID.eq(METERING_RESIDENTIAL_UNIT.BILLING_UNIT_ID))
                .where(METERING_BILLING_UNIT.METERING_SERVICE_ID.eq(METERING_SERVICE.ID),
                        METERING_RESIDENTIAL_UNIT.UNIT_ID.isNull()).asField("unmapped");
        return dsl.select(METERING_SERVICE.fields()).select(units, unmapped).from(METERING_SERVICE);
    }

    private ServiceRow toService(Record r) {
        JSONB profile = r.get(METERING_SERVICE.FILE_PROFILE);
        return new ServiceRow(r.get(METERING_SERVICE.ID), r.get(METERING_SERVICE.NAME), r.get(METERING_SERVICE.BASE_URL),
                AuthType.valueOf(r.get(METERING_SERVICE.AUTH_TYPE)), r.get(METERING_SERVICE.USERNAME),
                r.get(METERING_SERVICE.SECRET), r.get(METERING_SERVICE.TOKEN_URL), r.get(METERING_SERVICE.CLIENT_ID),
                profile == null ? null : json.readValue(profile.data(), FileProfile.class),
                instant(r.get(METERING_SERVICE.LAST_FETCH_AT)), r.get(METERING_SERVICE.LAST_PROBLEM),
                r.get(METERING_SERVICE.FAILURES), r.get("billing_units", Integer.class),
                r.get("unmapped", Integer.class), r.get(METERING_SERVICE.VERSION));
    }

    // Billing and residential units

    record BillingUnitRow(long id, long serviceId, String mscNumber, String pmNumber, Long propertyId,
            String propertyName, boolean consumptionData, YearMonth serviceStart, YearMonth lastPeriod,
            List<String> remarkCodes, int version) {
    }

    record ResidentialUnitRow(long id, long billingUnitId, String mscNumber, String pmNumber, Long unitId,
            String unitName, List<String> remarkCodes, YearMonth lastPeriod, int version) {
    }

    List<BillingUnitRow> billingUnits(long serviceId) {
        return dsl.select(METERING_BILLING_UNIT.fields()).select(PROPERTY.NAME).from(METERING_BILLING_UNIT)
                .leftJoin(PROPERTY).on(PROPERTY.ID.eq(METERING_BILLING_UNIT.PROPERTY_ID))
                .where(METERING_BILLING_UNIT.METERING_SERVICE_ID.eq(serviceId))
                .orderBy(METERING_BILLING_UNIT.MSC_NUMBER).fetch(MeteringRepository::toBillingUnit);
    }

    Optional<BillingUnitRow> billingUnit(long id) {
        return dsl.select(METERING_BILLING_UNIT.fields()).select(PROPERTY.NAME).from(METERING_BILLING_UNIT)
                .leftJoin(PROPERTY).on(PROPERTY.ID.eq(METERING_BILLING_UNIT.PROPERTY_ID))
                .where(METERING_BILLING_UNIT.ID.eq(id)).fetchOptional(MeteringRepository::toBillingUnit);
    }

    List<ResidentialUnitRow> residentialUnits(Collection<Long> billingUnitIds) {
        var last = DSL.select(DSL.max(MONTHLY_CONSUMPTION.PERIOD)).from(MONTHLY_CONSUMPTION)
                .where(MONTHLY_CONSUMPTION.RESIDENTIAL_UNIT_ID.eq(METERING_RESIDENTIAL_UNIT.ID)).asField("last_period");
        return dsl.select(METERING_RESIDENTIAL_UNIT.fields()).select(UNIT.NAME, last).from(METERING_RESIDENTIAL_UNIT)
                .leftJoin(UNIT).on(UNIT.ID.eq(METERING_RESIDENTIAL_UNIT.UNIT_ID))
                .where(METERING_RESIDENTIAL_UNIT.BILLING_UNIT_ID.in(billingUnitIds))
                .orderBy(METERING_RESIDENTIAL_UNIT.BILLING_UNIT_ID, METERING_RESIDENTIAL_UNIT.MSC_NUMBER)
                .fetch(r -> new ResidentialUnitRow(r.get(METERING_RESIDENTIAL_UNIT.ID),
                        r.get(METERING_RESIDENTIAL_UNIT.BILLING_UNIT_ID), r.get(METERING_RESIDENTIAL_UNIT.MSC_NUMBER),
                        r.get(METERING_RESIDENTIAL_UNIT.PM_NUMBER), r.get(METERING_RESIDENTIAL_UNIT.UNIT_ID),
                        r.get(UNIT.NAME), codes(r.get(METERING_RESIDENTIAL_UNIT.REMARK_CODES)),
                        month(r.get("last_period", LocalDate.class)), r.get(METERING_RESIDENTIAL_UNIT.VERSION)));
    }

    Optional<ResidentialUnitRow> residentialUnit(long id) {
        var billing = dsl.select(METERING_RESIDENTIAL_UNIT.BILLING_UNIT_ID).from(METERING_RESIDENTIAL_UNIT)
                .where(METERING_RESIDENTIAL_UNIT.ID.eq(id)).fetchOptional(METERING_RESIDENTIAL_UNIT.BILLING_UNIT_ID);
        return billing.flatMap(b -> residentialUnits(List.of(b)).stream().filter(r -> r.id() == id).findFirst());
    }

    /** Creates or updates a billing unit; the mapping to a property stays. Returns its ID. */
    long upsertBillingUnit(long serviceId, String mscNumber, String pmNumber, boolean consumptionData,
            YearMonth serviceStart, YearMonth lastPeriod, List<String> remarkCodes) {
        return dsl.insertInto(METERING_BILLING_UNIT)
                .set(METERING_BILLING_UNIT.METERING_SERVICE_ID, serviceId)
                .set(METERING_BILLING_UNIT.MSC_NUMBER, mscNumber)
                .set(METERING_BILLING_UNIT.PM_NUMBER, pmNumber)
                .set(METERING_BILLING_UNIT.CONSUMPTION_DATA, consumptionData)
                .set(METERING_BILLING_UNIT.SERVICE_START, day(serviceStart))
                .set(METERING_BILLING_UNIT.LAST_PERIOD, day(lastPeriod))
                .set(METERING_BILLING_UNIT.REMARK_CODES, remarkCodes.toArray(String[]::new))
                .onConflict(METERING_BILLING_UNIT.METERING_SERVICE_ID, METERING_BILLING_UNIT.MSC_NUMBER).doUpdate()
                .set(METERING_BILLING_UNIT.PM_NUMBER, DSL.coalesce(DSL.val(pmNumber), METERING_BILLING_UNIT.PM_NUMBER))
                .set(METERING_BILLING_UNIT.CONSUMPTION_DATA, consumptionData)
                .set(METERING_BILLING_UNIT.SERVICE_START, day(serviceStart))
                .set(METERING_BILLING_UNIT.LAST_PERIOD,
                        DSL.coalesce(DSL.val(day(lastPeriod)), METERING_BILLING_UNIT.LAST_PERIOD))
                .set(METERING_BILLING_UNIT.REMARK_CODES, remarkCodes.toArray(String[]::new))
                .returning(METERING_BILLING_UNIT.ID).fetchSingle(METERING_BILLING_UNIT.ID);
    }

    /** Creates or updates a residential unit; the mapping to a unit stays. Returns its ID. */
    long upsertResidentialUnit(long billingUnitId, String mscNumber, String pmNumber, List<String> remarkCodes) {
        return dsl.insertInto(METERING_RESIDENTIAL_UNIT)
                .set(METERING_RESIDENTIAL_UNIT.BILLING_UNIT_ID, billingUnitId)
                .set(METERING_RESIDENTIAL_UNIT.MSC_NUMBER, mscNumber)
                .set(METERING_RESIDENTIAL_UNIT.PM_NUMBER, pmNumber)
                .set(METERING_RESIDENTIAL_UNIT.REMARK_CODES, remarkCodes.toArray(String[]::new))
                .onConflict(METERING_RESIDENTIAL_UNIT.BILLING_UNIT_ID, METERING_RESIDENTIAL_UNIT.MSC_NUMBER).doUpdate()
                .set(METERING_RESIDENTIAL_UNIT.PM_NUMBER,
                        DSL.coalesce(DSL.val(pmNumber), METERING_RESIDENTIAL_UNIT.PM_NUMBER))
                .set(METERING_RESIDENTIAL_UNIT.REMARK_CODES, remarkCodes.toArray(String[]::new))
                .returning(METERING_RESIDENTIAL_UNIT.ID).fetchSingle(METERING_RESIDENTIAL_UNIT.ID);
    }

    boolean mapBillingUnit(long id, int version, Long propertyId) {
        return dsl.update(METERING_BILLING_UNIT).set(METERING_BILLING_UNIT.PROPERTY_ID, propertyId)
                .where(METERING_BILLING_UNIT.ID.eq(id), METERING_BILLING_UNIT.VERSION.eq(version)).execute() == 1;
    }

    boolean mapResidentialUnit(long id, int version, Long unitId) {
        return dsl.update(METERING_RESIDENTIAL_UNIT).set(METERING_RESIDENTIAL_UNIT.UNIT_ID, unitId)
                .where(METERING_RESIDENTIAL_UNIT.ID.eq(id), METERING_RESIDENTIAL_UNIT.VERSION.eq(version))
                .execute() == 1;
    }

    /** Proposes a property for unmapped billing units: our number is the property's ID or name (decision 523). */
    int proposeProperties(long serviceId) {
        var matching = DSL.select(PROPERTY.ID).from(PROPERTY)
                .where(PROPERTY.ARCHIVED_AT.isNull(), DSL.or(
                        PROPERTY.ID.cast(String.class).eq(METERING_BILLING_UNIT.PM_NUMBER),
                        DSL.lower(DSL.trim(PROPERTY.NAME)).eq(DSL.lower(DSL.trim(METERING_BILLING_UNIT.PM_NUMBER)))))
                .orderBy(PROPERTY.ID).limit(1);
        return dsl.update(METERING_BILLING_UNIT).set(METERING_BILLING_UNIT.PROPERTY_ID, matching.asField())
                .where(METERING_BILLING_UNIT.METERING_SERVICE_ID.eq(serviceId),
                        METERING_BILLING_UNIT.PROPERTY_ID.isNull(), METERING_BILLING_UNIT.PM_NUMBER.isNotNull(),
                        DSL.exists(matching))
                .execute();
    }

    /**
     * Proposes a unit for unmapped residential units of mapped billing units: a unit of the property whose name is
     * our number or the company's number (decision 523).
     */
    int proposeUnits(long serviceId) {
        var matching = DSL.select(UNIT.ID).from(UNIT).join(BUILDING).on(BUILDING.ID.eq(UNIT.BUILDING_ID))
                .where(BUILDING.PROPERTY_ID.eq(METERING_BILLING_UNIT.PROPERTY_ID), DSL.or(
                        DSL.lower(DSL.trim(UNIT.NAME)).eq(DSL.lower(DSL.trim(METERING_RESIDENTIAL_UNIT.PM_NUMBER))),
                        DSL.lower(DSL.trim(UNIT.NAME)).eq(DSL.lower(DSL.trim(METERING_RESIDENTIAL_UNIT.MSC_NUMBER)))))
                .orderBy(UNIT.ID).limit(1);
        return dsl.update(METERING_RESIDENTIAL_UNIT).set(METERING_RESIDENTIAL_UNIT.UNIT_ID, matching.asField())
                .from(METERING_BILLING_UNIT)
                .where(METERING_BILLING_UNIT.ID.eq(METERING_RESIDENTIAL_UNIT.BILLING_UNIT_ID),
                        METERING_BILLING_UNIT.METERING_SERVICE_ID.eq(serviceId),
                        METERING_BILLING_UNIT.PROPERTY_ID.isNotNull(), METERING_RESIDENTIAL_UNIT.UNIT_ID.isNull(),
                        DSL.exists(matching))
                .execute();
    }

    boolean propertyExists(long propertyId) {
        return dsl.fetchExists(PROPERTY, PROPERTY.ID.eq(propertyId));
    }

    boolean unitOfProperty(long unitId, long propertyId) {
        return dsl.fetchExists(DSL.selectOne().from(UNIT).join(BUILDING).on(BUILDING.ID.eq(UNIT.BUILDING_ID))
                .where(UNIT.ID.eq(unitId), BUILDING.PROPERTY_ID.eq(propertyId)));
    }

    /** The updates of the periods already stored for a billing unit ("2026-11" → timestamp). */
    Map<String, Instant> periodUpdates(long billingUnitId) {
        JSONB stored = dsl.select(METERING_BILLING_UNIT.PERIOD_UPDATES).from(METERING_BILLING_UNIT)
                .where(METERING_BILLING_UNIT.ID.eq(billingUnitId)).fetchOne(METERING_BILLING_UNIT.PERIOD_UPDATES);
        Map<String, Instant> result = new java.util.HashMap<>();
        if (stored != null) {
            json.readTree(stored.data()).properties().forEach(e -> result.put(e.getKey(),
                    Instant.parse(e.getValue().asString())));
        }
        return result;
    }

    void periodUpdated(long billingUnitId, YearMonth period, Instant update) {
        ObjectNode entry = json.createObjectNode();
        entry.put(period.toString(), update.toString());
        dsl.update(METERING_BILLING_UNIT)
                .set(METERING_BILLING_UNIT.PERIOD_UPDATES, DSL.field("{0} || {1}", JSONB.class,
                        METERING_BILLING_UNIT.PERIOD_UPDATES, DSL.val(JSONB.valueOf(entry.toString()))))
                .where(METERING_BILLING_UNIT.ID.eq(billingUnitId)).execute();
    }

    // Consumption

    record ConsumptionValue(MeteredService service, UnitOfMeasure unitOfMeasure, BigDecimal amount, boolean converted,
            boolean estimated, boolean errors, List<String> remarkCodes, BigDecimal benchmark) {
    }

    /** Stores the value of a residential unit, service and month; a newer delivery replaces it. */
    void storeConsumption(long residentialUnitId, YearMonth period, ConsumptionValue value, String source) {
        dsl.insertInto(MONTHLY_CONSUMPTION)
                .set(MONTHLY_CONSUMPTION.RESIDENTIAL_UNIT_ID, residentialUnitId)
                .set(MONTHLY_CONSUMPTION.PERIOD, period.atDay(1))
                .set(MONTHLY_CONSUMPTION.SERVICE, value.service().name())
                .set(MONTHLY_CONSUMPTION.AMOUNT, value.amount())
                .set(MONTHLY_CONSUMPTION.UNIT_OF_MEASURE, value.unitOfMeasure().name())
                .set(MONTHLY_CONSUMPTION.CONVERTED, value.converted())
                .set(MONTHLY_CONSUMPTION.ESTIMATED, value.estimated())
                .set(MONTHLY_CONSUMPTION.ERRORS, value.errors())
                .set(MONTHLY_CONSUMPTION.REMARK_CODES, value.remarkCodes().toArray(String[]::new))
                .set(MONTHLY_CONSUMPTION.BENCHMARK, value.benchmark())
                .set(MONTHLY_CONSUMPTION.SOURCE, source)
                .onConflict(MONTHLY_CONSUMPTION.RESIDENTIAL_UNIT_ID, MONTHLY_CONSUMPTION.PERIOD,
                        MONTHLY_CONSUMPTION.SERVICE).doUpdate()
                .set(MONTHLY_CONSUMPTION.AMOUNT, value.amount())
                .set(MONTHLY_CONSUMPTION.UNIT_OF_MEASURE, value.unitOfMeasure().name())
                .set(MONTHLY_CONSUMPTION.CONVERTED, value.converted())
                .set(MONTHLY_CONSUMPTION.ESTIMATED, value.estimated())
                .set(MONTHLY_CONSUMPTION.ERRORS, value.errors())
                .set(MONTHLY_CONSUMPTION.REMARK_CODES, value.remarkCodes().toArray(String[]::new))
                .set(MONTHLY_CONSUMPTION.BENCHMARK, value.benchmark())
                .set(MONTHLY_CONSUMPTION.SOURCE, source)
                .execute();
    }

    /** A stored month of a unit (all residential units mapped to it). */
    record UnitMonth(YearMonth period, ConsumptionValue value) {
    }

    /** The months of a unit from {@code from} on, oldest first; several residential units are added up. */
    List<UnitMonth> unitMonths(long unitId, YearMonth from) {
        Map<String, UnitMonth> months = new java.util.LinkedHashMap<>();
        dsl.select(MONTHLY_CONSUMPTION.fields()).from(MONTHLY_CONSUMPTION)
                .join(METERING_RESIDENTIAL_UNIT)
                .on(METERING_RESIDENTIAL_UNIT.ID.eq(MONTHLY_CONSUMPTION.RESIDENTIAL_UNIT_ID))
                .where(METERING_RESIDENTIAL_UNIT.UNIT_ID.eq(unitId), MONTHLY_CONSUMPTION.PERIOD.ge(from.atDay(1)))
                .orderBy(MONTHLY_CONSUMPTION.PERIOD, MONTHLY_CONSUMPTION.SERVICE, MONTHLY_CONSUMPTION.ID)
                .forEach(r -> {
                    YearMonth period = YearMonth.from(r.get(MONTHLY_CONSUMPTION.PERIOD));
                    ConsumptionValue value = new ConsumptionValue(
                            MeteredService.valueOf(r.get(MONTHLY_CONSUMPTION.SERVICE)),
                            UnitOfMeasure.valueOf(r.get(MONTHLY_CONSUMPTION.UNIT_OF_MEASURE)),
                            r.get(MONTHLY_CONSUMPTION.AMOUNT), r.get(MONTHLY_CONSUMPTION.CONVERTED),
                            r.get(MONTHLY_CONSUMPTION.ESTIMATED), r.get(MONTHLY_CONSUMPTION.ERRORS),
                            codes(r.get(MONTHLY_CONSUMPTION.REMARK_CODES)), r.get(MONTHLY_CONSUMPTION.BENCHMARK));
                    String key = period + "/" + value.service() + "/" + value.unitOfMeasure();
                    UnitMonth before = months.get(key);
                    months.put(key, before == null ? new UnitMonth(period, value)
                            : new UnitMonth(period, add(before.value(), value)));
                });
        return List.copyOf(months.values());
    }

    /** Two residential units of one unit: amounts added, flags and codes joined, the larger benchmark. */
    private static ConsumptionValue add(ConsumptionValue a, ConsumptionValue b) {
        BigDecimal amount = a.amount() == null || b.amount() == null ? null : a.amount().add(b.amount());
        List<String> codes = java.util.stream.Stream.concat(a.remarkCodes().stream(), b.remarkCodes().stream())
                .distinct().sorted().toList();
        BigDecimal benchmark = a.benchmark() == null ? b.benchmark()
                : b.benchmark() == null ? a.benchmark() : a.benchmark().max(b.benchmark());
        return new ConsumptionValue(a.service(), a.unitOfMeasure(), amount, a.converted() || b.converted(),
                a.estimated() || b.estimated(), a.errors() || b.errors(), codes, benchmark);
    }

    /** A unit of a property with its mapping and the remark codes of its residential units. */
    record PropertyUnit(long unitId, String unitName, boolean mapped, YearMonth lastPeriod, List<String> remarkCodes) {
    }

    List<PropertyUnit> propertyUnits(long propertyId) {
        var residential = METERING_RESIDENTIAL_UNIT;
        return dsl.select(UNIT.ID, UNIT.NAME, DSL.count(residential.ID).as("mapped"),
                        DSL.max(DSL.select(DSL.max(MONTHLY_CONSUMPTION.PERIOD)).from(MONTHLY_CONSUMPTION)
                                .where(MONTHLY_CONSUMPTION.RESIDENTIAL_UNIT_ID.eq(residential.ID)).asField())
                                .as("last_period"),
                        DSL.field("array_remove(array_agg(DISTINCT c), NULL)", String[].class).as("codes"))
                .from(UNIT).join(BUILDING).on(BUILDING.ID.eq(UNIT.BUILDING_ID))
                .leftJoin(residential).on(residential.UNIT_ID.eq(UNIT.ID))
                .leftJoin(DSL.lateral(DSL.select(DSL.field("c", String.class).as("c"))
                        .from(DSL.table("unnest({0}) AS u(c)", residential.REMARK_CODES))).as("codes_of"))
                .on(DSL.trueCondition())
                .where(BUILDING.PROPERTY_ID.eq(propertyId))
                .groupBy(UNIT.ID, UNIT.NAME)
                .orderBy(UNIT.NAME)
                .fetch(r -> new PropertyUnit(r.value1(), r.value2(), r.get("mapped", Integer.class) > 0,
                        month(r.get("last_period", LocalDate.class)), codes(r.get("codes", String[].class))));
    }

    // Information

    /** A unit with consumption in the month and the lease running on its last day. */
    record Candidate(long unitId, String unitName, long leaseId, long propertyId) {
    }

    List<Candidate> candidates(YearMonth period) {
        LocalDate last = period.atEndOfMonth();
        return dsl.selectDistinct(UNIT.ID, UNIT.NAME, LEASE.ID, LEASE.PROPERTY_ID)
                .from(MONTHLY_CONSUMPTION)
                .join(METERING_RESIDENTIAL_UNIT)
                .on(METERING_RESIDENTIAL_UNIT.ID.eq(MONTHLY_CONSUMPTION.RESIDENTIAL_UNIT_ID))
                .join(UNIT).on(UNIT.ID.eq(METERING_RESIDENTIAL_UNIT.UNIT_ID))
                .join(LEASE_UNIT).on(LEASE_UNIT.UNIT_ID.eq(UNIT.ID))
                .join(LEASE).on(LEASE.ID.eq(LEASE_UNIT.LEASE_ID))
                .where(MONTHLY_CONSUMPTION.PERIOD.eq(period.atDay(1)), LEASE.ACTIVATED_AT.isNotNull(),
                        LEASE.START_DATE.le(last), LEASE.END_DATE.isNull().or(LEASE.END_DATE.ge(last)),
                        DSL.notExists(DSL.selectOne().from(CONSUMPTION_INFORMATION)
                                .where(CONSUMPTION_INFORMATION.LEASE_ID.eq(LEASE.ID),
                                        CONSUMPTION_INFORMATION.UNIT_ID.eq(UNIT.ID),
                                        CONSUMPTION_INFORMATION.PERIOD.eq(period.atDay(1)))))
                .orderBy(UNIT.ID)
                .fetch(r -> new Candidate(r.value1(), r.value2(), r.value3(), r.value4()));
    }

    /** The first month with consumption information in the organization. */
    Optional<YearMonth> firstInformation() {
        return Optional.ofNullable(dsl.select(DSL.min(CONSUMPTION_INFORMATION.PERIOD)).from(CONSUMPTION_INFORMATION)
                .fetchSingle().value1()).map(YearMonth::from);
    }

    /** Whether one of the current tenants of the lease has an active portal account. */
    boolean portalUser(long leaseId, LocalDate day) {
        return dsl.fetchExists(DSL.selectOne().from(LEASE_PARTY).join(PORTAL_ACCOUNT)
                .on(PORTAL_ACCOUNT.CONTACT_ID.eq(LEASE_PARTY.CONTACT_ID))
                .where(LEASE_PARTY.LEASE_ID.eq(leaseId), LEASE_PARTY.ROLE.eq("TENANT"),
                        LEASE_PARTY.VALID_FROM.isNull().or(LEASE_PARTY.VALID_FROM.le(day)),
                        LEASE_PARTY.VALID_TO.isNull().or(LEASE_PARTY.VALID_TO.ge(day)),
                        PORTAL_ACCOUNT.STATUS.eq("ACTIVE")));
    }

    long insertInformation(long leaseId, long unitId, YearMonth period, String channel, Long documentId) {
        return dsl.insertInto(CONSUMPTION_INFORMATION)
                .set(CONSUMPTION_INFORMATION.LEASE_ID, leaseId)
                .set(CONSUMPTION_INFORMATION.UNIT_ID, unitId)
                .set(CONSUMPTION_INFORMATION.PERIOD, period.atDay(1))
                .set(CONSUMPTION_INFORMATION.CHANNEL, channel)
                .set(CONSUMPTION_INFORMATION.DOCUMENT_ID, documentId)
                .returning(CONSUMPTION_INFORMATION.ID).fetchSingle(CONSUMPTION_INFORMATION.ID);
    }

    record Information(long id, long leaseId, long unitId, YearMonth period, String channel, Long documentId) {
    }

    List<Information> informationOfUnit(long unitId) {
        return dsl.selectFrom(CONSUMPTION_INFORMATION).where(CONSUMPTION_INFORMATION.UNIT_ID.eq(unitId))
                .orderBy(CONSUMPTION_INFORMATION.PERIOD.desc()).fetch(MeteringRepository::toInformation);
    }

    List<Information> informationOfLeases(Collection<Long> leaseIds) {
        return dsl.selectFrom(CONSUMPTION_INFORMATION).where(CONSUMPTION_INFORMATION.LEASE_ID.in(leaseIds))
                .orderBy(CONSUMPTION_INFORMATION.PERIOD.desc()).fetch(MeteringRepository::toInformation);
    }

    List<Information> letters(YearMonth period) {
        return dsl.selectFrom(CONSUMPTION_INFORMATION)
                .where(CONSUMPTION_INFORMATION.PERIOD.eq(period.atDay(1)), CONSUMPTION_INFORMATION.CHANNEL.eq("LETTER"),
                        CONSUMPTION_INFORMATION.DOCUMENT_ID.isNotNull())
                .orderBy(CONSUMPTION_INFORMATION.ID).fetch(MeteringRepository::toInformation);
    }

    /** The units of the leases (portal), with their names. */
    record LeaseUnit(long leaseId, long unitId, String unitName, LocalDate start, LocalDate end) {
    }

    List<LeaseUnit> leaseUnits(Collection<Long> leaseIds) {
        return dsl.select(LEASE.ID, UNIT.ID, UNIT.NAME, LEASE.START_DATE, LEASE.END_DATE).from(LEASE)
                .join(LEASE_UNIT).on(LEASE_UNIT.LEASE_ID.eq(LEASE.ID)).join(UNIT).on(UNIT.ID.eq(LEASE_UNIT.UNIT_ID))
                .where(LEASE.ID.in(leaseIds)).orderBy(UNIT.NAME)
                .fetch(r -> new LeaseUnit(r.value1(), r.value2(), r.value3(), r.value4(), r.value5()));
    }

    /** Names of the current tenants and the address of the property, for the letter head. */
    record Recipient(List<String> names, String street, String city, String propertyName) {

        @Override
        public String toString() {
            return "Recipient[redacted]";
        }
    }

    Recipient recipient(long leaseId, LocalDate day) {
        List<String> names = dsl.select(CONTACT.DISPLAY_NAME).from(LEASE_PARTY)
                .join(CONTACT).on(CONTACT.ID.eq(LEASE_PARTY.CONTACT_ID))
                .where(LEASE_PARTY.LEASE_ID.eq(leaseId), LEASE_PARTY.ROLE.eq("TENANT"),
                        LEASE_PARTY.VALID_FROM.isNull().or(LEASE_PARTY.VALID_FROM.le(day)),
                        LEASE_PARTY.VALID_TO.isNull().or(LEASE_PARTY.VALID_TO.ge(day)))
                .orderBy(LEASE_PARTY.ID).fetch(CONTACT.DISPLAY_NAME);
        var property = dsl.select(PROPERTY.STREET, PROPERTY.HOUSE_NUMBER, PROPERTY.ZIP_CODE, PROPERTY.CITY,
                        PROPERTY.NAME)
                .from(LEASE).join(PROPERTY).on(PROPERTY.ID.eq(LEASE.PROPERTY_ID)).where(LEASE.ID.eq(leaseId))
                .fetchOne();
        return new Recipient(names, property.value1() + " " + property.value2(),
                property.value3() + " " + property.value4(), property.value5());
    }

    String unitName(long unitId) {
        return dsl.select(UNIT.NAME).from(UNIT).where(UNIT.ID.eq(unitId)).fetchOne(UNIT.NAME);
    }

    private static Information toInformation(Record r) {
        return new Information(r.get(CONSUMPTION_INFORMATION.ID), r.get(CONSUMPTION_INFORMATION.LEASE_ID),
                r.get(CONSUMPTION_INFORMATION.UNIT_ID), YearMonth.from(r.get(CONSUMPTION_INFORMATION.PERIOD)),
                r.get(CONSUMPTION_INFORMATION.CHANNEL), r.get(CONSUMPTION_INFORMATION.DOCUMENT_ID));
    }

    private static BillingUnitRow toBillingUnit(Record r) {
        return new BillingUnitRow(r.get(METERING_BILLING_UNIT.ID), r.get(METERING_BILLING_UNIT.METERING_SERVICE_ID),
                r.get(METERING_BILLING_UNIT.MSC_NUMBER), r.get(METERING_BILLING_UNIT.PM_NUMBER),
                r.get(METERING_BILLING_UNIT.PROPERTY_ID), r.get(PROPERTY.NAME),
                r.get(METERING_BILLING_UNIT.CONSUMPTION_DATA), month(r.get(METERING_BILLING_UNIT.SERVICE_START)),
                month(r.get(METERING_BILLING_UNIT.LAST_PERIOD)), codes(r.get(METERING_BILLING_UNIT.REMARK_CODES)),
                r.get(METERING_BILLING_UNIT.VERSION));
    }

    private static List<String> codes(String[] codes) {
        return codes == null ? List.of() : Arrays.stream(codes).filter(c -> c != null).distinct().sorted().toList();
    }

    private static LocalDate day(YearMonth month) {
        return month == null ? null : month.atDay(1);
    }

    private static YearMonth month(LocalDate day) {
        return day == null ? null : YearMonth.from(day);
    }

    private static Instant instant(OffsetDateTime value) {
        return value == null ? null : value.toInstant();
    }
}
