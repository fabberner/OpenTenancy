package org.opentenancy.transfer;

import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Pattern;

import org.opentenancy.notifications.NotificationKind;
import org.opentenancy.notifications.NotificationService;
import org.opentenancy.organization.OrganizationNames;
import org.opentenancy.organization.StaffDirectory;
import org.opentenancy.shared.api.ConcurrentModificationException;
import org.opentenancy.shared.api.ConflictException;
import org.opentenancy.shared.api.FieldValidationException;
import org.opentenancy.shared.api.ProblemCodes;
import org.opentenancy.shared.crypto.SecretBox;
import org.opentenancy.shared.crypto.SecretUnreadableException;
import org.opentenancy.shared.jobs.OperatingProblem;
import org.opentenancy.shared.jobs.OperatingProblems;
import org.opentenancy.shared.security.Permission;
import org.opentenancy.shared.tenant.TenantContext;
import org.opentenancy.transfer.ExportFolder.State;
import org.opentenancy.transfer.ExportScheduleRepository.Schedule;
import org.opentenancy.transfer.ExportScheduleRepository.Settings;
import org.opentenancy.transfer.TransferRepository.Kind;
import org.opentenancy.transfer.TransferRepository.Status;
import org.opentenancy.transfer.TransferRepository.Transfer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The automatic export of the bound organization into the folder of the installation (requirement 206, ADR-063): its
 * settings, when it is due, and the export itself. Whether an export is due follows from the last one, so a time missed
 * while the application was off is made up for, and a failed export is tried again the next day.
 */
@Service
class ExportScheduleService {

    private static final Logger LOG = LoggerFactory.getLogger(ExportScheduleService.class);

    /** Problem of a run: the file could not be written, e.g. because the disk is full. */
    static final String WRITE_FAILED = "EXPORT_WRITE_FAILED";
    /** Problem of a run: the stored password cannot be read, because APP_SECRET_KEY changed. */
    static final String PASSWORD_UNREADABLE = "EXPORT_PASSWORD_UNREADABLE";

    /**
     * Printable ASCII without spaces: other characters are encoded differently by ZIP programs, and the password is
     * sent in a header when the export is imported.
     */
    private static final Pattern PASSWORD = Pattern.compile("[\\x21-\\x7E]{10,100}");
    private static final Settings DEFAULT = new Settings(false, ExportFrequency.WEEKLY, true, 4);

    /** The schedule for the settings page; {@code nextRun} is null while it is switched off. */
    record Overview(Settings settings, boolean passwordSet, boolean passwordPossible, State folder, String folderLabel,
            Instant nextRun, Integer version) {
    }

    private final ExportScheduleRepository schedules;
    private final TransferRepository transfers;
    private final TransferExporter exporter;
    private final ExportFolder folder;
    private final SecretBox secrets;
    private final OrganizationNames organizations;
    private final NotificationService notifications;
    private final StaffDirectory staff;
    private final OperatingProblems problems;
    private final TransactionTemplate transaction;
    private final Clock clock;

