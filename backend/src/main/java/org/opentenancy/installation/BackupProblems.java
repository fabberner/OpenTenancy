package org.opentenancy.installation;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import org.opentenancy.installation.BackupProblem.Found;
import org.opentenancy.installation.BackupProblem.Level;
import org.opentenancy.installation.BackupSettings.Thresholds;
import org.opentenancy.installation.BackupStatus.Documents;

/**
 * The rules of requirement 083 (Q16): which problems a snapshot of the backups has at a moment. Pure: the time, the
 * start of the application and the thresholds are given.
 */
final class BackupProblems {

    private BackupProblems() {
    }

    /**
     * @param runningSince start of the application: a status file that is missing right after a start is not a
     *                     problem yet (the backup service writes it within minutes)
     */
    static List<Found> evaluate(BackupSnapshot snapshot, Instant now, Instant runningSince, Thresholds limits) {
        List<Found> found = new ArrayList<>();
        BackupStatus status = snapshot.status();
        if (status == null) {
            boolean missing = snapshot.fileProblem() == BackupSnapshot.FileProblem.MISSING;
            if (!missing || olderThan(runningSince, now, limits.statusAge())) {
                found.add(new Found(BackupProblem.STATUS_STALE, Level.RED));
            }
            archive(snapshot, now, runningSince, limits, found);
            return sorted(found);
        }
        if (status.updatedAt() == null || olderThan(status.updatedAt(), now, limits.statusAge())) {
            found.add(new Found(BackupProblem.STATUS_STALE, Level.RED));
        }
        disk(status, limits, found);
        if ("none".equals(status.target())) {
            found.add(new Found(BackupProblem.NO_TARGET, Level.RED));
            return sorted(found);
        }
        archive(snapshot, now, runningSince, limits, found);
        if (status.fullBackup() == null || status.fullBackup().at() == null
                || olderThan(status.fullBackup().at(), now, limits.fullBackupAge())) {
            found.add(new Found(BackupProblem.NO_FULL_BACKUP, Level.RED));
        }
        restoreTest(status, now, limits, found);
        documents(status, now, limits, found);
        return sorted(found);
    }

    /** The highest level of the problems, GREEN without any. */
    static Level level(List<Found> found) {
        return found.stream().map(Found::level).max(Comparator.naturalOrder()).orElse(Level.GREEN);
    }

    /**
     * WAL archiving is behind when it fails now (the last failure is newer than the last success) and the last
     * success is older than the threshold. An installation without changes archives nothing and is not behind.
     */
    private static void archive(BackupSnapshot snapshot, Instant now, Instant runningSince, Thresholds limits,
            List<Found> found) {
        Instant failed = snapshot.lastFailedAt();
        Instant archived = snapshot.lastArchivedAt();
        if (failed == null || (archived != null && !failed.isAfter(archived))) {
            return;
        }
        Instant since = archived != null ? archived : runningSince;
        if (olderThan(since, now, limits.archiveLag())) {
            found.add(new Found(BackupProblem.ARCHIVE_LAG, Level.RED));
        }
    }

    private static void restoreTest(BackupStatus status, Instant now, Thresholds limits, List<Found> found) {
        BackupStatus.RestoreTest test = status.restoreTest();
        if (test != null && "failed".equals(test.result())) {
            found.add(new Found(BackupProblem.RESTORE_TEST_FAILED, Level.RED));
            return;
        }
        // A new installation has its first restore test on the next first Sunday of a month.
        Instant last = test != null ? test.at() : status.oldestRestorePoint();
        if (last != null && olderThan(last, now, limits.restoreTestAge())) {
            found.add(new Found(BackupProblem.RESTORE_TEST_MISSING, Level.YELLOW));
        }
    }

    private static void disk(BackupStatus status, Thresholds limits, List<Found> found) {
        Integer used = status.disk() == null ? null : status.disk().usedPercent();
        if (used == null) {
            return;
        }
        if (used > limits.diskRedPercent()) {
            found.add(new Found(BackupProblem.DISK_LOW, Level.RED));
        } else if (used > limits.diskYellowPercent()) {
            found.add(new Found(BackupProblem.DISK_LOW, Level.YELLOW));
        }
    }

    private static void documents(BackupStatus status, Instant now, Thresholds limits, List<Found> found) {
        Documents documents = status.documents();
        Instant last = documents == null ? status.oldestRestorePoint() : documents.lastSuccess();
        if (documents != null && last == null && documents.at() != null) {
            // Copies ran, but none worked yet.
            last = status.oldestRestorePoint();
        }
        if (last != null && olderThan(last, now, limits.documentsAge())) {
            found.add(new Found(BackupProblem.DOCUMENTS_LAG, Level.YELLOW));
        }
    }

    private static boolean olderThan(Instant time, Instant now, Duration limit) {
        return Duration.between(time, now).compareTo(limit) > 0;
    }

    private static List<Found> sorted(List<Found> found) {
        found.sort(Comparator.comparing(Found::level).reversed()
                .thenComparing(f -> f.problem().ordinal()));
        return found;
    }
}
