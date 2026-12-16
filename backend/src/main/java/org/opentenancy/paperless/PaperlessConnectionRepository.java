package org.opentenancy.paperless;

import static org.opentenancy.jooq.Tables.PAPERLESS_CONNECTION;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;

import org.jooq.DSLContext;
import org.jooq.Record;
import org.springframework.stereotype.Repository;

/** The Paperless-ngx connection of the bound organization (requirement 163); the token is only read to connect. */
@Repository
class PaperlessConnectionRepository {

    /** The stored connection; {@code tokenSecret} is encrypted. */
    record Connection(long id, String baseUrl, String tokenSecret, Settings settings, Integer apiVersion,
            String serverVersion, Instant lastCheckedAt, String lastProblem, int version) {

        @Override
        public String toString() {
            return "Connection[id=" + id + ", redacted]";
        }
    }

    /** The names an administrator chooses: tags and custom fields. */
    record Settings(String inboxTag, String filedTag, String ignoredTag, String invoiceNumberField,
            String amountField) {

        static final Settings DEFAULTS = new Settings("opentenancy", "opentenancy-übernommen",
                "opentenancy-ignoriert", "Rechnungsnummer", "Betrag");
    }

    private final DSLContext dsl;

    PaperlessConnectionRepository(DSLContext dsl) {
        this.dsl = dsl;
    }

    Optional<Connection> find() {
        return dsl.selectFrom(PAPERLESS_CONNECTION).fetchOptional(PaperlessConnectionRepository::toConnection);
    }

    boolean exists() {
        return dsl.fetchExists(PAPERLESS_CONNECTION);
    }

    long insert(String baseUrl, String tokenSecret, Settings s) {
        return dsl.insertInto(PAPERLESS_CONNECTION)
                .set(PAPERLESS_CONNECTION.BASE_URL, baseUrl)
                .set(PAPERLESS_CONNECTION.TOKEN_SECRET, tokenSecret)
                .set(PAPERLESS_CONNECTION.INBOX_TAG, s.inboxTag())
                .set(PAPERLESS_CONNECTION.FILED_TAG, s.filedTag())
                .set(PAPERLESS_CONNECTION.IGNORED_TAG, s.ignoredTag())
                .set(PAPERLESS_CONNECTION.INVOICE_NUMBER_FIELD, s.invoiceNumberField())
                .set(PAPERLESS_CONNECTION.AMOUNT_FIELD, s.amountField())
                .returning(PAPERLESS_CONNECTION.ID).fetchSingle(PAPERLESS_CONNECTION.ID);
    }

    /** Changes address and names; a null token keeps the stored one. */
    boolean update(long id, int version, String baseUrl, String tokenSecret, Settings s) {
        var update = dsl.update(PAPERLESS_CONNECTION)
                .set(PAPERLESS_CONNECTION.BASE_URL, baseUrl)
                .set(PAPERLESS_CONNECTION.INBOX_TAG, s.inboxTag())
                .set(PAPERLESS_CONNECTION.FILED_TAG, s.filedTag())
                .set(PAPERLESS_CONNECTION.IGNORED_TAG, s.ignoredTag())
                .set(PAPERLESS_CONNECTION.INVOICE_NUMBER_FIELD, s.invoiceNumberField())
                .set(PAPERLESS_CONNECTION.AMOUNT_FIELD, s.amountField());
        if (tokenSecret != null) {
            update = update.set(PAPERLESS_CONNECTION.TOKEN_SECRET, tokenSecret);
        }
        return update.where(PAPERLESS_CONNECTION.ID.eq(id), PAPERLESS_CONNECTION.VERSION.eq(version)).execute() == 1;
    }

    /** Records the result of a check (the version rises, the settings page reloads the connection). */
    void checked(long id, Instant at, Integer apiVersion, String serverVersion, String problem) {
        var update = dsl.update(PAPERLESS_CONNECTION)
                .set(PAPERLESS_CONNECTION.LAST_CHECKED_AT, at.atOffset(ZoneOffset.UTC))
                .set(PAPERLESS_CONNECTION.LAST_PROBLEM, problem);
        if (apiVersion != null) {
            update = update.set(PAPERLESS_CONNECTION.API_VERSION, apiVersion)
                    .set(PAPERLESS_CONNECTION.SERVER_VERSION, serverVersion);
        }
        update.where(PAPERLESS_CONNECTION.ID.eq(id)).execute();
    }

    boolean delete(long id, int version) {
        return dsl.deleteFrom(PAPERLESS_CONNECTION)
                .where(PAPERLESS_CONNECTION.ID.eq(id), PAPERLESS_CONNECTION.VERSION.eq(version)).execute() == 1;
    }

    private static Connection toConnection(Record r) {
        return new Connection(r.get(PAPERLESS_CONNECTION.ID), r.get(PAPERLESS_CONNECTION.BASE_URL),
                r.get(PAPERLESS_CONNECTION.TOKEN_SECRET),
                new Settings(r.get(PAPERLESS_CONNECTION.INBOX_TAG), r.get(PAPERLESS_CONNECTION.FILED_TAG),
                        r.get(PAPERLESS_CONNECTION.IGNORED_TAG), r.get(PAPERLESS_CONNECTION.INVOICE_NUMBER_FIELD),
                        r.get(PAPERLESS_CONNECTION.AMOUNT_FIELD)),
                r.get(PAPERLESS_CONNECTION.API_VERSION), r.get(PAPERLESS_CONNECTION.SERVER_VERSION),
                instant(r.get(PAPERLESS_CONNECTION.LAST_CHECKED_AT)), r.get(PAPERLESS_CONNECTION.LAST_PROBLEM),
                r.get(PAPERLESS_CONNECTION.VERSION));
    }

    private static Instant instant(OffsetDateTime value) {
        return value == null ? null : value.toInstant();
    }
}
