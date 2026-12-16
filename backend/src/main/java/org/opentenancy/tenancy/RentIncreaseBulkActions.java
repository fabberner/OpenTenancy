package org.opentenancy.tenancy;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.opentenancy.shared.bulk.BulkAction;
import org.opentenancy.shared.bulk.BulkKind;
import org.opentenancy.shared.bulk.BulkOutcome;
import org.opentenancy.shared.bulk.BulkParameters;
import org.opentenancy.shared.bulk.BulkTarget;
import org.opentenancy.shared.security.Permission;
import org.opentenancy.tenancy.RentIncreaseRepository.Kind;
import org.opentenancy.tenancy.RentIncreaseRepository.RentIncrease;
import org.opentenancy.tenancy.RentIncreaseService.Proposal;
import org.springframework.stereotype.Component;

/**
 * Bulk runs of rent increases (requirement 026): index increases, comparative increases for a property, and recording
 * the receipt of drafts. Each item calls {@link RentIncreaseService} like the single action; the consent to a
 * comparative increase stays a single action per lease.
 */
final class RentIncreaseBulkActions {

    private RentIncreaseBulkActions() {
    }

    /** Short names of leases: reference, property and units; no tenant names. */
    @Component
    static class LeaseLabels {

        private final LeaseRepository leases;

        LeaseLabels(LeaseRepository leases) {
            this.leases = leases;
        }

        Map<Long, String> of(List<Long> leaseIds) {
            Map<Long, String> labels = new LinkedHashMap<>();
            for (long id : leaseIds) {
                leases.find(id).ifPresent(lease -> labels.put(id, label(lease)));
            }
            return labels;
        }

        Optional<String> of(long leaseId) {
            return leases.find(leaseId).map(this::label);
        }

        private String label(Lease lease) {
            String units = String.join(", ", leases.units(lease.id()).stream().map(LeaseUnit::name).toList());
            return (lease.reference() == null ? "#" + lease.id() : lease.reference()) + " · " + lease.propertyName()
                    + (units.isEmpty() ? "" : " · " + units);
        }
    }

    /** Draft index increases to the maximum of the latest (or chosen) index value. */
    @Component
    static class IndexIncreases implements BulkAction {

        private final RentIncreaseService service;
        private final LeaseLabels labels;

        IndexIncreases(RentIncreaseService service, LeaseLabels labels) {
            this.service = service;
            this.labels = labels;
        }

        @Override
        public BulkKind kind() {
            return BulkKind.INDEX_INCREASES;
        }

        @Override
        public BulkTarget target() {
            return BulkTarget.LEASE;
        }

        @Override
        public Permission permission() {
            return Permission.LEASE_APPROVE;
        }

        @Override
        public void validate(BulkParameters parameters) {
            parameters.date("indexMonth");
        }

        /** All running index leases without an open increase. */
        @Override
        public List<Long> defaultSelection(BulkParameters parameters) {
            return service.overview().stream()
                    .filter(o -> o.rentType() == RentType.INDEX && o.open() == null)
                    .map(o -> o.lease().lease().id()).toList();
        }

        @Override
        public Map<Long, String> labels(List<Long> targetIds) {
            return labels.of(targetIds);
        }

        @Override
        public BulkOutcome preview(BulkParameters parameters, long leaseId) {
            return outcome(proposal(parameters, leaseId), null);
        }

        @Override
        public BulkOutcome execute(BulkParameters parameters, long leaseId) {
            Proposal proposal = proposal(parameters, leaseId);
            if (proposal.skip() != null) {
                return outcome(proposal, null);
            }
            RentIncrease increase = service.create(leaseId, Kind.INDEX, proposal.newBaseRent(), null,
                    proposal.indexMonth());
            return outcome(proposal, increase.id());
        }

        private Proposal proposal(BulkParameters parameters, long leaseId) {
            return service.indexProposal(leaseId, parameters.date("indexMonth").orElse(null));
        }
    }

    /** Draft comparative increases to a target rent, capped per lease. */
    @Component
    static class ComparativeIncreases implements BulkAction {

        private final RentIncreaseService service;
        private final LeaseLabels labels;

        ComparativeIncreases(RentIncreaseService service, LeaseLabels labels) {
            this.service = service;
            this.labels = labels;
        }

        @Override
        public BulkKind kind() {
            return BulkKind.COMPARATIVE_INCREASES;
        }

        @Override
        public BulkTarget target() {
            return BulkTarget.LEASE;
        }

        @Override
        public Permission permission() {
            return Permission.LEASE_APPROVE;
        }

