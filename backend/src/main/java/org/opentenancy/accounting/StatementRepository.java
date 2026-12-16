package org.opentenancy.accounting;

import static org.opentenancy.jooq.Tables.APP_USER;
import static org.opentenancy.jooq.Tables.BILL;
import static org.opentenancy.jooq.Tables.BUILDING;
import static org.opentenancy.jooq.Tables.CHARGE;
import static org.opentenancy.jooq.Tables.CONTACT;
import static org.opentenancy.jooq.Tables.COST_TYPE;
import static org.opentenancy.jooq.Tables.EXTERNAL_COST_SHARE;
import static org.opentenancy.jooq.Tables.LEASE;
import static org.opentenancy.jooq.Tables.LEASE_PARTY;
import static org.opentenancy.jooq.Tables.LEASE_UNIT;
import static org.opentenancy.jooq.Tables.OCCUPANCY_PERIOD;
import static org.opentenancy.jooq.Tables.ORGANIZATION;
import static org.opentenancy.jooq.Tables.PORTAL_ACCOUNT;
import static org.opentenancy.jooq.Tables.PROPERTY;
import static org.opentenancy.jooq.Tables.RENT_COMPONENT;
import static org.opentenancy.jooq.Tables.RENT_TERM;
import static org.opentenancy.jooq.Tables.SERVICE_CONTRACT;
import static org.opentenancy.jooq.Tables.STATEMENT_CHECK_SETTINGS;
import static org.opentenancy.jooq.Tables.UNIT;
import static org.opentenancy.jooq.Tables.UNIT_ALLOCATION_VALUE;
import static org.opentenancy.jooq.Tables.UTILITY_STATEMENT;
import static org.opentenancy.jooq.Tables.UTILITY_STATEMENT_CHECK_ACK;
import static org.opentenancy.jooq.Tables.UTILITY_STATEMENT_EXTERNAL_TOTAL;
import static org.opentenancy.jooq.Tables.UTILITY_STATEMENT_LINE;
import static org.opentenancy.jooq.Tables.UTILITY_STATEMENT_RUN;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import org.opentenancy.accounting.StatementCalculator.DatedValue;
import org.opentenancy.accounting.StatementCalculator.PersonsFrom;
import org.opentenancy.accounting.StatementCalculator.UnitKind;
import org.opentenancy.shared.api.PageQuery;
import org.opentenancy.shared.api.PageResponse;
import org.opentenancy.shared.api.SortOptions;
import org.opentenancy.tenancy.RentComponentType;
import org.jooq.Condition;
import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.JSONB;
import org.jooq.Record;
import org.jooq.Record2;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Repository;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

/**
 * Utility statement runs, metering service amounts and statements (requirements 014, 015), and the data the
 * calculation needs: units, leases, bills. Requires the tenant to be bound (row-level security).
 */
@Repository
class StatementRepository {

    private static final List<String> PREPAYMENTS = List.of("UTILITY_PREPAYMENT", "HEATING_PREPAYMENT");
    private static final Field<Integer> STATEMENT_COUNT = DSL.field(DSL.selectCount().from(UTILITY_STATEMENT)
            .where(UTILITY_STATEMENT.RUN_ID.eq(UTILITY_STATEMENT_RUN.ID))).as("statement_count");
    private static final SortOptions SORT = SortOptions.of(Map.of(
            "periodFrom", UTILITY_STATEMENT_RUN.PERIOD_FROM,
            "property", DSL.lower(PROPERTY.NAME),
            "deadline", UTILITY_STATEMENT_RUN.PERIOD_TO), "periodFrom", UTILITY_STATEMENT_RUN.ID);

    private final DSLContext dsl;
    private final ObjectMapper json;

    StatementRepository(DSLContext dsl, ObjectMapper json) {
        this.dsl = dsl;
        this.json = json;
    }

    enum RunStatus {
        DRAFT,
        FINAL
    }

    /**
     * A warning as stored with the run: code and IDs; plausibility warnings (requirement 076) also have their group,
     * the compared values ({@code params}, plain numbers), the bills concerned and a {@code subject} that identifies
     * them for "mark as checked".
     */
    record StoredWarning(String code, Long unitId, Long leaseId, Long costTypeId, String group,
            Map<String, String> params, List<Long> billIds, String subject) {

        StoredWarning(String code, Long unitId, Long leaseId, Long costTypeId) {
            this(code, unitId, leaseId, costTypeId, null, null, null, null);
        }
    }

    record Run(long id, long propertyId, String propertyName, LocalDate periodFrom, LocalDate periodTo,
            RunStatus status, Instant calculatedAt, List<StoredWarning> warnings, int statementCount, int version,
            HeatingCostCalculator.Steps heating, int currentStep) {
    }

    record UnitData(long id, String name, String type, long buildingId, BigDecimal area) {
    }

    /**
     * {@code prepayments}: the prepayment charges of the period plus, with {@code prepaymentsFromLease}, the
     * prepayments the lease agrees for months before the accounting start (they have no charges).
     */
    record LeaseData(long id, String reference, LocalDate startDate, LocalDate endDate, List<Long> unitIds,
            List<PersonsFrom> persons, boolean hasPrepayments, BigDecimal prepayments, boolean prepaymentsFromLease) {

        LeaseData withAgreedPrepayments(BigDecimal agreed) {
            return new LeaseData(id, reference, startDate, endDate, unitIds, persons, hasPrepayments,
                    prepayments.add(agreed), true);
        }
    }

    /** A recorded bill with its amounts (requirement 012). */
    record BillData(long costTypeId, Long buildingId, Long unitId, LocalDate invoiceDate, LocalDate serviceFrom,
            LocalDate serviceTo, BigDecimal apportionable, BigDecimal laborCost, BigDecimal fuelQuantity,
            BigDecimal fuelEnergyKwh, BigDecimal co2Kg, BigDecimal co2Costs) {
    }

    record ExternalShare(long unitId, Long leaseId, LocalDate periodFrom, LocalDate periodTo, long costTypeId,
            BigDecimal amount, BigDecimal laborCost) {
    }

    /** A statement for the layout preview: lease reference, year and property; no names (requirement 217). */
    record LayoutSample(long id, String reference, int year, String propertyName) {
    }

