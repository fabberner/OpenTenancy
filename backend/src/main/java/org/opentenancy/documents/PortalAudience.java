package org.opentenancy.documents;

/** Who sees a document in the portal (requirement 032): nobody, the tenants, the owners or both. */
public enum PortalAudience {
    NONE,
    TENANTS,
    OWNERS,
    BOTH;

    boolean tenants() {
        return this == TENANTS || this == BOTH;
    }

    boolean owners() {
        return this == OWNERS || this == BOTH;
    }
}
