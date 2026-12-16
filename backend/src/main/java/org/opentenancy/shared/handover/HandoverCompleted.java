package org.opentenancy.shared.handover;

import java.time.LocalDate;

/**
 * A handover protocol was completed (requirement 020): other modules book what it hands over, e.g. the keys of the key
 * register (requirement 176). Published inside the completing transaction.
 */
public record HandoverCompleted(long protocolId, long leaseId, boolean moveIn, LocalDate date) {
}