    /** The newest statements of leases with prepayments in final runs (requirement 217, L54). */
    List<LayoutSample> recentWithLetter(int limit) {
        return dsl.select(UTILITY_STATEMENT.ID, LEASE.REFERENCE, UTILITY_STATEMENT_RUN.PERIOD_FROM, PROPERTY.NAME)
                .from(UTILITY_STATEMENT)
                .join(UTILITY_STATEMENT_RUN).on(UTILITY_STATEMENT_RUN.ID.eq(UTILITY_STATEMENT.RUN_ID))
                .join(LEASE).on(LEASE.ID.eq(UTILITY_STATEMENT.LEASE_ID))
                .join(PROPERTY).on(PROPERTY.ID.eq(UTILITY_STATEMENT_RUN.PROPERTY_ID))
                .where(UTILITY_STATEMENT.BILLED.isTrue(), UTILITY_STATEMENT.STATUS.ne("CORRECTED"),
                        UTILITY_STATEMENT_RUN.STATUS.eq(RunStatus.FINAL.name()))
                .orderBy(UTILITY_STATEMENT_RUN.PERIOD_TO.desc(), UTILITY_STATEMENT.ID.desc())
                .limit(limit)
                .fetch(r -> new LayoutSample(r.value1(), r.value2(), r.value3().getYear(), r.value4()));
    }

    record StatementRow(long id, long runId, Long leaseId, LocalDate periodFrom, LocalDate periodTo,
            BigDecimal totalCosts, BigDecimal totalPrepayments, BigDecimal balance, BigDecimal laborCost,
            BigDecimal proposedPrepayment, BigDecimal acceptedPrepayment, boolean billed, String status,
            int statementVersion, LocalDate sentDate, Long documentId, Long balanceChargeId, boolean deadlineMissed,
            Long correctsStatementId, int version, LocalDate postedDate) {
    }

    /**
     * A stored line; {@code positionNameDe}/{@code positionNameEn}/{@code positionOrder}: its statement position when
     * it was calculated (requirement 074), {@code percent}: the part of a mixed key.
     */
    record LineRow(long id, long costTypeId, AllocationKey key, Long buildingId, Long unitId, BigDecimal totalAmount,
            BigDecimal totalBasis, BigDecimal basis, int days, BigDecimal amount, BigDecimal laborCost,
            StatementCalculator.HeatingDetails heating, String positionNameDe, String positionNameEn,
            Integer positionOrder, BigDecimal percent) {
    }

    // Runs

    PageResponse<Run> runs(Long propertyId, PageQuery query) {
        return runs(propertyId, null, null, query);
    }

    /** Runs by property, status and year of the period start; the search finds the property name. */
    PageResponse<Run> runs(Long propertyId, RunStatus status, Integer year, PageQuery query) {
        List<Condition> conditions = new ArrayList<>();
        if (propertyId != null) {
            conditions.add(UTILITY_STATEMENT_RUN.PROPERTY_ID.eq(propertyId));
        }
        if (status != null) {
            conditions.add(UTILITY_STATEMENT_RUN.STATUS.eq(status.name()));
        }
        if (year != null) {
            conditions.add(DSL.year(UTILITY_STATEMENT_RUN.PERIOD_FROM).eq(year));
        }
        String pattern = query.containsPattern();
        if (pattern != null) {
            conditions.add(DSL.exists(DSL.selectOne().from(PROPERTY).where(
                    PROPERTY.ID.eq(UTILITY_STATEMENT_RUN.PROPERTY_ID), PROPERTY.NAME.likeIgnoreCase(pattern, '\\'))));
        }
        Condition where = DSL.and(conditions);
        List<Run> items = selectRuns().where(where).orderBy(SORT.orderBy(query.sort()))
                .limit(query.size()).offset(query.offset()).fetch(this::toRun);
        return PageResponse.of(items, query, dsl.fetchCount(UTILITY_STATEMENT_RUN, where));
    }

    Optional<Run> run(long id) {
        return selectRuns().where(UTILITY_STATEMENT_RUN.ID.eq(id)).fetchOptional(this::toRun);
    }

    /** The run is locked against concurrent calculations. */
    Optional<Run> lockRun(long id) {
        dsl.selectFrom(UTILITY_STATEMENT_RUN).where(UTILITY_STATEMENT_RUN.ID.eq(id)).forUpdate().fetchOptional();
        return run(id);
    }

    long insertRun(long propertyId, LocalDate from, LocalDate to) {
        return dsl.insertInto(UTILITY_STATEMENT_RUN)
                .set(UTILITY_STATEMENT_RUN.PROPERTY_ID, propertyId)
                .set(UTILITY_STATEMENT_RUN.PERIOD_FROM, from)
                .set(UTILITY_STATEMENT_RUN.PERIOD_TO, to)
                // Requirement 147: choosing property and period was step 1; the flow continues at step 2.
                .set(UTILITY_STATEMENT_RUN.CURRENT_STEP, (short) 2)
                .returning(UTILITY_STATEMENT_RUN.ID).fetchSingle(UTILITY_STATEMENT_RUN.ID);
    }

    void markCalculated(long runId, Instant at, List<StoredWarning> warnings, HeatingCostCalculator.Steps heating) {
        dsl.update(UTILITY_STATEMENT_RUN)
                .set(UTILITY_STATEMENT_RUN.CALCULATED_AT, at.atOffset(ZoneOffset.UTC))
                .set(UTILITY_STATEMENT_RUN.WARNINGS, JSONB.jsonb(json.writeValueAsString(warnings)))
                .set(UTILITY_STATEMENT_RUN.HEATING, heating == null ? null
                        : JSONB.jsonb(json.writeValueAsString(heating)))
                .where(UTILITY_STATEMENT_RUN.ID.eq(runId)).execute();
    }

    boolean setStatus(long runId, int expectedVersion, RunStatus status) {
        return dsl.update(UTILITY_STATEMENT_RUN).set(UTILITY_STATEMENT_RUN.STATUS, status.name())
                .where(UTILITY_STATEMENT_RUN.ID.eq(runId), UTILITY_STATEMENT_RUN.VERSION.eq(expectedVersion))
                .execute() == 1;
    }

    boolean deleteRun(long runId, int expectedVersion) {
        return dsl.deleteFrom(UTILITY_STATEMENT_RUN)
                .where(UTILITY_STATEMENT_RUN.ID.eq(runId), UTILITY_STATEMENT_RUN.VERSION.eq(expectedVersion))
                .execute() == 1;
    }

    // Metering service

    List<ExternalShare> externalShares(long runId) {
        return dsl.selectFrom(EXTERNAL_COST_SHARE).where(EXTERNAL_COST_SHARE.RUN_ID.eq(runId))
                .orderBy(EXTERNAL_COST_SHARE.UNIT_ID, EXTERNAL_COST_SHARE.PERIOD_FROM, EXTERNAL_COST_SHARE.COST_TYPE_ID)
                .fetch(r -> new ExternalShare(r.getUnitId(), r.getLeaseId(), r.getPeriodFrom(), r.getPeriodTo(),
                        r.getCostTypeId(), r.getAmount(), r.getLaborCost()));
    }

