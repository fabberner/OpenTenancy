package org.opentenancy.organization;

import static org.opentenancy.jooq.Tables.FIND_INVITATION;
import static org.opentenancy.jooq.Tables.INVITATION;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.opentenancy.jooq.tables.records.InvitationRecord;
import org.jooq.DSLContext;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Repository;

@Repository
class InvitationRepository {

    enum InvitationStatus {
        OPEN,
        ACCEPTED,
        WITHDRAWN
    }

    /** An invitation; the email is personal data. */
    record Invitation(long id, String email, Set<Role> roles, Instant expiresAt, InvitationStatus status,
            Instant createdAt, int version) {

        boolean usable(Instant now) {
            return status == InvitationStatus.OPEN && expiresAt.isAfter(now);
        }

        @Override
        public String toString() {
            return "Invitation[id=" + id + ", status=" + status + ", redacted]";
        }
    }

    /** Invitation and organization found by token hash, without tenant context. */
    record Found(long invitationId, long tenantId) {
    }

    private final DSLContext dsl;

    InvitationRepository(DSLContext dsl) {
        this.dsl = dsl;
    }

    /** Works without tenant context (SECURITY DEFINER function, changeset 0040). */
    Optional<Found> findByTokenHash(String tokenHash) {
        return dsl.selectFrom(FIND_INVITATION(tokenHash))
                .fetchOptional(r -> new Found(r.getInvitationId(), r.getTenantId()));
    }

    long insert(String email, Set<Role> roles, String tokenHash, Instant expiresAt) {
        return dsl.insertInto(INVITATION)
                .set(INVITATION.EMAIL, email)
                .set(INVITATION.ROLES, roles.stream().map(Role::name).toArray(String[]::new))
                .set(INVITATION.TOKEN_HASH, tokenHash)
                .set(INVITATION.EXPIRES_AT, utc(expiresAt))
                .returning(INVITATION.ID)
                .fetchSingle(INVITATION.ID);
    }

    Optional<Invitation> find(long id) {
        return dsl.selectFrom(INVITATION).where(INVITATION.ID.eq(id)).fetchOptional(InvitationRepository::map);
    }

    /** Open invitations (also expired ones, which can be sent again), newest first. */
    List<Invitation> findOpen() {
        return dsl.selectFrom(INVITATION).where(INVITATION.STATUS.eq(InvitationStatus.OPEN.name()))
                .orderBy(INVITATION.CREATED_AT.desc(), INVITATION.ID.desc())
                .fetch(InvitationRepository::map);
    }

    /** Whether an open, unexpired invitation for this email address exists (case-insensitive). */
    boolean existsOpenFor(String email, Instant now) {
        return dsl.fetchExists(INVITATION, DSL.lower(INVITATION.EMAIL).eq(email.toLowerCase()),
                INVITATION.STATUS.eq(InvitationStatus.OPEN.name()), INVITATION.EXPIRES_AT.gt(utc(now)));
    }

    /** Replaces token and expiry of an open invitation; false if it is no longer open. */
    boolean renew(long id, String tokenHash, Instant expiresAt) {
        return dsl.update(INVITATION)
                .set(INVITATION.TOKEN_HASH, tokenHash)
                .set(INVITATION.EXPIRES_AT, utc(expiresAt))
                .where(INVITATION.ID.eq(id), INVITATION.STATUS.eq(InvitationStatus.OPEN.name()))
                .execute() == 1;
    }

    /** Withdraws an open invitation; false if it is no longer open. */
    boolean withdraw(long id) {
        return dsl.update(INVITATION)
                .set(INVITATION.STATUS, InvitationStatus.WITHDRAWN.name())
                .where(INVITATION.ID.eq(id), INVITATION.STATUS.eq(InvitationStatus.OPEN.name()))
                .execute() == 1;
    }

    /** Marks an open, unexpired invitation as accepted; false if it was used or withdrawn in between. */
    boolean accept(long id, long userId, Instant now) {
        return dsl.update(INVITATION)
                .set(INVITATION.STATUS, InvitationStatus.ACCEPTED.name())
                .set(INVITATION.ACCEPTED_USER_ID, userId)
                .where(INVITATION.ID.eq(id), INVITATION.STATUS.eq(InvitationStatus.OPEN.name()),
                        INVITATION.EXPIRES_AT.gt(utc(now)))
                .execute() == 1;
    }

    private static Invitation map(InvitationRecord r) {
        Set<Role> roles = EnumSet.noneOf(Role.class);
        Arrays.stream(r.getRoles()).map(Role::valueOf).forEach(roles::add);
        return new Invitation(r.getId(), r.getEmail(), roles, r.getExpiresAt().toInstant(),
                InvitationStatus.valueOf(r.getStatus()), r.getCreatedAt().toInstant(), r.getVersion());
    }

    private static OffsetDateTime utc(Instant instant) {
        return instant.atOffset(ZoneOffset.UTC);
    }
}
