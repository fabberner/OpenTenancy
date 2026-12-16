package org.opentenancy.tenancy;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

import org.opentenancy.jurisdiction.Jurisdictions;
import org.opentenancy.jurisdiction.LegalArea;
import org.opentenancy.shared.api.ConcurrentModificationException;
import org.opentenancy.shared.api.ConflictException;
import org.opentenancy.shared.api.FieldValidationException;
import org.opentenancy.shared.api.PageQuery;
import org.opentenancy.shared.api.PageResponse;
import org.opentenancy.shared.api.ProblemCodes;
import org.opentenancy.shared.appointment.ObjectDeleting;
import org.opentenancy.shared.process.ProcessSignal;
import org.opentenancy.tenancy.LeaseApi.DepositRequest;
import org.opentenancy.tenancy.LeaseApi.LeaseCreateRequest;
import org.opentenancy.tenancy.LeaseApi.LeaseUpdateRequest;
import org.opentenancy.tenancy.LeaseApi.OccupancyRequest;
import org.opentenancy.tenancy.LeaseApi.PartyRequest;
import org.opentenancy.tenancy.LeaseApi.RentComponentRequest;
import org.opentenancy.tenancy.LeaseApi.RentStepRequest;
import org.opentenancy.tenancy.LeaseApi.RentTermRequest;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** Business rules for leases and their parts (requirement 006). */
@Service
@Transactional
class LeaseService {

    private final LeaseRepository leases;
    private final LeasePartsRepository parts;
    private final ApplicationEventPublisher events;
    private final Jurisdictions jurisdictions;
    private final Clock clock;

    LeaseService(LeaseRepository leases, LeasePartsRepository parts, ApplicationEventPublisher events,
            Jurisdictions jurisdictions, Clock clock) {
        this.leases = leases;
        this.parts = parts;
        this.events = events;
        this.jurisdictions = jurisdictions;
        this.clock = clock;
    }

    LocalDate today() {
        return LocalDate.now(clock);
    }

    @Transactional(readOnly = true)
    PageResponse<LeaseSummary> list(PageQuery query, LeaseStatus status, Long propertyId) {
        return leases.list(query, status, propertyId, today());
    }

    PageResponse<LeaseSummary> list(PageQuery query, List<LeaseStatus> statuses, List<Long> propertyIds) {
        return leases.list(query, statuses, propertyIds, today());
    }

    @Transactional(readOnly = true)
    List<LeaseSummary> listByProperty(long propertyId) {
        leases.propertyArchived(propertyId).orElseThrow(LeaseService::notFound);
        return leases.findByProperty(propertyId, today());
    }

    /** Leases and vacancy periods of a unit (requirement 058). */
    record UnitOccupancy(List<LeaseSummary> leases, OccupancyTimeline.Result timeline) {
    }

    @Transactional(readOnly = true)
    UnitOccupancy occupancyOfUnit(long unitId) {
        if (!leases.unitExists(unitId)) {
            throw notFound();
        }
        List<LeaseSummary> found = leases.findByUnit(unitId, today());
        List<OccupancyTimeline.Period> periods = found.stream().map(s -> new OccupancyTimeline.Period(s.lease().id(),
                s.lease().data().startDate(), s.lease().data().endDate(), s.lease().activated())).toList();
        return new UnitOccupancy(found, OccupancyTimeline.of(periods, today()));
    }

    @Transactional(readOnly = true)
    List<LeaseSummary> listByContact(long contactId) {
        if (!leases.contactExists(contactId)) {
            throw notFound();
        }
        return leases.findByContact(contactId, today());
    }

    @Transactional(readOnly = true)
    LeaseDetails get(long id) {
        Lease lease = leases.find(id).orElseThrow(LeaseService::notFound);
        return new LeaseDetails(lease, leases.units(id), parts.parties(id), parts.terms(id),
                parts.deposit(id).orElse(null), parts.occupancy(id), jurisdictions.ofProperty(lease.propertyId()));
    }

