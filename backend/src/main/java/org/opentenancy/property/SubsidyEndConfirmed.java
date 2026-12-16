package org.opentenancy.property;

/**
 * The end of a subsidy binding was confirmed (requirement 048): {@code outcome} ENDED or EXTENDED;
 * {@code portalAccountId} is set when an owner confirmed in the portal, otherwise the management did.
 */
public record SubsidyEndConfirmed(long unitId, String unitName, long propertyId, String outcome,
        Long portalAccountId) {

    public boolean byOwner() {
        return portalAccountId != null;
    }
}
