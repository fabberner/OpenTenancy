package org.opentenancy.portal;

import static org.opentenancy.jooq.Tables.FIND_PORTAL_ACCESS;
import static org.opentenancy.jooq.Tables.PORTAL_ACCESS;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;

import org.opentenancy.jooq.tables.records.PortalAccessRecord;
import org.jooq.DSLContext;
import org.springframework.stereotype.Repository;

/** Invitations and access codes of the portal (requirement 027). Requires the tenant, except {@link #findByHash}. */
@Repository
class PortalAccessRepository {

    enum Kind {
        EMAIL,
        CODE
    }

    enum Status {
        OPEN,
        USED,
        WITHDRAWN
    }

    record Access(long id, long contactId, Kind kind, Instant expiresAt, Status status, Instant createdAt) {

        boolean usable(Instant now) {
            return status == Status.OPEN && expiresAt.isAfter(now);
        }
    }

    /** Access and organization found by token hash, without tenant context. */
    record Found(long accessId, long tenantId) {
    }

    private final DSLContext dsl;

    PortalAccessRepository(DSLContext dsl) {
        this.dsl = dsl;
    }

    /** Works without tenant context (SECURITY DEFINER function, changeset 0049). */
    Optional<Found> findByHash(String tokenHash) {
        return dsl.selectFrom(FIND_PORTAL_ACCESS(tokenHash))
                .fetchOptional(r -> new Found(r.getPortalAccessId(), r.getTenantId()));
    }

    Optional<Access> find(long id) {
        return dsl.selectFrom(PORTAL_ACCESS).where(PORTAL_ACCESS.ID.eq(id)).fetchOptional(PortalAccessRepository::map);
    }

    /** The newest open, unexpired invitation or code of the contact. */
    Optional<Access> findOpen(long contactId, Instant now) {
        return dsl.selectFrom(PORTAL_ACCESS)
                .where(PORTAL_ACCESS.CONTACT_ID.eq(contactId), PORTAL_ACCESS.STATUS.eq(Status.OPEN.name()),
                        PORTAL_ACCESS.EXPIRES_AT.gt(utc(now)))
                .orderBy(PORTAL_ACCESS.CREATED_AT.desc(), PORTAL_ACCESS.ID.desc())
                .limit(1)
                .fetchOptional(PortalAccessRepository::map);
    }

    long insert(long contactId, Kind kind, String tokenHash, Instant expiresAt) {
        return dsl.insertInto(PORTAL_ACCESS)
                .set(PORTAL_ACCESS.CONTACT_ID, contactId)
                .set(PORTAL_ACCESS.KIND, kind.name())
                .set(PORTAL_ACCESS.TOKEN_HASH, tokenHash)
                .set(PORTAL_ACCESS.EXPIRES_AT, utc(expiresAt))
                .returning(PORTAL_ACCESS.ID)
                .fetchSingle(PORTAL_ACCESS.ID);
    }

    /** Withdraws the open invitations and codes of the contact (a new one replaces them). */
    void withdrawOpen(long contactId) {
        dsl.update(PORTAL_ACCESS)
                .set(PORTAL_ACCESS.STATUS, Status.WITHDRAWN.name())
                .where(PORTAL_ACCESS.CONTACT_ID.eq(contactId), PORTAL_ACCESS.STATUS.eq(Status.OPEN.name()))
                .execute();
    }

    /** Marks an open, unexpired access as used; false if it was used, withdrawn or expired in between. */
    boolean use(long id, long portalAccountId, Instant now) {
        return dsl.update(PORTAL_ACCESS)
                .set(PORTAL_ACCESS.STATUS, Status.USED.name())
                .set(PORTAL_ACCESS.USED_AT, utc(now))
                .set(PORTAL_ACCESS.PORTAL_ACCOUNT_ID, portalAccountId)
                .where(PORTAL_ACCESS.ID.eq(id), PORTAL_ACCESS.STATUS.eq(Status.OPEN.name()),
                        PORTAL_ACCESS.EXPIRES_AT.gt(utc(now)))
                .execute() == 1;
    }

    private static Access map(PortalAccessRecord r) {
        return new Access(r.getId(), r.getContactId(), Kind.valueOf(r.getKind()), r.getExpiresAt().toInstant(),
                Status.valueOf(r.getStatus()), r.getCreatedAt().toInstant());
    }

    private static OffsetDateTime utc(Instant instant) {
        return instant.atOffset(ZoneOffset.UTC);
    }
}
