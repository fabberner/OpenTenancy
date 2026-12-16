package org.opentenancy.tenancy;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

import org.opentenancy.jurisdiction.Jurisdictions;
import org.opentenancy.jurisdiction.LegalArea;
import org.opentenancy.shared.api.ConcurrentModificationException;
import org.opentenancy.shared.api.ConflictException;
import org.opentenancy.shared.api.FieldValidationException;
import org.opentenancy.shared.api.ProblemCodes;
import org.opentenancy.shared.process.ProcessSignal;
import org.opentenancy.tenancy.RentIncreaseRepository.IndexValue;
import org.opentenancy.tenancy.RentIncreaseRepository.Kind;
import org.opentenancy.tenancy.RentIncreaseRepository.RentIncrease;
import org.opentenancy.tenancy.RentIncreaseRepository.Status;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** Index and comparative rent increases, stepped rents and the price index (requirement 010). */
@Service
@Transactional
class RentIncreaseService {

    private final RentIncreaseRepository increases;
    private final LeaseRepository leases;
    private final LeasePartsRepository parts;
    private final ApplicationEventPublisher events;
    private final Jurisdictions jurisdictions;
    private final Clock clock;

    RentIncreaseService(RentIncreaseRepository increases, LeaseRepository leases, LeasePartsRepository parts,
            ApplicationEventPublisher events, Jurisdictions jurisdictions, Clock clock) {
        this.increases = increases;
        this.leases = leases;
        this.parts = parts;
        this.events = events;
        this.jurisdictions = jurisdictions;
        this.clock = clock;
    }

    /** Rent increases follow German law only; elsewhere rent changes are entered as rent terms (decision 199). */
    private boolean covered(Lease lease) {
        return jurisdictions.ofProperty(lease.propertyId()).covers(LegalArea.RENT_INCREASE);
    }

    LocalDate today() {
        return LocalDate.now(clock);
    }

    /** What a lease allows next: the earliest dates and the maximum base rent. */
    record Option(LeaseSummary lease, RentType rentType, BigDecimal currentBaseRent, LocalDate lastChange,
            LocalDate earliestDeclaration, LocalDate earliestEffect, BigDecimal maxBaseRent, IndexValue latestIndex,
            BigDecimal indexBase, RentTerm nextStep, boolean subsidized, RentIncrease open) {
    }

    // Price index

    @Transactional(readOnly = true)
    List<IndexValue> indexValues() {
        return increases.indexValues();
    }

    void saveIndexValue(LocalDate month, BigDecimal value) {
        increases.saveIndexValue(month.withDayOfMonth(1), value);
    }

    void deleteIndexValue(LocalDate month) {
        if (!increases.deleteIndexValue(month.withDayOfMonth(1))) {
            throw notFound();
        }
    }

    // Overview

    /** Running leases with their next possible adjustment, the earliest effect first. */
    @Transactional(readOnly = true)
    List<Option> overview() {
        LocalDate today = today();
        Map<Long, RentIncrease> open = increases.findOpen().stream()
                .collect(Collectors.toMap(RentIncrease::leaseId, i -> i, (a, b) -> a));
        Optional<IndexValue> latest = increases.latestIndexValue();
        List<Option> options = new ArrayList<>();
        for (LeaseSummary summary : leases.findActiveSummaries(today)) {
            Lease lease = summary.lease();
            if (!covered(lease)) {
                continue;
            }
            List<RentTerm> terms = parts.terms(lease.id());
            RentTerm current = currentTerm(terms, today);
            if (current == null) {
                continue;
            }
            BigDecimal base = current.amountOf(RentComponentType.BASE_RENT);
            LocalDate lastChange = lastChange(terms, today);
            boolean subsidized = increases.subsidized(lease.id());
            Option option = switch (lease.data().rentType()) {
                case INDEX -> {
                    IndexBase indexBase = indexBase(lease);
                    LocalDate effect = RentIncreaseRules.earliestIndexEffect(lastChange);
                    BigDecimal max = latest.isPresent() && indexBase.value() != null
                            ? RentIncreaseRules.indexRent(base, indexBase.value(), latest.get().value()) : null;
                    yield new Option(summary, RentType.INDEX, base, lastChange, null, effect, max,
                            latest.orElse(null), indexBase.value(), null, subsidized, open.get(lease.id()));
                }
                case STANDARD -> {
                    LocalDate declaration = RentIncreaseRules.earliestComparativeDeclaration(lastChange);
                    LocalDate effect = max(RentIncreaseRules.earliestComparativeEffect(lastChange),
                            RentIncreaseRules.comparativeEffectiveDate(max(declaration, today)));
                    yield new Option(summary, RentType.STANDARD, base, lastChange, declaration, effect,
                            cappedRent(lease, terms, effect), null, null, null, subsidized, open.get(lease.id()));
                }
                case STEPPED -> new Option(summary, RentType.STEPPED, base, lastChange, null, null, null, null,
                        null, terms.stream().filter(t -> t.validFrom().isAfter(today)).findFirst().orElse(null),
                        subsidized, null);
            };
            options.add(option);
        }
        options.sort(Comparator.comparing((Option o) -> o.earliestEffect() == null ? LocalDate.MAX
                : o.earliestEffect()).thenComparing(o -> o.lease().lease().id()));
        return options;
    }

