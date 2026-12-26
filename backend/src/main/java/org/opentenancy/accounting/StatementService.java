package org.opentenancy.accounting;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.opentenancy.accounting.CostTypeRepository.CostType;
import org.opentenancy.accounting.CostTypeRepository.Rule;
import org.opentenancy.accounting.StatementCalculator.CostInput;
import org.opentenancy.accounting.StatementCalculator.ExternalShareInput;
import org.opentenancy.accounting.StatementCalculator.Input;
import org.opentenancy.accounting.StatementCalculator.LeaseInput;
import org.opentenancy.accounting.StatementCalculator.UnitInput;
import org.opentenancy.accounting.StatementRepository.BillData;
import org.opentenancy.accounting.StatementRepository.ExternalShare;
import org.opentenancy.accounting.StatementRepository.LeaseData;
import org.opentenancy.accounting.StatementRepository.LineRow;
import org.opentenancy.accounting.StatementRepository.Run;
import org.opentenancy.accounting.StatementRepository.RunStatus;
import org.opentenancy.accounting.StatementRepository.StatementRow;
import org.opentenancy.accounting.StatementRepository.StoredWarning;
import org.opentenancy.accounting.StatementRepository.UnitData;
import org.opentenancy.jurisdiction.Jurisdictions;
import org.opentenancy.property.Consumption;
import org.opentenancy.property.MeterConsumptionQuery;
import org.opentenancy.property.MeterType;
import org.opentenancy.shared.api.ConcurrentModificationException;
import org.opentenancy.shared.api.ConflictException;
import org.opentenancy.shared.api.FieldValidationException;
import org.opentenancy.shared.api.PageQuery;
import org.opentenancy.shared.api.PageResponse;
import org.opentenancy.shared.api.ProblemCodes;
import org.opentenancy.shared.process.ProcessSignal;
import org.opentenancy.tenancy.LeaseBillingQuery;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** Utility statement runs: metering service amounts, calculation, finalizing (requirements 014, 015). */
@Service
@Transactional
class StatementService {

    /** A service contract without a bill in the period (requirement 174). */
    static final String CONTRACT_WITHOUT_BILL = "CONTRACT_WITHOUT_BILL";

    /** Warning of the run: the entered amounts differ from the total of the metering service (requirement 014). */
    static final String EXTERNAL_TOTAL_DIFFERENCE = "EXTERNAL_TOTAL_DIFFERENCE";

    /** kWh per litre of heating oil and per kilogram of pellets if the setup states none (§ 9 split). */
    private static final BigDecimal OIL_KWH_PER_LITRE = BigDecimal.TEN;
    private static final BigDecimal PELLETS_KWH_PER_KG = new BigDecimal("4.8");

    private final StatementRepository statements;
    private final CostTypeRepository costTypes;
    private final HeatingRepository heating;
    private final MeterConsumptionQuery meters;
    private final ChargeRepository charges;
    private final LeaseBillingQuery leaseBilling;
    private final ApplicationEventPublisher events;
    private final Jurisdictions jurisdictions;
    private final StatementPositionService positions;
    private final Clock clock;

    @SuppressWarnings("java:S107") // The calculation reads all of these.
    StatementService(StatementRepository statements, CostTypeRepository costTypes, HeatingRepository heating,
            MeterConsumptionQuery meters, ChargeRepository charges, LeaseBillingQuery leaseBilling,
            ApplicationEventPublisher events, Jurisdictions jurisdictions, StatementPositionService positions,
            Clock clock) {
        this.statements = statements;
        this.costTypes = costTypes;
        this.heating = heating;
        this.meters = meters;
        this.charges = charges;
        this.leaseBilling = leaseBilling;
        this.events = events;
        this.jurisdictions = jurisdictions;
        this.positions = positions;
        this.clock = clock;
    }

    /** Costs of a cost type and bill scope in the period, with the key that applies (the "costs" tab). */
    record CostSummary(long costTypeId, String costTypeName, AllocationKey key, UnitScope scope, Long buildingId,
            Long unitId, BigDecimal amount, BigDecimal laborCost, int bills) {
    }

    /** A unit with an occupant (lease, or null for vacancy) in a part of the period. */
    record Occupancy(long unitId, String unitName, Long leaseId, String leaseReference, LocalDate from,
            LocalDate to) {
    }

    record ExternalCostType(long id, String name, BigDecimal billTotal, BigDecimal externalTotal,
            BigDecimal entered) {
    }

    /** The metering service tab: cost types with key DIRECT, occupancies and the saved (or no) amounts. */
    record ExternalView(List<ExternalCostType> costTypes, List<Occupancy> occupancies, List<ExternalShare> shares) {
    }

    record StatementDetails(StatementRow statement, List<LineRow> lines) {
    }

    /** All data of a run's property and period, prepared for the calculation. */
    private record Prepared(Run run, long propertyId, LocalDate from, LocalDate to, List<UnitData> units, List<LeaseData> leases, Map<Long, CostType> costTypes,
            List<CostSummary> costs, List<Occupancy> occupancies, Map<Long, Rule> rules) {
    }

    // Runs

