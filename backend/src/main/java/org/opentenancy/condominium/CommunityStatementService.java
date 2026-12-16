package org.opentenancy.condominium;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import org.opentenancy.accounting.CommunityAccounting;
import org.opentenancy.accounting.CommunityAccounting.Bill;
import org.opentenancy.accounting.CommunityAccounting.Heating;
import org.opentenancy.accounting.CommunityAccounting.HouseMoney;
import org.opentenancy.accounting.CommunityAccounting.Movements;
import org.opentenancy.accounting.CommunityAccounting.Rule;
import org.opentenancy.accounting.UnitAccountLedger;
import org.opentenancy.communication.CorrespondenceLanguages;
import org.opentenancy.condominium.CommunityStatementCalculator.Advances;
import org.opentenancy.condominium.CommunityStatementCalculator.LineInput;
import org.opentenancy.condominium.CommunityStatementCalculator.Part;
import org.opentenancy.condominium.CommunityStatementCalculator.StatementKey;
import org.opentenancy.condominium.CommunityStatementCalculator.UnitResult;
import org.opentenancy.condominium.CommunityStatementRepository.BankAccount;
import org.opentenancy.condominium.CommunityStatementRepository.FormerOwner;
import org.opentenancy.condominium.CommunityStatementRepository.Statement;
import org.opentenancy.condominium.CommunityStatementRepository.Status;
import org.opentenancy.condominium.CommunityStatementRepository.UnitStatement;
import org.opentenancy.condominium.CommunityStatementRepository.UnitStatementData;
import org.opentenancy.condominium.CondominiumRepository.Budget;
import org.opentenancy.condominium.CondominiumRepository.BudgetLine;
import org.opentenancy.condominium.CondominiumRepository.BudgetStatus;
import org.opentenancy.condominium.CondominiumRepository.Community;
import org.opentenancy.condominium.CondominiumRepository.Reserve;
import org.opentenancy.condominium.CondominiumRepository.UnitAccount;
import org.opentenancy.condominium.CondominiumRepository.UnitRow;
import org.opentenancy.condominium.StatementResult.AssetReport;
import org.opentenancy.condominium.StatementResult.BankRow;
import org.opentenancy.condominium.StatementResult.ClaimRow;
import org.opentenancy.condominium.StatementResult.Expense;
import org.opentenancy.condominium.StatementResult.LiabilityRow;
import org.opentenancy.condominium.StatementResult.ReserveRow;
import org.opentenancy.condominium.StatementResult.Warning;
import org.opentenancy.condominium.StatementResult.Withdrawal;
import org.opentenancy.documents.DocumentArchive;
import org.opentenancy.documents.DocumentCategory;
import org.opentenancy.documents.PortalAudience;
import org.opentenancy.property.MeterConsumptionQuery;
import org.opentenancy.property.MeterType;
import org.opentenancy.shared.api.ConcurrentModificationException;
import org.opentenancy.shared.api.ConflictException;
import org.opentenancy.shared.api.FieldValidationException;
import org.opentenancy.shared.api.ProblemCodes;
import org.opentenancy.shared.language.DocumentLanguage;
import org.opentenancy.shared.language.Language;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * The WEG annual statement and asset report (requirement 030, decisions 108-110): prepared from the bills paid from
 * the community accounts in the calendar year (cash basis), heating per HeizkostenV, management fee and reserve
 * contributions as in the budget; allocated per unit and settled against the advances due. Finalizing after the
 * owners' resolution charges the settlement amounts to the unit accounts and stores the statements as documents.
 */
@Service
@Transactional
class CommunityStatementService {

    /** Default due date of the settlement amounts after the resolution. */
    static final int SETTLEMENT_DAYS = 30;

    private final CondominiumRepository communities;
    private final CommunityStatementRepository repository;
    private final CommunityAccounting accounting;
    private final MeterConsumptionQuery meters;
    private final UnitAccountLedger ledger;
    private final CommunityStatementLetters letters;
    private final DocumentArchive documents;
    private final CorrespondenceLanguages languages;
    private final Clock clock;

    CommunityStatementService(CondominiumRepository communities, CommunityStatementRepository repository,
            CommunityAccounting accounting, MeterConsumptionQuery meters, UnitAccountLedger ledger,
            CommunityStatementLetters letters, DocumentArchive documents, CorrespondenceLanguages languages, Clock clock) {
        this.communities = communities;
        this.repository = repository;
        this.accounting = accounting;
        this.meters = meters;
        this.ledger = ledger;
        this.letters = letters;
        this.documents = documents;
        this.languages = languages;
        this.clock = clock;
    }

