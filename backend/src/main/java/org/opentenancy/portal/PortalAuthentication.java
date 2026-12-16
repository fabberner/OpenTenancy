package org.opentenancy.portal;

import java.util.List;

import org.opentenancy.shared.security.PortalLogins;
import org.opentenancy.shared.tenant.TenantAuthentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

/** Authenticated request of an active portal account (ADR-019): role PORTAL only, no permissions. */
public class PortalAuthentication extends JwtAuthenticationToken implements TenantAuthentication {

    private final long tenantId;
    private final long portalAccountId;
    private final long contactId;

    PortalAuthentication(Jwt jwt, long tenantId, long portalAccountId, long contactId) {
        super(jwt, List.of(new SimpleGrantedAuthority("ROLE_" + PortalLogins.ROLE)), jwt.getSubject());
        this.tenantId = tenantId;
        this.portalAccountId = portalAccountId;
        this.contactId = contactId;
    }

    @Override
    public long tenantId() {
        return tenantId;
    }

    @Override
    public Long actingUserId() {
        return null;
    }

    @Override
    public Long portalAccountId() {
        return portalAccountId;
    }

    public long contactId() {
        return contactId;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof PortalAuthentication that && super.equals(that)
                && portalAccountId == that.portalAccountId;
    }

    @Override
    public int hashCode() {
        return 31 * super.hashCode() + Long.hashCode(portalAccountId);
    }
}
