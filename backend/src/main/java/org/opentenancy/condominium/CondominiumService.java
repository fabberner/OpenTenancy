package org.opentenancy.condominium;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

import org.opentenancy.accounting.UnitAccountLedger;
import org.opentenancy.condominium.CondominiumRepository.Budget;
import org.opentenancy.condominium.CondominiumRepository.BudgetLine;
import org.opentenancy.condominium.CondominiumRepository.BudgetStatus;
import org.opentenancy.condominium.CondominiumRepository.Community;
import org.opentenancy.condominium.CondominiumRepository.CommunityData;
import org.opentenancy.condominium.CondominiumRepository.LineData;
import org.opentenancy.condominium.CondominiumRepository.LineKind;
import org.opentenancy.condominium.CondominiumRepository.Reserve;
import org.opentenancy.condominium.CondominiumRepository.SpecialLevy;
import org.opentenancy.condominium.CondominiumRepository.UnitAccount;
import org.opentenancy.condominium.CondominiumRepository.UnitRow;
import org.opentenancy.jurisdiction.Jurisdiction;
import org.opentenancy.jurisdiction.Jurisdictions;
import org.opentenancy.shared.api.ConcurrentModificationException;
import org.opentenancy.shared.api.ConflictException;
import org.opentenancy.shared.api.FieldValidationException;
import org.opentenancy.shared.api.ProblemCodes;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * The WEG community of a property, its reserves, budgets, house money, special levies and unit accounts (requirement
 * 029, decisions 103–107, ADR-020).
 */
@Service
@Transactional
class CondominiumService {

    private final CondominiumRepository repository;
    private final UnitAccountLedger ledger;
    private final Jurisdictions jurisdictions;
    private final Clock clock;

    CondominiumService(CondominiumRepository repository, UnitAccountLedger ledger, Jurisdictions jurisdictions,
            Clock clock) {
        this.repository = repository;
        this.ledger = ledger;
        this.jurisdictions = jurisdictions;
        this.clock = clock;
    }

    // Community

    @Transactional(readOnly = true)
    Community ofProperty(long propertyId) {
        repository.propertyArchived(propertyId).orElseThrow(CondominiumService::notFound);
        return repository.communityOfProperty(propertyId).orElseThrow(CondominiumService::notFound);
    }

    @Transactional(readOnly = true)
    Community get(long communityId) {
        return repository.community(communityId).orElseThrow(CondominiumService::notFound);
    }

    @Transactional(readOnly = true)
    List<Community> list() {
        return repository.communities();
    }

    Community create(long propertyId, CommunityData data) {
        if (repository.propertyArchived(propertyId).orElseThrow(CondominiumService::notFound)) {
            throw archived();
        }
        if (repository.communityOfProperty(propertyId).isPresent()) {
            throw new ConflictException(ProblemCodes.COMMUNITY_EXISTS, "The property already has a community.");
        }
        try {
            return get(repository.insertCommunity(propertyId, data));
        } catch (DuplicateKeyException _) {
            throw new ConflictException(ProblemCodes.COMMUNITY_EXISTS, "The property already has a community.");
        }
    }

    Community update(long communityId, int version, CommunityData data) {
        requireChangeable(communityId);
        if (!repository.updateCommunity(communityId, version, data)) {
            throw new ConcurrentModificationException();
        }
        return get(communityId);
    }

    /** The units of the community with share, area and owners today. */
    @Transactional(readOnly = true)
    List<UnitRow> units(long communityId) {
        return repository.units(get(communityId).propertyId(), today());
    }

    @Transactional(readOnly = true)
    List<Reserve> reserves(long communityId) {
        get(communityId);
        return repository.reserves(communityId);
    }

    Reserve addReserve(long communityId, String name, BigDecimal opening, LocalDate date) {
        requireChangeable(communityId);
        try {
            long id = repository.insertReserve(communityId, name, opening, date);
            return repository.reserves(communityId).stream().filter(r -> r.id() == id).findFirst().orElseThrow();
        } catch (DuplicateKeyException _) {
            throw new FieldValidationException("name", "Unique");
        }
    }

    // Budgets

    @Transactional(readOnly = true)
    List<Budget> budgets(long communityId) {
        get(communityId);
        return repository.budgets(communityId);
    }

