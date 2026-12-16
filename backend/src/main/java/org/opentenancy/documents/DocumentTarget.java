package org.opentenancy.documents;

import java.util.Objects;
import java.util.stream.Stream;

/**
 * The object a document belongs to: a property (with {@code unitId} one of its units), a contact, a lease, a ticket or
 * a request from the portal (requirement 059). Exactly one of them is set.
 */
record DocumentTarget(Long propertyId, Long unitId, Long contactId, Long leaseId, Long ticketId,
        Long portalRequestId) {

    DocumentTarget(Long propertyId, Long unitId, Long contactId, Long leaseId, Long ticketId) {
        this(propertyId, unitId, contactId, leaseId, ticketId, null);
    }

    DocumentTarget {
        long owners = Stream.of(propertyId, contactId, leaseId, ticketId, portalRequestId).filter(Objects::nonNull)
                .count();
        if (owners != 1 || (unitId != null && propertyId == null)) {
            throw new IllegalArgumentException("A document belongs to exactly one property, contact, lease or ticket");
        }
    }

    static DocumentTarget property(long propertyId, Long unitId) {
        return new DocumentTarget(propertyId, unitId, null, null, null);
    }

    static DocumentTarget contact(long contactId) {
        return new DocumentTarget(null, null, contactId, null, null);
    }

    static DocumentTarget lease(long leaseId) {
        return new DocumentTarget(null, null, null, leaseId, null);
    }

    static DocumentTarget ticket(long ticketId) {
        return new DocumentTarget(null, null, null, null, ticketId);
    }

    static DocumentTarget portalRequest(long requestId) {
        return new DocumentTarget(null, null, null, null, null, requestId);
    }

    boolean isContact() {
        return contactId != null;
    }
}
