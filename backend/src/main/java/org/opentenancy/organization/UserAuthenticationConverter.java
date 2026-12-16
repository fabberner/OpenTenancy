package org.opentenancy.organization;

import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

import org.opentenancy.shared.security.Permission;
import org.opentenancy.shared.security.PortalLogins;
import org.opentenancy.shared.tenant.TenantContext;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;

/**
 * Turns a validated Keycloak token into an application authentication. Keycloak only proves the
 * identity; organization and roles come from the database (ADR-003), the permissions from the roles (ADR-016).
 * Unknown and deactivated users get an authentication without roles and are therefore rejected by the API
 * with 403; the roles are read on every request, so a deactivation takes effect immediately. Logins that are no
 * application user may be portal logins of tenants and owners (ADR-019). {@code app.disabled-permissions} takes
 * permissions of functions away that the installation does not offer (the desktop app, requirement 100).
 */
@Component
public class UserAuthenticationConverter implements Converter<Jwt, AbstractAuthenticationToken> {

    private final AppUserRepository users;
    private final PortalLogins portal;
    private final Set<Permission> disabled;

    UserAuthenticationConverter(AppUserRepository users, PortalLogins portal,
            @Value("${app.disabled-permissions:}") Set<Permission> disabled) {
        this.users = users;
        this.portal = portal;
        this.disabled = Set.copyOf(disabled);
    }

    @Override
    public AbstractAuthenticationToken convert(Jwt jwt) {
        return users.resolve(jwt.getSubject())
                .<AbstractAuthenticationToken>map(found -> {
                    Set<Role> roles = TenantContext.callWithTenant(found.tenantId(),
                            () -> users.findActiveRoles(found.userId()));
                    var user = new CurrentUser(found.userId(), found.tenantId(), roles).without(disabled);
                    var authorities = Stream.concat(
                                    roles.stream().map(role -> "ROLE_" + role.name()),
                                    user.permissions().stream().map(Permission::name))
                            .map(SimpleGrantedAuthority::new)
                            .toList();
                    return new UserAuthentication(jwt, authorities, user);
                })
                .or(() -> portal.authenticate(jwt))
                .orElseGet(() -> new JwtAuthenticationToken(jwt, List.of(), jwt.getSubject()));
    }
}
