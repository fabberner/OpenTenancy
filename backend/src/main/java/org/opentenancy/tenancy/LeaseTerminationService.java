package org.opentenancy.tenancy;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.opentenancy.documents.DocumentArchive;
import org.opentenancy.documents.DocumentCategory;
import org.opentenancy.processes.LeaseProcesses;
import org.opentenancy.shared.api.ConcurrentModificationException;
import org.opentenancy.shared.api.ConflictException;
import org.opentenancy.shared.api.FieldValidationException;
import org.opentenancy.shared.api.ProblemCodes;
import org.opentenancy.tenancy.TenantNoticeCalculator.Notice;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * A tenant's notice of termination recorded from the letter (requirement 171, decisions 455–458): the suggested end
 * (§ 573c BGB, not legal advice), and on confirmation the end date, the process "Termination and move-out" with its
 * first step done, and the letter in the lease file.
 */
@Service
class LeaseTerminationService {

    /** The proposal for the dialog: the lease, its tenants, the current end and the suggested one. */
    record Proposal(Lease lease, List<String> tenants, Notice notice, boolean processRunning) {

        @Override
        public String toString() {
            return "Proposal[leaseId=" + lease.id() + ", redacted]";
        }
    }

    /** What was recorded: the lease, the started process (empty if one was running) and the letter in the file. */
    record Recorded(long leaseId, LocalDate endDate, Long processId, Long documentId) {
    }

    private final LeaseRepository leases;
    private final LeasePartsRepository parts;
    private final LeaseProcesses processes;
    private final DocumentArchive archive;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    LeaseTerminationService(LeaseRepository leases, LeasePartsRepository parts, LeaseProcesses processes,
            DocumentArchive archive, ApplicationEventPublisher events, Clock clock) {
        this.leases = leases;
        this.parts = parts;
        this.processes = processes;
        this.archive = archive;
        this.events = events;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    Proposal proposal(long leaseId, LocalDate receivedOn) {
        Lease lease = requireRunning(leaseId);
        LocalDate today = LocalDate.now(clock);
        List<String> tenants = parts.parties(leaseId).stream()
                .filter(p -> p.role() == PartyRole.TENANT && p.validOn(today))
                .map(LeaseParty::contactName).toList();
        Set<String> clauses = leases.contractClauses(leaseId);
        Notice notice = TenantNoticeCalculator.calculate(receivedOn, lease.data().usage() == LeaseUsage.COMMERCIAL,
                lease.data().noticePeriodMonths(), clauses.contains(LeaseContractClause.FIXED_TERM.name()),
                clauses.contains(LeaseContractClause.TERMINATION_WAIVER.name()));
        return new Proposal(lease, tenants, notice,
                processes.running(leaseId, LeaseProcesses.TERMINATION));
    }

    /**
     * Records the notice (decision 458). An end date set before is only replaced with {@code replaceEndDate}; a
     * running termination process is not started twice.
     */
    @Transactional
    Recorded record(long leaseId, int version, LocalDate receivedOn, LocalDate endDate, Long documentId,
            boolean replaceEndDate, long userId) {
        leases.lock(leaseId);
        Lease lease = requireRunning(leaseId);
        if (endDate.isBefore(receivedOn) || !endDate.isAfter(lease.data().startDate())) {
            throw new FieldValidationException("endDate", "AfterReceipt");
        }
        if (lease.data().endDate() != null && !lease.data().endDate().equals(endDate) && !replaceEndDate) {
            throw new ConflictException(ProblemCodes.LEASE_END_DATE_SET, "The lease has an end date already.");
        }
        if (parts.terms(leaseId).stream().anyMatch(t -> t.validFrom().isAfter(endDate))) {
            throw new FieldValidationException("endDate", "RentTermsAfterEnd");
        }
        if (!leases.setEndDate(leaseId, version, endDate)) {
            throw new ConcurrentModificationException();
        }
        Long processId = processes.running(leaseId, LeaseProcesses.TERMINATION) ? null
                : processes.startWithFirstStepDone(LeaseProcesses.TERMINATION, leaseId, userId);
        Long letter = null;
        if (documentId != null) {
            Optional<Long> ofLease = archive.leaseOf(documentId);
            if (ofLease.isEmpty() && archive.fileName(documentId).isEmpty()) {
                throw new FieldValidationException("documentId", "NotFound");
            }
            letter = ofLease.filter(id -> id == leaseId).isPresent() ? documentId
                    : archive.copyToLease(documentId, leaseId, DocumentCategory.LETTER, null);
        }
        events.publishEvent(new LeaseChanged(leaseId));
        return new Recorded(leaseId, endDate, processId, letter);
    }

    /** An activated lease that has not ended; its property is not archived. */
    private Lease requireRunning(long leaseId) {
        Lease lease = leases.find(leaseId).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (lease.propertyArchived()) {
            throw new ConflictException(ProblemCodes.PROPERTY_ARCHIVED, "The property is archived.");
        }
        LeaseStatus status = lease.status(LocalDate.now(clock));
        if (status == LeaseStatus.DRAFT || status == LeaseStatus.ENDED) {
            throw new ConflictException(ProblemCodes.LEASE_NOT_RUNNING, "Only running leases can be terminated.");
        }
        return lease;
    }
}