    /** Creates the lease with its initial rent term, parties, deposit and occupancy; optionally activates it. */
    LeaseDetails create(LeaseCreateRequest request) {
        long propertyId = request.propertyId();
        requireChangeableProperty(propertyId);
        LeaseData data = request.toData();
        validatePeriod(data);
        Set<Long> unitIds = requireUnits(propertyId, request.unitIds());
        for (PartyRequest party : request.parties()) {
            requireContact(party.contactId(), "parties");
        }
        List<RentComponent> components = components(request.rentComponents(), "rentComponents");
        if (request.activate() && request.parties().stream().noneMatch(p -> p.role() == PartyRole.TENANT)) {
            throw new FieldValidationException("parties", "TenantRequired");
        }
        requireSteppedRent(data, request.steps());

        long id = leases.insert(propertyId, data);
        leases.replaceUnits(id, unitIds);
        for (PartyRequest party : request.parties()) {
            parts.insertParty(id, party.contactId(), party.role(), party.validFrom(), party.validTo());
        }
        parts.insertTerm(id, data.startDate(), RentTermReason.INITIAL, null, components);
        if (request.steps() != null && !request.steps().isEmpty()) {
            saveSteps(id, propertyId, data, request.steps(), false);
        }
        if (request.deposit() != null) {
            parts.insertDeposit(id, request.deposit().toDeposit());
        }
        if (request.numberOfPersons() != null) {
            parts.insertOccupancy(id, data.startDate(), request.numberOfPersons());
        }
        if (request.activate()) {
            requireNoOverlap(id, unitIds, data);
            leases.activate(id, 0);
            changed(id);
            events.publishEvent(ProcessSignal.lease("ACTIVATE_LEASE", null, id, "LEASE", id));
        }
        return get(id);
    }

    /**
     * Changes the lease and its units. A new start date moves the initial rent term and the first occupancy period;
     * rent terms must stay within the lease period.
     */
    LeaseDetails update(long id, LeaseUpdateRequest request) {
        Lease lease = requireChangeable(id);
        LeaseData data = request.toData();
        validatePeriod(data);
        Set<Long> unitIds = requireUnits(lease.propertyId(), request.unitIds());
        requireSteppedRent(data, request.steps());
        // With steps in the request, the future steps are replaced and checked as steps below.
        List<RentTerm> terms = parts.terms(id).stream()
                .filter(t -> request.steps() == null || !futureStep(t)).toList();
        if (terms.stream().anyMatch(t -> t.reason() != RentTermReason.INITIAL
                && !t.validFrom().isAfter(data.startDate()))) {
            throw new FieldValidationException("startDate", "RentTermsBeforeStart");
        }
        if (data.endDate() != null && terms.stream().anyMatch(t -> t.validFrom().isAfter(data.endDate()))) {
            throw new FieldValidationException("endDate", "RentTermsAfterEnd");
        }
        if (!leases.update(id, request.version(), data)) {
            throw new ConcurrentModificationException();
        }
        if (!data.startDate().equals(lease.data().startDate())) {
            parts.moveInitialTerm(id, data.startDate());
            parts.moveFirstOccupancy(id, lease.data().startDate(), data.startDate());
        }
        if (request.steps() != null) {
            saveSteps(id, lease.propertyId(), data, request.steps(), true);
        }
        leases.replaceUnits(id, unitIds);
        if (lease.activated()) {
            requireNoOverlap(id, unitIds, data);
            changed(id);
        }
        return get(id);
    }

    /** Activates a draft: it needs a tenant and must not overlap other leases of its units. */
    LeaseDetails activate(long id, int version) {
        Lease lease = requireChangeable(id);
        if (lease.activated()) {
            throw new ConflictException(ProblemCodes.LEASE_ALREADY_ACTIVE, "The lease is already activated.");
        }
        if (parts.parties(id).stream().noneMatch(p -> p.role() == PartyRole.TENANT)) {
            throw new ConflictException(ProblemCodes.LEASE_WITHOUT_TENANT,
                    "A lease needs at least one tenant before it can be activated.");
        }
        requireNoOverlap(id, Set.copyOf(leases.units(id).stream().map(LeaseUnit::unitId).toList()), lease.data());
        if (!leases.activate(id, version)) {
            throw new ConcurrentModificationException();
        }
        changed(id);
        events.publishEvent(ProcessSignal.lease("ACTIVATE_LEASE", null, id, "LEASE", id));
        return get(id);
    }

    /** Leases with documents (or, from requirement 007 on, charges) cannot be deleted. */
    void delete(long id, int version) {
        requireChangeable(id);
        // Requirement 216: its upcoming appointments are cancelled and the invited contacts told.
        events.publishEvent(new ObjectDeleting(ObjectDeleting.LEASE, id));
        boolean deleted;
        try {
            deleted = leases.delete(id, version);
        } catch (DataIntegrityViolationException _) {
            throw new ConflictException(ProblemCodes.LEASE_IN_USE,
                    "The lease still has documents or bookings and cannot be deleted.");
        }
        if (!deleted) {
            throw new ConcurrentModificationException();
        }
    }

