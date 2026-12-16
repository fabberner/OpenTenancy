package org.opentenancy.shared.tenant;

/** Implemented by authentications that belong to a tenant; read by {@code TenantContextFilter}. */
public interface TenantAuthentication {

    long tenantId();

    /** ID of the application user, recorded in the audit fields; empty for portal logins. */
    Long actingUserId();

    /** ID of the portal account (ADR-019), recorded in the audit log; empty for staff. */
    default Long portalAccountId() {
        return null;
    }
}
