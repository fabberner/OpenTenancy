package org.opentenancy.installation;

import static org.opentenancy.jooq.Tables.APP_USER;
import static org.opentenancy.jooq.Tables.INSTALLATION_ALERT;
import static org.opentenancy.jooq.Tables.USER_ROLE;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;

import org.opentenancy.installation.BackupProblem.Level;
import org.jooq.DSLContext;
import org.jooq.Record1;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Repository;

/** The open and solved backup problems of the installation (table {@code installation_alert}, requirement 083). */
@Repository
class InstallationAlertRepository {

    record Alert(long id, BackupProblem problem, Level level, Instant since, Instant lastNotifiedAt) {
    }

    /** An active administrator of the bound organization who can receive email. */
    record Administrator(long userId, String email) {

        @Override
        public String toString() {
            return "Administrator[userId=" + userId + ", email=<redacted>]";
        }
    }

    private final DSLContext dsl;

    InstallationAlertRepository(DSLContext dsl) {
        this.dsl = dsl;
    }

    List<Alert> open() {
        return dsl.selectFrom(INSTALLATION_ALERT).where(INSTALLATION_ALERT.SOLVED_AT.isNull())
                .orderBy(INSTALLATION_ALERT.ID)
                .fetch(r -> new Alert(r.getId(), BackupProblem.valueOf(r.getCode()), Level.valueOf(r.getLevel()),
                        r.getSince().toInstant(), r.getLastNotifiedAt().toInstant()));
    }

    long open(BackupProblem problem, Level level, Instant now) {
        return dsl.insertInto(INSTALLATION_ALERT)
                .set(INSTALLATION_ALERT.CODE, problem.name())
                .set(INSTALLATION_ALERT.LEVEL, level.name())
                .set(INSTALLATION_ALERT.SINCE, at(now))
                .set(INSTALLATION_ALERT.LAST_NOTIFIED_AT, at(now))
                .returning(INSTALLATION_ALERT.ID).fetchSingle(INSTALLATION_ALERT.ID);
    }

    void level(long id, Level level) {
        dsl.update(INSTALLATION_ALERT).set(INSTALLATION_ALERT.LEVEL, level.name())
                .set(INSTALLATION_ALERT.VERSION, INSTALLATION_ALERT.VERSION.plus(1))
                .where(INSTALLATION_ALERT.ID.eq(id)).execute();
    }

    void notified(List<Long> ids, Instant now) {
        dsl.update(INSTALLATION_ALERT).set(INSTALLATION_ALERT.LAST_NOTIFIED_AT, at(now))
                .set(INSTALLATION_ALERT.VERSION, INSTALLATION_ALERT.VERSION.plus(1))
                .where(INSTALLATION_ALERT.ID.in(ids)).execute();
    }

    void solve(long id, Instant now) {
        dsl.update(INSTALLATION_ALERT).set(INSTALLATION_ALERT.SOLVED_AT, at(now))
                .set(INSTALLATION_ALERT.VERSION, INSTALLATION_ALERT.VERSION.plus(1))
                .where(INSTALLATION_ALERT.ID.eq(id)).execute();
    }

    /** The organizations of the installation (one by decision 251). */
    List<Long> organizationIds() {
        return dsl.select(DSL.field("organization_ids", Long.class))
                .from(DSL.table("organization_ids()")).fetch(Record1::value1);
    }

    /** Requires the organization to be bound. */
    List<Administrator> administrators() {
        return dsl.selectDistinct(APP_USER.ID, APP_USER.EMAIL).from(APP_USER)
                .join(USER_ROLE).on(USER_ROLE.USER_ID.eq(APP_USER.ID))
                .where(APP_USER.STATUS.eq("ACTIVE"), USER_ROLE.ROLE.eq("ADMIN"))
                .orderBy(APP_USER.ID)
                .fetch(r -> new Administrator(r.value1(), r.value2()));
    }

    private static OffsetDateTime at(Instant instant) {
        return instant.atOffset(ZoneOffset.UTC);
    }
}
