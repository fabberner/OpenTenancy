package org.opentenancy.contacts;

/**
 * Types of a contact, derived from the data (requirement 045, decision 133): no field to maintain except the
 * service provider flag.
 */
public enum ContactType {
    /** Party (tenant) of an activated lease that has not ended. */
    TENANT,
    /** Tenant of ended leases only. */
    FORMER_TENANT,
    /** Current owner of a property or unit (also WEG owners). */
    OWNER,
    /** Marked as service provider, or vendor of a bill or contractor of a ticket. */
    SERVICE_PROVIDER,
    /** Has an active portal account. */
    PORTAL_USER
}
