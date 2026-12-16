package org.opentenancy.organization;

import static org.opentenancy.jooq.Tables.LOCAL_LOGIN;
import static org.opentenancy.jooq.Tables.LOCAL_USER_CREDENTIAL;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;

import org.jooq.DSLContext;
import org.springframework.stereotype.Repository;

/** Login names and password hashes of the desktop app (requirement 100, changeset 0108). */
@Repository
class LocalCredentialRepository {

    /** A login as found before the tenant is known; the hash is never logged. */
    record StoredLogin(long tenantId, long userId, String subject, String passwordHash, int failedAttempts,
            Instant lockedUntil, boolean active) {

        @Override
        public String toString() {
            return "StoredLogin[userId=" + userId + ", redacted]";
        }
    }

    private final DSLContext dsl;

    LocalCredentialRepository(DSLContext dsl) {
        this.dsl = dsl;
    }

    /** Works without tenant context (SECURITY DEFINER function, changeset 0108). */
    Optional<StoredLogin> findLogin(String login) {
        return dsl.selectFrom(LOCAL_LOGIN(login)).fetchOptional(r -> new StoredLogin(r.getTenantId(),
                r.getUserId(), r.getSubject(), r.getPasswordHash(), r.getFailedAttempts(),
                r.getLockedUntil() == null ? null : r.getLockedUntil().toInstant(), Boolean.TRUE.equals(r.getActive())));
    }

    /** Whether a login name is taken; requires the tenant (one organization in the desktop app). */
    boolean exists(String login) {
        return dsl.fetchExists(LOCAL_USER_CREDENTIAL, LOCAL_USER_CREDENTIAL.LOGIN.equalIgnoreCase(login));
    }

    void insert(long userId, String login, String passwordHash) {
        dsl.insertInto(LOCAL_USER_CREDENTIAL)
                .set(LOCAL_USER_CREDENTIAL.USER_ID, userId)
                .set(LOCAL_USER_CREDENTIAL.LOGIN, login)
                .set(LOCAL_USER_CREDENTIAL.PASSWORD_HASH, passwordHash)
                .execute();
    }

    Optional<String> findHash(long userId) {
        return dsl.select(LOCAL_USER_CREDENTIAL.PASSWORD_HASH).from(LOCAL_USER_CREDENTIAL)
                .where(LOCAL_USER_CREDENTIAL.USER_ID.eq(userId)).fetchOptional(LOCAL_USER_CREDENTIAL.PASSWORD_HASH);
    }

    /** Sets a new hash and unlocks the login; false if the user has no local login. */
    boolean setHash(long userId, String passwordHash) {
        return dsl.update(LOCAL_USER_CREDENTIAL)
                .set(LOCAL_USER_CREDENTIAL.PASSWORD_HASH, passwordHash)
                .set(LOCAL_USER_CREDENTIAL.FAILED_ATTEMPTS, 0)
                .setNull(LOCAL_USER_CREDENTIAL.LOCKED_UNTIL)
                .where(LOCAL_USER_CREDENTIAL.USER_ID.eq(userId))
                .execute() == 1;
    }

    void recordFailure(long userId, int failedAttempts, Instant lockedUntil) {
        dsl.update(LOCAL_USER_CREDENTIAL)
                .set(LOCAL_USER_CREDENTIAL.FAILED_ATTEMPTS, failedAttempts)
                .set(LOCAL_USER_CREDENTIAL.LOCKED_UNTIL,
                        lockedUntil == null ? null : OffsetDateTime.ofInstant(lockedUntil, ZoneOffset.UTC))
                .where(LOCAL_USER_CREDENTIAL.USER_ID.eq(userId))
                .execute();
    }

    void recordSuccess(long userId) {
        dsl.update(LOCAL_USER_CREDENTIAL)
                .set(LOCAL_USER_CREDENTIAL.FAILED_ATTEMPTS, 0)
                .setNull(LOCAL_USER_CREDENTIAL.LOCKED_UNTIL)
                .where(LOCAL_USER_CREDENTIAL.USER_ID.eq(userId), LOCAL_USER_CREDENTIAL.FAILED_ATTEMPTS.gt(0))
                .execute();
    }
}
