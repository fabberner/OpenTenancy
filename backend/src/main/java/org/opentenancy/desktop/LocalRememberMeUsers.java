package org.opentenancy.desktop;

import java.time.Instant;

import org.opentenancy.organization.LocalLogins;
import org.springframework.context.annotation.Profile;
import org.springframework.security.core.authority.FactorGrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Component;

/**
 * Users for the "stay logged in" cookie (decision 292): the cookie names the subject and is signed with the password
 * hash, so a new password or a deactivation ends it.
 */
@Component
@Profile("desktop")
class LocalRememberMeUsers implements UserDetailsService {

    private final LocalLogins logins;

    LocalRememberMeUsers(LocalLogins logins) {
        this.logins = logins;
    }

    @Override
    public UserDetails loadUserByUsername(String subject) {
        return logins.findBySubject(subject)
                .map(account -> User.withUsername(account.subject()).password(account.passwordHash())
                        .disabled(!account.active())
                        // The cookie stands for the earlier password login; auth_time is the time it is used.
                        .authorities(new SimpleGrantedAuthority("ROLE_LOCAL_LOGIN"),
                                FactorGrantedAuthority.withAuthority(FactorGrantedAuthority.PASSWORD_AUTHORITY)
                                        .issuedAt(Instant.now()).build())
                        .build())
                .orElseThrow(() -> new UsernameNotFoundException("Unknown"));
    }
}
