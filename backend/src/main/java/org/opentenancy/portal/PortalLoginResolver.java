package org.opentenancy.portal;

import java.util.Optional;

import org.opentenancy.portal.PortalAccountRepository.Status;
import org.opentenancy.shared.security.PortalLogins;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;

/**
 * Resolves portal logins on every request (ADR-019), so a deactivation takes effect at once. Deactivated accounts get
 * no authentication with the role PORTAL; they can still redeem a new invitation or code.
 */
@Component
class PortalLoginResolver implements PortalLogins {

    private final PortalAccountRepository accounts;

    PortalLoginResolver(PortalAccountRepository accounts) {
        this.accounts = accounts;
    }

    @Override
    public Optional<AbstractAuthenticationToken> authenticate(Jwt jwt) {
        return accounts.resolve(jwt.getSubject())
                .filter(login -> login.status() == Status.ACTIVE)
                .map(login -> new PortalAuthentication(jwt, login.tenantId(), login.portalAccountId(),
                        login.contactId()));
    }

    @Override
    public boolean isPortalLogin(String subject) {
        return accounts.resolve(subject).isPresent();
    }
}
