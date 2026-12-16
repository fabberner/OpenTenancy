package org.opentenancy.communication;

/**
 * Access codes for the portal in letters (requirement 027): the placeholder {@code {{portal.accessCode}}} creates a
 * code when the letter is written. Implemented by the module {@code portal}.
 */
public interface PortalAccessCodes {

    /** What the preview shows instead of a real code; no code is created for a preview. */
    String SAMPLE = "PM-XXXX-XXXX";

    /** A new access code for the contact (earlier open codes of the contact stop working). */
    String forContact(long contactId);

    /**
     * New access codes for the current tenants of the lease without an active portal account: the code alone for one
     * tenant, otherwise "Name: code" per tenant, separated by semicolons; empty if every tenant has an account.
     */
    String forLease(long leaseId);

    /** Throws unless the contact is a tenant or an owner, the only ones the portal shows something (decision 91). */
    void requireInvitable(long contactId);
}