    Map<Long, BigDecimal> externalTotals(long runId) {
        Map<Long, BigDecimal> totals = new HashMap<>();
        dsl.selectFrom(UTILITY_STATEMENT_EXTERNAL_TOTAL).where(UTILITY_STATEMENT_EXTERNAL_TOTAL.RUN_ID.eq(runId))
                .forEach(r -> totals.put(r.getCostTypeId(), r.getAmount()));
        return totals;
    }

    void replaceExternal(long runId, List<ExternalShare> shares, Map<Long, BigDecimal> totals) {
        dsl.deleteFrom(EXTERNAL_COST_SHARE).where(EXTERNAL_COST_SHARE.RUN_ID.eq(runId)).execute();
        dsl.deleteFrom(UTILITY_STATEMENT_EXTERNAL_TOTAL).where(UTILITY_STATEMENT_EXTERNAL_TOTAL.RUN_ID.eq(runId))
                .execute();
        for (ExternalShare s : shares) {
            dsl.insertInto(EXTERNAL_COST_SHARE)
                    .set(EXTERNAL_COST_SHARE.RUN_ID, runId)
                    .set(EXTERNAL_COST_SHARE.UNIT_ID, s.unitId())
                    .set(EXTERNAL_COST_SHARE.LEASE_ID, s.leaseId())
                    .set(EXTERNAL_COST_SHARE.PERIOD_FROM, s.periodFrom())
                    .set(EXTERNAL_COST_SHARE.PERIOD_TO, s.periodTo())
                    .set(EXTERNAL_COST_SHARE.COST_TYPE_ID, s.costTypeId())
                    .set(EXTERNAL_COST_SHARE.AMOUNT, s.amount())
                    .set(EXTERNAL_COST_SHARE.LABOR_COST, s.laborCost())
                    .execute();
        }
        totals.forEach((costTypeId, amount) -> dsl.insertInto(UTILITY_STATEMENT_EXTERNAL_TOTAL)
                .set(UTILITY_STATEMENT_EXTERNAL_TOTAL.RUN_ID, runId)
                .set(UTILITY_STATEMENT_EXTERNAL_TOTAL.COST_TYPE_ID, costTypeId)
                .set(UTILITY_STATEMENT_EXTERNAL_TOTAL.AMOUNT, amount)
                .execute());
    }

    // Statements

    List<StatementRow> statements(long runId) {
        return dsl.selectFrom(UTILITY_STATEMENT).where(UTILITY_STATEMENT.RUN_ID.eq(runId))
                .orderBy(UTILITY_STATEMENT.LEASE_ID.asc().nullsLast(), UTILITY_STATEMENT.STATEMENT_VERSION,
                        UTILITY_STATEMENT.ID)
                .fetch(StatementRepository::toStatement);
    }

    Optional<StatementRow> statement(long id) {
        return dsl.selectFrom(UTILITY_STATEMENT).where(UTILITY_STATEMENT.ID.eq(id))
                .fetchOptional(StatementRepository::toStatement);
    }

    List<LineRow> lines(long statementId) {
        return dsl.selectFrom(UTILITY_STATEMENT_LINE).where(UTILITY_STATEMENT_LINE.STATEMENT_ID.eq(statementId))
                .orderBy(UTILITY_STATEMENT_LINE.POSITION_ORDER.asc().nullsLast(), UTILITY_STATEMENT_LINE.ID)
                .fetch(r -> new LineRow(r.getId(), r.getCostTypeId(), AllocationKey.valueOf(r.getAllocationKey()),
                        r.getBuildingId(), r.getUnitId(), r.getTotalAmount(), r.getTotalBasis(), r.getBasis(),
                        r.getDays(), r.getAmount(), r.getLaborCost(), r.getHeating() == null ? null
                                : json.readValue(r.getHeating().data(), StatementCalculator.HeatingDetails.class),
                        r.getPositionNameDe(), r.getPositionNameEn(), r.getPositionOrder(),
                        r.getAllocationPercent()));
    }

    /** Replaces the statements of a draft run by the calculated ones. */
    void replaceStatements(long runId, List<StatementCalculator.Statement> statements,
            Map<Long, StatementPositionService.Placement> positions) {
        dsl.deleteFrom(UTILITY_STATEMENT).where(UTILITY_STATEMENT.RUN_ID.eq(runId)).execute();
        statements.forEach(s -> insertStatement(runId, s, 1, null, positions));
    }

    /**
     * Stores a calculated statement with its lines and their positions (snapshot, requirement 074); corrections get
     * the next version (decision 47).
     */
    long insertStatement(long runId, StatementCalculator.Statement s, int statementVersion, Long correctsId,
            Map<Long, StatementPositionService.Placement> positions) {
        long id = dsl.insertInto(UTILITY_STATEMENT)
                .set(UTILITY_STATEMENT.RUN_ID, runId)
                .set(UTILITY_STATEMENT.LEASE_ID, s.leaseId())
                .set(UTILITY_STATEMENT.PERIOD_FROM, s.from())
                .set(UTILITY_STATEMENT.PERIOD_TO, s.to())
                .set(UTILITY_STATEMENT.TOTAL_COSTS, s.totalCosts())
                .set(UTILITY_STATEMENT.TOTAL_PREPAYMENTS, s.prepayments())
                .set(UTILITY_STATEMENT.BALANCE, s.balance())
                .set(UTILITY_STATEMENT.LABOR_COST, s.laborCost())
                .set(UTILITY_STATEMENT.PROPOSED_PREPAYMENT, s.proposedPrepayment())
                .set(UTILITY_STATEMENT.BILLED, s.billed())
                .set(UTILITY_STATEMENT.STATEMENT_VERSION, statementVersion)
                .set(UTILITY_STATEMENT.CORRECTS_STATEMENT_ID, correctsId)
                .returning(UTILITY_STATEMENT.ID).fetchSingle(UTILITY_STATEMENT.ID);
        for (StatementCalculator.Line l : s.lines()) {
            StatementPositionService.Placement position = placement(positions, l);
            dsl.insertInto(UTILITY_STATEMENT_LINE)
                    .set(UTILITY_STATEMENT_LINE.STATEMENT_ID, id)
                    .set(UTILITY_STATEMENT_LINE.COST_TYPE_ID, l.costTypeId())
                    .set(UTILITY_STATEMENT_LINE.ALLOCATION_KEY, l.key().name())
                    .set(UTILITY_STATEMENT_LINE.BUILDING_ID, l.buildingId())
                    .set(UTILITY_STATEMENT_LINE.UNIT_ID, l.unitId())
                    .set(UTILITY_STATEMENT_LINE.TOTAL_AMOUNT, l.totalAmount())
                    .set(UTILITY_STATEMENT_LINE.TOTAL_BASIS, l.totalBasis())
                    .set(UTILITY_STATEMENT_LINE.BASIS, l.basis())
                    .set(UTILITY_STATEMENT_LINE.DAYS, Math.toIntExact(l.days()))
                    .set(UTILITY_STATEMENT_LINE.AMOUNT, l.amount())
                    .set(UTILITY_STATEMENT_LINE.LABOR_COST, l.laborCost())
                    .set(UTILITY_STATEMENT_LINE.HEATING, l.heating() == null ? null
                            : JSONB.jsonb(json.writeValueAsString(l.heating())))
                    .set(UTILITY_STATEMENT_LINE.POSITION_NAME_DE, position.nameDe())
                    .set(UTILITY_STATEMENT_LINE.POSITION_NAME_EN, position.nameEn())
                    .set(UTILITY_STATEMENT_LINE.POSITION_ORDER, position.order())
                    .set(UTILITY_STATEMENT_LINE.ALLOCATION_PERCENT, l.percent())
                    .execute();
        }
        return id;
    }