    // Parties

    LeaseDetails addParty(long leaseId, PartyRequest request) {
        requireChangeable(leaseId);
        requireContact(request.contactId(), "contactId");
        parts.insertParty(leaseId, request.contactId(), request.role(), request.validFrom(), request.validTo());
        return get(leaseId);
    }

    LeaseDetails updateParty(long leaseId, long partyId, PartyRequest request) {
        requireChangeable(leaseId);
        parts.party(leaseId, partyId).orElseThrow(LeaseService::notFound);
        requireContact(request.contactId(), "contactId");
        if (!parts.updateParty(leaseId, partyId, requireVersion(request.version()), request.contactId(),
                request.role(), request.validFrom(), request.validTo())) {
            throw new ConcurrentModificationException();
        }
        return get(leaseId);
    }

    /** The last tenant of an activated lease cannot be removed. */
    LeaseDetails deleteParty(long leaseId, long partyId, int version) {
        Lease lease = requireChangeable(leaseId);
        LeaseParty party = parts.party(leaseId, partyId).orElseThrow(LeaseService::notFound);
        if (lease.activated() && party.role() == PartyRole.TENANT && parts.parties(leaseId).stream()
                .filter(p -> p.role() == PartyRole.TENANT).count() == 1) {
            throw new ConflictException(ProblemCodes.LEASE_WITHOUT_TENANT,
                    "The last tenant of an activated lease cannot be removed.");
        }
        if (!parts.deleteParty(leaseId, partyId, version)) {
            throw new ConcurrentModificationException();
        }
        return get(leaseId);
    }

    // Rent terms

    /** A new term from a date within the lease period; the initial term is created with the lease. */
    LeaseDetails addRentTerm(long leaseId, RentTermRequest request) {
        Lease lease = requireChangeable(leaseId);
        validateTerm(lease, request, null);
        try {
            parts.insertTerm(leaseId, request.validFrom(), request.reason(), blankToNull(request.justification()),
                    components(request.components(), "components"));
        } catch (DuplicateKeyException _) {
            throw new FieldValidationException("validFrom", "Unique");
        }
        changedIfActive(lease);
        return get(leaseId);
    }

    LeaseDetails updateRentTerm(long leaseId, long termId, RentTermRequest request) {
        Lease lease = requireChangeable(leaseId);
        RentTerm term = parts.term(leaseId, termId).orElseThrow(LeaseService::notFound);
        validateTerm(lease, request, term);
        boolean updated;
        try {
            updated = parts.updateTerm(leaseId, termId, requireVersion(request.version()), request.validFrom(),
                    request.reason(), blankToNull(request.justification()),
                    components(request.components(), "components"));
        } catch (DuplicateKeyException _) {
            throw new FieldValidationException("validFrom", "Unique");
        }
        if (!updated) {
            throw new ConcurrentModificationException();
        }
        changedIfActive(lease);
        return get(leaseId);
    }

    LeaseDetails deleteRentTerm(long leaseId, long termId, int version) {
        Lease lease = requireChangeable(leaseId);
        RentTerm term = parts.term(leaseId, termId).orElseThrow(LeaseService::notFound);
        if (term.reason() == RentTermReason.INITIAL) {
            throw new ConflictException(ProblemCodes.INITIAL_RENT_TERM,
                    "The initial rent term belongs to the lease and cannot be deleted.");
        }
        if (!parts.deleteTerm(leaseId, termId, version)) {
            throw new ConcurrentModificationException();
        }
        changedIfActive(lease);
        return get(leaseId);
    }

    private void validateTerm(Lease lease, RentTermRequest request, RentTerm existing) {
        if (request.reason() == RentTermReason.STEP) {
            // Stepped rent (§ 557a BGB): steps are agreed in the lease, each at least one year after the previous; the
            // one-year rule is German law (requirement 064).
            if (lease.data().rentType() != RentType.STEPPED) {
                throw new FieldValidationException("reason", "StepRequiresSteppedRent");
            }
            requireOneYearUnchanged(lease.propertyId(), request.validFrom(), parts.terms(lease.id()).stream()
                    .filter(t -> existing == null || t.id() != existing.id()).map(RentTerm::validFrom).toList(),
                    "validFrom");
        }
        boolean initial = existing != null && existing.reason() == RentTermReason.INITIAL;
        if (initial != (request.reason() == RentTermReason.INITIAL)) {
            throw new FieldValidationException("reason", "InitialRentTerm");
        }
        LocalDate validFrom = request.validFrom();
        if (initial ? !validFrom.equals(lease.data().startDate()) : !afterStartWithinPeriod(lease.data(), validFrom)) {
            throw new FieldValidationException("validFrom", "WithinLeasePeriod");
        }
    }