    // Increases of a lease

    @Transactional(readOnly = true)
    List<RentIncrease> list(long leaseId) {
        leases.find(leaseId).orElseThrow(RentIncreaseService::notFound);
        return increases.findByLease(leaseId);
    }

    /**
     * A draft increase: index leases from the index of the given month, standard leases to the comparative rent
     * with justification. The maximum is computed and enforced.
     */
    RentIncrease create(long leaseId, Kind kind, BigDecimal newBaseRent, String justification,
            LocalDate indexNewMonth) {
        Lease lease = requireAdjustable(leaseId);
        if (increases.findByLease(leaseId).stream().anyMatch(RentIncrease::open)) {
            throw new ConflictException(ProblemCodes.RENT_INCREASE_OPEN,
                    "The lease already has an open rent increase.");
        }
        LocalDate today = today();
        List<RentTerm> terms = parts.terms(leaseId);
        BigDecimal current = currentTerm(terms, today).amountOf(RentComponentType.BASE_RENT);
        if (newBaseRent.compareTo(current) <= 0) {
            throw new FieldValidationException("newBaseRent", "AboveCurrentRent");
        }
        if (kind == Kind.INDEX) {
            if (lease.data().rentType() != RentType.INDEX) {
                throw new FieldValidationException("kind", "RentTypeMismatch");
            }
            if (indexNewMonth == null) {
                throw new FieldValidationException("indexNewMonth", "NotNull");
            }
            IndexValue newIndex = increases.indexValue(indexNewMonth.withDayOfMonth(1))
                    .orElseThrow(() -> new FieldValidationException("indexNewMonth", "IndexValueMissing"));
            IndexBase base = indexBase(lease);
            if (base.value() == null) {
                throw new FieldValidationException("indexNewMonth", "IndexBaseMissing");
            }
            BigDecimal max = RentIncreaseRules.indexRent(current, base.value(), newIndex.value());
            if (newBaseRent.compareTo(max) > 0) {
                throw new FieldValidationException("newBaseRent", "AboveIndexChange");
            }
            return find(leaseId, increases.insert(leaseId, kind, current, newBaseRent, max, base.month(),
                    base.value(), newIndex.month(), newIndex.value(), blankToNull(justification)));
        }
        if (lease.data().rentType() != RentType.STANDARD) {
            throw new FieldValidationException("kind", "RentTypeMismatch");
        }
        if (justification == null || justification.isBlank()) {
            throw new FieldValidationException("justification", "NotBlank");
        }
        LocalDate effect = max(RentIncreaseRules.earliestComparativeEffect(lastChange(terms, today)),
                RentIncreaseRules.comparativeEffectiveDate(today));
        BigDecimal max = cappedRent(lease, terms, effect);
        if (newBaseRent.compareTo(max) > 0) {
            throw new FieldValidationException("newBaseRent", "AboveCappingLimit");
        }
        return find(leaseId, increases.insert(leaseId, kind, current, newBaseRent, max, null, null, null, null,
                justification.strip()));
    }

