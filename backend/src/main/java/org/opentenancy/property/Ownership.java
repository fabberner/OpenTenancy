package org.opentenancy.property;

/**
 * An ownership as stored, with the names needed to display it. {@code unitName} is empty for ownerships of
 * the whole property.
 */
record Ownership(long id, long propertyId, String propertyName, String unitName, String ownerName,
        OwnershipData data, int version) {

    /** The owner's name is personal data (GDPR). */
    @Override
    public String toString() {
        return "Ownership[id=" + id + ", propertyId=" + propertyId + ", redacted]";
    }
}