    /** A later term starts after the lease start and not after its end. */
    private static boolean afterStartWithinPeriod(LeaseData data, LocalDate validFrom) {
        return validFrom.isAfter(data.startDate()) && (data.endDate() == null || !validFrom.isAfter(data.endDate()));
    }

    /**
     * Stepped rent (§ 557a BGB): each step at least one year after the previous term; the one-year rule is German law
     * (requirement 064).
     */
    private void requireOneYearUnchanged(long propertyId, LocalDate validFrom, List<LocalDate> others, String field) {
        boolean tooEarly = jurisdictions.ofProperty(propertyId).covers(LegalArea.RENT_INCREASE)
                && others.stream().filter(d -> d.isBefore(validFrom))
                .anyMatch(d -> RentIncreaseRules.earliestIndexEffect(d).isAfter(validFrom));
        if (tooEarly) {
            throw new FieldValidationException(field, "OneYearUnchanged");
        }
    }

    // Rent steps in the lease dialog (requirement 222, L52)

    private static void requireSteppedRent(LeaseData data, List<RentStepRequest> steps) {
        if (steps != null && !steps.isEmpty() && data.rentType() != RentType.STEPPED) {
            throw new FieldValidationException("steps", "StepRequiresSteppedRent");
        }
    }

    private boolean futureStep(RentTerm term) {
        return term.reason() == RentTermReason.STEP && term.validFrom().isAfter(today());
    }

    /**
     * Saves the steps of a stepped rent. When creating, every step becomes a rent term with reason STEP. When editing
     * (decision 642), the list stands for the future steps: missing ones are deleted, rows with a term ID are changed,
     * the others added; steps that already took effect stay and change with "Change rent". A new step takes the
     * components of the term in force the day before, with the base rent replaced.
     */
    private void saveSteps(long leaseId, long propertyId, LeaseData data, List<RentStepRequest> steps,
            boolean editing) {
        List<RentTerm> terms = parts.terms(leaseId);
        Map<Long, RentTerm> existing = new HashMap<>();
        terms.stream().filter(t -> t.reason() == RentTermReason.STEP).forEach(t -> existing.put(t.id(), t));
        List<LocalDate> kept = terms.stream().filter(t -> !editing || !futureStep(t)).map(RentTerm::validFrom)
                .toList();
        for (int i = 0; i < steps.size(); i++) {
            RentStepRequest step = steps.get(i);
            String field = "steps[" + i + "]";
            if (step.termId() != null) {
                RentTerm term = existing.get(step.termId());
                if (term == null) {
                    throw new ConcurrentModificationException();
                }
                if (!futureStep(term)) {
                    throw new FieldValidationException(field + ".validFrom", "StepNotInFuture");
                }
                if (step.version() == null) {
                    throw new FieldValidationException(field + ".version", "NotNull");
                }
            }
            if (editing && !step.validFrom().isAfter(today())) {
                throw new FieldValidationException(field + ".validFrom", "StepNotInFuture");
            }
            if (!afterStartWithinPeriod(data, step.validFrom())) {
                throw new FieldValidationException(field + ".validFrom", "WithinLeasePeriod");
            }
            List<LocalDate> others = new ArrayList<>(kept);
            for (int j = 0; j < steps.size(); j++) {
                if (j != i) {
                    others.add(steps.get(j).validFrom());
                }
            }
            if (others.contains(step.validFrom())) {
                throw new FieldValidationException(field + ".validFrom", "Unique");
            }
            requireOneYearUnchanged(propertyId, step.validFrom(), others, field + ".validFrom");
        }
        if (editing) {
            Set<Long> listed = new HashSet<>();
            steps.stream().map(RentStepRequest::termId).filter(Objects::nonNull).forEach(listed::add);
            for (RentTerm term : terms) {
                if (futureStep(term) && !listed.contains(term.id())
                        && !parts.deleteTerm(leaseId, term.id(), term.version())) {
                    throw new ConcurrentModificationException();
                }
            }
        }
        List<Integer> order = new ArrayList<>();
        for (int i = 0; i < steps.size(); i++) {
            order.add(i);
        }
        order.sort(Comparator.comparing(i -> steps.get(i).validFrom()));
        for (int i : order) {
            saveStep(leaseId, steps.get(i), existing, "steps[" + i + "].validFrom");
        }
    }