    /**
     * The tenant received the declaration. Index rent takes effect from the month after next (new rent term right
     * away); comparative rent needs the tenant's consent until the end of the second month.
     */
    RentIncrease declare(long leaseId, long id, int version, LocalDate receivedDate) {
        Lease lease = requireAdjustable(leaseId);
        RentIncrease increase = find(leaseId, id);
        if (increase.status() != Status.DRAFT) {
            throw new ConflictException(ProblemCodes.RENT_INCREASE_STATUS, "Only drafts can be declared.");
        }
        List<RentTerm> terms = parts.terms(leaseId);
        Declaration declaration = declaration(lease, increase, terms, receivedDate);
        if (increase.kind() == Kind.INDEX) {
            long term = createTerm(leaseId, terms, declaration.effectiveDate(), RentTermReason.INDEX, increase);
            if (!increases.declare(id, version, receivedDate, declaration.effectiveDate(), null,
                    increase.maxBaseRent(), Status.EFFECTIVE, term)) {
                throw new ConcurrentModificationException();
            }
            events.publishEvent(new LeaseChanged(leaseId));
            // An index increase is effective with the declaration (requirement 062).
            signal("declared", leaseId, id);
            signal("effective", leaseId, id);
            return find(leaseId, id);
        }
        if (!increases.declare(id, version, receivedDate, declaration.effectiveDate(),
                declaration.consentDeadline(), declaration.maxBaseRent(), Status.DECLARED, null)) {
            throw new ConcurrentModificationException();
        }
        signal("declared", leaseId, id);
        return find(leaseId, id);
    }

    /** Effective date, consent deadline and maximum of a declaration received on the date. */
    private record Declaration(LocalDate effectiveDate, LocalDate consentDeadline, BigDecimal maxBaseRent) {
    }

    /** Checks the waiting periods, the lease end and the capping limit for a declaration received on the date. */
    private Declaration declaration(Lease lease, RentIncrease increase, List<RentTerm> terms,
            LocalDate receivedDate) {
        LocalDate lastChange = lastChange(terms, receivedDate);
        if (increase.kind() == Kind.INDEX) {
            LocalDate effective = RentIncreaseRules.indexEffectiveDate(receivedDate);
            if (effective.isBefore(RentIncreaseRules.earliestIndexEffect(lastChange))) {
                throw new FieldValidationException("receivedDate", "OneYearUnchanged");
            }
            requireWithinLease(lease, effective);
            return new Declaration(effective, null, increase.maxBaseRent());
        }
        if (receivedDate.isBefore(RentIncreaseRules.earliestComparativeDeclaration(lastChange))) {
            throw new FieldValidationException("receivedDate", "TooEarly");
        }
        LocalDate effective = max(RentIncreaseRules.comparativeEffectiveDate(receivedDate),
                RentIncreaseRules.earliestComparativeEffect(lastChange));
        requireWithinLease(lease, effective);
        BigDecimal max = cappedRent(lease, terms, effective);
        if (increase.newBaseRent().compareTo(max) > 0) {
            throw new FieldValidationException("newBaseRent", "AboveCappingLimit");
        }
        return new Declaration(effective, RentIncreaseRules.consentDeadline(receivedDate), max);
    }

    /** The tenant consented to a comparative rent increase: the new rent term starts on the effective date. */
    RentIncrease consent(long leaseId, long id, int version, LocalDate consentDate) {
        requireAdjustable(leaseId);
        RentIncrease increase = find(leaseId, id);
        if (increase.status() != Status.DECLARED) {
            throw new ConflictException(ProblemCodes.RENT_INCREASE_STATUS, "Only declared increases need consent.");
        }
        long term = createTerm(leaseId, parts.terms(leaseId), increase.effectiveDate(),
                RentTermReason.COMPARATIVE_RENT, increase);
        if (!increases.consent(id, version, consentDate, term)) {
            throw new ConcurrentModificationException();
        }
        events.publishEvent(new LeaseChanged(leaseId));
        signal("effective", leaseId, id);
        return find(leaseId, id);
    }

    private void signal(String param, long leaseId, long increaseId) {
        events.publishEvent(ProcessSignal.lease("RENT_INCREASE", param, leaseId, "RENT_INCREASE", increaseId));
    }

    /** The tenant refused or did not answer in time. */
    RentIncrease reject(long leaseId, long id, int version) {
        requireAdjustable(leaseId);
        find(leaseId, id);
        if (!increases.setStatus(id, version, List.of(Status.DECLARED), Status.REJECTED)) {
            throw statusOrVersion(leaseId, id, version);
        }
        return find(leaseId, id);
    }