    /** The line's position; a cost type the positions do not know (none in tests) goes last under its own name. */
    private StatementPositionService.Placement placement(Map<Long, StatementPositionService.Placement> positions,
            StatementCalculator.Line line) {
        StatementPositionService.Placement placement = positions.get(line.costTypeId());
        if (placement != null) {
            return placement;
        }
        String name = dsl.select(COST_TYPE.NAME).from(COST_TYPE).where(COST_TYPE.ID.eq(line.costTypeId()))
                .fetchOptional(COST_TYPE.NAME).orElse("");
        return new StatementPositionService.Placement(name, name, Integer.MAX_VALUE);
    }

    /** Locks the statement against concurrent sending or correcting. */
    void lockStatement(long id) {
        dsl.selectFrom(UTILITY_STATEMENT).where(UTILITY_STATEMENT.ID.eq(id)).forUpdate().fetchOptional();
    }

    void setDocument(long statementId, long documentId) {
        dsl.update(UTILITY_STATEMENT).set(UTILITY_STATEMENT.DOCUMENT_ID, documentId)
                .where(UTILITY_STATEMENT.ID.eq(statementId)).execute();
    }

    boolean markSent(long statementId, int expectedVersion, LocalDate sentDate, Long chargeId,
            boolean deadlineMissed) {
        return dsl.update(UTILITY_STATEMENT)
                .set(UTILITY_STATEMENT.STATUS, "SENT")
                .set(UTILITY_STATEMENT.SENT_DATE, sentDate)
                .set(UTILITY_STATEMENT.BALANCE_CHARGE_ID, chargeId)
                .set(UTILITY_STATEMENT.DEADLINE_MISSED, deadlineMissed)
                .where(UTILITY_STATEMENT.ID.eq(statementId), UTILITY_STATEMENT.VERSION.eq(expectedVersion))
                .execute() == 1;
    }

    /** The letter went by post as well, e.g. because its email was not delivered (requirement 209). */
    boolean markPosted(long statementId, int expectedVersion, LocalDate postedDate) {
        return dsl.update(UTILITY_STATEMENT).set(UTILITY_STATEMENT.POSTED_DATE, postedDate)
                .where(UTILITY_STATEMENT.ID.eq(statementId), UTILITY_STATEMENT.VERSION.eq(expectedVersion))
                .execute() == 1;
    }

    void markCorrected(long statementId) {
        dsl.update(UTILITY_STATEMENT).set(UTILITY_STATEMENT.STATUS, "CORRECTED")
                .where(UTILITY_STATEMENT.ID.eq(statementId)).execute();
    }

    /** A newer, not yet sent version of the statement. */
    boolean hasOpenCorrection(long statementId) {
        return dsl.fetchExists(UTILITY_STATEMENT, UTILITY_STATEMENT.CORRECTS_STATEMENT_ID.eq(statementId),
                UTILITY_STATEMENT.STATUS.eq("DRAFT"));
    }

    /** The letter data that does not belong to the statement: lease, property address, organization. */
    record LetterContext(String usage, LocalDate leaseEnd, String street, String houseNumber, String zipCode,
            String city, String organization) {
    }

    Optional<LetterContext> letterContext(long leaseId) {
        return dsl.select(LEASE.USAGE, LEASE.END_DATE, PROPERTY.STREET, PROPERTY.HOUSE_NUMBER, PROPERTY.ZIP_CODE,
                        PROPERTY.CITY, ORGANIZATION.NAME)
                .from(LEASE).join(PROPERTY).on(PROPERTY.ID.eq(LEASE.PROPERTY_ID))
                .crossJoin(ORGANIZATION)
                .where(LEASE.ID.eq(leaseId))
                .fetchOptional(r -> new LetterContext(r.value1(), r.value2(), r.value3(), r.value4(), r.value5(),
                        r.value6(), r.value7()));
    }

    /**
     * The statement of the lease in the final run of the property that starts one year before {@code periodFrom}
     * (the previous year of the letter, requirement 075): the latest version.
     */
    Optional<StatementRow> previousYear(long leaseId, long propertyId, LocalDate periodFrom) {
        return dsl.select(UTILITY_STATEMENT.fields()).from(UTILITY_STATEMENT)
                .join(UTILITY_STATEMENT_RUN).on(UTILITY_STATEMENT_RUN.ID.eq(UTILITY_STATEMENT.RUN_ID))
                .where(UTILITY_STATEMENT.LEASE_ID.eq(leaseId), UTILITY_STATEMENT_RUN.PROPERTY_ID.eq(propertyId),
                        UTILITY_STATEMENT_RUN.STATUS.eq(RunStatus.FINAL.name()),
                        UTILITY_STATEMENT_RUN.PERIOD_FROM.eq(periodFrom.minusYears(1)))
                .orderBy(UTILITY_STATEMENT.STATEMENT_VERSION.desc(), UTILITY_STATEMENT.ID.desc()).limit(1)
                .fetchOptional(r -> toStatement(r.into(UTILITY_STATEMENT)));
    }

    /** Whether a tenant of the lease has an active portal account (the letter then names the portal). */
    boolean tenantsHavePortal(long leaseId) {
        return dsl.fetchExists(DSL.selectOne().from(PORTAL_ACCOUNT).join(LEASE_PARTY)
                .on(LEASE_PARTY.CONTACT_ID.eq(PORTAL_ACCOUNT.CONTACT_ID))
                .where(LEASE_PARTY.LEASE_ID.eq(leaseId), PORTAL_ACCOUNT.STATUS.eq("ACTIVE")));
    }

