package org.opentenancy.shared.bulk;

import org.opentenancy.shared.logging.LogContext;
import java.time.Duration;

import org.opentenancy.shared.bulk.BulkRunRepository.Run;
import org.opentenancy.shared.tenant.TenantContext;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Processes queued bulk runs of all organizations (ADR-018, ADR-007), by default every 10 seconds; each run as the
 * user and in the organization that started it. A run longer than the time budget continues in the next job.
 */
@Component
class BulkRunner {

    private static final Logger LOG = LoggerFactory.getLogger(BulkRunner.class);

    private final BulkRunService service;
    private final Duration budget;

    BulkRunner(BulkRunService service, @Value("${app.bulk.budget:PT2M}") Duration budget) {
        this.service = service;
        this.budget = budget;
    }

    @Scheduled(fixedDelayString = "${app.bulk.delay:PT10S}", initialDelayString = "${app.bulk.delay:PT10S}")
    @SchedulerLock(name = "bulk-runner")
    void scheduled() {
        LogContext.job("bulk-runner", this::run);
    }

    /** Processes the runs of all organizations; returns the number of runs worked on. */
    int run() {
        int processed = 0;
        for (long organizationId : service.organizationIds()) {
            try {
                processed += TenantContext.callWithTenant(organizationId, () -> runOrganization(organizationId));
            } catch (RuntimeException e) {
                // One organization must not stop the others; only the ID is logged.
                LOG.error("Bulk runs failed for organization {}: {}", organizationId, e.getClass().getSimpleName());
            }
        }
        return processed;
    }

    private int runOrganization(long organizationId) {
        service.deleteOldPreviews();
        int processed = 0;
        for (Run run : service.runnable()) {
            if (run.startedBy() == null) {
                service.fail(run.id());
                continue;
            }
            try {
                TenantContext.callAsUser(organizationId, run.startedBy(), () -> {
                    service.process(run.id(), budget);
                    return null;
                });
            } catch (RuntimeException e) {
                LOG.error("Bulk run {} failed: {}", run.id(), e.getClass().getSimpleName());
                service.fail(run.id());
            }
            processed++;
        }
        return processed;
    }
}