    @SuppressWarnings("java:S107") // The collaborators of the export.
    ExportScheduleService(ExportScheduleRepository schedules, TransferRepository transfers, TransferExporter exporter,
            ExportFolder folder, SecretBox secrets, OrganizationNames organizations, NotificationService notifications,
            StaffDirectory staff, OperatingProblems problems, TransactionTemplate transaction, Clock clock) {
        this.schedules = schedules;
        this.transfers = transfers;
        this.exporter = exporter;
        this.folder = folder;
        this.secrets = secrets;
        this.organizations = organizations;
        this.notifications = notifications;
        this.staff = staff;
        this.problems = problems;
        this.transaction = transaction;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    Overview overview() {
        Optional<Schedule> schedule = schedules.find();
        Settings settings = schedule.map(Schedule::settings).orElse(DEFAULT);
        return new Overview(settings, schedule.map(Schedule::passwordSecret).isPresent(), secrets.available(),
                folder.state(), folder.label(),
                settings.enabled() ? effective(settings, transfers.lastAutomatic()).next(clock.instant()) : null,
                schedule.map(Schedule::version).orElse(null));
    }

    /**
     * Saves the settings; an empty password keeps the stored one unless it is removed. Switching on needs a folder that
     * can be written to and starts the first export right away, so a mistake shows immediately.
     */
    @Transactional
    Overview save(long userId, Integer version, Settings settings, String password, boolean removePassword) {
        Optional<Schedule> existing = schedules.find();
        boolean switchedOn = settings.enabled() && existing.filter(s -> s.settings().enabled()).isEmpty();
        if (switchedOn) {
            requireFolder();
        }
        String secret = secret(existing, password, removePassword);
        boolean saved = existing.isEmpty() ? version == null && schedules.insert(settings, secret)
                : version != null && schedules.update(version, settings, secret);
        if (!saved) {
            throw new ConcurrentModificationException();
        }
        if (switchedOn) {
            queue(userId);
        } else if (!settings.enabled()) {
            problems.solve(OperatingProblem.EXPORT);
        }
        return overview();
    }

    /** Queues an export into the folder now; one that is waiting or running is returned instead. */
    @Transactional
    Transfer runNow(long userId) {
        requireFolder();
        return queue(userId);
    }

    /** Queues the export if it is due (called by the job). */
    void queueDue() {
        transaction.executeWithoutResult(_ -> schedules.find()
                .filter(s -> due(s, transfers.lastAutomatic(), clock.instant()))
                .ifPresent(_ -> transfers.insert(Kind.AUTOMATIC, null, null, Map.of())));
    }

    /** Whether a time of the schedule has passed since the last export and since the settings were saved. */
    static boolean due(Schedule schedule, Optional<Transfer> last, Instant now) {
        if (!schedule.settings().enabled()) {
            return false;
        }
        Instant time = effective(schedule.settings(), last).last(now);
        return time.isAfter(schedule.updatedAt()) && last.filter(t -> !t.createdAt().isBefore(time)).isEmpty();
    }

    /** Writes the export into the folder and deletes the ones that are too many. */
    void export(Transfer transfer) {
        String problem;
        try {
            problem = folder.state() == State.READY ? write(transfer) : ProblemCodes.EXPORT_FOLDER_UNAVAILABLE;
        } catch (IOException | UncheckedIOException e) {
            LOG.error("Automatic export {} could not be written: {}", transfer.id(), e.getClass().getSimpleName());
            problem = WRITE_FAILED;
        } catch (RuntimeException e) {
            // Only the class is logged: an export carries personal data.
            LOG.error("Automatic export {} failed: {}", transfer.id(), e.getClass().getSimpleName());
            problem = "OTHER";
        }
        if (problem != null) {
            failed(transfer, problem);
        }
    }

    /** Returns the problem, or null when the file was written. */
    private String write(Transfer transfer) throws IOException {
        Optional<Schedule> schedule = transaction.execute(_ -> schedules.find());
        Settings settings = schedule.map(Schedule::settings).orElse(DEFAULT);
        String password = null;
        if (schedule.map(Schedule::passwordSecret).isPresent()) {
            try {
                password = secrets.decrypt(schedule.get().passwordSecret());
            } catch (SecretUnreadableException _) {
                // Never without the password somebody asked for.
                return PASSWORD_UNREADABLE;
            }
        }
        Instant now = clock.instant();
        AtomicReference<Map<String, Integer>> counts = new AtomicReference<>();
        String usedPassword = password;
        String file = folder.write(now, out -> {
            if (usedPassword == null) {
                counts.set(content(out, now, settings));
            } else {
                EncryptedZip.write(out, usedPassword, inner -> counts.set(content(inner, now, settings)));
            }
        });
        long size = folder.size(file);
        transaction.executeWithoutResult(_ -> {
            transfers.written(transfer.id(), file, size, counts.get(), clock.instant());
            problems.solve(OperatingProblem.EXPORT);
        });
        prune(settings.keep());
        return null;
    }

    private Map<String, Integer> content(OutputStream out, Instant at, Settings settings) {
        return transaction.execute(_ -> exporter.write(out,
                organizations.name(TenantContext.currentTenant().orElseThrow()), at, settings.includeDocuments()));
    }

    /** Deletes the oldest files; only files this organization wrote are known here (decision 584). */
    private void prune(int keep) {
        for (Transfer old : transaction.execute(_ -> transfers.automaticFiles()).stream().skip(keep).toList()) {
            if (folder.delete(old.fileName())) {
                transaction.executeWithoutResult(_ -> transfers.forgetFileName(old.id()));
            }
        }
    }

    /**
     * Administrators are notified of a failed run of the schedule, otherwise the one who started it; the overview shows
     * the problem until an export works (requirement 210).
     */
    void failed(Transfer transfer, String problem) {
        // Without acting user: otherwise the one who started it would not be told.
        TenantContext.callWithTenant(TenantContext.currentTenant().orElseThrow(), () -> {
            transaction.executeWithoutResult(_ -> {
                transfers.failed(transfer.id(), problem, clock.instant());
                notifications.notify(NotificationKind.EXPORT_FAILED, transfer.id(), Map.of(),
                        transfer.startedBy() == null ? staff.activeWith(Permission.ORGANIZATION_ADMIN)
                                : List.of(transfer.startedBy()));
                problems.show(OperatingProblem.EXPORT);
            });
            return null;
        });
    }

    private Transfer queue(long userId) {
        Optional<Transfer> active = transfers.lastAutomatic()
                .filter(t -> t.status() == Status.QUEUED || t.status() == Status.RUNNING);
        return active.orElseGet(
                () -> transfers.find(transfers.insert(Kind.AUTOMATIC, userId, null, Map.of())).orElseThrow());
    }

    private void requireFolder() {
        if (folder.state() != State.READY) {
            throw new ConflictException(ProblemCodes.EXPORT_FOLDER_UNAVAILABLE,
                    "The folder of the automatic export is not available: " + folder.state());
        }
    }

    private String secret(Optional<Schedule> existing, String password, boolean remove) {
        if (password == null || password.isEmpty()) {
            return remove ? null : existing.map(Schedule::passwordSecret).orElse(null);
        }
        if (!PASSWORD.matcher(password).matches()) {
            throw new FieldValidationException("password", "ExportPassword");
        }
        if (!secrets.available()) {
            throw new ConflictException(ProblemCodes.EXPORT_NO_SECRET_KEY,
                    "The installation has no APP_SECRET_KEY; the password cannot be stored.");
        }
        return secrets.encrypt(password);
    }

    /** After a failure the export is tried every day until it works (decision 586). */
    private static ExportFrequency effective(Settings settings, Optional<Transfer> last) {
        return last.filter(t -> t.status() == Status.FAILED).isPresent() ? ExportFrequency.DAILY
                : settings.frequency();
    }
}
