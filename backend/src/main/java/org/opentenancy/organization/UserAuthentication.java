package org.opentenancy.organization;

import java.util.Collection;

import org.opentenancy.shared.tenant.TenantAuthentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

/** Authenticated request of a known application user, with organization and roles from the database. */
public class UserAuthentication extends JwtAuthenticationToken implements TenantAuthentication {

    private final transient CurrentUser user;

    UserAuthentication(Jwt jwt, Collection<? extends GrantedAuthority> authorities, CurrentUser user) {
        super(jwt, authorities, jwt.getSubject());
        this.user = user;
    }

    public CurrentUser user() {
        return user;
    }

    @Override
    public long tenantId() {
        return user.tenantId();
    }

    public long userId() {
        return user.userId();
    }

    @Override
    public Long actingUserId() {
        return user.userId();
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof UserAuthentication that && super.equals(that) && user.equals(that.user);
    }

    @Override
    public int hashCode() {
        return 31 * super.hashCode() + user.hashCode();
    }
}
