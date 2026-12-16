package org.opentenancy.processes;

import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

import org.opentenancy.shared.process.ProcessSignal;

/**
 * Which step a signal completes (requirement 062, decision 187): the first open step (by position) of a running
 * process on the same object whose action kind matches and whose parameter is empty or equal. Pure.
 */
final class StepCompletion {

    /** What the decision needs of a process and its steps. */
    record Candidate(long processId, String objectType, long propertyId, Long unitId, Long leaseId, Long ticketId,
            Long saleId, List<Step> steps) {

        Candidate(long processId, String objectType, long propertyId, Long unitId, Long leaseId, Long ticketId,
                List<Step> steps) {
            this(processId, objectType, propertyId, unitId, leaseId, ticketId, null, steps);
        }
    }

    record Step(long id, int position, String status, String actionKind, String actionParam) {
    }

    private StepCompletion() {
    }

    static Optional<Step> match(Candidate process, ProcessSignal signal) {
        if (!sameObject(process, signal)) {
            return Optional.empty();
        }
        return process.steps().stream()
                .filter(s -> "OPEN".equals(s.status()))
                .filter(s -> signal.action().equals(s.actionKind()))
                .filter(s -> s.actionParam() == null || s.actionParam().equals(signal.param()))
                .min(Comparator.comparingInt(Step::position));
    }

    private static boolean sameObject(Candidate p, ProcessSignal s) {
        return switch (p.objectType()) {
            case "LEASE" -> s.leaseId() != null && s.leaseId().equals(p.leaseId());
            case "TICKET" -> s.ticketId() != null && s.ticketId().equals(p.ticketId());
            case "UNIT" -> s.unitId() != null && s.unitId().equals(p.unitId());
            // A change of owner takes the signals of its sale and those of the property itself (e.g. the contract
            // uploaded to the property), not those of its leases or tickets.
            case "OWNERSHIP_CHANGE" -> s.saleId() != null ? s.saleId().equals(p.saleId())
                    : s.leaseId() == null && s.ticketId() == null && Objects.equals(s.propertyId(), p.propertyId());
            // Property processes take signals of the property itself and of anything in it (tickets, documents).
            default -> s.saleId() == null && Objects.equals(s.propertyId(), p.propertyId());
        };
    }
}