    /** Who answers questions about a statement: the responsible person of the property and the reply address. */
    record LetterContact(String name, String email, String organizationEmail) {
    }

    LetterContact contact(long propertyId) {
        var user = dsl.select(APP_USER.DISPLAY_NAME, APP_USER.EMAIL).from(PROPERTY).join(APP_USER)
                .on(APP_USER.ID.eq(PROPERTY.RESPONSIBLE_USER_ID)).where(PROPERTY.ID.eq(propertyId)).fetchOptional();
        String reply = dsl.select(ORGANIZATION.REPLY_TO_EMAIL).from(ORGANIZATION).fetchOptional(ORGANIZATION.REPLY_TO_EMAIL)
                .orElse(null);
        return new LetterContact(user.map(Record2::value1).orElse(null), user.map(Record2::value2).orElse(null), reply);
    }

    // Deadlines

    /** A property with leases that need statements, and its latest run. */
    /** {@code notPosted}: the sent statements not posted as well; their email may have failed (requirement 209). */
    record DeadlineRow(long propertyId, String propertyName, Long runId, LocalDate runFrom, LocalDate runTo,
            String runStatus, int billed, int sent, List<Long> notPosted) {
    }

    List<DeadlineRow> deadlineRows() {
        var latest = UTILITY_STATEMENT_RUN.as("latest_run");
        Field<Long> latestRun = DSL.field(DSL.select(latest.ID).from(latest)
                .where(latest.PROPERTY_ID.eq(PROPERTY.ID)).orderBy(latest.PERIOD_FROM.desc()).limit(1));
        return dsl.select(PROPERTY.ID, PROPERTY.NAME, latestRun).from(PROPERTY)
                .where(PROPERTY.ARCHIVED_AT.isNull(), DSL.exists(DSL.selectOne().from(LEASE)
                        .where(LEASE.PROPERTY_ID.eq(PROPERTY.ID), LEASE.ACTIVATED_AT.isNotNull())))
                .orderBy(DSL.lower(PROPERTY.NAME), PROPERTY.ID)
                .fetch(r -> {
                    Long runId = r.value3();
                    if (runId == null) {
                        return new DeadlineRow(r.value1(), r.value2(), null, null, null, null, 0, 0, List.of());
                    }
                    var run = dsl.selectFrom(UTILITY_STATEMENT_RUN).where(UTILITY_STATEMENT_RUN.ID.eq(runId))
                            .fetchSingle();
                    int billed = dsl.fetchCount(UTILITY_STATEMENT, UTILITY_STATEMENT.RUN_ID.eq(runId),
                            UTILITY_STATEMENT.BILLED.isTrue(), UTILITY_STATEMENT.LEASE_ID.isNotNull(),
                            UTILITY_STATEMENT.CORRECTS_STATEMENT_ID.isNull());
                    var sent = dsl.select(UTILITY_STATEMENT.ID, UTILITY_STATEMENT.POSTED_DATE).from(UTILITY_STATEMENT)
                            .where(UTILITY_STATEMENT.RUN_ID.eq(runId), UTILITY_STATEMENT.BILLED.isTrue(),
                                    UTILITY_STATEMENT.LEASE_ID.isNotNull(),
                                    UTILITY_STATEMENT.CORRECTS_STATEMENT_ID.isNull(),
                                    UTILITY_STATEMENT.STATUS.ne("DRAFT"))
                            .fetch();
                    return new DeadlineRow(r.value1(), r.value2(), runId, run.getPeriodFrom(), run.getPeriodTo(),
                            run.getStatus(), billed, sent.size(),
                            sent.stream().filter(s -> s.value2() == null).map(Record2::value1).toList());
                });
    }

    boolean setAcceptedPrepayment(long statementId, int expectedVersion, BigDecimal amount) {
        return dsl.update(UTILITY_STATEMENT).set(UTILITY_STATEMENT.ACCEPTED_PREPAYMENT, amount)
                .where(UTILITY_STATEMENT.ID.eq(statementId), UTILITY_STATEMENT.VERSION.eq(expectedVersion))
                .execute() == 1;
    }

    // Input of the calculation

    /** Properties not archived with an activated lease in the period and no run starting with the period. */
    List<Long> propertiesWithoutRun(LocalDate from, LocalDate to) {
        return dsl.select(PROPERTY.ID).from(PROPERTY)
                .where(PROPERTY.ARCHIVED_AT.isNull(),
                        DSL.exists(DSL.selectOne().from(LEASE).where(LEASE.PROPERTY_ID.eq(PROPERTY.ID),
                                LEASE.ACTIVATED_AT.isNotNull(), LEASE.START_DATE.le(to),
                                LEASE.END_DATE.isNull().or(LEASE.END_DATE.ge(from)))),
                        DSL.notExists(DSL.selectOne().from(UTILITY_STATEMENT_RUN).where(
                                UTILITY_STATEMENT_RUN.PROPERTY_ID.eq(PROPERTY.ID),
                                UTILITY_STATEMENT_RUN.PERIOD_FROM.eq(from))))
                .orderBy(DSL.lower(PROPERTY.NAME), PROPERTY.ID).fetch(PROPERTY.ID);
    }

    boolean runExists(long propertyId, LocalDate from) {
        return dsl.fetchExists(UTILITY_STATEMENT_RUN, UTILITY_STATEMENT_RUN.PROPERTY_ID.eq(propertyId),
                UTILITY_STATEMENT_RUN.PERIOD_FROM.eq(from));
    }

    Map<Long, String> propertyNames(List<Long> ids) {
        return dsl.select(PROPERTY.ID, PROPERTY.NAME).from(PROPERTY).where(PROPERTY.ID.in(ids))
                .fetchMap(PROPERTY.ID, PROPERTY.NAME);
    }

    /** Empty if the property does not exist; otherwise whether it is archived. */
    Optional<Boolean> propertyArchived(long propertyId) {
        return dsl.select(PROPERTY.ARCHIVED_AT).from(PROPERTY).where(PROPERTY.ID.eq(propertyId))
                .fetchOptional(r -> r.value1() != null);
    }

    List<UnitData> units(long propertyId) {
        return dsl.select(UNIT.ID, UNIT.NAME, UNIT.TYPE, UNIT.BUILDING_ID, UNIT.AREA_SQM).from(UNIT)
                .join(BUILDING).on(BUILDING.ID.eq(UNIT.BUILDING_ID))
                .where(BUILDING.PROPERTY_ID.eq(propertyId))
                .orderBy(DSL.lower(UNIT.NAME), UNIT.ID)
                .fetch(r -> new UnitData(r.value1(), r.value2(), r.value3(), r.value4(), r.value5()));
    }

