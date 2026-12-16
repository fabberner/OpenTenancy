package org.opentenancy.installation;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.opentenancy.installation.BackupProblem.Found;
import org.opentenancy.installation.BackupProblem.Level;
import org.opentenancy.installation.InstallationAlertRepository.Alert;
import org.opentenancy.shared.api.ApiPaths;
import org.opentenancy.shared.security.Permissions;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.info.BuildProperties;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The backup and system status of the installation for administrators (requirement 083): the cards of Settings ›
 * Backup and the open problems. Read only; the target is named by its type, never with credentials or paths.
 */
@RestController
@RequestMapping(ApiPaths.BASE + "/system/backup-status")
@Tag(name = "System")
class BackupStatusController {

    private static final ZoneId BERLIN = ZoneId.of("Europe/Berlin");

    private final BackupSettings settings;
    private final BackupStatusReader reader;
    private final BackupMonitor monitor;
    private final InstallationAlertRepository alerts;
    private final Clock clock;
    private final String version;

    BackupStatusController(BackupSettings settings, BackupStatusReader reader, BackupMonitor monitor,
            InstallationAlertRepository alerts, Clock clock, ObjectProvider<BuildProperties> build) {
        this.settings = settings;
        this.reader = reader;
        this.monitor = monitor;
        this.alerts = alerts;
        this.clock = clock;
        this.version = Optional.ofNullable(build.getIfAvailable()).map(BuildProperties::getVersion).orElse("unknown");
    }

    record BackupInfo(Instant at, Long sizeBytes, Long durationSeconds,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "False when a later attempt failed")
            boolean ok) {
    }

    record CheckInfo(@Schema(requiredMode = RequiredMode.REQUIRED) String name,
            @Schema(requiredMode = RequiredMode.REQUIRED) boolean ok) {
    }

    record RestoreTestInfo(Instant at, @Schema(requiredMode = RequiredMode.REQUIRED) boolean ok,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<CheckInfo> checks) {
    }

    record DocumentsInfo(Instant lastCopyAt, Long files, @Schema(requiredMode = RequiredMode.REQUIRED) boolean ok) {
    }

    record DiskInfo(Long totalBytes, Long freeBytes, Integer usedPercent) {
    }

    record ProblemInfo(@Schema(requiredMode = RequiredMode.REQUIRED) BackupProblem code,
            @Schema(requiredMode = RequiredMode.REQUIRED) Level level,
            @Schema(description = "Start of the problem; empty until the monitor recorded it") Instant since) {
    }

    record BackupStatusResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED,
                    description = "False in the development environment: there is no backup")
            boolean monitored,
            @Schema(requiredMode = RequiredMode.REQUIRED) Level level,
            @Schema(requiredMode = RequiredMode.REQUIRED) String version,
            Instant statusUpdatedAt,
            @Schema(description = "s3, sftp, share or none") String target,
            Integer retentionFull,
            @Schema(description = "The oldest point in time a restore can reach") Instant oldestRestorePoint,
            BackupInfo fullBackup,
            BackupInfo diffBackup,
            @Schema(description = "The last change that reached the backup target") Instant walArchivedAt,
            RestoreTestInfo restoreTest,
            @Schema(description = "The next scheduled restore test (the first Sunday of a month)")
            LocalDate nextRestoreTest,
            DocumentsInfo documents,
            DiskInfo disk,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Most severe first") List<ProblemInfo> problems) {
    }

    @GetMapping
    @PreAuthorize(Permissions.INSTALLATION_STATUS_READ)
    @Transactional(readOnly = true)
    @Operation(operationId = "getBackupStatus", summary = "The backup status of the installation and its problems")
    BackupStatusResponse get() {
        if (!settings.enabled()) {
            return new BackupStatusResponse(false, Level.GREEN, version, null, null, null, null, null, null, null,
                    null, null, null, null, List.of());
        }
        BackupSnapshot snapshot = reader.read();
        List<Found> found = monitor.problems(snapshot);
        Map<BackupProblem, Instant> since = alerts.open().stream()
                .collect(Collectors.toMap(Alert::problem, Alert::since, (a, b) -> a));
        List<ProblemInfo> problems = found.stream()
                .map(f -> new ProblemInfo(f.problem(), f.level(), since.get(f.problem()))).toList();
        BackupStatus status = snapshot.status();
        LocalDate today = LocalDate.now(clock.withZone(BERLIN));
        LocalDate nextTest = nextRestoreTest(today);
        if (status == null) {
            return new BackupStatusResponse(true, BackupProblems.level(found), version, null, null, null, null, null,
                    null, snapshot.lastArchivedAt(), null, nextTest, null, null, problems);
        }
        Function<BackupStatus.Backup, BackupInfo> backup = b -> b == null ? null
                : new BackupInfo(b.at(), b.sizeBytes(), b.durationSeconds(), !"failed".equals(b.result()));
        BackupStatus.RestoreTest test = status.restoreTest();
        BackupStatus.Documents documents = status.documents();
        BackupStatus.Disk disk = status.disk();
        return new BackupStatusResponse(true, BackupProblems.level(found), version, status.updatedAt(),
                status.target(), status.retentionFull(), status.oldestRestorePoint(),
                backup.apply(status.fullBackup()), backup.apply(status.diffBackup()),
                latest(status.lastArchivedAt(), snapshot.lastArchivedAt()),
                test == null ? null : new RestoreTestInfo(test.at(), "ok".equals(test.result()),
                        test.checks().stream().map(c -> new CheckInfo(c.name(), "ok".equals(c.result()))).toList()),
                nextTest,
                documents == null ? null : new DocumentsInfo(documents.at(), documents.files(),
                        "ok".equals(documents.result())),
                disk == null ? null : new DiskInfo(disk.totalBytes(), disk.freeBytes(), disk.usedPercent()),
                problems);
    }

    /**
     * The restore test runs on the first Sunday of a month at 04:00 (phase 14, Q13; requirement 223): the first Sunday
     * of this month if it is still ahead, otherwise that of the next month. On the day itself the next one is shown.
     */
    static LocalDate nextRestoreTest(LocalDate today) {
        LocalDate thisMonth = today.with(TemporalAdjusters.firstInMonth(DayOfWeek.SUNDAY));
        return thisMonth.isAfter(today) ? thisMonth
                : today.plusMonths(1).with(TemporalAdjusters.firstInMonth(DayOfWeek.SUNDAY));
    }

    private static Instant latest(Instant a, Instant b) {
        if (a == null) {
            return b;
        }
        return b == null || a.isAfter(b) ? a : b;
    }
}
