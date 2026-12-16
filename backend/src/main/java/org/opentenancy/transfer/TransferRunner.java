package org.opentenancy.transfer;

import org.opentenancy.shared.logging.LogContext;
import org.opentenancy.shared.tenant.TenantContext;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Runs queued exports and imports of all organizations (requirement 155, ADR-048), by default every 10 seconds, each as
 * the user who started it; queues the automatic exports that are due (requirement 206); deletes expired export files.
 */
@Component
class TransferRunner {

    private static final Logger LOG = LoggerFactory.getLogger(TransferRunner.class);

    private final TransferService service;
    private final ExportScheduleService schedule;

    TransferRunner(TransferService service, ExportScheduleService schedule) {
        this.service = service;
        this.schedule = schedule;
    }

    @Scheduled(fixedDelayString = "${app.transfer.delay:PT10S}", initialDelayString = "${app.transfer.delay:PT10S}")
    @SchedulerLock(name = "transfer-runner")
    void scheduled() {
        LogContext.job("transfer-runner", this::run);
    }

    /** Works on the transfers of all organizations; returns the number of transfers run. */
    int run() {
        int processed = 0;
        for (long organizationId : service.organizationIds()) {
            try {
                processed += TenantContext.callWithTenant(organizationId, () -> runOrganization(organizationId));
            } catch (RuntimeException e) {
                LOG.error("Transfers failed for organization {}: {}", organizationId, e.getClass().getSimpleName());
            }
        }
        return processed;
    }

    private int runOrganization(long organizationId) {
        service.cleanUp();
        schedule.queueDue();
        int processed = 0;
        for (long id : service.queued()) {
            Long user = service.startedBy(id).orElse(null);
            if (user == null) {
                service.run(id);
            } else {
                TenantContext.callAsUser(organizationId, user, () -> {
                    service.run(id);
                    return null;
                });
            }
            processed++;
        }
        return processed;
    }
}
