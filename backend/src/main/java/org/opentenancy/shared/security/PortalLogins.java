package org.opentenancy.shared.security;

import java.util.Optional;

import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.oauth2.jwt.Jwt;

/**
 * Logins of tenants and owners (ADR-019), implemented by the module {@code portal}. A login is either staff
 * ({@code app_user}) or portal user, never both.
 */
public interface PortalLogins {

    /** Role of every portal login; it grants no permission of the staff API. */
    String ROLE = "PORTAL";

    /** The authentication of an active portal account with the role {@link #ROLE}; empty for other logins. */
    Optional<AbstractAuthenticationToken> authenticate(Jwt jwt);

    /** Whether the login belongs to a portal account (active or not). */
    boolean isPortalLogin(String subject);
}
