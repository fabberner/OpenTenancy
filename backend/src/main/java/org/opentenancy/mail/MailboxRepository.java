package org.opentenancy.mail;

import static org.opentenancy.jooq.Tables.MAILBOX;

import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import org.jooq.DSLContext;
import org.jooq.Record;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Repository;

/** Mailboxes of the bound organization (requirement 158); the secret column is only read for a connection. */
@Repository
class MailboxRepository {

    enum Security {
        SSL,
        STARTTLS,
        NONE
    }

    enum AuthKind {
        PASSWORD,
        OAUTH_MICROSOFT,
        OAUTH_GOOGLE
    }

    /** The connection settings of a mailbox; {@code secret} is encrypted. */
    record Mailbox(long id, Long userId, String address, String displayName, AuthKind authKind, String imapHost,
            int imapPort, Security imapSecurity, String smtpHost, int smtpPort, Security smtpSecurity, String username,
            String secret, Instant lastCheckedAt, String lastProblem, boolean systemSender, int version) {

        boolean shared() {
            return userId == null;
        }

        @Override
        public String toString() {
            return "Mailbox[id=" + id + ", shared=" + shared() + ", redacted]";
        }
    }

    /** The editable settings; a null secret keeps the stored one. */
    record Settings(String address, String displayName, AuthKind authKind, String imapHost, int imapPort,
            Security imapSecurity, String smtpHost, int smtpPort, Security smtpSecurity, String username) {

        @Override
        public String toString() {
            return "Settings[redacted]";
        }
    }

    private final DSLContext dsl;

    MailboxRepository(DSLContext dsl) {
        this.dsl = dsl;
    }

    /** The shared mailboxes and those of the user, shared first. */
    List<Mailbox> visible(long userId, boolean shared) {
        var condition = MAILBOX.USER_ID.eq(userId);
        if (shared) {
            condition = condition.or(MAILBOX.USER_ID.isNull());
        }
        return dsl.selectFrom(MAILBOX).where(condition).orderBy(MAILBOX.USER_ID.isNotNull(), MAILBOX.ADDRESS)
                .fetch(MailboxRepository::toMailbox);
    }

    Optional<Mailbox> find(long id) {
        return dsl.selectFrom(MAILBOX).where(MAILBOX.ID.eq(id)).fetchOptional(MailboxRepository::toMailbox);
    }

    long insert(Long userId, Settings s, String secret) {
        return dsl.insertInto(MAILBOX)
                .set(MAILBOX.USER_ID, userId)
                .set(MAILBOX.ADDRESS, s.address())
                .set(MAILBOX.DISPLAY_NAME, s.displayName())
                .set(MAILBOX.AUTH_KIND, s.authKind().name())
                .set(MAILBOX.IMAP_HOST, s.imapHost())
                .set(MAILBOX.IMAP_PORT, s.imapPort())
                .set(MAILBOX.IMAP_SECURITY, s.imapSecurity().name())
                .set(MAILBOX.SMTP_HOST, s.smtpHost())
                .set(MAILBOX.SMTP_PORT, s.smtpPort())
                .set(MAILBOX.SMTP_SECURITY, s.smtpSecurity().name())
                .set(MAILBOX.USERNAME, s.username())
                .set(MAILBOX.SECRET, secret)
                .returning(MAILBOX.ID).fetchSingle(MAILBOX.ID);
    }

