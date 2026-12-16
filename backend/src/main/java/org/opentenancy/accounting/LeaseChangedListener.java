package org.opentenancy.accounting;

import org.opentenancy.tenancy.LeaseChanged;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Regenerates the charges of a lease in the same transaction as its change, so the lease page shows them right
 * away and a failed generation rolls the change back (requirement 007).
 */
@Component
class LeaseChangedListener {

    private final ChargeService charges;

    LeaseChangedListener(ChargeService charges) {
        this.charges = charges;
    }

    @EventListener
    void onLeaseChanged(LeaseChanged event) {
        charges.generate(event.leaseId());
    }
}
