package org.opentenancy.audit;

import org.opentenancy.shared.logging.LogContext;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.jooq.DSLContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Prepares the partitions of the audit log for the coming months and drops those older than ten years (decision 86),
 * every night and at start. The database function does both; it is not tenant-specific.
 */
@Component
class AuditJob {

    private static final Logger LOG = LoggerFactory.getLogger(AuditJob.class);

    private final DSLContext dsl;

    AuditJob(DSLContext dsl) {
        this.dsl = dsl;
    }

    @Scheduled(cron = "${app.audit.cron:0 30 2 * * *}", zone = "Europe/Berlin")
    @SchedulerLock(name = "audit-maintenance")
    void scheduled() {
        LogContext.job("audit-maintenance", this::run);
    }

    @EventListener(ApplicationReadyEvent.class)
    void onStart() {
        run();
    }

    void run() {
        try {
            dsl.execute("SELECT audit_maintain()");
        } catch (RuntimeException e) {
            LOG.warn("Maintaining the audit log partitions failed: {}", e.getClass().getSimpleName());
        }
    }
}