    Map<Long, String> buildingNames(long propertyId) {
        Map<Long, String> names = new HashMap<>();
        dsl.select(BUILDING.ID, BUILDING.NAME).from(BUILDING).where(BUILDING.PROPERTY_ID.eq(propertyId))
                .forEach(r -> names.put(r.value1(), r.value2()));
        return names;
    }

    static UnitKind kind(String unitType) {
        return switch (unitType) {
            case "APARTMENT" -> UnitKind.RESIDENTIAL;
            case "COMMERCIAL" -> UnitKind.COMMERCIAL;
            default -> UnitKind.OTHER;
        };
    }

    Map<Long, List<DatedValue>> coOwnershipShares(long propertyId) {
        Map<Long, List<DatedValue>> values = new HashMap<>();
        dsl.select(UNIT_ALLOCATION_VALUE.UNIT_ID, UNIT_ALLOCATION_VALUE.VALID_FROM, UNIT_ALLOCATION_VALUE.VALID_TO,
                        UNIT_ALLOCATION_VALUE.VALUE)
                .from(UNIT_ALLOCATION_VALUE).join(UNIT).on(UNIT.ID.eq(UNIT_ALLOCATION_VALUE.UNIT_ID))
                .join(BUILDING).on(BUILDING.ID.eq(UNIT.BUILDING_ID))
                .where(BUILDING.PROPERTY_ID.eq(propertyId),
                        UNIT_ALLOCATION_VALUE.ALLOCATION_KEY.eq(AllocationKey.CO_OWNERSHIP_SHARE.name()))
                .forEach(r -> values.computeIfAbsent(r.value1(), k -> new ArrayList<>())
                        .add(new DatedValue(r.value2(), r.value3(), r.value4())));
        return values;
    }

    /** Activated leases of the property overlapping the period, with units, persons and prepayment charges. */
    List<LeaseData> leases(long propertyId, LocalDate from, LocalDate to) {
        List<LeaseData> leases = new ArrayList<>();
        dsl.select(LEASE.ID, LEASE.REFERENCE, LEASE.START_DATE, LEASE.END_DATE).from(LEASE)
                .where(LEASE.PROPERTY_ID.eq(propertyId), LEASE.ACTIVATED_AT.isNotNull(), LEASE.START_DATE.le(to),
                        DSL.or(LEASE.END_DATE.isNull(), LEASE.END_DATE.ge(from)))
                .orderBy(LEASE.START_DATE, LEASE.ID)
                .forEach(r -> {
                    long id = r.value1();
                    List<Long> units = dsl.select(LEASE_UNIT.UNIT_ID).from(LEASE_UNIT)
                            .where(LEASE_UNIT.LEASE_ID.eq(id)).orderBy(LEASE_UNIT.UNIT_ID).fetch(LEASE_UNIT.UNIT_ID);
                    List<PersonsFrom> persons = dsl.select(OCCUPANCY_PERIOD.VALID_FROM,
                                    OCCUPANCY_PERIOD.NUMBER_OF_PERSONS)
                            .from(OCCUPANCY_PERIOD).where(OCCUPANCY_PERIOD.LEASE_ID.eq(id))
                            .fetch(p -> new PersonsFrom(p.value1(), p.value2()));
                    boolean hasPrepayments = dsl.fetchExists(DSL.selectOne().from(RENT_COMPONENT)
                            .join(RENT_TERM).on(RENT_TERM.ID.eq(RENT_COMPONENT.RENT_TERM_ID))
                            .where(RENT_TERM.LEASE_ID.eq(id), RENT_COMPONENT.TYPE.in(PREPAYMENTS)));
                    BigDecimal prepayments = dsl.select(DSL.coalesce(DSL.sum(CHARGE.AMOUNT), BigDecimal.ZERO))
                            .from(CHARGE)
                            .where(CHARGE.LEASE_ID.eq(id), CHARGE.TYPE.eq(ChargeType.RENT.name()),
                                    CHARGE.RENT_COMPONENT_TYPE.in(PREPAYMENTS), CHARGE.PERIOD_FROM.between(from, to))
                            .fetchSingle().value1();
                    leases.add(new LeaseData(id, r.value2(), r.value3(), r.value4(), units, persons, hasPrepayments,
                            prepayments, false));
                });
        return leases;
    }

    /** Months and lines with a prepayment charge of the lease whose period starts between the two days. */
    Set<TargetCharge.Key> prepaymentChargeKeys(long leaseId, LocalDate from, LocalDate to) {
        return dsl.select(CHARGE.RENT_COMPONENT_TYPE, CHARGE.PERIOD_FROM).from(CHARGE)
                .where(CHARGE.LEASE_ID.eq(leaseId), CHARGE.TYPE.eq(ChargeType.RENT.name()),
                        CHARGE.RENT_COMPONENT_TYPE.in(PREPAYMENTS), CHARGE.PERIOD_FROM.between(from, to))
                .fetch(r -> new TargetCharge.Key(ChargeType.RENT, RentComponentType.valueOf(r.value1()),
                        YearMonth.from(r.value2())))
                .stream().collect(Collectors.toSet());
    }

    /**
     * Recorded bills of the property whose service period (or invoice date) overlaps the period; only cost types of
     * the groups that can be passed on to tenants (requirement 067).
     */
    List<BillData> bills(long propertyId, LocalDate from, LocalDate to) {
        return dsl.selectFrom(BILL)
                .where(BILL.PROPERTY_ID.eq(propertyId), BILL.STATUS.eq(BillStatus.RECORDED.name()),
                        BILL.COST_TYPE_ID.in(DSL.select(COST_TYPE.ID).from(COST_TYPE).where(COST_TYPE.EXPENSE_GROUP
                                .in(ExpenseGroup.OPERATING.name(), ExpenseGroup.HEATING.name()))),
                        DSL.or(DSL.and(BILL.SERVICE_PERIOD_FROM.isNotNull(), BILL.SERVICE_PERIOD_FROM.le(to),
                                        BILL.SERVICE_PERIOD_TO.ge(from)),
                                DSL.and(BILL.SERVICE_PERIOD_FROM.isNull(), BILL.INVOICE_DATE.between(from, to))))
                .orderBy(BILL.COST_TYPE_ID, BILL.ID)
                .fetch(StatementRepository::toBill);
    }

