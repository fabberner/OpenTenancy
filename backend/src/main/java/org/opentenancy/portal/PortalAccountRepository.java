package org.opentenancy.portal;

import static org.opentenancy.jooq.Tables.PORTAL_ACCOUNT;
import static org.opentenancy.jooq.Tables.RESOLVE_PORTAL_ACCOUNT;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import org.opentenancy.jooq.tables.records.PortalAccountRecord;
import org.opentenancy.shared.tour.TourState;
import org.jooq.DSLContext;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Repository;

/** Portal accounts (ADR-019). Requires the tenant to be bound, except {@link #resolve}. */
@Repository
class PortalAccountRepository {

    enum Status {
        ACTIVE,
        DEACTIVATED
    }

    enum Deactivation {
        STAFF,
        AUTOMATIC
    }

    /** Account, organization and contact of a login, found without tenant context. */
    record Login(long portalAccountId, long tenantId, long contactId, Status status) {
    }

    /** A portal account; the login email is personal data. */
    record Account(long id, long contactId, Status status, Instant activatedAt, Instant deactivatedAt,
            Deactivation deactivation, String loginEmail, boolean notifyDocuments, boolean notifyTickets,
            Instant lastLoginAt, int version, boolean notifyReplies, boolean notifyLetters, boolean notifyReadings) {

        @Override
        public String toString() {
            return "Account[id=" + id + ", status=" + status + ", redacted]";
        }
    }

    private final DSLContext dsl;

    PortalAccountRepository(DSLContext dsl) {
        this.dsl = dsl;
    }

    /** Works without tenant context (SECURITY DEFINER function, changeset 0049). */
    Optional<Login> resolve(String subject) {
        return dsl.selectFrom(RESOLVE_PORTAL_ACCOUNT(subject)).fetchOptional(r -> new Login(r.getPortalAccountId(),
                r.getTenantId(), r.getContactId(), Status.valueOf(r.getStatus())));
    }

    Optional<Account> find(long id) {
        return dsl.selectFrom(PORTAL_ACCOUNT).where(PORTAL_ACCOUNT.ID.eq(id))
                .fetchOptional(PortalAccountRepository::map);
    }

    Optional<Account> findByContact(long contactId) {
        return dsl.selectFrom(PORTAL_ACCOUNT).where(PORTAL_ACCOUNT.CONTACT_ID.eq(contactId))
                .fetchOptional(PortalAccountRepository::map);
    }

    /** Active accounts of the contacts that want the notification. */
    List<Account> activeOf(java.util.Collection<Long> contactIds) {
        return dsl.selectFrom(PORTAL_ACCOUNT)
                .where(PORTAL_ACCOUNT.CONTACT_ID.in(contactIds), PORTAL_ACCOUNT.STATUS.eq(Status.ACTIVE.name()))
                .fetch(PortalAccountRepository::map);
    }

    /** Active accounts activated before the instant; candidates for the automatic deactivation. */
    List<Account> activeSince(Instant before) {
        return dsl.selectFrom(PORTAL_ACCOUNT)
                .where(PORTAL_ACCOUNT.STATUS.eq(Status.ACTIVE.name()), PORTAL_ACCOUNT.ACTIVATED_AT.lt(utc(before)))
                .fetch(PortalAccountRepository::map);
    }

    long insert(long contactId, String subject, String loginEmail, Instant now) {
        return dsl.insertInto(PORTAL_ACCOUNT)
                .set(PORTAL_ACCOUNT.CONTACT_ID, contactId)
                .set(PORTAL_ACCOUNT.SUBJECT, subject)
                .set(PORTAL_ACCOUNT.LOGIN_EMAIL, loginEmail)
                .set(PORTAL_ACCOUNT.ACTIVATED_AT, utc(now))
                .returning(PORTAL_ACCOUNT.ID)
                .fetchSingle(PORTAL_ACCOUNT.ID);
    }

    /** Reactivates the contact's account with the (possibly new) login. */
    void reactivate(long id, String subject, String loginEmail, Instant now) {
        dsl.update(PORTAL_ACCOUNT)
                .set(PORTAL_ACCOUNT.SUBJECT, subject)
                .set(PORTAL_ACCOUNT.LOGIN_EMAIL, loginEmail)
                .set(PORTAL_ACCOUNT.STATUS, Status.ACTIVE.name())
                .set(PORTAL_ACCOUNT.ACTIVATED_AT, utc(now))
                .setNull(PORTAL_ACCOUNT.DEACTIVATED_AT)
                .setNull(PORTAL_ACCOUNT.DEACTIVATION)
                .where(PORTAL_ACCOUNT.ID.eq(id))
                .execute();
    }

