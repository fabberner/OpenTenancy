package org.opentenancy.installation;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.time.Instant;
import java.util.List;

import org.opentenancy.installation.BackupProblem.Found;
import org.opentenancy.installation.BackupProblem.Level;
import org.opentenancy.installation.BackupSettings.Thresholds;
import org.opentenancy.installation.BackupStatus.Backup;
import org.opentenancy.installation.BackupStatus.Disk;
import org.opentenancy.installation.BackupStatus.Documents;
import org.opentenancy.installation.BackupStatus.RestoreTest;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/**
 * The thresholds of requirement 083 (Q16) at their edges, with times given by hand: the snapshot is the healthy
 * sample file of 03.12.2026 14:55 (CET, 13:55 UTC); each test changes one fact.
 */
class BackupProblemsTest {

    private static final Instant NOW = Instant.parse("2026-12-03T14:00:00Z");
    private static final Instant STARTED = Instant.parse("2026-12-01T08:00:00Z");
    private static final Thresholds LIMITS = Thresholds.defaults();

    @Test
    void theHealthySampleIsGreen() throws IOException {
        List<Found> found = evaluate(healthy(), null, null);
        assertThat(found).isEmpty();
        assertThat(BackupProblems.level(found)).isEqualTo(Level.GREEN);
    }

    @Test
    void archiveLagNeedsAFailureAndMoreThanFifteenMinutes() throws IOException {
        BackupStatus status = healthy();
        // Last success 13:45:01, failing since: 14:59 minutes at 14:00 → no problem yet.
        assertThat(evaluate(status, Instant.parse("2026-12-03T13:45:01Z"), Instant.parse("2026-12-03T13:59:30Z")))
                .isEmpty();
        // Last success 13:44:59: 15:01 minutes → ARCHIVE_LAG, red.
        assertThat(evaluate(status, Instant.parse("2026-12-03T13:44:59Z"), Instant.parse("2026-12-03T13:59:30Z")))
                .containsExactly(new Found(BackupProblem.ARCHIVE_LAG, Level.RED));
        // An idle installation: nothing archived for an hour, but no failure either.
        assertThat(evaluate(status, Instant.parse("2026-12-03T13:00:00Z"), Instant.parse("2026-12-03T12:00:00Z")))
                .isEmpty();
    }

    @Test
    void noFullBackupAfterEightDays() throws IOException {
        BackupStatus status = healthy();
        // 25.11. 13:59 → 8 days and 1 minute before now.
        assertThat(evaluate(with(status, new Backup(Instant.parse("2026-11-25T13:59:00Z"), 1L, 1L, "ok")), null,
                null)).containsExactly(new Found(BackupProblem.NO_FULL_BACKUP, Level.RED));
        assertThat(evaluate(with(status, new Backup(Instant.parse("2026-11-25T14:01:00Z"), 1L, 1L, "failed")), null,
                null)).isEmpty();
        assertThat(evaluate(with(status, (Backup) null), null, null))
                .containsExactly(new Found(BackupProblem.NO_FULL_BACKUP, Level.RED));
    }

    @Test
    void restoreTestFailedOrMissing() throws IOException {
        BackupStatus status = healthy();
        assertThat(evaluate(with(status, new RestoreTest(Instant.parse("2026-12-01T03:10:00Z"), "failed", List.of())),
                null, null)).containsExactly(new Found(BackupProblem.RESTORE_TEST_FAILED, Level.RED));
        // First Sundays are 28 or 35 days apart (requirement 223, decision 646): 28.10. 15:00 is 35 days and 23 hours
        // before now – no problem yet; 28.10. 13:59 is 36 days and 1 minute before now.
        assertThat(evaluate(with(status, new RestoreTest(Instant.parse("2026-10-28T15:00:00Z"), "ok", List.of())),
                null, null)).isEmpty();
        assertThat(evaluate(with(status, new RestoreTest(Instant.parse("2026-10-28T13:59:00Z"), "ok", List.of())),
                null, null)).containsExactly(new Found(BackupProblem.RESTORE_TEST_MISSING, Level.YELLOW));
        // A new installation without a test: the oldest restore point counts.
        BackupStatus young = new BackupStatus(1, status.updatedAt(), "s3", 4, status.fullBackup(), null,
                Instant.parse("2026-11-20T00:00:00Z"), null, "ok", null, status.documents(), status.disk());
        assertThat(evaluate(young, null, null)).isEmpty();
    }

