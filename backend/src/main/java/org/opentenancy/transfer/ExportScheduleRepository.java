package org.opentenancy.transfer;

import static org.opentenancy.jooq.Tables.EXPORT_SCHEDULE;

import java.time.Instant;
import java.util.Optional;

import org.jooq.DSLContext;
import org.springframework.stereotype.Repository;

/** The automatic export of the bound organization (requirement 206): at most one row. */
@Repository
class ExportScheduleRepository {

    /** What administrators choose; the password is stored separately. */
    record Settings(boolean enabled, ExportFrequency frequency, boolean includeDocuments, int keep) {
    }

    /** The stored schedule; {@code passwordSecret} is encrypted, null without a password. */
    record Schedule(Settings settings, String passwordSecret, Instant updatedAt, int version) {

        @Override
        public String toString() {
            return "Schedule[" + settings + ", password=" + (passwordSecret == null ? "none" : "<redacted>") + "]";
        }
    }

    private final DSLContext dsl;

    ExportScheduleRepository(DSLContext dsl) {
        this.dsl = dsl;
    }

    Optional<Schedule> find() {
        return dsl.selectFrom(EXPORT_SCHEDULE).fetchOptional(r -> new Schedule(
                new Settings(r.getEnabled(), ExportFrequency.valueOf(r.getFrequency()), r.getIncludeDocuments(),
                        r.getKeep()),
                r.getPasswordSecret(), r.getUpdatedAt().toInstant(), r.getVersion()));
    }

    /** False if the organization has a schedule already (somebody else saved in the meantime). */
    boolean insert(Settings settings, String passwordSecret) {
        return dsl.insertInto(EXPORT_SCHEDULE)
                .set(EXPORT_SCHEDULE.ENABLED, settings.enabled())
                .set(EXPORT_SCHEDULE.FREQUENCY, settings.frequency().name())
                .set(EXPORT_SCHEDULE.INCLUDE_DOCUMENTS, settings.includeDocuments())
                .set(EXPORT_SCHEDULE.KEEP, settings.keep())
                .set(EXPORT_SCHEDULE.PASSWORD_SECRET, passwordSecret)
                .onConflict(EXPORT_SCHEDULE.TENANT_ID).doNothing().execute() == 1;
    }

    boolean update(int version, Settings settings, String passwordSecret) {
        return dsl.update(EXPORT_SCHEDULE)
                .set(EXPORT_SCHEDULE.ENABLED, settings.enabled())
                .set(EXPORT_SCHEDULE.FREQUENCY, settings.frequency().name())
                .set(EXPORT_SCHEDULE.INCLUDE_DOCUMENTS, settings.includeDocuments())
                .set(EXPORT_SCHEDULE.KEEP, settings.keep())
                .set(EXPORT_SCHEDULE.PASSWORD_SECRET, passwordSecret)
                .where(EXPORT_SCHEDULE.VERSION.eq(version)).execute() == 1;
    }
}
