package org.opentenancy.paperless;

import java.time.Duration;
import java.time.Instant;

import org.opentenancy.shared.logging.LogContext;
import org.opentenancy.shared.tenant.TenantContext;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Sends the documents of exports to Paperless-ngx every minute (requirement 169): one at a time, each organization in
 * turn, until nothing is open or the run has taken {@link #BUDGET}. The queue is in the database, so a bulk export of
 * thousands survives restarts.
 */
@Component
class PaperlessExportJob {

    static final Duration BUDGET = Duration.ofSeconds(50);

    private static final Logger LOG = LoggerFactory.getLogger(PaperlessExportJob.class);

    private final PaperlessExportService exports;
    private final PaperlessInboxRepository repository;

    PaperlessExportJob(PaperlessExportService exports, PaperlessInboxRepository repository) {
        this.exports = exports;
        this.repository = repository;
    }

    @Scheduled(cron = "${app.paperless.export-cron:30 * * * * *}", zone = "Europe/Berlin")
    @SchedulerLock(name = "paperless-export")
    void scheduled() {
        LogContext.job("paperless-export", this::run);
    }

    /** Returns the number of documents sent. */
    int run() {
        Instant end = Instant.now().plus(BUDGET);
        int sent = 0;
        for (long organizationId : repository.organizationIds()) {
            try {
                sent += TenantContext.callWithTenant(organizationId, () -> exports.send(end));
            } catch (RuntimeException e) {
                // One organization must not stop the others; only the ID is logged.
                LOG.error("Sending documents to Paperless-ngx failed for organization {}", organizationId, e);
            }
            if (!Instant.now().isBefore(end)) {
                break;
            }
        }
        return sent;
    }
}
