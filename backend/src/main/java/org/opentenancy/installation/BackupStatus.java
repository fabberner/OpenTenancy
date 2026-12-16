package org.opentenancy.installation;

import java.time.Instant;
import java.util.List;

/**
 * The status file of the backup service ({@code /backup-status/status.json}, requirement 082, format 1): only
 * counts, sizes, times and results, no credentials, paths or personal data. Every member may be missing.
 */
record BackupStatus(int format, Instant updatedAt, String target, Integer retentionFull, Backup fullBackup,
        Backup diffBackup, Instant oldestRestorePoint, Instant lastArchivedAt, String repository,
        RestoreTest restoreTest, Documents documents, Disk disk) {

    /** The newest successful backup of a type; {@code result} is "failed" when a later attempt failed. */
    record Backup(Instant at, Long sizeBytes, Long durationSeconds, String result) {
    }

    record RestoreTest(Instant at, String result, List<Check> checks) {
    }

    record Check(String name, String result) {
    }

    record Documents(Instant at, Instant lastSuccessAt, Long files, String result) {

        /** The last copy that worked, also from files written before {@code lastSuccessAt} existed. */
        Instant lastSuccess() {
            if (lastSuccessAt != null) {
                return lastSuccessAt;
            }
            return "ok".equals(result) ? at : null;
        }
    }

    record Disk(Long totalBytes, Long freeBytes, Long dataBytes) {

        /** Used share of the data disk in percent, or null without sizes. */
        Integer usedPercent() {
            if (totalBytes == null || freeBytes == null || totalBytes <= 0) {
                return null;
            }
            return (int) Math.round(100.0 * (totalBytes - freeBytes) / totalBytes);
        }
    }
}