    /** Bills with an apportionable amount in the period, for the duplicate check (requirement 076). */
    List<StatementPlausibility.BillFact> billFacts(long propertyId, LocalDate from, LocalDate to) {
        return dsl.selectFrom(BILL)
                .where(BILL.PROPERTY_ID.eq(propertyId), BILL.STATUS.eq(BillStatus.RECORDED.name()),
                        BILL.APPORTIONABLE_AMOUNT.gt(BigDecimal.ZERO),
                        DSL.or(DSL.and(BILL.SERVICE_PERIOD_FROM.isNotNull(), BILL.SERVICE_PERIOD_FROM.le(to),
                                        BILL.SERVICE_PERIOD_TO.ge(from)),
                                DSL.and(BILL.SERVICE_PERIOD_FROM.isNull(), BILL.INVOICE_DATE.between(from, to))))
                .orderBy(BILL.INVOICE_DATE, BILL.ID)
                .fetch(r -> new StatementPlausibility.BillFact(r.getId(), r.getCostTypeId(), r.getVendorContactId(),
                        r.getInvoiceNumber(), r.getInvoiceDate(), r.getGrossAmount()));
    }

    /**
     * The final run of the property whose period ends twelve months (± 31 days) before {@code periodTo}, the latest
     * one (the previous year of the checks, requirement 076).
     */
    Optional<Run> previousRun(long propertyId, LocalDate periodTo) {
        LocalDate year = periodTo.minusYears(1);
        return selectRuns().where(UTILITY_STATEMENT_RUN.PROPERTY_ID.eq(propertyId),
                        UTILITY_STATEMENT_RUN.STATUS.eq(RunStatus.FINAL.name()),
                        UTILITY_STATEMENT_RUN.PERIOD_TO.between(year.minusDays(31), year.plusDays(31)))
                .orderBy(UTILITY_STATEMENT_RUN.PERIOD_TO.desc(), UTILITY_STATEMENT_RUN.ID.desc()).limit(1)
                .fetchOptional(this::toRun);
    }

    // Plausibility settings and acknowledgements (requirement 076)

    Optional<StatementPlausibility.Settings> checkSettings() {
        return dsl.selectFrom(STATEMENT_CHECK_SETTINGS).fetchOptional(r -> new StatementPlausibility.Settings(
                r.getCostChangePercent(), r.getLeaseChangePercent(), r.getCoverageLowPercent(),
                r.getCoverageHighPercent(), r.getConsumptionHigh(), r.getConsumptionLow(), r.getDuplicateDays(),
                r.getMarkChangePercent(), r.getCostChangeEnabled(), r.getCostMissingEnabled(),
                r.getDuplicateEnabled(), r.getLeaseChangeEnabled(), r.getCoverageEnabled(),
                r.getConsumptionEnabled(), r.getPersonsEnabled()));
    }

    void saveCheckSettings(StatementPlausibility.Settings s) {
        var record = dsl.newRecord(STATEMENT_CHECK_SETTINGS);
        record.setCostChangePercent(s.costChangePercent());
        record.setLeaseChangePercent(s.leaseChangePercent());
        record.setCoverageLowPercent(s.coverageLowPercent());
        record.setCoverageHighPercent(s.coverageHighPercent());
        record.setConsumptionHigh(s.consumptionHigh());
        record.setConsumptionLow(s.consumptionLow());
        record.setDuplicateDays(s.duplicateDays());
        record.setMarkChangePercent(s.markChangePercent());
        record.setCostChangeEnabled(s.costChange());
        record.setCostMissingEnabled(s.costMissing());
        record.setDuplicateEnabled(s.duplicates());
        record.setLeaseChangeEnabled(s.leaseChange());
        record.setCoverageEnabled(s.coverage());
        record.setConsumptionEnabled(s.consumption());
        record.setPersonsEnabled(s.persons());
        dsl.insertInto(STATEMENT_CHECK_SETTINGS).set(record).onConflict(STATEMENT_CHECK_SETTINGS.TENANT_ID)
                .doUpdate().set(record).execute();
    }

    /** A warning marked as checked: note, who and when. */
    record CheckAck(String subject, String note, String by, Instant at) {
    }

    List<CheckAck> acks(long runId) {
        return dsl.select(UTILITY_STATEMENT_CHECK_ACK.SUBJECT, UTILITY_STATEMENT_CHECK_ACK.NOTE,
                        APP_USER.DISPLAY_NAME, UTILITY_STATEMENT_CHECK_ACK.UPDATED_AT)
                .from(UTILITY_STATEMENT_CHECK_ACK).leftJoin(APP_USER)
                .on(APP_USER.ID.eq(UTILITY_STATEMENT_CHECK_ACK.UPDATED_BY))
                .where(UTILITY_STATEMENT_CHECK_ACK.RUN_ID.eq(runId))
                .fetch(r -> new CheckAck(r.value1(), r.value2(), r.value3(), r.value4().toInstant()));
    }

    void acknowledge(long runId, String subject, String note) {
        dsl.insertInto(UTILITY_STATEMENT_CHECK_ACK).set(UTILITY_STATEMENT_CHECK_ACK.RUN_ID, runId)
                .set(UTILITY_STATEMENT_CHECK_ACK.SUBJECT, subject).set(UTILITY_STATEMENT_CHECK_ACK.NOTE, note)
                .onConflict(UTILITY_STATEMENT_CHECK_ACK.RUN_ID, UTILITY_STATEMENT_CHECK_ACK.SUBJECT).doUpdate()
                .set(UTILITY_STATEMENT_CHECK_ACK.NOTE, note).execute();
    }

    boolean unacknowledge(long runId, String subject) {
        return dsl.deleteFrom(UTILITY_STATEMENT_CHECK_ACK).where(UTILITY_STATEMENT_CHECK_ACK.RUN_ID.eq(runId),
                UTILITY_STATEMENT_CHECK_ACK.SUBJECT.eq(subject)).execute() == 1;
    }

    /** Fuel purchases (bills with a quantity) of the cost types up to the day, for the stock valuation. */
    List<BillData> fuelPurchases(long propertyId, java.util.Collection<Long> costTypeIds, LocalDate until) {
        return dsl.selectFrom(BILL)
                .where(BILL.PROPERTY_ID.eq(propertyId), BILL.STATUS.eq(BillStatus.RECORDED.name()),
                        BILL.COST_TYPE_ID.in(costTypeIds), BILL.FUEL_QUANTITY.isNotNull(),
                        DSL.coalesce(BILL.SERVICE_PERIOD_FROM, BILL.INVOICE_DATE).le(until))
                .orderBy(BILL.INVOICE_DATE, BILL.ID)
                .fetch(StatementRepository::toBill);
    }