    private void saveStep(long leaseId, RentStepRequest step, Map<Long, RentTerm> existing, String field) {
        try {
            if (step.termId() != null) {
                RentTerm term = existing.get(step.termId());
                if (!parts.updateTerm(leaseId, term.id(), step.version(), step.validFrom(), RentTermReason.STEP,
                        term.justification(), withBaseRent(term.components(), step.baseRent()))) {
                    throw new ConcurrentModificationException();
                }
            } else {
                LocalDate dayBefore = step.validFrom().minusDays(1);
                RentTerm before = parts.terms(leaseId).stream().filter(t -> !t.validFrom().isAfter(dayBefore))
                        .max(Comparator.comparing(RentTerm::validFrom)).orElseThrow();
                parts.insertTerm(leaseId, step.validFrom(), RentTermReason.STEP, null,
                        withBaseRent(before.components(), step.baseRent()));
            }
        } catch (DuplicateKeyException _) {
            throw new FieldValidationException(field, "Unique");
        }
    }

    /**
     * The components with their base rent lines replaced by one line of the amount, with the description of the first
     * base rent line; prepayments and other lines stay.
     */
    static List<RentComponent> withBaseRent(List<RentComponent> components, BigDecimal baseRent) {
        List<RentComponent> result = new ArrayList<>();
        boolean added = false;
        for (RentComponent component : components) {
            if (component.type() != RentComponentType.BASE_RENT) {
                result.add(component);
            } else if (!added) {
                result.add(new RentComponent(RentComponentType.BASE_RENT, baseRent, component.description()));
                added = true;
            }
        }
        if (!added) {
            result.addFirst(new RentComponent(RentComponentType.BASE_RENT, baseRent, null));
        }
        return result;
    }

    // Deposit

    LeaseDetails saveDeposit(long leaseId, DepositRequest request) {
        requireChangeable(leaseId);
        if (request.returnedDate() == null && request.returnedAmount() != null) {
            throw new FieldValidationException("returnedDate", "NotNull");
        }
        Optional<Deposit> before = parts.deposit(leaseId).map(LeasePartsRepository.VersionedDeposit::deposit);
        Deposit deposit = request.toDeposit();
        if (before.isPresent()) {
            if (!parts.updateDeposit(leaseId, requireVersion(request.version()), deposit)) {
                throw new ConcurrentModificationException();
            }
        } else {
            parts.insertDeposit(leaseId, deposit);
        }
        changedIfActive(leases.find(leaseId).orElseThrow());
        // Entering the date of receipt or return completes the deposit step of a process (requirement 062).
        if (deposit.receivedDate() != null && before.map(Deposit::receivedDate).isEmpty()) {
            events.publishEvent(ProcessSignal.lease("DEPOSIT", "received", leaseId, "LEASE", leaseId));
        }
        if (deposit.returnedDate() != null && before.map(Deposit::returnedDate).isEmpty()) {
            events.publishEvent(ProcessSignal.lease("DEPOSIT", "returned", leaseId, "LEASE", leaseId));
        }
        return get(leaseId);
    }

    LeaseDetails deleteDeposit(long leaseId, int version) {
        Lease lease = requireChangeable(leaseId);
        parts.deposit(leaseId).orElseThrow(LeaseService::notFound);
        if (!parts.deleteDeposit(leaseId, version)) {
            throw new ConcurrentModificationException();
        }
        changedIfActive(lease);
        return get(leaseId);
    }

    // Occupancy

    LeaseDetails addOccupancy(long leaseId, OccupancyRequest request) {
        Lease lease = requireChangeable(leaseId);
        requireWithinLease(lease, request.validFrom());
        try {
            parts.insertOccupancy(leaseId, request.validFrom(), request.numberOfPersons());
        } catch (DuplicateKeyException _) {
            throw new FieldValidationException("validFrom", "Unique");
        }
        return get(leaseId);
    }