    record Details(Statement statement, Community community, List<UnitStatement> units) {
    }

    record Finalization(LocalDate resolutionDate, String resolutionReference, LocalDate settlementDueDate,
            int version) {
    }

    // Bank accounts

    @Transactional(readOnly = true)
    List<BankAccount> bankAccounts(long communityId) {
        community(communityId);
        return repository.bankAccounts(communityId);
    }

    List<BankAccount> addBankAccount(long communityId, long bankAccountId, BigDecimal opening, LocalDate date) {
        requireChangeable(communityId);
        if (!repository.managedBankAccountExists(bankAccountId)) {
            throw new FieldValidationException("bankAccountId", "BankAccountExists");
        }
        if (repository.bankAccountAssigned(bankAccountId)) {
            throw new FieldValidationException("bankAccountId", "Unique");
        }
        repository.insertBankAccount(communityId, bankAccountId, opening, date);
        return repository.bankAccounts(communityId);
    }

    void removeBankAccount(long communityId, long id, int version) {
        requireChangeable(communityId);
        if (!repository.deleteBankAccount(id, communityId, version)) {
            throw new ConcurrentModificationException();
        }
    }

    // Statements

    @Transactional(readOnly = true)
    List<Statement> list(long communityId) {
        community(communityId);
        return repository.statements(communityId);
    }

    @Transactional(readOnly = true)
    Details get(long id) {
        Statement statement = repository.statement(id).orElseThrow(CommunityStatementService::notFound);
        return new Details(statement, community(statement.communityId()), repository.unitStatements(id));
    }

    /** A new draft for the year, calculated right away; it corrects the final statement of the year if any. */
    Details create(long communityId, int year) {
        requireChangeable(communityId);
        if (repository.draftExists(communityId, year)) {
            throw new ConflictException(ProblemCodes.COMMUNITY_STATEMENT_EXISTS,
                    "The community already has a draft statement for the year.");
        }
        long id = repository.insertStatement(communityId, year, repository.latestFinal(communityId, year)
                .orElse(null));
        return calculate(id, 0);
    }

    Details calculate(long id, int version) {
        Statement statement = requireDraft(id);
        Community community = requireChangeable(statement.communityId());
        Calculation calculation = compute(community, statement.year());
        if (!repository.saveCalculation(id, version, calculation.result(), OffsetDateTime.now(clock),
                calculation.units())) {
            throw new ConcurrentModificationException();
        }
        return get(id);
    }

    void delete(long id, int version) {
        requireDraft(id);
        if (!repository.deleteDraft(id, version)) {
            throw new ConcurrentModificationException();
        }
    }