    private static BillData toBill(org.opentenancy.jooq.tables.records.BillRecord r) {
        return new BillData(r.getCostTypeId(), r.getBuildingId(), r.getUnitId(), r.getInvoiceDate(),
                r.getServicePeriodFrom(), r.getServicePeriodTo(), r.getApportionableAmount(), r.getLaborCost(),
                r.getFuelQuantity(), r.getFuelEnergyKwh(), r.getCo2Kg(), r.getCo2Costs());
    }

    /** Heated area of the units of the property (requirement 028); units without one use their area. */
    Map<Long, BigDecimal> heatedAreas(long propertyId) {
        Map<Long, BigDecimal> areas = new HashMap<>();
        dsl.select(UNIT.ID, DSL.coalesce(UNIT.HEATED_AREA_SQM, UNIT.AREA_SQM)).from(UNIT)
                .join(BUILDING).on(BUILDING.ID.eq(UNIT.BUILDING_ID))
                .where(BUILDING.PROPERTY_ID.eq(propertyId))
                .forEach(r -> areas.put(r.value1(), r.value2()));
        return areas;
    }

    private org.jooq.SelectOnConditionStep<Record> selectRuns() {
        return dsl.select(UTILITY_STATEMENT_RUN.fields()).select(PROPERTY.NAME, STATEMENT_COUNT)
                .from(UTILITY_STATEMENT_RUN)
                .join(PROPERTY).on(PROPERTY.ID.eq(UTILITY_STATEMENT_RUN.PROPERTY_ID));
    }

    private Run toRun(Record r) {
        JSONB warnings = r.get(UTILITY_STATEMENT_RUN.WARNINGS);
        List<StoredWarning> list = warnings == null ? List.of()
                : json.readValue(warnings.data(), new TypeReference<List<StoredWarning>>() {
                });
        return new Run(r.get(UTILITY_STATEMENT_RUN.ID), r.get(UTILITY_STATEMENT_RUN.PROPERTY_ID), r.get(PROPERTY.NAME),
                r.get(UTILITY_STATEMENT_RUN.PERIOD_FROM), r.get(UTILITY_STATEMENT_RUN.PERIOD_TO),
                RunStatus.valueOf(r.get(UTILITY_STATEMENT_RUN.STATUS)),
                r.get(UTILITY_STATEMENT_RUN.CALCULATED_AT) == null ? null
                        : r.get(UTILITY_STATEMENT_RUN.CALCULATED_AT).toInstant(),
                list, r.get(STATEMENT_COUNT), r.get(UTILITY_STATEMENT_RUN.VERSION),
                r.get(UTILITY_STATEMENT_RUN.HEATING) == null ? null
                        : json.readValue(r.get(UTILITY_STATEMENT_RUN.HEATING).data(),
                                HeatingCostCalculator.Steps.class),
                r.get(UTILITY_STATEMENT_RUN.CURRENT_STEP));
    }

    /** Remembers the furthest step of the flow (requirement 147); never goes back. */
    void advanceStep(long runId, int step) {
        dsl.update(UTILITY_STATEMENT_RUN).set(UTILITY_STATEMENT_RUN.CURRENT_STEP, (short) step)
                .where(UTILITY_STATEMENT_RUN.ID.eq(runId), UTILITY_STATEMENT_RUN.CURRENT_STEP.lt((short) step))
                .execute();
    }

    private static StatementRow toStatement(org.opentenancy.jooq.tables.records.UtilityStatementRecord r) {
        return new StatementRow(r.getId(), r.getRunId(), r.getLeaseId(), r.getPeriodFrom(), r.getPeriodTo(),
                r.getTotalCosts(), r.getTotalPrepayments(), r.getBalance(), r.getLaborCost(),
                r.getProposedPrepayment(), r.getAcceptedPrepayment(), r.getBilled(), r.getStatus(),
                r.getStatementVersion(), r.getSentDate(), r.getDocumentId(), r.getBalanceChargeId(),
                r.getDeadlineMissed(), r.getCorrectsStatementId(), r.getVersion(), r.getPostedDate());
    }

    /** A running service contract of a cost type without a bill in the period (requirement 174, decision 476). */
    record ContractWithoutBill(long contractId, String subject, String vendorName, long costTypeId) {

        @Override
        public String toString() {
            return "ContractWithoutBill[contractId=" + contractId + ", redacted]";
        }
    }

    /**
     * Contracts of the property with a cost type that overlap the period and have neither a linked bill nor a bill of
     * their vendor and cost type whose service period (or invoice date) overlaps it.
     */
    List<ContractWithoutBill> contractsWithoutBill(long propertyId, LocalDate from, LocalDate to) {
        var overlaps = DSL.or(
                DSL.and(BILL.SERVICE_PERIOD_FROM.isNotNull(), BILL.SERVICE_PERIOD_FROM.le(to),
                        BILL.SERVICE_PERIOD_TO.ge(from)),
                DSL.and(BILL.SERVICE_PERIOD_FROM.isNull(), BILL.INVOICE_DATE.between(from, to)));
        return dsl.select(SERVICE_CONTRACT.ID, SERVICE_CONTRACT.SUBJECT, CONTACT.DISPLAY_NAME,
                        SERVICE_CONTRACT.COST_TYPE_ID)
                .from(SERVICE_CONTRACT).join(CONTACT).on(CONTACT.ID.eq(SERVICE_CONTRACT.CONTACT_ID))
                .where(SERVICE_CONTRACT.PROPERTY_ID.eq(propertyId), SERVICE_CONTRACT.COST_TYPE_ID.isNotNull(),
                        SERVICE_CONTRACT.START_DATE.le(to),
                        SERVICE_CONTRACT.END_DATE.isNull().or(SERVICE_CONTRACT.END_DATE.ge(from)),
                        DSL.notExists(DSL.selectOne().from(BILL).where(BILL.PROPERTY_ID.eq(propertyId),
                                BILL.STATUS.eq("RECORDED"), overlaps,
                                BILL.SERVICE_CONTRACT_ID.eq(SERVICE_CONTRACT.ID).or(
                                        BILL.VENDOR_CONTACT_ID.eq(SERVICE_CONTRACT.CONTACT_ID)
                                                .and(BILL.COST_TYPE_ID.eq(SERVICE_CONTRACT.COST_TYPE_ID))))))
                .orderBy(SERVICE_CONTRACT.SUBJECT, SERVICE_CONTRACT.ID)
                .fetch(r -> new ContractWithoutBill(r.value1(), r.value2(), r.value3(), r.value4()));
    }
}
