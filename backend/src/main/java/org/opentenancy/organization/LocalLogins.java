package org.opentenancy.organization;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.opentenancy.organization.LocalCredentialRepository.StoredLogin;
import org.opentenancy.shared.api.ConflictException;
import org.opentenancy.shared.api.ProblemCodes;
import org.opentenancy.shared.tenant.TenantContext;
import org.jooq.DSLContext;
import org.jooq.impl.DSL;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.LockedException;
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

/**
 * Local users of the desktop app (requirement 100, ADR-041): login name (the email address) and an Argon2 password
 * hash instead of Keycloak. After {@value #MAX_ATTEMPTS} wrong passwords the login is locked for five minutes. The
 * users are the same application users with roles as on a server; their subject is {@code local:<uuid>}. Outside
 * the desktop app ({@code app.local-login.enabled=false}) every operation answers 404.
 */
@Service
public class LocalLogins {

    static final int MAX_ATTEMPTS = 5;
    static final Duration LOCK = Duration.ofMinutes(5);

    private final boolean enabled;
    private final LocalCredentialRepository credentials;
    private final AppUserRepository users;
    private final DSLContext dsl;
    private final TransactionTemplate transactions;
    private final Clock clock;
    private final PasswordEncoder encoder = Argon2PasswordEncoder.defaultsForSpringSecurity_v5_8();
    /** Compared with when the login does not exist, so the answer takes as long as for a wrong password. */
    private String dummyHash;

    @SuppressWarnings("java:S107") // Repositories, transactions, clock and the switch.
    LocalLogins(@Value("${app.local-login.enabled:false}") boolean enabled, LocalCredentialRepository credentials,
            AppUserRepository users, DSLContext dsl, TransactionTemplate transactions, Clock clock) {
        this.enabled = enabled;
        this.credentials = credentials;
        this.users = users;
        this.dsl = dsl;
        this.transactions = transactions;
        this.clock = clock;
    }

    public boolean enabled() {
        return enabled;
    }

    /**
     * Checks login and password; returns the subject for the token. Throws {@link BadCredentialsException} for an
     * unknown login or a wrong password (the same answer, so logins cannot be guessed), {@link LockedException} while
     * locked and {@link DisabledException} for a deactivated user.
     */
    public String authenticate(String login, String password) {
        requireEnabled();
        Optional<StoredLogin> found = credentials.findLogin(login.strip());
        if (found.isEmpty()) {
            encoder.matches(password, dummyHash());
            throw new BadCredentialsException("Bad credentials");
        }
        StoredLogin stored = found.get();
        Instant now = clock.instant();
        if (stored.lockedUntil() != null && stored.lockedUntil().isAfter(now)) {
            throw new LockedException("Locked");
        }
        if (!encoder.matches(password, stored.passwordHash())) {
            int attempts = stored.failedAttempts() + 1;
            Instant lockedUntil = attempts >= MAX_ATTEMPTS ? now.plus(LOCK) : null;
            inTenant(stored.tenantId(), () -> credentials.recordFailure(stored.userId(),
                    lockedUntil == null ? attempts : 0, lockedUntil));
            throw lockedUntil == null ? new BadCredentialsException("Bad credentials") : new LockedException("Locked");
        }
        if (!stored.active()) {
            throw new DisabledException("Deactivated");
        }
        inTenant(stored.tenantId(), () -> credentials.recordSuccess(stored.userId()));
        return stored.subject();
    }

    /** A local login by subject, for the "stay logged in" cookie; the hash signs the cookie. */
    public record LocalAccount(String subject, String passwordHash, boolean active) {

        @Override
        public String toString() {
            return "LocalAccount[redacted]";
        }
    }

    /** Name and email of a local user, for the claims of its tokens (as Keycloak sends them). */
    public record Profile(String name, String email) {

        @Override
        public String toString() {
            return "Profile[redacted]";
        }
    }

    public Optional<Profile> profile(String subject) {
        requireEnabled();
        return users.resolve(subject).flatMap(found -> TenantContext.callWithTenant(found.tenantId(),
                () -> transactions.execute(status -> users.findAccount(found.userId())
                        .map(account -> new Profile(account.displayName(), account.email())))));
    }

    /** The local login of a subject, if it has one and its user is active. */
    public Optional<LocalAccount> findBySubject(String subject) {
        requireEnabled();
        return users.resolve(subject).flatMap(found -> TenantContext.callWithTenant(found.tenantId(),
                () -> transactions.execute(status -> credentials.findHash(found.userId())
                        .map(hash -> new LocalAccount(subject, hash,
                                !users.findActiveRoles(found.userId()).isEmpty())))));
    }

    /** Creates a user of the bound organization with a local login (administrators, requirement 100). */
    long createUser(String email, String displayName, Set<Role> roles, String password) {
        requireEnabled();
        String login = email.strip();
        return transactions.execute(status -> {
            if (credentials.exists(login) || users.existsWithEmail(login)) {
                throw new ConflictException(ProblemCodes.USER_EXISTS, "A user with this email address exists already.");
            }
            long userId = users.insert(newSubject(), displayName.strip(), login);
            users.replaceRoles(userId, roles);
            credentials.insert(userId, login, encoder.encode(password));
            return userId;
        });
    }

    /** Changes the password of the logged-in user after checking the current one. */
    void changeOwnPassword(long userId, String current, String next) {
        requireEnabled();
        transactions.executeWithoutResult(status -> {
            String hash = credentials.findHash(userId).orElseThrow(LocalLogins::notFound);
            if (!encoder.matches(current, hash)) {
                throw new ConflictException(ProblemCodes.WRONG_PASSWORD, "The current password is wrong.");
            }
            credentials.setHash(userId, encoder.encode(next));
        });
    }

    /** Sets a new password for a user of the bound organization and unlocks it (administrators). */
    void resetPassword(long userId, String next) {
        requireEnabled();
        transactions.executeWithoutResult(status -> {
            if (!credentials.setHash(userId, encoder.encode(next))) {
                throw notFound();
            }
        });
    }

    /**
     * First start of the desktop app: the organization and its first administrator, only while the installation has
     * no organization. Returns false if there is one already.
     */
    public boolean bootstrap(String organizationName, String language, String displayName, String email,
            String password) {
        requireEnabled();
        Long tenantId = transactions.execute(status -> dsl.select(DSL.field("bootstrap_organization(?, ?)",
                Long.class, organizationName.strip(), language)).fetchOne(0, Long.class));
        if (tenantId == null) {
            return false;
        }
        TenantContext.callWithTenant(tenantId, () -> createUser(email, displayName, Set.of(Role.ADMIN), password));
        return true;
    }

    private synchronized String dummyHash() {
        if (dummyHash == null) {
            dummyHash = encoder.encode(UUID.randomUUID().toString());
        }
        return dummyHash;
    }

    private void inTenant(long tenantId, Runnable action) {
        TenantContext.callWithTenant(tenantId, () -> {
            transactions.executeWithoutResult(status -> action.run());
            return null;
        });
    }

    private void requireEnabled() {
        if (!enabled) {
            throw new ConflictException(ProblemCodes.LOCAL_LOGIN_ONLY, "Local users exist only in the desktop app.");
        }
    }

    private static String newSubject() {
        return "local:" + UUID.randomUUID();
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND);
    }
}