    @Transactional(readOnly = true)
    PageResponse<Run> list(Long propertyId, PageQuery query) {
        return statements.runs(propertyId, query);
    }

    @Transactional(readOnly = true)
    PageResponse<Run> list(Long propertyId, StatementRepository.RunStatus status, Integer year, PageQuery query) {
        return statements.runs(propertyId, status, year, query);
    }

    @Transactional(readOnly = true)
    Run get(long runId) {
        return statements.run(runId).orElseThrow(StatementService::notFound);
    }

    Run create(long propertyId, LocalDate from, LocalDate to) {
        boolean archived = statements.propertyArchived(propertyId)
                .orElseThrow(() -> new FieldValidationException("propertyId", "PropertyExists"));
        if (archived) {
            throw new ConflictException(ProblemCodes.PROPERTY_ARCHIVED, "Archived properties are read-only.");
        }
        if (to.isBefore(from) || !to.isBefore(from.plusYears(1))) {
            throw new FieldValidationException("periodTo", "StatementPeriod");
        }
        try {
            long id = statements.insertRun(propertyId, from, to);
            events.publishEvent(ProcessSignal.property("STATEMENT_RUN", "create", propertyId, "STATEMENT_RUN", id));
            return get(id);
        } catch (DuplicateKeyException _) {
            throw new FieldValidationException("periodFrom", "Unique");
        }
    }

    void delete(long runId, int version) {
        requireDraft(runId);
        if (!statements.deleteRun(runId, version)) {
            throw new ConcurrentModificationException();
        }
    }

    @Transactional(readOnly = true)
    List<CostSummary> costs(long runId) {
        return prepare(get(runId)).costs();
    }

    // Metering service (requirement 014)

    @Transactional(readOnly = true)
    ExternalView external(long runId) {
        Prepared prepared = prepare(get(runId));
        List<ExternalShare> shares = statements.externalShares(runId);
        Map<Long, BigDecimal> totals = statements.externalTotals(runId);
        Set<Long> direct = new HashSet<>();
        prepared.costs().stream().filter(c -> c.key() == AllocationKey.DIRECT).forEach(c -> direct.add(c.costTypeId()));
        shares.forEach(s -> direct.add(s.costTypeId()));
        totals.keySet().forEach(direct::add);
        if (direct.isEmpty()) {
            prepared.costTypes().values().stream()
                    .filter(c -> c.active() && effectiveKey(c, prepared.rules()) == AllocationKey.DIRECT)
                    .forEach(c -> direct.add(c.id()));
        }
        List<ExternalCostType> types = direct.stream()
                .map(prepared.costTypes()::get).filter(Objects::nonNull)
                .sorted(Comparator.comparingInt(CostType::sortOrder).thenComparing(CostType::id))
                .map(c -> new ExternalCostType(c.id(), c.name(), prepared.costs().stream()
                        .filter(s -> s.costTypeId() == c.id()).map(CostSummary::amount)
                        .reduce(BigDecimal.ZERO, BigDecimal::add), totals.get(c.id()),
                        shares.stream().filter(s -> s.costTypeId() == c.id()).map(ExternalShare::amount)
                                .reduce(BigDecimal.ZERO, BigDecimal::add)))
                .toList();
        return new ExternalView(types, prepared.occupancies(), shares);
    }

    /** Replaces the amounts and totals of the metering service; amounts of zero are not stored. */
    ExternalView saveExternal(long runId, List<ExternalShare> shares, Map<Long, BigDecimal> totals) {
        Run run = requireDraft(runId);
        Prepared prepared = prepare(run);
        Set<Long> unitIds = prepared.units().stream().map(UnitData::id).collect(Collectors.toSet());
        Set<Long> leaseIds = prepared.leases().stream().map(LeaseData::id).collect(Collectors.toSet());
        for (ExternalShare share : shares) {
            if (!unitIds.contains(share.unitId())) {
                throw new FieldValidationException("shares", "UnitOfProperty");
            }
            if (share.leaseId() != null && !leaseIds.contains(share.leaseId())) {
                throw new FieldValidationException("shares", "LeaseOfRun");
            }
            if (!prepared.costTypes().containsKey(share.costTypeId())) {
                throw new FieldValidationException("shares", "CostTypeExists");
            }
            if (share.laborCost() != null && share.laborCost().compareTo(share.amount()) > 0) {
                throw new FieldValidationException("shares", "AtMostApportionable");
            }
        }
        try {
            statements.replaceExternal(runId, shares.stream().filter(s -> s.amount().signum() != 0).toList(),
                    totals);
        } catch (DuplicateKeyException _) {
            throw new FieldValidationException("shares", "Unique");
        }
        return external(runId);
    }

    // Calculation (requirement 015)

    Run calculate(long runId) {
        statements.lockRun(runId).orElseThrow(StatementService::notFound);
        Run run = requireDraft(runId);
        List<ExternalShare> shares = statements.externalShares(runId);
        Prepared prepared = prepare(run);
        StatementCalculator.Result result = StatementCalculator.calculate(input(prepared, shares));
        statements.replaceStatements(runId, result.statements(), positions.placements(run.propertyId()));

        List<StoredWarning> warnings = warnings(runId, prepared, result, shares);
        statements.markCalculated(runId, clock.instant(), warnings, result.heating());
        // Requirement 147: a calculated run has reached the step "Calculate and check".
        statements.advanceStep(runId, 4);
        return get(runId);
    }