    /** False if the account is no longer active or was changed (with {@code version}) in between. */
    boolean deactivate(long id, Integer version, Deactivation reason, Instant now) {
        return dsl.update(PORTAL_ACCOUNT)
                .set(PORTAL_ACCOUNT.STATUS, Status.DEACTIVATED.name())
                .set(PORTAL_ACCOUNT.DEACTIVATED_AT, utc(now))
                .set(PORTAL_ACCOUNT.DEACTIVATION, reason.name())
                .where(PORTAL_ACCOUNT.ID.eq(id), PORTAL_ACCOUNT.STATUS.eq(Status.ACTIVE.name()),
                        version == null ? DSL.noCondition() : PORTAL_ACCOUNT.VERSION.eq(version))
                .execute() == 1;
    }

    /** The email switches of the portal profile (requirements 027 and 145). */
    record Switches(boolean documents, boolean tickets, boolean replies, boolean letters, boolean readings) {
    }

    /** False on a version conflict. */
    boolean setNotifications(long id, int version, Switches switches) {
        return dsl.update(PORTAL_ACCOUNT)
                .set(PORTAL_ACCOUNT.NOTIFY_DOCUMENTS, switches.documents())
                .set(PORTAL_ACCOUNT.NOTIFY_TICKETS, switches.tickets())
                .set(PORTAL_ACCOUNT.NOTIFY_REPLIES, switches.replies())
                .set(PORTAL_ACCOUNT.NOTIFY_LETTERS, switches.letters())
                .set(PORTAL_ACCOUNT.NOTIFY_READINGS, switches.readings())
                .where(PORTAL_ACCOUNT.ID.eq(id), PORTAL_ACCOUNT.VERSION.eq(version))
                .execute() == 1;
    }

    /** The state of the interactive tour of the account (requirement 052). */
    TourState tour(long id) {
        return dsl.select(PORTAL_ACCOUNT.TOUR_SEEN_AT, PORTAL_ACCOUNT.TOUR_POSTPONED).from(PORTAL_ACCOUNT)
                .where(PORTAL_ACCOUNT.ID.eq(id)).fetchOptional()
                .map(r -> TourState.of(r.value1() == null ? null : r.value1().toInstant(), r.value2()))
                .orElse(TourState.NEW);
    }

    void setTour(long id, TourState state, Instant now) {
        dsl.update(PORTAL_ACCOUNT)
                .set(PORTAL_ACCOUNT.TOUR_SEEN_AT, state == TourState.SEEN ? utc(now) : null)
                .set(PORTAL_ACCOUNT.TOUR_POSTPONED, state == TourState.POSTPONED)
                .where(PORTAL_ACCOUNT.ID.eq(id))
                .execute();
    }

    /**
     * Takes over the email of the login and records the login; writes only if something changed or the last login is
     * older than an hour (as for staff, requirement 022).
     */
    void recordLogin(long id, String loginEmail, Instant now) {
        OffsetDateTime at = utc(now);
        dsl.update(PORTAL_ACCOUNT)
                .set(PORTAL_ACCOUNT.LOGIN_EMAIL, DSL.coalesce(DSL.val(loginEmail), PORTAL_ACCOUNT.LOGIN_EMAIL))
                .set(PORTAL_ACCOUNT.LAST_LOGIN_AT, at)
                .where(PORTAL_ACCOUNT.ID.eq(id))
                .and(DSL.val(loginEmail).isNotNull().and(PORTAL_ACCOUNT.LOGIN_EMAIL.isDistinctFrom(loginEmail))
                        .or(PORTAL_ACCOUNT.LAST_LOGIN_AT.isNull())
                        .or(PORTAL_ACCOUNT.LAST_LOGIN_AT.lt(at.minusHours(1))))
                .execute();
    }

    private static Account map(PortalAccountRecord r) {
        return new Account(r.getId(), r.getContactId(), Status.valueOf(r.getStatus()),
                r.getActivatedAt().toInstant(), r.getDeactivatedAt() == null ? null : r.getDeactivatedAt().toInstant(),
                r.getDeactivation() == null ? null : Deactivation.valueOf(r.getDeactivation()), r.getLoginEmail(),
                r.getNotifyDocuments(), r.getNotifyTickets(),
                r.getLastLoginAt() == null ? null : r.getLastLoginAt().toInstant(), r.getVersion(),
                r.getNotifyReplies(), r.getNotifyLetters(), r.getNotifyReadings());
    }

    private static OffsetDateTime utc(Instant instant) {
        return instant.atOffset(ZoneOffset.UTC);
    }
}