    /** A budget with its lines and the house money per unit (preview for drafts, stored for active ones). */
    record BudgetDetails(Budget budget, List<BudgetLine> lines, BudgetCalculator.Result preview,
            List<UnitRow> units) {
    }

    @Transactional(readOnly = true)
    BudgetDetails budget(long budgetId) {
        Budget budget = repository.budget(budgetId).orElseThrow(CondominiumService::notFound);
        Community community = get(budget.communityId());
        List<UnitRow> units = budgetUnits(community, budget.year());
        List<BudgetLine> lines = repository.lines(budgetId);
        return new BudgetDetails(budget, lines, calculate(lines, units), units);
    }

    Budget createBudget(long communityId, int year) {
        requireChangeable(communityId);
        try {
            return repository.budget(repository.insertBudget(communityId, year)).orElseThrow();
        } catch (DuplicateKeyException _) {
            throw new FieldValidationException("year", "Unique");
        }
    }

    BudgetDetails saveLines(long budgetId, int version, List<LineData> lines) {
        Budget budget = draft(budgetId);
        for (LineData line : lines) {
            if (line.kind() == LineKind.COST && (line.costTypeId() == null
                    || !repository.costTypeExists(line.costTypeId()))) {
                throw new FieldValidationException("lines", "CostTypeExists");
            }
            if (line.kind() == LineKind.RESERVE && (line.reserveId() == null
                    || !repository.reserveOf(line.reserveId(), budget.communityId()))) {
                throw new FieldValidationException("lines", "ReserveOfCommunity");
            }
        }
        if (!repository.touchBudget(budgetId, version)) {
            throw new ConcurrentModificationException();
        }
        repository.replaceLines(budgetId, lines.stream().map(l -> new LineData(l.kind(),
                l.kind() == LineKind.COST ? l.costTypeId() : null, l.kind() == LineKind.RESERVE ? l.reserveId() : null,
                l.description(), l.amount(), l.key())).toList());
        return budget(budgetId);
    }

    void deleteBudget(long budgetId, int version) {
        draft(budgetId);
        if (!repository.deleteBudget(budgetId, version)) {
            throw new ConcurrentModificationException();
        }
    }

    /**
     * Activates a resolved budget from a month on (decision 105): the shares must add up to the total and every unit
     * with a share must have an owner; the house money per unit is stored and charged up to the current month.
     */
    BudgetDetails activate(long budgetId, int version, YearMonth from, boolean continues, LocalDate resolutionDate,
            String resolutionReference) {
        Budget budget = draft(budgetId);
        if (from.getYear() != budget.year()) {
            throw new FieldValidationException("activeFrom", "BudgetYear");
        }
        Community community = get(budget.communityId());
        List<UnitRow> units = budgetUnits(community, budget.year());
        BigDecimal shares = units.stream().map(UnitRow::share).reduce(BigDecimal.ZERO, BigDecimal::add);
        if (shares.compareTo(community.totalShares()) != 0) {
            throw new ConflictException(ProblemCodes.SHARES_INCOMPLETE,
                    "The co-ownership shares of the units do not add up to the total of the community.");
        }
        LocalDate start = from.atDay(1);
        for (UnitRow unit : units) {
            if (repository.owners(unit.id(), start, start).isEmpty()) {
                throw new ConflictException(ProblemCodes.UNIT_WITHOUT_OWNER, "A unit of the community has no owner.");
            }
        }
        List<BudgetLine> lines = repository.lines(budgetId);
        BudgetCalculator.Result result = calculate(lines, units);
        if (result.yearTotal().signum() == 0) {
            throw new FieldValidationException("lines", "NotEmpty");
        }
        if (!repository.activate(budgetId, version, start, continues, resolutionDate, resolutionReference,
                OffsetDateTime.now(clock).withOffsetSameInstant(ZoneOffset.UTC))) {
            throw new ConcurrentModificationException();
        }
        repository.replaceOthers(community.id(), budgetId);
        repository.storeUnitAmounts(budgetId, result.units());
        ensureAccounts(community, units.stream().map(UnitRow::id).toList(), start);
        generate(community.id());
        return budget(budgetId);
    }