    /**
     * After the owners' resolution: the settlement amounts become charges of the unit accounts of the owners at the
     * resolution date (credits as negative charges; for a correction only the difference), the total and individual
     * statements are stored as documents, the statement is locked.
     */
    Details finalizeStatement(long id, Finalization f) {
        Statement statement = requireDraft(id);
        Community community = requireChangeable(statement.communityId());
        if (statement.result() == null || statement.result().warnings().stream().anyMatch(Warning::error)) {
            throw new ConflictException(ProblemCodes.COMMUNITY_STATEMENT_HAS_ERRORS,
                    "The statement has errors or was not calculated.");
        }
        if (statement.version() != f.version()) {
            throw new ConcurrentModificationException();
        }
        LocalDate due = f.settlementDueDate() != null ? f.settlementDueDate()
                : f.resolutionDate().plusDays(SETTLEMENT_DAYS);
        if (due.isBefore(f.resolutionDate())) {
            throw new FieldValidationException("settlementDueDate", "AfterResolution");
        }
        Map<Long, BigDecimal> previous = statement.correctsId() == null ? Map.of()
                : repository.unitStatements(statement.correctsId()).stream()
                        .collect(Collectors.toMap(UnitStatement::unitId, UnitStatement::settlement));
        Statement resolved = new Statement(statement.id(), statement.communityId(), statement.year(),
                statement.status(), statement.correctsId(), statement.calculatedAt(), statement.result(),
                f.resolutionDate(), f.resolutionReference(), due, statement.finalizedAt(), null, statement.version());
        LocalDate from = LocalDate.of(statement.year(), 1, 1);
        LocalDate to = LocalDate.of(statement.year(), 12, 31);
        List<UnitStatement> units = repository.unitStatements(id);
        for (UnitStatement unit : units) {
            Long account = communities.accountOn(unit.unitId(), f.resolutionDate())
                    .or(() -> communities.lastAccount(unit.unitId()).map(CondominiumRepository.UnitAccountRow::id))
                    .orElse(null);
            BigDecimal amount = unit.settlement().subtract(previous.getOrDefault(unit.unitId(), BigDecimal.ZERO));
            Long chargeId = null;
            if (account != null && amount.signum() != 0) {
                chargeId = ledger.charge(account, UnitAccountLedger.Kind.SETTLEMENT, amount, due, from, to,
                        letters.chargeDescription(statement.year(), statement.correctsId() != null), null);
            }
            UnitStatement withAccount = withAccount(unit, account);
            List<String> unitOwners = owners(account, unit.unitId());
            byte[] pdf = DocumentLanguage.call(unitLanguage(unit.unitId()),
                    () -> letters.unitStatement(resolved, community, withAccount, unitOwners));
            long documentId = documents.storeForProperty(community.propertyId(), unit.unitId(),
                    letters.unitFileName(resolved, unit), pdf.length, new ByteArrayResource(pdf),
                    DocumentCategory.STATEMENT, PortalAudience.OWNERS);
            repository.finalizeUnit(unit.id(), account, chargeId, documentId);
        }
        List<UnitStatement> unitStatements = repository.unitStatements(id);
        byte[] total = DocumentLanguage.call(languages.organization(),
                () -> letters.totalStatement(resolved, community, unitStatements));
        long documentId = documents.storeForProperty(community.propertyId(), null, letters.totalFileName(resolved),
                total.length, new ByteArrayResource(total), DocumentCategory.STATEMENT, PortalAudience.OWNERS);
        if (!repository.finalizeStatement(id, f.version(), f.resolutionDate(), f.resolutionReference(), due,
                OffsetDateTime.now(clock), documentId)) {
            throw new ConcurrentModificationException();
        }
        return get(id);
    }

    /** The total statement with the asset report as PDF (a preview while it is a draft). */
    @Transactional(readOnly = true)
    byte[] totalPdf(long id) {
        Details d = get(id);
        requireCalculated(d.statement());
        return DocumentLanguage.call(languages.organization(),
                () -> letters.totalStatement(d.statement(), d.community(), d.units()));
    }

    @Transactional(readOnly = true)
    byte[] unitPdf(long unitStatementId) {
        UnitStatement unit = repository.unitStatement(unitStatementId).orElseThrow(CommunityStatementService::notFound);
        Details d = get(unit.statementId());
        requireCalculated(d.statement());
        List<String> unitOwners = owners(unit.unitAccountId(), unit.unitId());
        return DocumentLanguage.call(unitLanguage(unit.unitId()),
                () -> letters.unitStatement(d.statement(), d.community(), unit, unitOwners));
    }

    @Transactional(readOnly = true)
    String totalFileName(long id) {
        return letters.totalFileName(get(id).statement());
    }

    @Transactional(readOnly = true)
    String unitFileName(long unitStatementId) {
        UnitStatement unit = repository.unitStatement(unitStatementId).orElseThrow(CommunityStatementService::notFound);
        return letters.unitFileName(get(unit.statementId()).statement(), unit);
    }

    // Calculation

    private record Calculation(StatementResult result, List<UnitStatementData> units) {
    }

    /** Bills of a cost type, split by the unit they are booked on (for the key DIRECT). */
    private static final class CostGroup {
        private final long costTypeId;
        private final String name;
        private BigDecimal amount = BigDecimal.ZERO;
        private BigDecimal apportionable = BigDecimal.ZERO;
        private BigDecimal labor = BigDecimal.ZERO;
        private BigDecimal withoutUnit = BigDecimal.ZERO;
        private final Map<Long, BigDecimal> direct = new LinkedHashMap<>();
        private int bills;

        CostGroup(long costTypeId, String name) {
            this.costTypeId = costTypeId;
            this.name = name;
        }

        void add(Bill bill) {
            amount = amount.add(bill.gross());
            apportionable = apportionable.add(bill.apportionable());
            labor = labor.add(bill.laborCost() == null ? BigDecimal.ZERO : bill.laborCost());
            if (bill.unitId() == null) {
                withoutUnit = withoutUnit.add(bill.gross());
            } else {
                direct.merge(bill.unitId(), bill.gross(), BigDecimal::add);
            }
            bills++;
        }
    }