    /** Completeness, external totals and plausibility of a calculation result. */
    private List<StoredWarning> warnings(long runId, Prepared prepared, StatementCalculator.Result result,
            List<ExternalShare> shares) {
        List<StoredWarning> warnings = new ArrayList<>(result.warnings().stream()
                .map(w -> new StoredWarning(w.code().name(), w.unitId(), w.leaseId(), w.costTypeId(), null,
                        w.params().isEmpty() ? null : w.params(), null, null)).toList());
        statements.externalTotals(runId).forEach((costTypeId, total) -> {
            BigDecimal entered = shares.stream().filter(s -> s.costTypeId() == costTypeId)
                    .map(ExternalShare::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
            if (entered.compareTo(total) != 0) {
                warnings.add(new StoredWarning(EXTERNAL_TOTAL_DIFFERENCE, null, null, costTypeId));
            }
        });
        warnings.addAll(plausibility(prepared, result));
        for (StatementRepository.ContractWithoutBill c : statements.contractsWithoutBill(prepared.propertyId(),
                prepared.from(), prepared.to())) {
            // Requirement 174 (decision 476): a running contract of a cost type without a bill in the period.
            warnings.add(new StoredWarning(CONTRACT_WITHOUT_BILL, null, null, c.costTypeId(), null,
                    Map.of("contract", c.subject(), "vendor", c.vendorName() == null ? "" : c.vendorName(),
                            "contractId", String.valueOf(c.contractId())), null, null));
        }
        return warnings;
    }

    /**
     * The completeness check of step 2 (requirement 148): a trial calculation that stores nothing, its findings by
     * group and severity, with the errors accepted with a note.
     */
    @Transactional(readOnly = true)
    List<StatementCompleteness.Finding> completeness(long runId) {
        Run run = get(runId);
        Prepared prepared = prepare(run);
        List<ExternalShare> shares = statements.externalShares(runId);
        StatementCalculator.Result result = StatementCalculator.calculate(input(prepared, shares));
        return StatementCompleteness.findings(warnings(runId, prepared, result, shares), statements.acks(runId));
    }

    /** Whether errors of the completeness check stop the run (requirement 148). */
    @Transactional(readOnly = true)
    boolean incomplete(long runId) {
        return completeness(runId).stream().anyMatch(StatementCompleteness.Finding::blocking);
    }

    /** The user went on in the flow of the run (requirement 147); only drafts move forward. */
    Run advanceStep(long runId, int step) {
        requireDraft(runId);
        statements.advanceStep(runId, step);
        return get(runId);
    }

    // Plausibility checks (requirement 076)

    /** The meter types whose consumption per m² is compared between the units. */
    private static final List<MeterType> CHECKED_METERS = List.of(MeterType.WATER, MeterType.COLD_WATER,
            MeterType.HOT_WATER, MeterType.HEATING, MeterType.HEAT_COST_ALLOCATOR, MeterType.GAS,
            MeterType.ELECTRICITY);

    StatementPlausibility.Settings checkSettings() {
        return statements.checkSettings().orElse(StatementPlausibility.Settings.DEFAULTS);
    }

    StatementPlausibility.Settings saveCheckSettings(StatementPlausibility.Settings settings) {
        if (settings.coverageLowPercent().compareTo(settings.coverageHighPercent()) >= 0) {
            throw new FieldValidationException("coverageLowPercent", "CoverageRange");
        }
        statements.saveCheckSettings(settings);
        return checkSettings();
    }

    /** Marks a plausibility warning of the run as checked, with an optional note (kept in the audit log). */
    void acknowledge(long runId, String subject, String note) {
        Run run = requireDraft(runId);
        if (subject.startsWith(StatementCompleteness.SUBJECT_PREFIX)) {
            // Requirement 148: an error of the completeness check is accepted only with a note.
            if (completeness(runId).stream().noneMatch(f -> subject.equals(f.subject())
                    && f.severity() == StatementCompleteness.Severity.ERROR)) {
                throw notFound();
            }
            if (note == null || note.isBlank()) {
                throw new FieldValidationException("note", "NotBlank");
            }
        } else if (run.warnings().stream().noneMatch(w -> subject.equals(w.subject()))) {
            throw notFound();
        }
        statements.acknowledge(runId, subject, note == null || note.isBlank() ? null : note.strip());
    }

    void unacknowledge(long runId, String subject) {
        requireDraft(runId);
        if (!statements.unacknowledge(runId, subject)) {
            throw notFound();
        }
    }

    @Transactional(readOnly = true)
    List<StatementRepository.CheckAck> acks(long runId) {
        return statements.acks(runId);
    }

    private List<StoredWarning> plausibility(Prepared prepared, StatementCalculator.Result result) {
        Run run = prepared.run();
        Map<Long, BigDecimal> costs = costsByType(prepared);
        Run previous = statements.previousRun(run.propertyId(), run.periodTo()).orElse(null);
        Map<Long, BigDecimal> previousCosts = previous == null ? null : costsByType(prepare(previous));
        Map<Long, BigDecimal> previousLeaseCosts = new LinkedHashMap<>();
        if (previous != null) {
            statements.statements(previous.id()).stream()
                    .filter(s -> s.leaseId() != null && s.periodFrom().equals(previous.periodFrom())
                            && s.periodTo().equals(previous.periodTo()))
                    .sorted(Comparator.comparingInt(StatementRow::statementVersion))
                    .forEach(s -> previousLeaseCosts.put(s.leaseId(), s.totalCosts()));
        }
        List<StatementPlausibility.LeaseResult> leases = result.statements().stream()
                .filter(s -> s.leaseId() != null)
                .map(s -> new StatementPlausibility.LeaseResult(s.leaseId(), s.from().equals(run.periodFrom())
                        && s.to().equals(run.periodTo()), s.billed(), s.totalCosts(), s.prepayments()))
                .toList();
        List<StatementPlausibility.UnitConsumption> consumption = new ArrayList<>();
        for (UnitData unit : prepared.units()) {
            for (MeterType type : CHECKED_METERS) {
                if (unit.area() != null && meters.hasMeter(unit.id(), type)) {
                    consumption.add(new StatementPlausibility.UnitConsumption(unit.id(), type.name(), unit.area(),
                            meters.consumption(unit.id(), type, run.periodFrom(), run.periodTo()).value()));
                }
            }
        }
        return StatementPlausibility.check(new StatementPlausibility.Input(costs, previousCosts,
                statements.billFacts(run.propertyId(), run.periodFrom(), run.periodTo()), leases, previousLeaseCosts,
                consumption, personsGaps(prepared)), checkSettings());
    }

    private static Map<Long, BigDecimal> costsByType(Prepared prepared) {
        Map<Long, BigDecimal> costs = new LinkedHashMap<>();
        prepared.costs().forEach(c -> costs.merge(c.costTypeId(), c.amount().setScale(2,
                java.math.RoundingMode.HALF_UP), BigDecimal::add));
        return costs;
    }

    /** Let apartments with 0 persons in the period while a cost type with costs uses the persons key. */
    private static List<StatementPlausibility.PersonsGap> personsGaps(Prepared prepared) {
        boolean persons = prepared.costs().stream().filter(c -> c.amount().signum() != 0).anyMatch(c ->
                c.key() == AllocationKey.PERSONS || (c.key() == AllocationKey.MIXED
                        && Optional.ofNullable(prepared.rules().get(c.costTypeId())).map(Rule::parts)
                                .orElse(List.of()).stream().anyMatch(p -> p.key() == AllocationKey.PERSONS)));
        if (!persons) {
            return List.of();
        }
        Map<Long, UnitData> units = new LinkedHashMap<>();
        prepared.units().forEach(u -> units.put(u.id(), u));
        List<StatementPlausibility.PersonsGap> gaps = new ArrayList<>();
        for (LeaseData lease : prepared.leases()) {
            List<StatementCalculator.PersonsFrom> list = lease.persons();
            boolean zero = false;
            for (int i = 0; i < list.size(); i++) {
                StatementCalculator.PersonsFrom p = list.get(i);
                LocalDate until = i + 1 < list.size() ? list.get(i + 1).from().minusDays(1) : prepared.to();
                if (p.persons() == 0 && !p.from().isAfter(prepared.to()) && !until.isBefore(prepared.from())) {
                    zero = true;
                }
            }
            Long unit = lease.unitIds().stream().filter(id -> units.containsKey(id) && StatementRepository
                    .kind(units.get(id).type()) == StatementCalculator.UnitKind.RESIDENTIAL).findFirst().orElse(null);
            if (zero && unit != null) {
                gaps.add(new StatementPlausibility.PersonsGap(unit, lease.id()));
            }
        }
        return gaps;
    }

    /** The statements of the run with the current data, e.g. for a correction (requirement 016). */
    StatementCalculator.Result compute(Run run) {
        return compute(run, statements.externalShares(run.id()));
    }

    private StatementCalculator.Result compute(Run run, List<ExternalShare> shares) {
        return StatementCalculator.calculate(input(prepare(run), shares));
    }

    /** Calculates once more and fixes the run; its statements are ready to be sent (requirement 016). */
    Run finalizeRun(long runId, int version) {
        if (get(runId).version() != version) {
            throw new ConcurrentModificationException();
        }
        Run run = calculate(runId);
        if (incomplete(runId)) {
            throw new ConflictException(ProblemCodes.STATEMENT_INCOMPLETE,
                    "The completeness check has errors that are neither fixed nor accepted.");
        }
        if (!statements.setStatus(runId, run.version(), RunStatus.FINAL)) {
            throw new ConcurrentModificationException();
        }
        statements.advanceStep(runId, 6);
        events.publishEvent(ProcessSignal.property("STATEMENT_RUN", "finalize", run.propertyId(), "STATEMENT_RUN",
                runId));
        return get(runId);
    }

    // Statements

    @Transactional(readOnly = true)
    List<StatementRow> statements(long runId) {
        get(runId);
        return statements.statements(runId);
    }

    @Transactional(readOnly = true)
    StatementDetails statement(long statementId) {
        StatementRow statement = statements.statement(statementId).orElseThrow(StatementService::notFound);
        return new StatementDetails(statement, statements.lines(statementId));
    }

    /** The new monthly prepayment the landlord asks for; applied when the statement is sent (requirement 016). */
    StatementRow acceptPrepayment(long statementId, int version, BigDecimal amount) {
        StatementRow statement = statements.statement(statementId).orElseThrow(StatementService::notFound);
        if (statement.leaseId() == null || !statement.billed() || !"DRAFT".equals(statement.status())) {
            throw new ConflictException(ProblemCodes.STATEMENT_NOT_DRAFT,
                    "Prepayments can only be changed on statements of leases before they are sent.");
        }
        if (!statements.setAcceptedPrepayment(statementId, version, amount)) {
            throw new ConcurrentModificationException();
        }
        return statements.statement(statementId).orElseThrow();
    }

    /** Where the cost types of the property go in its statements (requirement 074). */
    @Transactional(readOnly = true)
    Map<Long, StatementPositionService.Placement> placements(long propertyId) {
        return positions.placements(propertyId);
    }

    /** Codes of the cost types (the § 35a groups of the letter, requirement 075). */
    @Transactional(readOnly = true)
    Map<Long, String> costTypeCodes() {
        return costTypes.findAll().stream().collect(Collectors.toMap(CostType::id, CostType::code));
    }

    /** The bills of the heating cost types of the run by cost type name (the heating page of the letter). */
    @Transactional(readOnly = true)
    Map<String, BigDecimal> heatingCosts(long runId) {
        Map<String, BigDecimal> costs = new LinkedHashMap<>();
        prepare(get(runId)).costs().stream().filter(c -> c.key() == AllocationKey.HEATING_COSTS)
                .forEach(c -> costs.merge(c.costTypeName(), c.amount().setScale(2, java.math.RoundingMode.HALF_UP),
                        BigDecimal::add));
        return costs;
    }

    /** The heating and hot water meters of the lease's units in the period (the heating page of the letter). */
    @Transactional(readOnly = true)
    List<org.opentenancy.property.MeterConsumptionQuery.MeterPeriod> heatingMeters(long leaseId,
            LocalDate from, LocalDate to) {
        return meters.ofLease(leaseId, Set.of(MeterType.HEATING, MeterType.HEAT_COST_ALLOCATOR, MeterType.HOT_WATER),
                from, to);
    }

    /** Names of the cost types, for responses. */
    @Transactional(readOnly = true)
    Map<Long, String> costTypeNames() {
        return costTypes.findAll().stream().collect(Collectors.toMap(CostType::id, CostType::name));
    }

    @Transactional(readOnly = true)
    Map<Long, String> unitNames(long propertyId) {
        return statements.units(propertyId).stream().collect(Collectors.toMap(UnitData::id, UnitData::name));
    }

    @Transactional(readOnly = true)
    Map<Long, String> buildingNames(long propertyId) {
        return statements.buildingNames(propertyId);
    }

    // Preparation

    private Prepared prepare(Run run) {
        return prepare(run, run.propertyId(), run.periodFrom(), run.periodTo());
    }

    /**
     * Months before the accounting start have no charges, so their prepayments are taken from the lease (decision
     * 127): otherwise a statement of the year before the start would show no prepayments at all.
     */
    private List<LeaseData> withAgreedPrepayments(List<LeaseData> leases, LocalDate from, LocalDate to) {
        LocalDate start = charges.accountingStart().orElse(null);
        if (start == null || !start.isAfter(from)) {
            return leases;
        }
        LocalDate lastWithoutCharges = earliest(to, start.minusDays(1));
        return leases.stream().map(lease -> {
            if (!lease.hasPrepayments()) {
                return lease;
            }
            Set<TargetCharge.Key> charged = statements.prepaymentChargeKeys(lease.id(), from, lastWithoutCharges);
            BigDecimal agreed = leaseBilling.findActivated(lease.id())
                    .map(billing -> ChargeGenerator.agreedPrepayments(billing, from, lastWithoutCharges, charged))
                    .orElse(BigDecimal.ZERO);
            return agreed.signum() == 0 ? lease : lease.withAgreedPrepayments(agreed);
        }).toList();
    }

    private static LocalDate earliest(LocalDate a, LocalDate b) {
        return a.isBefore(b) ? a : b;
    }

    /** {@code run} is null for the units of a WEG as a whole (see {@link #heatingOfUnits}). */
    private Prepared prepare(Run run, long propertyId, LocalDate from, LocalDate to) {
        List<UnitData> units = statements.units(propertyId);
        List<LeaseData> leases = run == null ? List.of() : withAgreedPrepayments(statements.leases(propertyId, from, to),
                from, to);
        Map<Long, CostType> types = costTypes.findAll().stream()
                .collect(Collectors.toMap(CostType::id, Function.identity(), (a, _) -> a, LinkedHashMap::new));
        Map<Long, Rule> rules = new LinkedHashMap<>();
        costTypes.rules(propertyId).stream().filter(r -> !r.validFrom().isAfter(from))
                .forEach(r -> rules.merge(r.costTypeId(), r, (a, b) -> a.validFrom().isAfter(b.validFrom()) ? a : b));

        record Scope(long costTypeId, Long buildingId, Long unitId) {
        }
        Map<Scope, List<BillData>> grouped = new LinkedHashMap<>();
        statements.bills(propertyId, from, to).forEach(b -> grouped
                .computeIfAbsent(new Scope(b.costTypeId(), b.buildingId(), b.unitId()), _ -> new ArrayList<>())
                .add(b));
        List<CostSummary> costs = new ArrayList<>();
        grouped.forEach((scope, bills) -> {
            BigDecimal amount = BigDecimal.ZERO;
            BigDecimal labor = BigDecimal.ZERO;
            for (BillData b : bills) {
                amount = amount.add(PeriodShare.of(b.apportionable(), b.serviceFrom(), b.serviceTo(),
                        b.invoiceDate(), from, to));
                if (b.laborCost() != null) {
                    labor = labor.add(PeriodShare.of(b.laborCost(), b.serviceFrom(), b.serviceTo(), b.invoiceDate(),
                            from, to));
                }
            }
            CostType type = types.get(scope.costTypeId());
            Rule rule = rules.get(scope.costTypeId());
            costs.add(new CostSummary(scope.costTypeId(), type.name(), effectiveKey(type, rules),
                    rule == null ? UnitScope.ALL : rule.scope(), scope.buildingId(), scope.unitId(), amount, labor,
                    bills.size()));
        });
        costs.sort(Comparator.comparingInt((CostSummary c) -> types.get(c.costTypeId()).sortOrder())
                .thenComparing(CostSummary::costTypeId));
        return new Prepared(run, propertyId, from, to, units, leases, types, costs,
                occupancies(units, leases, from, to), rules);
    }

    private Input input(Prepared prepared, List<ExternalShare> shares) {
        Run run = prepared.run();
        Map<Long, List<StatementCalculator.DatedValue>> coOwnership = statements.coOwnershipShares(run.propertyId());
        List<UnitInput> units = prepared.units().stream()
                .map(u -> new UnitInput(u.id(), StatementRepository.kind(u.type()), u.buildingId(), u.area(),
                        coOwnership.getOrDefault(u.id(), List.of())))
                .toList();
        List<LeaseInput> leases = prepared.leases().stream()
                .map(l -> new LeaseInput(l.id(), l.unitIds(), l.startDate(), l.endDate(), l.persons(),
                        l.hasPrepayments(), l.prepayments(),
                        l.endDate() == null || l.endDate().isAfter(run.periodTo()), l.prepaymentsFromLease()))
                .toList();
        List<CostInput> costs = prepared.costs().stream()
                .filter(c -> c.amount().signum() != 0 || c.laborCost().signum() != 0)
                .map(c -> {
                    Rule rule = prepared.rules().get(c.costTypeId());
                    return new CostInput(c.costTypeId(), c.key(), c.scope(),
                            rule == null ? Set.of() : Set.copyOf(rule.unitIds()), rule == null ? null : rule.meterType(),
                            c.buildingId(), c.unitId(), c.amount(), c.laborCost(),
                            rule == null ? List.of() : rule.parts());
                })
                .toList();
        List<ExternalShareInput> external = shares.stream()
                .map(s -> new ExternalShareInput(s.costTypeId(), s.unitId(), s.leaseId(), s.amount(), s.laborCost()))
                .toList();
        return new Input(run.periodFrom(), run.periodTo(), units, leases, costs, external,
                (unitId, meterType, from, to) -> meters.consumption(unitId, MeterType.valueOf(meterType), from, to),
                heatingInput(prepared));
    }

    /** HeizkostenV for the units of a property as a whole: the cost types, the costs and the calculation. */
    record UnitsHeating(Set<Long> costTypeIds, HeatingCostCalculator.Costs costs, HeatingCostCalculator.Result result,
            List<StatementCalculator.WarningCode> warnings) {
    }

    /**
     * Heating per HeizkostenV for the units of a property as a whole, one occupant per unit for the whole period
     * (WEG annual statement, requirement 030); empty without heating setup or costs with the key HEATING_COSTS.
     */
    @Transactional(readOnly = true)
    Optional<UnitsHeating> heatingOfUnits(long propertyId, LocalDate from, LocalDate to) {
        Prepared prepared = prepare(null, propertyId, from, to);
        StatementCalculator.HeatingInput heatingInput = heatingInput(prepared);
        if (heatingInput == null) {
            return Optional.empty();
        }
        MeterType heatingMeter = MeterType.valueOf(heatingInput.heatingMeterType());
        List<HeatingCostCalculator.UnitInput> units = new ArrayList<>();
        for (UnitData unit : prepared.units()) {
            StatementCalculator.UnitHeating own = heatingInput.units().get(unit.id());
            if (own == null) {
                continue;
            }
            BigDecimal heat = own.hasHeatingMeter() ? meters.consumption(unit.id(), heatingMeter, from, to).value()
                    : null;
            BigDecimal water = own.hasHotWaterMeter()
                    ? meters.consumption(unit.id(), MeterType.HOT_WATER, from, to).value() : null;
            units.add(new HeatingCostCalculator.UnitInput(unit.id(),
                    StatementRepository.kind(unit.type()) == StatementCalculator.UnitKind.RESIDENTIAL,
                    own.heatedArea(), own.hasHeatingMeter(), own.hasHotWaterMeter(), own.heatingEstimated(),
                    own.hotWaterEstimated(), false,
                    List.of(new HeatingCostCalculator.Occupancy(null, false, from, to, heat, water))));
        }
        HeatingCostCalculator.Result result = HeatingCostCalculator.calculate(new HeatingCostCalculator.Input(from,
                to, heatingInput.setup(), heatingInput.costs(), heatingInput.hotWaterHeatMeterKwh(), units));
        Set<Long> costTypeIds = prepared.costTypes().values().stream()
                .filter(c -> effectiveKey(c, prepared.rules()) == AllocationKey.HEATING_COSTS)
                .map(CostType::id).collect(Collectors.toSet());
        return Optional.of(new UnitsHeating(costTypeIds, heatingInput.costs(), result, heatingInput.warnings()));
    }

    /**
     * The heating per HeizkostenV (requirement 028) if the property has a heating setup and costs with the key
     * HEATING_COSTS: all their bills of the period (fuel of oil and pellets valued from the stock), the fuel energy
     * and CO₂ figures, the heat meter of the hot water preparation, and per unit area, meters and estimates.
     */
    private StatementCalculator.HeatingInput heatingInput(Prepared prepared) {
        long propertyId = prepared.propertyId();
        LocalDate from = prepared.from();
        LocalDate to = prepared.to();
        Set<Long> heatingTypes = prepared.costTypes().values().stream()
                .filter(c -> effectiveKey(c, prepared.rules()) == AllocationKey.HEATING_COSTS)
                .map(CostType::id).collect(Collectors.toSet());
        List<CostSummary> heatingCosts = prepared.costs().stream().filter(c -> heatingTypes.contains(c.costTypeId()))
                .toList();
        Optional<HeatingRepository.SetupRow> found = heating.setupOn(propertyId, to);
        if (heatingCosts.isEmpty() || found.isEmpty()) {
            return null;
        }
        HeatingRepository.SetupRow setup = found.get();
        List<StatementCalculator.WarningCode> warnings = new ArrayList<>();
        boolean stockFuel = setup.fuel() == HeatingCostCalculator.Fuel.OIL
                || setup.fuel() == HeatingCostCalculator.Fuel.PELLETS;
        Optional<BigDecimal> opening = stockFuel
                ? heating.stockOn(propertyId, from.minusDays(1), from) : Optional.empty();
        Optional<BigDecimal> closing = stockFuel ? heating.stockOn(propertyId, to, to.plusDays(1))
                : Optional.empty();
        boolean valueStock = stockFuel && opening.isPresent() && closing.isPresent();
        if (stockFuel && !valueStock) {
            warnings.add(StatementCalculator.WarningCode.FUEL_STOCK_MISSING);
        }

        BigDecimal total = BigDecimal.ZERO;
        BigDecimal labor = BigDecimal.ZERO;
        BigDecimal energy = BigDecimal.ZERO;
        BigDecimal co2Kg = BigDecimal.ZERO;
        BigDecimal co2Costs = BigDecimal.ZERO;
        BigDecimal purchased = BigDecimal.ZERO;
        boolean co2Known = false;
        for (BillData b : statements.bills(propertyId, from, to)) {
            if (!heatingTypes.contains(b.costTypeId())) {
                continue;
            }
            if (b.laborCost() != null) {
                labor = labor.add(share(b, b.laborCost(), from, to));
            }
            if (valueStock && b.fuelQuantity() != null) {
                continue;
            }
            total = total.add(share(b, b.apportionable(), from, to));
            if (b.fuelEnergyKwh() != null) {
                energy = energy.add(share(b, b.fuelEnergyKwh(), from, to));
            }
            if (b.fuelQuantity() != null) {
                purchased = purchased.add(share(b, b.fuelQuantity(), from, to));
            }
            if (b.co2Kg() != null) {
                co2Known = true;
                co2Kg = co2Kg.add(share(b, b.co2Kg(), from, to));
                co2Costs = co2Costs.add(share(b, b.co2Costs() == null ? BigDecimal.ZERO : b.co2Costs(), from, to));
            }
        }
        BigDecimal perUnit = setup.fuelEnergyKwhPerUnit() != null ? setup.fuelEnergyKwhPerUnit()
                : setup.fuel() == HeatingCostCalculator.Fuel.PELLETS ? PELLETS_KWH_PER_KG : OIL_KWH_PER_LITRE;
        if (valueStock) {
            List<FuelValuation.Purchase> purchases = statements.fuelPurchases(propertyId, heatingTypes, to)
                    .stream().map(b -> new FuelValuation.Purchase(b.serviceFrom() != null ? b.serviceFrom()
                            : b.invoiceDate(), b.fuelQuantity(), b.apportionable(), b.co2Kg(), b.co2Costs()))
                    .toList();
            FuelValuation.Consumed consumed = FuelValuation.consumed(purchases, opening.get(), closing.get(), from,
                    to);
            total = total.add(consumed.amount().setScale(2, RoundingMode.HALF_UP));
            energy = energy.add(consumed.quantity().multiply(perUnit));
            if (purchases.stream().anyMatch(p -> p.co2Kg() != null)) {
                co2Known = true;
                co2Kg = co2Kg.add(consumed.co2Kg());
                co2Costs = co2Costs.add(consumed.co2Costs().setScale(2, RoundingMode.HALF_UP));
            }
        } else if (stockFuel && energy.signum() == 0) {
            energy = purchased.multiply(perUnit);
        }

        Map<Long, BigDecimal> areas = statements.heatedAreas(propertyId);
        MeterType heatingMeter = MeterType.valueOf(setup.heatingMeterType());
        boolean hotWater = setup.system() != HeatingCostCalculator.HeatingSystem.HEATING;
        boolean heatingPart = setup.system() != HeatingCostCalculator.HeatingSystem.HOT_WATER;
        Map<Long, StatementCalculator.UnitHeating> units = new LinkedHashMap<>();
        for (UnitData unit : prepared.units()) {
            if (StatementRepository.kind(unit.type()) == StatementCalculator.UnitKind.OTHER) {
                continue;
            }
            boolean heats = heatingPart && meters.hasMeter(unit.id(), heatingMeter);
            boolean water = hotWater && meters.hasMeter(unit.id(), MeterType.HOT_WATER);
            units.put(unit.id(), new StatementCalculator.UnitHeating(areas.get(unit.id()), heats, water,
                    heats && meters.estimated(unit.id(), heatingMeter, from, to),
                    water && meters.estimated(unit.id(), MeterType.HOT_WATER, from, to)));
        }
        BigDecimal heatMeter = null;
        if (setup.hotWaterHeatMeterId() != null) {
            Consumption.Result result = meters.consumptionOfMeter(setup.hotWaterHeatMeterId(), from, to);
            heatMeter = result.missing() ? null : result.value();
        }
        long shownType = heatingCosts.stream().max(Comparator.comparing(CostSummary::amount))
                .map(CostSummary::costTypeId).orElseThrow();
        return new StatementCalculator.HeatingInput(shownType,
                new HeatingCostCalculator.Setup(setup.system(), setup.fuel(),
                        setup.heatingPercent() == null ? 0 : setup.heatingPercent(),
                        setup.hotWaterPercent() == null ? 0 : setup.hotWaterPercent(),
                        HeatingCostLaw.of(jurisdictions.ofProperty(propertyId)).legalRules()),
                new HeatingCostCalculator.Costs(total, labor, energy.signum() > 0 ? energy : null,
                        co2Known ? co2Kg : null, co2Known ? co2Costs : null),
                setup.heatingMeterType(), heatMeter, units, warnings);
    }

    private static BigDecimal share(BillData bill, BigDecimal value, LocalDate from, LocalDate to) {
        return PeriodShare.of(value, bill.serviceFrom(), bill.serviceTo(), bill.invoiceDate(), from, to);
    }

    /** Occupant periods of the apartments and commercial units, as proposal for the metering service. */
    private static List<Occupancy> occupancies(List<UnitData> units, List<LeaseData> leases, LocalDate from,
            LocalDate to) {
        List<Occupancy> result = new ArrayList<>();
        for (UnitData unit : units) {
            if (StatementRepository.kind(unit.type()) == StatementCalculator.UnitKind.OTHER) {
                continue;
            }
            LocalDate next = from;
            for (LeaseData lease : leases.stream().filter(l -> l.unitIds().contains(unit.id()))
                    .sorted(Comparator.comparing(LeaseData::startDate)).toList()) {
                LocalDate start = lease.startDate().isAfter(from) ? lease.startDate() : from;
                LocalDate end = lease.endDate() == null || lease.endDate().isAfter(to) ? to : lease.endDate();
                if (start.isAfter(next)) {
                    result.add(new Occupancy(unit.id(), unit.name(), null, null, next, start.minusDays(1)));
                }
                result.add(new Occupancy(unit.id(), unit.name(), lease.id(), lease.reference(), start, end));
                next = end.plusDays(1);
            }
            if (!next.isAfter(to)) {
                result.add(new Occupancy(unit.id(), unit.name(), null, null, next, to));
            }
        }
        return result;
    }

    private static AllocationKey effectiveKey(CostType type, Map<Long, Rule> rules) {
        return Optional.ofNullable(rules.get(type.id())).map(Rule::key).orElse(type.defaultKey());
    }

    private Run requireDraft(long runId) {
        Run run = get(runId);
        if (run.status() != RunStatus.DRAFT) {
            throw new ConflictException(ProblemCodes.STATEMENT_RUN_FINAL, "A final run cannot be changed.");
        }
        return run;
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND);
    }
}