    RentIncrease cancel(long leaseId, long id, int version) {
        requireAdjustable(leaseId);
        find(leaseId, id);
        if (!increases.setStatus(id, version, List.of(Status.DRAFT, Status.DECLARED), Status.CANCELLED)) {
            throw statusOrVersion(leaseId, id, version);
        }
        return find(leaseId, id);
    }

    // Proposals for bulk runs (requirement 026): what the single actions would do, without saving

    /**
     * What an increase or declaration of a lease would be, or the reason ({@code skip}) why none is possible; the
     * reasons are the problem and validation codes of the single actions.
     */
    record Proposal(String skip, long leaseId, BigDecimal currentBaseRent, BigDecimal newBaseRent,
            BigDecimal maxBaseRent, LocalDate effectiveDate, LocalDate consentDeadline, LocalDate indexMonth) {

        static Proposal skipped(long leaseId, String skip) {
            return new Proposal(skip, leaseId, null, null, null, null, null, null);
        }
    }

    /** An index increase from the index of the month (default: the latest index value) to its maximum. */
    @Transactional(readOnly = true)
    Proposal indexProposal(long leaseId, LocalDate indexMonth) {
        LocalDate today = today();
        Lease lease = leases.find(leaseId).orElse(null);
        String blocked = blocked(lease, RentType.INDEX);
        if (blocked != null) {
            return Proposal.skipped(leaseId, blocked);
        }
        Optional<IndexValue> newIndex = indexMonth == null ? increases.latestIndexValue()
                : increases.indexValue(indexMonth.withDayOfMonth(1));
        IndexBase base = indexBase(lease);
        if (newIndex.isEmpty()) {
            return Proposal.skipped(leaseId, "IndexValueMissing");
        }
        if (base.value() == null) {
            return Proposal.skipped(leaseId, "IndexBaseMissing");
        }
        List<RentTerm> terms = parts.terms(leaseId);
        BigDecimal current = currentTerm(terms, today).amountOf(RentComponentType.BASE_RENT);
        BigDecimal max = RentIncreaseRules.indexRent(current, base.value(), newIndex.get().value());
        if (max.compareTo(current) <= 0) {
            return Proposal.skipped(leaseId, "NO_INCREASE");
        }
        LocalDate effective = max(RentIncreaseRules.earliestIndexEffect(lastChange(terms, today)),
                RentIncreaseRules.indexEffectiveDate(today));
        return new Proposal(null, leaseId, current, max, max, effective, null, newIndex.get().month());
    }

    /**
     * A comparative increase to the target rent (€ per m² of the lease's units, or a percentage of the current rent),
     * capped by the capping limit, for a declaration the tenant receives on the date.
     */
    @Transactional(readOnly = true)
    Proposal comparativeProposal(long leaseId, LocalDate receivedDate, BigDecimal perSquareMeter,
            BigDecimal percentage) {
        Lease lease = leases.find(leaseId).orElse(null);
        String blocked = blocked(lease, RentType.STANDARD);
        if (blocked != null) {
            return Proposal.skipped(leaseId, blocked);
        }
        List<RentTerm> terms = parts.terms(leaseId);
        BigDecimal current = currentTerm(terms, today()).amountOf(RentComponentType.BASE_RENT);
        LocalDate lastChange = lastChange(terms, receivedDate);
        LocalDate effective = RentIncreaseRules.comparativeEffectiveDate(receivedDate);
        if (receivedDate.isBefore(RentIncreaseRules.earliestComparativeDeclaration(lastChange))
                || effective.isBefore(RentIncreaseRules.earliestComparativeEffect(lastChange))) {
            return Proposal.skipped(leaseId, "WAITING_PERIOD");
        }
        if (lease.data().endDate() != null && effective.isAfter(lease.data().endDate())) {
            return Proposal.skipped(leaseId, "AfterLeaseEnd");
        }
        BigDecimal area = null;
        if (perSquareMeter != null) {
            List<BigDecimal> areas = leases.units(leaseId).stream().map(LeaseUnit::areaSqm).toList();
            if (areas.isEmpty() || areas.stream().anyMatch(java.util.Objects::isNull)) {
                return Proposal.skipped(leaseId, "AREA_MISSING");
            }
            area = areas.stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        }
        BigDecimal capped = cappedRent(lease, terms, effective);
        BigDecimal proposed = ComparativeRentProposal.propose(current, capped, area, perSquareMeter, percentage);
        if (proposed.compareTo(current) <= 0) {
            return Proposal.skipped(leaseId, "NO_INCREASE");
        }
        return new Proposal(null, leaseId, current, proposed, capped, effective,
                RentIncreaseRules.consentDeadline(receivedDate), null);
    }

