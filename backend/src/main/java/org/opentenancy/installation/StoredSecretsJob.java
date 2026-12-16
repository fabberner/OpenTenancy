package org.opentenancy.installation;

import static org.opentenancy.jooq.Tables.EXPORT_SCHEDULE;
import static org.opentenancy.jooq.Tables.MAILBOX;
import static org.opentenancy.jooq.Tables.METERING_SERVICE;
import static org.opentenancy.jooq.Tables.PAPERLESS_CONNECTION;

import java.util.List;

import org.opentenancy.shared.crypto.SecretBox;
import org.opentenancy.shared.jobs.OperatingProblem;
import org.opentenancy.shared.jobs.OperatingProblems;
import org.opentenancy.shared.logging.LogContext;
import org.opentenancy.shared.tenant.TenantContext;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.jooq.DSLContext;
import org.jooq.Record1;
import org.jooq.impl.DSL;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Checks every quarter of an hour whether the stored passwords can still be read (requirement 211, decision 596). They
 * cannot after a restore or move without the old APP_SECRET_KEY; mailboxes, consumption data, Paperless-ngx and the
 * protected export would otherwise stop one by one without the common reason.
 */
@Component
class StoredSecretsJob {

    private static final Logger LOG = LoggerFactory.getLogger(StoredSecretsJob.class);

    private final DSLContext dsl;
    private final SecretBox secrets;
    private final OperatingProblems problems;
    private final TransactionTemplate transactions;

    StoredSecretsJob(DSLContext dsl, SecretBox secrets, OperatingProblems problems,
            TransactionTemplate transactions) {
        this.dsl = dsl;
        this.secrets = secrets;
        this.problems = problems;
        this.transactions = transactions;
    }

    @Scheduled(cron = "${app.stored-secrets.cron:20 */15 * * * *}", zone = "Europe/Berlin")
    @SchedulerLock(name = "stored-secrets")
    void scheduled() {
        LogContext.job("stored-secrets", this::run);
    }

    void run() {
        for (long organizationId : dsl.select(DSL.field("organization_ids", Long.class))
                .from(DSL.table("organization_ids()")).fetch(Record1::value1)) {
            try {
                TenantContext.callWithTenant(organizationId, () -> {
                    transactions.executeWithoutResult(_ -> check());
                    return null;
                });
            } catch (RuntimeException e) {
                // One organization must not stop the others; only the ID is logged.
                LOG.error("Checking the stored passwords failed for organization {}", organizationId, e);
            }
        }
    }

    private void check() {
        List<String> stored = dsl.select(MAILBOX.SECRET).from(MAILBOX).where(MAILBOX.SECRET.isNotNull())
                .unionAll(DSL.select(PAPERLESS_CONNECTION.TOKEN_SECRET).from(PAPERLESS_CONNECTION))
                .unionAll(DSL.select(METERING_SERVICE.SECRET).from(METERING_SERVICE)
                        .where(METERING_SERVICE.SECRET.isNotNull()))
                .unionAll(DSL.select(EXPORT_SCHEDULE.PASSWORD_SECRET).from(EXPORT_SCHEDULE)
                        .where(EXPORT_SCHEDULE.PASSWORD_SECRET.isNotNull()))
                .fetch(Record1::value1);
        int unreadable = (int) stored.stream().filter(secret -> !secrets.readable(secret)).count();
        if (unreadable > 0) {
            problems.report(OperatingProblem.SECRET_KEY, unreadable, null);
        } else {
            problems.solve(OperatingProblem.SECRET_KEY);
        }
    }
}