    @Test
    void diskYellowAboveEightyFiveAndRedAboveNinetyFivePercent() throws IOException {
        BackupStatus status = healthy();
        assertThat(evaluate(with(status, new Disk(100L, 15L, 1L)), null, null)).isEmpty();
        assertThat(evaluate(with(status, new Disk(100L, 14L, 1L)), null, null))
                .containsExactly(new Found(BackupProblem.DISK_LOW, Level.YELLOW));
        assertThat(evaluate(with(status, new Disk(100L, 4L, 1L)), null, null))
                .containsExactly(new Found(BackupProblem.DISK_LOW, Level.RED));
    }

    @Test
    void documentsLagAfterOneHourWithoutASuccessfulCopy() throws IOException {
        BackupStatus status = healthy();
        assertThat(evaluate(with(status, new Documents(NOW, Instant.parse("2026-12-03T13:00:01Z"), 3L, "failed")),
                null, null)).isEmpty();
        assertThat(evaluate(with(status, new Documents(NOW, Instant.parse("2026-12-03T12:59:00Z"), 3L, "failed")),
                null, null)).containsExactly(new Found(BackupProblem.DOCUMENTS_LAG, Level.YELLOW));
    }

    @Test
    void aStaleOrMissingStatusFile() throws IOException {
        BackupStatus status = healthy();
        BackupStatus stale = new BackupStatus(1, Instant.parse("2026-12-03T13:29:00Z"), "s3", 4, status.fullBackup(),
                status.diffBackup(), status.oldestRestorePoint(), null, "ok", status.restoreTest(),
                status.documents(), status.disk());
        assertThat(evaluate(stale, null, null)).containsExactly(new Found(BackupProblem.STATUS_STALE, Level.RED));
        // Missing right after the start: not yet; 30 minutes after the start: red.
        BackupSnapshot missing = new BackupSnapshot(null, BackupSnapshot.FileProblem.MISSING, null, null);
        assertThat(BackupProblems.evaluate(missing, NOW, Instant.parse("2026-12-03T13:40:00Z"), LIMITS)).isEmpty();
        assertThat(BackupProblems.evaluate(missing, NOW, Instant.parse("2026-12-03T13:29:00Z"), LIMITS))
                .containsExactly(new Found(BackupProblem.STATUS_STALE, Level.RED));
        // A newer format is not interpreted and is stale at once.
        BackupSnapshot newer = new BackupSnapshot(null, BackupSnapshot.FileProblem.UNKNOWN_FORMAT, null, null);
        assertThat(BackupProblems.evaluate(newer, NOW, NOW, LIMITS))
                .containsExactly(new Found(BackupProblem.STATUS_STALE, Level.RED));
    }

    @Test
    void withoutTargetOnlyTheTargetAndTheDiskCount() {
        BackupStatus none = new BackupStatus(1, Instant.parse("2026-12-03T13:55:00Z"), "none", 4, null, null, null,
                null, null, null, null, new Disk(100L, 10L, 1L));
        assertThat(evaluate(none, null, null)).containsExactly(new Found(BackupProblem.NO_TARGET, Level.RED),
                new Found(BackupProblem.DISK_LOW, Level.YELLOW));
    }

    private static List<Found> evaluate(BackupStatus status, Instant archived, Instant failed) {
        return BackupProblems.evaluate(new BackupSnapshot(status, null, archived, failed), NOW, STARTED, LIMITS);
    }

    static BackupStatus healthy() throws IOException {
        try (var in = BackupProblemsTest.class.getResourceAsStream("/backup-status/healthy.json")) {
            return BackupStatusReader.parse(JsonMapper.builder().build().readTree(in));
        }
    }

    private static BackupStatus with(BackupStatus s, Backup full) {
        return new BackupStatus(s.format(), s.updatedAt(), s.target(), s.retentionFull(), full, s.diffBackup(),
                s.oldestRestorePoint(), s.lastArchivedAt(), s.repository(), s.restoreTest(), s.documents(), s.disk());
    }

    private static BackupStatus with(BackupStatus s, RestoreTest test) {
        return new BackupStatus(s.format(), s.updatedAt(), s.target(), s.retentionFull(), s.fullBackup(),
                s.diffBackup(), s.oldestRestorePoint(), s.lastArchivedAt(), s.repository(), test, s.documents(),
                s.disk());
    }

    private static BackupStatus with(BackupStatus s, Disk disk) {
        return new BackupStatus(s.format(), s.updatedAt(), s.target(), s.retentionFull(), s.fullBackup(),
                s.diffBackup(), s.oldestRestorePoint(), s.lastArchivedAt(), s.repository(), s.restoreTest(),
                s.documents(), disk);
    }

    private static BackupStatus with(BackupStatus s, Documents documents) {
        return new BackupStatus(s.format(), s.updatedAt(), s.target(), s.retentionFull(), s.fullBackup(),
                s.diffBackup(), s.oldestRestorePoint(), s.lastArchivedAt(), s.repository(), s.restoreTest(),
                documents, s.disk());
    }
}