    /** Recording the receipt of a draft on the date: the effective date, or why it is not possible. */
    @Transactional(readOnly = true)
    Proposal declarationProposal(long increaseId, LocalDate receivedDate) {
        RentIncrease increase = increases.findById(increaseId).orElse(null);
        if (increase == null) {
            return Proposal.skipped(0, "NOT_FOUND");
        }
        long leaseId = increase.leaseId();
        if (increase.status() != Status.DRAFT) {
            return Proposal.skipped(leaseId, ProblemCodes.RENT_INCREASE_STATUS);
        }
        Lease lease = leases.find(leaseId).orElse(null);
        String blocked = blocked(lease, null);
        if (blocked != null) {
            return Proposal.skipped(leaseId, blocked);
        }
        try {
            Declaration declaration = declaration(lease, increase, parts.terms(leaseId), receivedDate);
            return new Proposal(null, leaseId, increase.currentBaseRent(), increase.newBaseRent(),
                    declaration.maxBaseRent(), declaration.effectiveDate(), declaration.consentDeadline(), null);
        } catch (FieldValidationException e) {
            return Proposal.skipped(leaseId, e.code());
        }
    }

    /** A rent increase by its ID, for bulk runs that select increases. */
    @Transactional(readOnly = true)
    Optional<RentIncrease> increase(long id) {
        return increases.findById(id);
    }

    /** Why a lease cannot get an increase of the rent type (null: any), mirroring {@link #requireAdjustable}. */
    private String blocked(Lease lease, RentType rentType) {
        if (lease == null) {
            return "NOT_FOUND";
        }
        if (lease.propertyArchived()) {
            return ProblemCodes.PROPERTY_ARCHIVED;
        }
        if (!covered(lease)) {
            return ProblemCodes.LEGAL_AREA_NOT_COVERED;
        }
        if (!lease.activated() || lease.status(today()) == LeaseStatus.ENDED
                || lease.data().rentType() == RentType.STEPPED || increases.subsidized(lease.id())) {
            return ProblemCodes.RENT_INCREASE_NOT_POSSIBLE;
        }
        if (rentType != null && lease.data().rentType() != rentType) {
            return "RentTypeMismatch";
        }
        if (rentType != null && increases.findByLease(lease.id()).stream().anyMatch(RentIncrease::open)) {
            return ProblemCodes.RENT_INCREASE_OPEN;
        }
        return null;
    }

    // Helpers

    /** The new rent term: the components of the term valid on the effective date, with the new base rent. */
    private long createTerm(long leaseId, List<RentTerm> terms, LocalDate effective, RentTermReason reason,
            RentIncrease increase) {
        RentTerm before = terms.stream().filter(t -> t.validOn(effective.minusDays(1))).findFirst()
                .orElse(terms.getLast());
        List<RentComponent> components = before.components().stream()
                .map(c -> c.type() == RentComponentType.BASE_RENT
                        ? new RentComponent(c.type(), increase.newBaseRent(), c.description()) : c)
                .toList();
        if (terms.stream().anyMatch(t -> t.validFrom().equals(effective))) {
            throw new ConflictException(ProblemCodes.RENT_INCREASE_STATUS,
                    "The lease already has a rent change on the effective date.");
        }
        String justification = increase.kind() == Kind.INDEX
                ? "Index " + increase.indexOldValue() + " → " + increase.indexNewValue() : increase.justification();
        return parts.insertTerm(leaseId, effective, reason, justification, components);
    }

