package org.opentenancy.property;

import java.util.Set;

/**
 * Tenants are asked to report their meter readings (requirement 060, decision 183): when a reading request is opened,
 * or once after its deadline for the units still missing. The portal emails the contacts a link.
 */
public record ReadingRequestNotice(long readingRequestId, Set<Long> contactIds, boolean reminder) {

    public ReadingRequestNotice {
        contactIds = Set.copyOf(contactIds);
    }
}
