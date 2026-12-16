package org.opentenancy.installation;

import org.opentenancy.shared.logging.LogContext;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Evaluates the backup problems every 5 minutes, once for the installation (requirement 083, ShedLock). */
@Component
class BackupMonitorJob {

    private final BackupMonitor monitor;

    BackupMonitorJob(BackupMonitor monitor) {
        this.monitor = monitor;
    }

    @Scheduled(cron = "${app.backup.cron:0 */5 * * * *}")
    @SchedulerLock(name = "backup-monitor")
    void scheduled() {
        LogContext.job("backup-monitor", monitor::check);
    }
}