        @Override
        public void validate(BulkParameters parameters) {
            parameters.requiredDate("receivedDate");
            parameters.requiredText("justification");
            Optional<BigDecimal> perSquareMeter = parameters.decimal("perSquareMeter");
            Optional<BigDecimal> percentage = parameters.decimal("percentage");
            if (perSquareMeter.isPresent() == percentage.isPresent()) {
                throw BulkParameters.invalid("perSquareMeter", "PerSquareMeterOrPercentage");
            }
            if (perSquareMeter.or(() -> percentage).orElseThrow().signum() <= 0) {
                throw BulkParameters.invalid(perSquareMeter.isPresent() ? "perSquareMeter" : "percentage",
                        "Positive");
            }
            parameters.text("propertyId").ifPresent(id -> {
                try {
                    Long.parseLong(id);
                } catch (NumberFormatException _) {
                    throw BulkParameters.invalid("propertyId", "Invalid");
                }
            });
        }

        /** The running standard leases of the property. */
        @Override
        public List<Long> defaultSelection(BulkParameters parameters) {
            long propertyId = Long.parseLong(parameters.requiredText("propertyId"));
            return service.overview().stream()
                    .filter(o -> o.rentType() == RentType.STANDARD && o.lease().lease().propertyId() == propertyId)
                    .map(o -> o.lease().lease().id()).toList();
        }

        @Override
        public Map<Long, String> labels(List<Long> targetIds) {
            return labels.of(targetIds);
        }

        @Override
        public BulkOutcome preview(BulkParameters parameters, long leaseId) {
            return outcome(proposal(parameters, leaseId), null);
        }

        @Override
        public BulkOutcome execute(BulkParameters parameters, long leaseId) {
            Proposal proposal = proposal(parameters, leaseId);
            if (proposal.skip() != null) {
                return outcome(proposal, null);
            }
            RentIncrease increase = service.create(leaseId, Kind.COMPARATIVE_RENT, proposal.newBaseRent(),
                    parameters.requiredText("justification"), null);
            return outcome(proposal, increase.id());
        }

        private Proposal proposal(BulkParameters parameters, long leaseId) {
            return service.comparativeProposal(leaseId, parameters.requiredDate("receivedDate"),
                    parameters.decimal("perSquareMeter").orElse(null), parameters.decimal("percentage").orElse(null));
        }
    }

    /**
     * Records the receipt of draft increases (by post one date for all): index rents take effect, comparative rents
     * wait for the consent of each tenant.
     */
    @Component
    static class RecordReceipt implements BulkAction {

        private final RentIncreaseService service;
        private final LeaseLabels labels;

        RecordReceipt(RentIncreaseService service, LeaseLabels labels) {
            this.service = service;
            this.labels = labels;
        }

        @Override
        public BulkKind kind() {
            return BulkKind.RECORD_INCREASE_RECEIPT;
        }

        @Override
        public BulkTarget target() {
            return BulkTarget.RENT_INCREASE;
        }

        @Override
        public Permission permission() {
            return Permission.LEASE_APPROVE;
        }

        @Override
        public void validate(BulkParameters parameters) {
            parameters.requiredDate("receivedDate");
        }

        @Override
        public Map<Long, String> labels(List<Long> targetIds) {
            Map<Long, String> result = new LinkedHashMap<>();
            for (long id : targetIds) {
                service.increase(id).flatMap(i -> labels.of(i.leaseId())).ifPresent(label -> result.put(id, label));
            }
            return result;
        }

        @Override
        public BulkOutcome preview(BulkParameters parameters, long increaseId) {
            return outcome(service.declarationProposal(increaseId, parameters.requiredDate("receivedDate")), null);
        }

        @Override
        public BulkOutcome execute(BulkParameters parameters, long increaseId) {
            LocalDate receivedDate = parameters.requiredDate("receivedDate");
            Proposal proposal = service.declarationProposal(increaseId, receivedDate);
            if (proposal.skip() != null) {
                return outcome(proposal, null);
            }
            RentIncrease increase = service.increase(increaseId).orElseThrow();
            service.declare(increase.leaseId(), increaseId, increase.version(), receivedDate);
            return outcome(proposal, increaseId);
        }
    }

    /** The outcome with the amounts and dates of the proposal; done if something was created. */
    static BulkOutcome outcome(Proposal proposal, Long resultId) {
        Map<String, String> details = new LinkedHashMap<>();
        put(details, "currentBaseRent", proposal.currentBaseRent());
        put(details, "newBaseRent", proposal.newBaseRent());
        put(details, "maxBaseRent", proposal.maxBaseRent());
        put(details, "effectiveDate", proposal.effectiveDate());
        put(details, "consentDeadline", proposal.consentDeadline());
        put(details, "indexMonth", proposal.indexMonth());
        if (proposal.leaseId() > 0) {
            put(details, "leaseId", proposal.leaseId());
        }
        if (proposal.skip() != null) {
            return BulkOutcome.skipped(proposal.skip(), details);
        }
        return resultId == null ? BulkOutcome.ready(details) : BulkOutcome.done(resultId, details);
    }

    private static void put(Map<String, String> details, String key, Object value) {
        if (value != null) {
            details.put(key, value instanceof BigDecimal amount ? amount.toPlainString() : value.toString());
        }
    }
}