    /**
     * Charges the house money of the community's budgets up to the current month; idempotent (one charge per unit
     * account and month). A budget applies from its first month until the next activated budget starts; after its
     * year only if it continues (decision 105). The charge goes to the unit account valid on the due date.
     */
    int generate(long communityId) {
        List<Budget> budgets = repository.chargeableBudgets().stream().filter(b -> b.communityId() == communityId)
                .sorted(Comparator.comparing(Budget::activeFrom)).toList();
        YearMonth current = YearMonth.now(clock);
        Jurisdiction jurisdiction = repository.community(communityId)
                .map(c -> jurisdictions.ofProperty(c.propertyId())).orElse(Jurisdiction.DE);
        int created = 0;
        for (int i = 0; i < budgets.size(); i++) {
            Budget budget = budgets.get(i);
            YearMonth first = YearMonth.from(budget.activeFrom());
            YearMonth last = budget.continues() ? current : YearMonth.of(budget.year(), 12);
            if (i + 1 < budgets.size()) {
                YearMonth next = YearMonth.from(budgets.get(i + 1).activeFrom()).minusMonths(1);
                last = last.isAfter(next) ? next : last;
            }
            last = last.isAfter(current) ? current : last;
            Map<Long, BigDecimal> amounts = repository.monthlyAmounts(budget.id());
            for (YearMonth month = first; !month.isAfter(last); month = month.plusMonths(1)) {
                LocalDate due = UnitAccountLedger.houseMoneyDue(month, jurisdiction);
                for (Map.Entry<Long, BigDecimal> unit : amounts.entrySet()) {
                    Long account = repository.accountOn(unit.getKey(), due).orElse(null);
                    if (account != null && ledger.chargeHouseMoney(account, budget.id(), month, unit.getValue(), due)) {
                        created++;
                    }
                }
            }
        }
        return created;
    }

    /** The communities whose house money is charged every night. */
    @Transactional(readOnly = true)
    List<Long> communityIds() {
        return repository.communities().stream().map(Community::id).toList();
    }

    // Special levies

    @Transactional(readOnly = true)
    List<SpecialLevy> specialLevies(long communityId) {
        get(communityId);
        return repository.specialLevies(communityId);
    }

    /**
     * A resolved special levy (decision 107): split by the key, each unit's part rounded to cents, the rounding
     * difference to the unit with the largest basis; charged to the unit account valid on the due date.
     */
    SpecialLevy chargeSpecialLevy(long communityId, SpecialLevy levy) {
        Community community = requireChangeable(communityId);
        if (levy.reserveId() != null && !repository.reserveOf(levy.reserveId(), communityId)) {
            throw new FieldValidationException("reserveId", "ReserveOfCommunity");
        }
        List<UnitRow> units = repository.units(community.propertyId(), levy.dueDate()).stream()
                .filter(u -> u.share() != null && u.share().signum() > 0).toList();
        List<BudgetCalculator.UnitInput> inputs = units.stream()
                .map(u -> new BudgetCalculator.UnitInput(u.id(), u.share(), u.area())).toList();
        BigDecimal total = inputs.stream().map(u -> BudgetCalculator.basis(u, levy.key()))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        if (total.signum() == 0) {
            throw new FieldValidationException("allocationKey", "KeyBasis");
        }
        long id = repository.insertSpecialLevy(communityId, levy);
        ensureAccounts(community, units.stream().map(UnitRow::id).toList(), levy.dueDate());
        List<BigDecimal> parts = new ArrayList<>();
        int largest = 0;
        for (int i = 0; i < inputs.size(); i++) {
            BigDecimal basis = BudgetCalculator.basis(inputs.get(i), levy.key());
            parts.add(levy.amount().multiply(basis).divide(total, 2, RoundingMode.HALF_UP));
            if (basis.compareTo(BudgetCalculator.basis(inputs.get(largest), levy.key())) > 0) {
                largest = i;
            }
        }
        BigDecimal difference = levy.amount().subtract(parts.stream().reduce(BigDecimal.ZERO, BigDecimal::add));
        parts.set(largest, parts.get(largest).add(difference));
        for (int i = 0; i < inputs.size(); i++) {
            long account = repository.accountOn(inputs.get(i).unitId(), levy.dueDate()).orElseThrow();
            if (parts.get(i).signum() > 0) {
                ledger.charge(account, UnitAccountLedger.Kind.SPECIAL_LEVY, parts.get(i), levy.dueDate(),
                        levy.dueDate(), levy.dueDate(), "Sonderumlage: " + levy.purpose(), id);
            }
        }
        return repository.specialLevies(communityId).stream().filter(l -> l.id() == id).findFirst().orElseThrow();
    }

