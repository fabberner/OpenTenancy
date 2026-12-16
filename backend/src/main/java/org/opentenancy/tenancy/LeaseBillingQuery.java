package org.opentenancy.tenancy;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

import org.opentenancy.jurisdiction.Jurisdictions;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Read access of the accounting module to leases (requirement 007); requires the tenant to be bound. */
@Component
public class LeaseBillingQuery {

    private final LeaseRepository leases;
    private final LeasePartsRepository parts;
    private final Jurisdictions jurisdictions;
    private final Clock clock;

    LeaseBillingQuery(LeaseRepository leases, LeasePartsRepository parts, Jurisdictions jurisdictions, Clock clock) {
        this.leases = leases;
        this.parts = parts;
        this.jurisdictions = jurisdictions;
        this.clock = clock;
    }

    /**
     * The activated lease, locked until the end of the transaction so that concurrent changes and generator runs
     * of the same lease are serialized; empty for drafts and unknown leases.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<LeaseBilling> lockActivated(long leaseId) {
        leases.lock(leaseId);
        return leases.find(leaseId).filter(Lease::activated).map(lease -> new LeaseBilling(lease.id(),
                lease.data().startDate(), lease.data().endDate(),
                parts.terms(leaseId).stream()
                        .map(t -> new LeaseBilling.Term(t.validFrom(), t.validTo(), t.components())).toList(),
                depositAmount(leaseId), jurisdictions.ofProperty(lease.propertyId()), lease.data().rentDue(),
                parts.deposit(leaseId).map(d -> d.deposit().instalments()).orElse(1)));
    }

    /** The activated lease without locking it, e.g. for the agreed prepayments of a utility statement. */
    public Optional<LeaseBilling> findActivated(long leaseId) {
        return leases.find(leaseId).filter(Lease::activated).map(lease -> new LeaseBilling(lease.id(),
                lease.data().startDate(), lease.data().endDate(),
                parts.terms(leaseId).stream()
                        .map(t -> new LeaseBilling.Term(t.validFrom(), t.validTo(), t.components())).toList(),
                depositAmount(leaseId), jurisdictions.ofProperty(lease.propertyId()), lease.data().rentDue(),
                parts.deposit(leaseId).map(d -> d.deposit().instalments()).orElse(1)));
    }

    /** Only money is charged; guarantees and sureties are documents without charges (requirement 072). */
    private BigDecimal depositAmount(long leaseId) {
        return parts.deposit(leaseId).map(LeasePartsRepository.VersionedDeposit::deposit).filter(Deposit::money)
                .map(Deposit::amount).orElse(null);
    }

    /** Whether the lease exists in the current organization (drafts included). */
    public boolean exists(long leaseId) {
        return leases.find(leaseId).isPresent();
    }

    /** All activated leases as receivers of payments, for matching bank transactions (requirement 008). */
    public List<LeasePayer> payers() {
        return leases.payers(null, LocalDate.now(clock));
    }

    /** The given leases as receivers of payments, by lease ID; drafts are missing. */
    public Map<Long, LeasePayer> payers(Collection<Long> leaseIds) {
        return leases.payers(leaseIds, LocalDate.now(clock)).stream()
                .collect(Collectors.toMap(LeasePayer::leaseId, p -> p));
    }

    /** IDs of all activated leases of the current organization. */
    public List<Long> activatedLeaseIds() {
        return leases.activatedIds();
    }
}
