package org.opentenancy.property;

import java.time.OffsetDateTime;

import org.opentenancy.shared.address.Address;

/** A property (Liegenschaft) as stored. */
record Property(long id, String name, Address address, String description, OffsetDateTime archivedAt,
        int cappingLimitPercent, Long responsibleUserId, int version, Long coverDocumentId) {

    boolean archived() {
        return archivedAt != null;
    }
}