    private Calculation compute(Community community, int year) {
        LocalDate from = LocalDate.of(year, 1, 1);
        LocalDate to = LocalDate.of(year, 12, 31);
        List<Warning> warnings = new ArrayList<>();
        List<UnitRow> units = communities.units(community.propertyId(), to).stream()
                .filter(u -> u.share() != null && u.share().signum() > 0).toList();
        List<Long> unitIds = units.stream().map(UnitRow::id).toList();
        Map<Long, BigDecimal> mea = basis(units, StatementKey.CO_OWNERSHIP_SHARE);

        List<BankAccount> bankAccounts = repository.bankAccounts(community.id());
        Set<Long> accountIds = bankAccounts.stream().map(BankAccount::bankAccountId).collect(Collectors.toSet());
        if (bankAccounts.isEmpty()) {
            warnings.add(new Warning("NO_BANK_ACCOUNTS", false, null, null, null));
        }
        Optional<Heating> heating = accounting.heating(community.propertyId(), from, to);
        Set<Long> heatingTypes = heating.map(Heating::costTypeIds).orElse(Set.of());

        Map<Long, CostGroup> groups = new LinkedHashMap<>();
        Map<Long, Expense> expenses = new LinkedHashMap<>();
        List<Withdrawal> withdrawals = new ArrayList<>();
        List<LiabilityRow> liabilities = new ArrayList<>();
        Map<Long, String> reserveNames = communities.reserves(community.id()).stream()
                .collect(Collectors.toMap(Reserve::id, Reserve::name));
        BigDecimal paidFromAccounts = BigDecimal.ZERO;
        int unpaid = 0;
        for (Bill bill : accounting.bills(community.propertyId(), from, to)) {
            if (bill.paidDate() == null || bill.paidDate().isAfter(to)) {
                liabilities.add(new LiabilityRow(bill.costTypeName(), bill.vendorName(), bill.invoiceNumber(),
                        bill.invoiceDate(), bill.gross()));
                if (!bill.invoiceDate().isBefore(from)) {
                    unpaid++;
                }
                continue;
            }
            if (bill.bankAccountId() != null && !accountIds.contains(bill.bankAccountId())) {
                warnings.add(new Warning("BILL_OTHER_ACCOUNT", false, null, bill.costTypeId(), bill.gross()));
                continue;
            }
            if (bill.bankAccountId() == null) {
                warnings.add(new Warning("BILL_WITHOUT_PAYMENT", false, null, bill.costTypeId(), bill.gross()));
            } else {
                paidFromAccounts = paidFromAccounts.add(bill.gross());
            }
            if (bill.reserveId() != null) {
                withdrawals.add(new Withdrawal(bill.reserveId(), reserveNames.getOrDefault(bill.reserveId(), ""),
                        bill.costTypeName(), bill.paidDate(), bill.gross()));
                continue;
            }
            expenses.merge(bill.costTypeId(), new Expense(bill.costTypeId(), bill.costTypeName(), bill.gross(), 1),
                    (a, b) -> new Expense(a.costTypeId(), a.costTypeName(), a.amount().add(b.amount()),
                            a.bills() + 1));
            if (!heatingTypes.contains(bill.costTypeId())) {
                groups.computeIfAbsent(bill.costTypeId(), k -> new CostGroup(k, bill.costTypeName())).add(bill);
            }
        }
        if (unpaid > 0) {
            warnings.add(new Warning("UNPAID_BILLS", false, null, null, BigDecimal.valueOf(unpaid)));
        }

        Map<Long, List<Rule>> rules = accounting.rules(community.propertyId()).stream()
                .sorted(Comparator.comparing(Rule::validFrom))
                .collect(Collectors.groupingBy(Rule::costTypeId, LinkedHashMap::new, Collectors.toList()));
        List<LineInput> lines = new ArrayList<>();
        for (CostGroup group : groups.values()) {
            lines.add(costLine(group, rules.getOrDefault(group.costTypeId, List.of()), units, mea, from, to,
                    warnings));
        }
        heating.ifPresent(h -> {
            BigDecimal amount = h.shares().values().stream().reduce(BigDecimal.ZERO, BigDecimal::add);
            long costTypeId = h.costTypeIds().stream().sorted().findFirst().orElseThrow();
            lines.add(new LineInput("heating", CommunityStatementCalculator.LineKind.COST, costTypeId, null,
                    letters.heatingLabel(), List.of(new Part(StatementKey.HEATING_COSTS, amount, amount,
                            h.laborCost() == null ? BigDecimal.ZERO : h.laborCost(), h.shares()))));
            h.warnings().forEach(code -> warnings.add(new Warning("HEATING_" + code, false, null, costTypeId,
                    null)));
            BigDecimal cash = expenses.values().stream().filter(e -> h.costTypeIds().contains(e.costTypeId()))
                    .map(Expense::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
            if (cash.compareTo(amount) != 0) {
                warnings.add(new Warning("HEATING_ACCRUAL", false, null, costTypeId, cash.subtract(amount)));
            }
        });

        Optional<Budget> budget = budgetOf(community.id(), year, warnings);
        List<BudgetLine> budgetLines = budget.map(b -> communities.lines(b.id())).orElse(List.of());
        for (BudgetLine line : budgetLines) {
            if (line.kind() == CondominiumRepository.LineKind.COST) {
                continue;
            }
            StatementKey key = StatementKey.valueOf(line.key().name());
            boolean reserve = line.kind() == CondominiumRepository.LineKind.RESERVE;
            lines.add(new LineInput((reserve ? "reserve-" : "fee-") + line.id(),
                    reserve ? CommunityStatementCalculator.LineKind.RESERVE : CommunityStatementCalculator.LineKind.FEE,
                    null, line.reserveId(), reserve ? line.reserveName() : letters.feeLabel(line.description()),
                    List.of(new Part(key, line.amount(), BigDecimal.ZERO, BigDecimal.ZERO, basis(units, key)))));
        }

        // Advances due and paid per unit; the account at the resolution owes the settlement (decision 110).
        List<UnitAccount> accounts = communities.unitAccounts(community.id());
        Map<Long, HouseMoney> houseMoney = accounting.houseMoney(accounts.stream().map(UnitAccount::id).toList(),
                year);
        LocalDate today = LocalDate.now(clock);
        Map<Long, Advances> advances = new LinkedHashMap<>();
        Map<Long, Long> settlementAccounts = new LinkedHashMap<>();
        Map<Long, List<FormerOwner>> formerOwners = new LinkedHashMap<>();
        for (long unitId : unitIds) {
            Long current = communities.accountOn(unitId, today.isAfter(to) ? today : to)
                    .or(() -> communities.lastAccount(unitId).map(CondominiumRepository.UnitAccountRow::id))
                    .orElse(null);
            settlementAccounts.put(unitId, current);
            BigDecimal due = BigDecimal.ZERO;
            BigDecimal paid = BigDecimal.ZERO;
            List<FormerOwner> former = new ArrayList<>();
            for (UnitAccount account : accounts) {
                HouseMoney money = houseMoney.get(account.id());
                if (account.unitId() != unitId || money == null) {
                    continue;
                }
                due = due.add(money.due());
                paid = paid.add(money.paid());
                if (current == null || account.id() != current) {
                    former.add(new FormerOwner(account.reference(), account.owners(), money.due(), money.paid()));
                }
            }
            advances.put(unitId, new Advances(due, paid));
            formerOwners.put(unitId, former);
        }

        CommunityStatementCalculator.Result result = CommunityStatementCalculator.calculate(
                new CommunityStatementCalculator.Input(unitIds, lines, advances));
        result.lines().stream().filter(CommunityStatementCalculator.LineResult::undistributed)
                .forEach(l -> warnings.add(new Warning("LINE_UNDISTRIBUTED", true, null, l.costTypeId(),
                        l.amount())));

        AssetReport assets = assets(community, year, bankAccounts, budget, budgetLines, accounts, liabilities,
                paidFromAccounts, warnings);
        List<UnitStatementData> unitData = new ArrayList<>();
        for (UnitResult u : result.units()) {
            unitData.add(new UnitStatementData(u.unitId(), settlementAccounts.get(u.unitId()), u.allocatedTotal(),
                    u.advancesDue(), u.advancesPaid(), u.settlement(), u.apportionable(), u.laborCost(), u.lines(),
                    formerOwners.getOrDefault(u.unitId(), List.of())));
        }
        return new Calculation(new StatementResult(result.lines(), result.allocatedTotal(), result.advancesDue(),
                result.advancesPaid(), result.settlement(), List.copyOf(expenses.values()), withdrawals,
                List.copyOf(warnings), assets), unitData);
    }

    /**
     * A cost type: its key from the allocation rules of the property (co-ownership shares without rule, decision
     * 104), split by days if the key changes during the year; DIRECT uses the units on the bills.
     */
    private LineInput costLine(CostGroup group, List<Rule> rules, List<UnitRow> units, Map<Long, BigDecimal> mea,
            LocalDate from, LocalDate to, List<Warning> warnings) {
        record Period(Rule rule, LocalDate from, LocalDate to) {
        }
        List<Period> periods = new ArrayList<>();
        Rule effective = null;
        for (Rule rule : rules) {
            if (!rule.validFrom().isAfter(from)) {
                effective = rule;
            }
        }
        LocalDate start = from;
        for (Rule rule : rules) {
            if (rule.validFrom().isAfter(from) && !rule.validFrom().isAfter(to)) {
                periods.add(new Period(effective, start, rule.validFrom().minusDays(1)));
                effective = rule;
                start = rule.validFrom();
            }
        }
        periods.add(new Period(effective, start, to));
        String label = group.name;
        List<Part> parts = new ArrayList<>();
        Rule first = periods.getFirst().rule();
        if (first != null && "DIRECT".equals(first.key())) {
            if (group.withoutUnit.signum() != 0) {
                warnings.add(new Warning("DIRECT_WITHOUT_UNIT", false, null, group.costTypeId, group.withoutUnit));
            }
            BigDecimal directAmount = group.amount.subtract(group.withoutUnit);
            BigDecimal share = directAmount.signum() == 0 || group.amount.signum() == 0 ? BigDecimal.ZERO
                    : directAmount.divide(group.amount, 10, RoundingMode.HALF_UP);
            BigDecimal directApportionable = group.apportionable.multiply(share).setScale(2,
                    RoundingMode.HALF_UP);
            BigDecimal directLabor = group.labor.multiply(share).setScale(2, RoundingMode.HALF_UP);
            parts.add(new Part(StatementKey.DIRECT, directAmount, directApportionable, directLabor, group.direct));
            if (group.withoutUnit.signum() != 0) {
                parts.add(new Part(StatementKey.CO_OWNERSHIP_SHARE, group.withoutUnit,
                        group.apportionable.subtract(directApportionable), group.labor.subtract(directLabor), mea));
            }
            return new LineInput("cost-" + group.costTypeId, CommunityStatementCalculator.LineKind.COST,
                    group.costTypeId, null, label, parts);
        }
        if (periods.size() > 1) {
            warnings.add(new Warning("KEY_CHANGED", false, null, group.costTypeId, null));
        }
        List<Long> days = periods.stream().map(p -> ChronoUnit.DAYS.between(p.from(), p.to()) + 1).toList();
        List<BigDecimal> amounts = CommunityStatementCalculator.splitByDays(group.amount, days);
        List<BigDecimal> apportionables = CommunityStatementCalculator.splitByDays(group.apportionable, days);
        List<BigDecimal> labors = CommunityStatementCalculator.splitByDays(group.labor, days);
        for (int i = 0; i < periods.size(); i++) {
            Period period = periods.get(i);
            StatementKey key = key(period.rule(), group.costTypeId, warnings);
            Map<Long, BigDecimal> basis = key == StatementKey.CONSUMPTION
                    ? consumption(units, period.rule().meterType(), period.from(), period.to(), group.costTypeId,
                            warnings)
                    : basis(units, key);
            parts.add(new Part(key, amounts.get(i), apportionables.get(i), labors.get(i), basis));
        }
        return new LineInput("cost-" + group.costTypeId, CommunityStatementCalculator.LineKind.COST,
                group.costTypeId, null, label, parts);
    }

    private static StatementKey key(Rule rule, long costTypeId, List<Warning> warnings) {
        if (rule == null) {
            return StatementKey.CO_OWNERSHIP_SHARE;
        }
        return switch (rule.key()) {
            case "CO_OWNERSHIP_SHARE" -> StatementKey.CO_OWNERSHIP_SHARE;
            case "UNITS" -> StatementKey.UNITS;
            case "AREA" -> StatementKey.AREA;
            case "CONSUMPTION" -> rule.meterType() == null ? fallback(costTypeId, warnings) : StatementKey.CONSUMPTION;
            default -> fallback(costTypeId, warnings);
        };
    }

    /** Keys a WEG cannot use (persons, heating without setup): co-ownership shares with a warning. */
    private static StatementKey fallback(long costTypeId, List<Warning> warnings) {
        warnings.add(new Warning("KEY_NOT_FOR_COMMUNITY", false, null, costTypeId, null));
        return StatementKey.CO_OWNERSHIP_SHARE;
    }

    private Map<Long, BigDecimal> consumption(List<UnitRow> units, String meterType, LocalDate from, LocalDate to,
            long costTypeId, List<Warning> warnings) {
        Map<Long, BigDecimal> basis = new LinkedHashMap<>();
        MeterType type = MeterType.valueOf(meterType);
        for (UnitRow unit : units) {
            if (!meters.hasMeter(unit.id(), type)) {
                continue;
            }
            BigDecimal value = meters.consumption(unit.id(), type, from, to).value();
            if (value == null) {
                warnings.add(new Warning("CONSUMPTION_MISSING", false, unit.id(), costTypeId, null));
            } else {
                basis.put(unit.id(), value);
            }
        }
        return basis;
    }

    private static Map<Long, BigDecimal> basis(List<UnitRow> units, StatementKey key) {
        Map<Long, BigDecimal> basis = new LinkedHashMap<>();
        for (UnitRow unit : units) {
            BigDecimal value = switch (key) {
                case CO_OWNERSHIP_SHARE -> unit.share();
                case UNITS -> BigDecimal.ONE;
                case AREA -> unit.area();
                default -> null;
            };
            if (value != null && value.signum() > 0) {
                basis.put(unit.id(), value);
            }
        }
        return basis;
    }

    /** The budget of the year, or the continued budget of an earlier year (Fortgeltung) with a warning. */
    private Optional<Budget> budgetOf(long communityId, int year, List<Warning> warnings) {
        List<Budget> budgets = communities.budgets(communityId).stream()
                .filter(b -> b.status() != BudgetStatus.DRAFT).toList();
        Optional<Budget> own = budgets.stream().filter(b -> b.year() == year).findFirst();
        if (own.isPresent()) {
            return own;
        }
        Optional<Budget> continued = budgets.stream().filter(b -> b.year() < year && b.continues())
                .max(Comparator.comparingInt(Budget::year));
        warnings.add(new Warning(continued.isPresent() ? "BUDGET_CONTINUED" : "NO_BUDGET", false, null, null, null));
        return continued;
    }

    private AssetReport assets(Community community, int year, List<BankAccount> bankAccounts,
            Optional<Budget> budget, List<BudgetLine> budgetLines, List<UnitAccount> accounts,
            List<LiabilityRow> liabilities, BigDecimal paidFromAccounts, List<Warning> warnings) {
        LocalDate from = LocalDate.of(year, 1, 1);
        LocalDate to = LocalDate.of(year, 12, 31);

        List<ReserveRow> reserves = new ArrayList<>();
        for (Reserve reserve : communities.reserves(community.id())) {
            BigDecimal opening = reserve.openingBalance();
            if (reserve.openingDate().isBefore(from)) {
                for (int y = reserve.openingDate().getYear(); y < year; y++) {
                    opening = opening.add(contributions(community.id(), y, reserve.id()));
                }
                opening = opening.subtract(accounting.withdrawals(reserve.id(), reserve.openingDate(),
                        from.minusDays(1)));
            }
            BigDecimal contributions = budget.isEmpty() ? BigDecimal.ZERO : budgetLines.stream()
                    .filter(l -> l.kind() == CondominiumRepository.LineKind.RESERVE
                            && Long.valueOf(reserve.id()).equals(l.reserveId()))
                    .map(BudgetLine::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal withdrawn = accounting.withdrawals(reserve.id(), from, to);
            reserves.add(new ReserveRow(reserve.id(), reserve.name(), opening, contributions, withdrawn,
                    CommunityStatementCalculator.reserveClosing(opening, contributions, withdrawn)));
        }

        List<BankRow> bank = new ArrayList<>();
        BigDecimal payments = BigDecimal.ZERO;
        for (BankAccount account : bankAccounts) {
            BigDecimal opening = account.openingBalance();
            LocalDate start = account.openingDate();
            if (start.isBefore(from)) {
                Movements before = accounting.movements(List.of(account.bankAccountId()), start, from.minusDays(1))
                        .get(account.bankAccountId());
                opening = opening.add(before.receipts()).subtract(before.payments());
                start = from;
            } else if (start.isAfter(from)) {
                warnings.add(new Warning("BANK_OPENING_IN_YEAR", false, null, null, null));
            }
            Movements inYear = accounting.movements(List.of(account.bankAccountId()), start, to)
                    .get(account.bankAccountId());
            payments = payments.add(inYear.payments());
            bank.add(new BankRow(account.bankAccountId(), account.name(), account.iban(), opening, inYear.receipts(),
                    inYear.payments(), opening.add(inYear.receipts()).subtract(inYear.payments())));
        }
        // Reconciliation: every payment of the community accounts must be a bill of the statement (decision 108).
        BigDecimal difference = payments.subtract(paidFromAccounts);
        if (!bankAccounts.isEmpty() && difference.signum() != 0) {
            warnings.add(new Warning("BANK_DIFFERENCE", true, null, null, difference));
        }

        Map<Long, UnitAccount> byId = accounts.stream()
                .collect(Collectors.toMap(UnitAccount::id, a -> a, (a, b) -> a, LinkedHashMap::new));
        List<ClaimRow> claims = new ArrayList<>();
        accounting.openClaims(byId.keySet(), to).forEach((id, open) -> {
            UnitAccount account = byId.get(id);
            claims.add(new ClaimRow(id, account.reference(), account.unitName(), open,
                    open.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add)));
        });
        return new AssetReport(reserves, bank, sum(bank.stream().map(BankRow::closing).toList()), claims,
                sum(claims.stream().map(ClaimRow::total).toList()), liabilities,
                sum(liabilities.stream().map(LiabilityRow::amount).toList()));
    }

    /** Reserve contributions due in the budget of an earlier year. */
    private BigDecimal contributions(long communityId, int year, long reserveId) {
        return communities.budgets(communityId).stream()
                .filter(b -> b.status() != BudgetStatus.DRAFT && b.year() == year).findFirst()
                .map(b -> communities.lines(b.id()).stream()
                        .filter(l -> l.kind() == CondominiumRepository.LineKind.RESERVE
                                && Long.valueOf(reserveId).equals(l.reserveId()))
                        .map(BudgetLine::amount).reduce(BigDecimal.ZERO, BigDecimal::add))
                .orElse(BigDecimal.ZERO);
    }

    private static BigDecimal sum(List<BigDecimal> values) {
        return values.stream().reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /** The unit statement is written in the language of the (first) current owner (requirement 057). */
    private Language unitLanguage(long unitId) {
        return languages.forContacts(communities.ownerContactIds(unitId, LocalDate.now(clock)));
    }

    /** The names in the address of the individual statement: the recipient of letters, if marked (requirement 215). */
    private List<String> owners(Long unitAccountId, long unitId) {
        LocalDate today = LocalDate.now(clock);
        if (unitAccountId != null) {
            Optional<UnitAccount> account = communities.unitAccount(unitAccountId);
            if (account.isPresent()) {
                return communities.letterNames(unitId, account.get().validFrom(), account.get().validTo(), today);
            }
        }
        return communities.letterNames(unitId, today, today, today);
    }

    private static UnitStatement withAccount(UnitStatement u, Long account) {
        return new UnitStatement(u.id(), u.statementId(), u.unitId(), u.unitName(), account, u.reference(),
                u.allocatedTotal(), u.advancesDue(), u.advancesPaid(), u.settlement(), u.apportionable(),
                u.laborCost(), u.lines(), u.formerOwners(), u.settlementChargeId(), u.documentId());
    }

    private Community community(long communityId) {
        return communities.community(communityId).orElseThrow(CommunityStatementService::notFound);
    }

    private Community requireChangeable(long communityId) {
        Community community = community(communityId);
        if (community.propertyArchived()) {
            throw new ConflictException(ProblemCodes.PROPERTY_ARCHIVED, "Archived properties are read-only.");
        }
        return community;
    }

    private Statement requireDraft(long id) {
        Statement statement = repository.statement(id).orElseThrow(CommunityStatementService::notFound);
        if (statement.status() != Status.DRAFT) {
            throw new ConflictException(ProblemCodes.COMMUNITY_STATEMENT_NOT_DRAFT,
                    "Only draft statements can be changed.");
        }
        return statement;
    }

    private static void requireCalculated(Statement statement) {
        if (statement.result() == null) {
            throw new ConflictException(ProblemCodes.COMMUNITY_STATEMENT_HAS_ERRORS, "The statement was not calculated.");
        }
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND);
    }
}