    LeaseDetails updateOccupancy(long leaseId, long periodId, OccupancyRequest request) {
        Lease lease = requireChangeable(leaseId);
        if (parts.occupancy(leaseId).stream().noneMatch(p -> p.id() == periodId)) {
            throw notFound();
        }
        requireWithinLease(lease, request.validFrom());
        boolean updated;
        try {
            updated = parts.updateOccupancy(leaseId, periodId, requireVersion(request.version()), request.validFrom(),
                    request.numberOfPersons());
        } catch (DuplicateKeyException _) {
            throw new FieldValidationException("validFrom", "Unique");
        }
        if (!updated) {
            throw new ConcurrentModificationException();
        }
        return get(leaseId);
    }

    LeaseDetails deleteOccupancy(long leaseId, long periodId, int version) {
        requireChangeable(leaseId);
        if (parts.occupancy(leaseId).stream().noneMatch(p -> p.id() == periodId)) {
            throw notFound();
        }
        if (!parts.deleteOccupancy(leaseId, periodId, version)) {
            throw new ConcurrentModificationException();
        }
        return get(leaseId);
    }

    private static void requireWithinLease(Lease lease, LocalDate day) {
        if (day.isBefore(lease.data().startDate())
                || (lease.data().endDate() != null && day.isAfter(lease.data().endDate()))) {
            throw new FieldValidationException("validFrom", "WithinLeasePeriod");
        }
    }

    // Helpers

    /** The lease exists, is locked for this transaction and its property is not archived. */
    private Lease requireChangeable(long id) {
        leases.lock(id);
        Lease lease = leases.find(id).orElseThrow(LeaseService::notFound);
        if (lease.propertyArchived()) {
            throw archived();
        }
        return lease;
    }

    private void requireChangeableProperty(long propertyId) {
        if (leases.propertyArchived(propertyId).orElseThrow(() -> new FieldValidationException("propertyId",
                "PropertyExists"))) {
            throw archived();
        }
    }

    private Set<Long> requireUnits(long propertyId, List<Long> requested) {
        Set<Long> unitIds = new LinkedHashSet<>(requested);
        if (!leases.unitsOfProperty(propertyId, unitIds)) {
            throw new FieldValidationException("unitIds", "UnitOfProperty");
        }
        return unitIds;
    }

    private void requireContact(long contactId, String field) {
        if (!leases.contactExists(contactId)) {
            throw new FieldValidationException(field, "ContactExists");
        }
    }

    /** Another activated lease of one of the units in an overlapping period is rejected (domain model). */
    private void requireNoOverlap(long leaseId, Set<Long> unitIds, LeaseData data) {
        leases.lockUnits(unitIds);
        if (leases.overlaps(leaseId, unitIds, data.startDate(), data.endDate())) {
            throw new FieldValidationException("unitIds", "UnitLeased");
        }
    }

    private static void validatePeriod(LeaseData data) {
        if (data.rentDueRule() != null && !data.rentDueRule().accepts(data.rentDueDay())) {
            throw new FieldValidationException("rentDueDay", "RentDueDay");
        }
        if (data.endDate() != null && data.endDate().isBefore(data.startDate())) {
            throw new FieldValidationException("endDate", "ValidPeriod");
        }
        if (data.rentType() == RentType.INDEX && data.indexBaseValue() == null) {
            throw new FieldValidationException("indexBaseValue", "NotNull");
        }
    }

    /** At most one component per type, except OTHER, which needs a description. */
    private static List<RentComponent> components(List<RentComponentRequest> requests, String field) {
        Set<RentComponentType> types = new HashSet<>();
        for (RentComponentRequest request : requests) {
            if (request.type() == RentComponentType.OTHER) {
                if (request.description() == null || request.description().isBlank()) {
                    throw new FieldValidationException(field, "OtherNeedsDescription");
                }
            } else if (!types.add(request.type())) {
                throw new FieldValidationException(field, "DuplicateComponent");
            }
        }
        return requests.stream().map(RentComponentRequest::toComponent).toList();
    }

    private void changedIfActive(Lease lease) {
        if (lease.activated()) {
            changed(lease.id());
        }
    }

    /** Charges (requirement 007) are regenerated after the commit. */
    private void changed(long leaseId) {
        events.publishEvent(new LeaseChanged(leaseId));
    }

    private static int requireVersion(Integer version) {
        if (version == null) {
            throw new FieldValidationException("version", "NotNull");
        }
        return version;
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }

    private static ConflictException archived() {
        return new ConflictException(ProblemCodes.PROPERTY_ARCHIVED,
                "The property is archived. Restore it before changing it.");
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND);
    }
}