    /** Base rent three years before the effective date, plus modernization increases since (§ 558 (3) BGB). */
    private BigDecimal cappedRent(Lease lease, List<RentTerm> terms, LocalDate effective) {
        LocalDate threeYearsBefore = effective.minusYears(3);
        RentTerm then = terms.stream().filter(t -> t.validOn(threeYearsBefore)).findFirst().orElse(terms.getFirst());
        BigDecimal modernization = BigDecimal.ZERO;
        for (int i = 1; i < terms.size(); i++) {
            RentTerm term = terms.get(i);
            if (term.reason() == RentTermReason.MODERNIZATION && term.validFrom().isAfter(threeYearsBefore)
                    && !term.validFrom().isAfter(effective)) {
                modernization = modernization.add(term.amountOf(RentComponentType.BASE_RENT)
                        .subtract(terms.get(i - 1).amountOf(RentComponentType.BASE_RENT)));
            }
        }
        return RentIncreaseRules.cappedRent(then.amountOf(RentComponentType.BASE_RENT),
                increases.cappingLimit(lease.id()), modernization);
    }

    /**
     * Start of the latest rent change up to the day; modernization increases and prepayment adjustments are not
     * counted (§ 558 (1) BGB).
     */
    private static LocalDate lastChange(List<RentTerm> terms, LocalDate day) {
        return terms.stream().filter(t -> !t.validFrom().isAfter(day))
                .filter(t -> t.reason() != RentTermReason.MODERNIZATION
                        && t.reason() != RentTermReason.PREPAYMENT_ADJUSTMENT)
                .map(RentTerm::validFrom).max(LocalDate::compareTo).orElse(terms.getFirst().validFrom());
    }

    private static RentTerm currentTerm(List<RentTerm> terms, LocalDate today) {
        if (terms.isEmpty()) {
            return null;
        }
        return terms.stream().filter(t -> t.validOn(today)).findFirst()
                .orElse(terms.getFirst().validFrom().isAfter(today) ? terms.getFirst() : terms.getLast());
    }

    /** The index the next index increase is based on: the last increase's new index or the lease's base. */
    private record IndexBase(LocalDate month, BigDecimal value) {
    }

    private IndexBase indexBase(Lease lease) {
        return increases.lastEffectiveIndex(lease.id())
                .map(i -> new IndexBase(i.indexNewMonth(), i.indexNewValue()))
                .orElse(new IndexBase(lease.data().indexBaseMonth(), lease.data().indexBaseValue()));
    }

    /** Activated, running, not stepped, not subsidized; the property is not archived. */
    private Lease requireAdjustable(long leaseId) {
        leases.lock(leaseId);
        Lease lease = leases.find(leaseId).orElseThrow(RentIncreaseService::notFound);
        if (lease.propertyArchived()) {
            throw new ConflictException(ProblemCodes.PROPERTY_ARCHIVED,
                    "The property is archived. Restore it before changing it.");
        }
        jurisdictions.ofProperty(lease.propertyId()).require(LegalArea.RENT_INCREASE);
        if (!lease.activated() || lease.status(today()) == LeaseStatus.ENDED) {
            throw new ConflictException(ProblemCodes.RENT_INCREASE_NOT_POSSIBLE,
                    "Rent increases are possible for activated, running leases only.");
        }
        if (lease.data().rentType() == RentType.STEPPED) {
            throw new ConflictException(ProblemCodes.RENT_INCREASE_NOT_POSSIBLE,
                    "A stepped rent changes by its steps only.");
        }
        if (increases.subsidized(leaseId)) {
            throw new ConflictException(ProblemCodes.RENT_INCREASE_NOT_POSSIBLE,
                    "Rent increases of subsidized housing are not supported.");
        }
        return lease;
    }

    private static void requireWithinLease(Lease lease, LocalDate effective) {
        if (lease.data().endDate() != null && effective.isAfter(lease.data().endDate())) {
            throw new FieldValidationException("receivedDate", "AfterLeaseEnd");
        }
    }

    private RentIncrease find(long leaseId, long id) {
        return increases.find(leaseId, id).orElseThrow(RentIncreaseService::notFound);
    }

    private RuntimeException statusOrVersion(long leaseId, long id, int version) {
        return find(leaseId, id).version() != version ? new ConcurrentModificationException()
                : new ConflictException(ProblemCodes.RENT_INCREASE_STATUS, "Not possible in the current status.");
    }

    private static LocalDate max(LocalDate a, LocalDate b) {
        return a.isAfter(b) ? a : b;
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND);
    }
}
