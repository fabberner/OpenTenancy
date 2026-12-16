package org.opentenancy.installation;

import java.nio.file.Path;
import java.time.Duration;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Settings of the backup status (requirement 083, decision 253). Monitoring is on when a status file is configured:
 * the self-hosting package sets {@code APP_BACKUP_STATUS_FILE}; the development stack has none and shows "no
 * backup in the development environment".
 */
@Component
class BackupSettings {

    private final String statusFile;
    private final Thresholds thresholds;

    /** When a problem is raised (Q16); configurable for tests and special installations. */
    record Thresholds(Duration archiveLag, Duration fullBackupAge, Duration restoreTestAge, int diskYellowPercent,
            int diskRedPercent, Duration statusAge, Duration documentsAge, Duration reminder) {

        static Thresholds defaults() {
            return new Thresholds(Duration.ofMinutes(15), Duration.ofDays(8), Duration.ofDays(36), 85, 95,
                    Duration.ofMinutes(30), Duration.ofHours(1), Duration.ofHours(24));
        }
    }

    @SuppressWarnings("java:S107") // One setting per threshold.
    BackupSettings(@Value("${app.backup.status-file:}") String statusFile,
            @Value("${app.backup.archive-lag:PT15M}") Duration archiveLag,
            @Value("${app.backup.full-backup-age:P8D}") Duration fullBackupAge,
            @Value("${app.backup.restore-test-age:P36D}") Duration restoreTestAge,
            @Value("${app.backup.disk-yellow-percent:85}") int diskYellowPercent,
            @Value("${app.backup.disk-red-percent:95}") int diskRedPercent,
            @Value("${app.backup.status-age:PT30M}") Duration statusAge,
            @Value("${app.backup.documents-age:PT1H}") Duration documentsAge,
            @Value("${app.backup.reminder:PT24H}") Duration reminder) {
        this.statusFile = statusFile.strip();
        this.thresholds = new Thresholds(archiveLag, fullBackupAge, restoreTestAge, diskYellowPercent, diskRedPercent,
                statusAge, documentsAge, reminder);
    }

    /** Monitoring runs in a self-hosted installation, i.e. with a status file. */
    boolean enabled() {
        return !statusFile.isEmpty();
    }

    Path statusFile() {
        return Path.of(statusFile.isEmpty() ? "/backup-status/status.json" : statusFile);
    }

    Thresholds thresholds() {
        return thresholds;
    }
}