    boolean update(long id, int version, Settings s, String secret) {
        var update = dsl.update(MAILBOX)
                .set(MAILBOX.ADDRESS, s.address())
                .set(MAILBOX.DISPLAY_NAME, s.displayName())
                .set(MAILBOX.AUTH_KIND, s.authKind().name())
                .set(MAILBOX.IMAP_HOST, s.imapHost())
                .set(MAILBOX.IMAP_PORT, s.imapPort())
                .set(MAILBOX.IMAP_SECURITY, s.imapSecurity().name())
                .set(MAILBOX.SMTP_HOST, s.smtpHost())
                .set(MAILBOX.SMTP_PORT, s.smtpPort())
                .set(MAILBOX.SMTP_SECURITY, s.smtpSecurity().name())
                .set(MAILBOX.USERNAME, s.username());
        if (secret != null) {
            update = update.set(MAILBOX.SECRET, secret);
        }
        return update.where(MAILBOX.ID.eq(id), MAILBOX.VERSION.eq(version)).execute() == 1;
    }

    /** The mailbox of the owner (null: shared) with this address. */
    Optional<Mailbox> findOwned(Long userId, String address) {
        return dsl.select().from(MAILBOX)
                .where(userId == null ? MAILBOX.USER_ID.isNull() : MAILBOX.USER_ID.eq(userId),
                        DSL.lower(MAILBOX.ADDRESS).eq(address.toLowerCase(java.util.Locale.ROOT)))
                .orderBy(MAILBOX.ID).limit(1).fetchOptional(MailboxRepository::toMailbox);
    }

    void secret(long id, String secret) {
        dsl.update(MAILBOX).set(MAILBOX.SECRET, secret).where(MAILBOX.ID.eq(id)).execute();
    }

    void checked(long id, Instant at, String problem) {
        dsl.update(MAILBOX).set(MAILBOX.LAST_CHECKED_AT, at.atOffset(ZoneOffset.UTC)).set(MAILBOX.LAST_PROBLEM, problem)
                .where(MAILBOX.ID.eq(id)).execute();
    }

    /** The shared mailbox that sends the emails of the application (requirement 218), if one is chosen. */
    Optional<Mailbox> systemSender() {
        return dsl.selectFrom(MAILBOX).where(MAILBOX.SYSTEM_SENDER.isTrue()).fetchOptional(MailboxRepository::toMailbox);
    }

    /** Chooses the mailbox as sender of the application's emails; null: none, the installation's server. */
    void systemSender(Long id) {
        dsl.update(MAILBOX).set(MAILBOX.SYSTEM_SENDER, false)
                .where(MAILBOX.SYSTEM_SENDER.isTrue(), id == null ? DSL.noCondition() : MAILBOX.ID.ne(id)).execute();
        if (id != null) {
            dsl.update(MAILBOX).set(MAILBOX.SYSTEM_SENDER, true)
                    .where(MAILBOX.ID.eq(id), MAILBOX.SYSTEM_SENDER.isFalse()).execute();
        }
    }

    boolean delete(long id, int version) {
        return dsl.deleteFrom(MAILBOX).where(MAILBOX.ID.eq(id), MAILBOX.VERSION.eq(version)).execute() == 1;
    }

    private static Mailbox toMailbox(Record r) {
        return new Mailbox(r.get(MAILBOX.ID), r.get(MAILBOX.USER_ID), r.get(MAILBOX.ADDRESS),
                r.get(MAILBOX.DISPLAY_NAME), AuthKind.valueOf(r.get(MAILBOX.AUTH_KIND)), r.get(MAILBOX.IMAP_HOST),
                r.get(MAILBOX.IMAP_PORT), Security.valueOf(r.get(MAILBOX.IMAP_SECURITY)), r.get(MAILBOX.SMTP_HOST),
                r.get(MAILBOX.SMTP_PORT), Security.valueOf(r.get(MAILBOX.SMTP_SECURITY)), r.get(MAILBOX.USERNAME),
                r.get(MAILBOX.SECRET), r.get(MAILBOX.LAST_CHECKED_AT) == null ? null
                        : r.get(MAILBOX.LAST_CHECKED_AT).toInstant(), r.get(MAILBOX.LAST_PROBLEM),
                Boolean.TRUE.equals(r.get(MAILBOX.SYSTEM_SENDER)), r.get(MAILBOX.VERSION));
    }
}
