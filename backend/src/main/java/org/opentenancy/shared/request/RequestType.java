package org.opentenancy.shared.request;

/** The kinds of requests from the portal (requirement 059, decision 168). */
public enum RequestType {
    CONTACT_CHANGE,
    CO_RESIDENT,
    SUBLEASE,
    LANDLORD_CONFIRMATION,
    METER_READING,
    OTHER;

    /**
     * Types of which a lease may have only one open request (decision 172); also meter readings, so that a lease has
     * one open report at a time (requirement 060).
     */
    public boolean onePerLease() {
        return this == CO_RESIDENT || this == SUBLEASE || this == LANDLORD_CONFIRMATION || this == METER_READING;
    }

    /** Types the other tenants of the lease see too, because they concern the shared dwelling (requirement 061). */
    public boolean sharedWithCoTenants() {
        return this == CO_RESIDENT || this == LANDLORD_CONFIRMATION;
    }
}
