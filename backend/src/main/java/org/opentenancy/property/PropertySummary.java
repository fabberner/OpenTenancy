package org.opentenancy.property;

import org.opentenancy.shared.address.Address;

/**
 * One row of the property list. {@code pinnedNote}: subject and start of the note pinned last, only for users with
 * access to personal data (requirement 221).
 */
record PropertySummary(long id, String name, Address address, int buildingCount, int unitCount,
        boolean archived, Long responsibleUserId, Long coverDocumentId, int pinnedNotes, int occupiedUnits,
        int openTickets, String pinnedNote) {

    @Override
    public String toString() {
        return "PropertySummary[id=" + id + ", name=" + name + ", redacted]";
    }
}