    // Unit accounts

    @Transactional(readOnly = true)
    List<UnitAccount> unitAccounts(long communityId) {
        get(communityId);
        return repository.unitAccounts(communityId);
    }

    @Transactional(readOnly = true)
    UnitAccount unitAccount(long id) {
        return repository.unitAccount(id).orElseThrow(CondominiumService::notFound);
    }

    @Transactional(readOnly = true)
    UnitAccountLedger.Account account(long unitAccountId) {
        unitAccount(unitAccountId);
        return ledger.account(unitAccountId);
    }

    /** A manual charge with reason, e.g. a correction (decision 105). */
    UnitAccountLedger.Account chargeManual(long unitAccountId, BigDecimal amount, LocalDate dueDate,
            String description) {
        UnitAccount account = unitAccount(unitAccountId);
        requireChangeable(account.communityId());
        ledger.charge(unitAccountId, UnitAccountLedger.Kind.OTHER, amount, dueDate, dueDate, dueDate, description,
                null);
        return ledger.account(unitAccountId);
    }

    /**
     * An owner change at the transfer date (land register, decision 106): the unit's account ends the day before,
     * a new one starts; arrears stay on the old account. The ownerships themselves are kept in the property.
     */
    List<UnitAccount> ownerChange(long communityId, long unitId, LocalDate transfer) {
        Community community = requireChangeable(communityId);
        if (repository.units(community.propertyId(), transfer).stream().noneMatch(u -> u.id() == unitId)) {
            throw new FieldValidationException("unitId", "UnitOfProperty");
        }
        var last = repository.lastAccount(unitId);
        if (last.isPresent() && !transfer.isAfter(last.get().validFrom())) {
            throw new FieldValidationException("transferDate", "AfterAccountStart");
        }
        last.ifPresent(a -> repository.endUnitAccount(a.id(), transfer.minusDays(1)));
        repository.insertUnitAccount(communityId, unitId, transfer);
        return repository.unitAccounts(communityId);
    }

    private void ensureAccounts(Community community, List<Long> unitIds, LocalDate from) {
        LocalDate start = community.managementStart() != null && community.managementStart().isBefore(from)
                ? community.managementStart() : from;
        for (long unitId : unitIds) {
            if (repository.lastAccount(unitId).isEmpty()) {
                repository.insertUnitAccount(community.id(), unitId, start);
            }
        }
    }

    /** Units with a co-ownership share on 1 January of the year. */
    private List<UnitRow> budgetUnits(Community community, int year) {
        return repository.units(community.propertyId(), LocalDate.of(year, 1, 1)).stream()
                .filter(u -> u.share() != null && u.share().signum() > 0).toList();
    }

    private static BudgetCalculator.Result calculate(List<BudgetLine> lines, List<UnitRow> units) {
        return BudgetCalculator.calculate(
                lines.stream().map(l -> new BudgetCalculator.Line(l.id(), l.amount(), l.key())).toList(),
                units.stream().map(u -> new BudgetCalculator.UnitInput(u.id(), u.share(), u.area())).toList());
    }

    private Budget draft(long budgetId) {
        Budget budget = repository.budget(budgetId).orElseThrow(CondominiumService::notFound);
        requireChangeable(budget.communityId());
        if (budget.status() != BudgetStatus.DRAFT) {
            throw new ConflictException(ProblemCodes.BUDGET_NOT_DRAFT, "Only draft budgets can be changed.");
        }
        return budget;
    }

    private Community requireChangeable(long communityId) {
        Community community = get(communityId);
        if (community.propertyArchived()) {
            throw archived();
        }
        return community;
    }

    private LocalDate today() {
        return LocalDate.now(clock);
    }

    private static ConflictException archived() {
        return new ConflictException(ProblemCodes.PROPERTY_ARCHIVED, "Archived properties are read-only.");
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND);
    }
}
