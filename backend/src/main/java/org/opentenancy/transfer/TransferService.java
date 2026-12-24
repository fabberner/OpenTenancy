package org.opentenancy.transfer;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;
import java.util.zip.ZipException;
import java.util.zip.ZipFile;

import org.opentenancy.documents.DocumentFiles;
import org.opentenancy.notifications.NotificationKind;
import org.opentenancy.notifications.NotificationService;
import org.opentenancy.organization.OrganizationNames;
import org.opentenancy.shared.api.ConflictException;
import org.opentenancy.shared.api.ProblemCodes;
import org.opentenancy.shared.tenant.TenantContext;
import org.opentenancy.transfer.TransferImporter.Imported;
import org.opentenancy.transfer.TransferRepository.Kind;
import org.opentenancy.transfer.TransferRepository.Status;
import org.opentenancy.transfer.TransferRepository.Transfer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

/**
 * Full export and import of the bound organization (requirement 155, ADR-048): queueing, running (by
 * {@link TransferRunner}), downloading. Exports stay 24 hours (decision 409).
 */
@Service
class TransferService {

    private static final Logger LOG = LoggerFactory.getLogger(TransferService.class);
    static final Duration KEEP = Duration.ofHours(24);
    private static final String ZIP = "application/zip";
    /** A transfer interrupted by the end of the application starts once more, not endlessly (decision 594). */
    static final int MAX_ATTEMPTS = 2;
    static final String INTERRUPTED = "TRANSFER_INTERRUPTED";

    /** Key in the counts of an import: documents kept as download only (decision 545). */
    static final String DOWNLOAD_ONLY_COUNT = "document.downloadOnly";

    private final TransferRepository transfers;
    private final TransferExporter exporter;
    private final TransferImporter importer;
    private final DocumentFiles files;
    private final OrganizationNames organizations;
    private final ExportScheduleService schedule;
    private final NotificationService notifications;
    private final Clock clock;
    private final TransactionTemplate transaction;

    @SuppressWarnings("java:S107") // The collaborators of export and import.
    TransferService(TransferRepository transfers, TransferExporter exporter, TransferImporter importer,
            DocumentFiles files, OrganizationNames organizations, ExportScheduleService schedule,
            NotificationService notifications, Clock clock, PlatformTransactionManager transactions) {
        this.transfers = transfers;
        this.exporter = exporter;
        this.importer = importer;
        this.files = files;
        this.organizations = organizations;
        this.schedule = schedule;
        this.notifications = notifications;
        this.clock = clock;
        this.transaction = new TransactionTemplate(transactions);
    }

    @Transactional(readOnly = true)
    List<Transfer> list() {
        return transfers.list(10);
    }

    @Transactional(readOnly = true)
    boolean empty() {
        return importer.empty();
    }

    @Transactional
    Transfer requestExport(long userId) {
        return transfers.find(transfers.insert(Kind.EXPORT, userId, null, Map.of())).orElseThrow();
    }

    /**
     * Checks the uploaded export (password, format, empty organization), keeps it in the storage and queues the import;
     * returns the transfer with the counts of the file.
     */
    @Transactional
    Transfer requestImport(long userId, InputStream upload, String password) {
        if (!importer.empty()) {
            throw new ConflictException(ProblemCodes.TRANSFER_NOT_EMPTY,
                    "The organization has data already; an export can only be imported into an empty organization.");
        }
        Path uploaded = temporary();
        Path decrypted = temporary();
        try {
            try (OutputStream out = Files.newOutputStream(uploaded)) {
                upload.transferTo(out);
            }
            Path file = uploaded;
            if (EncryptedZip.matches(uploaded)) {
                decrypt(uploaded, password, decrypted);
                file = decrypted;
            }
            Map<String, Integer> counts;
            try (ZipFile zip = new ZipFile(file.toFile())) {
                counts = importer.preview(zip);
            } catch (ZipException _) {
                throw new ConflictException(ProblemCodes.TRANSFER_INVALID, "The file is not an OpenTenancy export.");
            }
            String key;
            try (InputStream in = Files.newInputStream(file)) {
                key = files.store(in, Files.size(file), ZIP);
            }
            return transfers.find(transfers.insert(Kind.IMPORT, userId, key, counts)).orElseThrow();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } finally {
            delete(uploaded);
            delete(decrypted);
        }
    }

    private static void decrypt(Path file, String password, Path target) throws IOException {
        try {
            if (password != null && !password.isEmpty() && EncryptedZip.decrypt(file, password, target)) {
                return;
            }
        } catch (net.lingala.zip4j.exception.ZipException _) {
            throw new ConflictException(ProblemCodes.TRANSFER_INVALID, "The file is not an OpenTenancy export.");
        }
        throw new ConflictException(ProblemCodes.TRANSFER_PASSWORD, "The password of the export is missing or wrong.");
    }

    /** The file of a finished, not expired export. */
    @Transactional(readOnly = true)
    InputStream download(long id) {
        Transfer transfer = transfers.find(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (transfer.kind() != Kind.EXPORT || transfer.status() != Status.DONE || transfer.storageKey() == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        return files.open(transfer.storageKey()).orElseThrow(() -> new ResponseStatusException(HttpStatus.GONE));
    }

    /**
     * Runs a queued transfer of the bound organization (called by the job as the user who started it; an automatic
     * export of the schedule has none).
     */
    void run(long id) {
        int attempt = transaction.execute(_ -> transfers.running(id));
        Transfer transfer = transaction.execute(_ -> transfers.find(id).orElseThrow());
        if (attempt > MAX_ATTEMPTS) {
            LOG.error("Transfer {} was interrupted {} times, giving up", id, MAX_ATTEMPTS);
            failed(transfer, INTERRUPTED);
            return;
        }
        try {
            switch (transfer.kind()) {
                case EXPORT -> export(transfer);
                case IMPORT -> load(transfer);
                case AUTOMATIC -> schedule.export(transfer);
            }
        } catch (ConflictException e) {
            failed(transfer, problemOf(e));
        } catch (RuntimeException e) {
            // Only the class is logged: an export carries personal data.
            LOG.error("Transfer {} failed: {}", id, e.getClass().getSimpleName());
            failed(transfer, "OTHER");
        }
    }

    /** Whoever started the transfer is told; the uploaded file of an import is not kept. */
    private void failed(Transfer transfer, String problem) {
        if (transfer.kind() == Kind.AUTOMATIC) {
            schedule.failed(transfer, problem);
            return;
        }
        // Without acting user: otherwise nobody would be told, because the job acts as the one who started it.
        TenantContext.callWithTenant(TenantContext.currentTenant().orElseThrow(), () -> {
            transaction.executeWithoutResult(_ -> {
                transfers.failed(transfer.id(), problem, clock.instant());
                notifications.notify(NotificationKind.TRANSFER_FAILED, transfer.id(), Map.of(),
                        Stream.ofNullable(transfer.startedBy()).toList());
            });
            return null;
        });
        if (transfer.kind() == Kind.IMPORT && transfer.storageKey() != null) {
            files.delete(transfer.storageKey());
        }
    }

    private void export(Transfer transfer) {
        Path file = temporary();
        try {
            Map<String, Integer> counts;
            try (OutputStream out = Files.newOutputStream(file)) {
                counts = transaction.execute(_ -> exporter.write(out,
                        organizations.name(TenantContext.currentTenant().orElseThrow()), clock.instant(), true));
            }
            long size = Files.size(file);
            String key;
            try (InputStream in = Files.newInputStream(file)) {
                key = files.store(in, size, ZIP);
            }
            Instant now = clock.instant();
            transaction.executeWithoutResult(_ -> transfers.done(transfer.id(), key, size, counts, now,
                    now.plus(KEEP)));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } finally {
            delete(file);
        }
    }

    private void load(Transfer transfer) {
        Path file = temporary();
        try {
            try (InputStream in = files.open(transfer.storageKey()).orElseThrow();
                    OutputStream out = Files.newOutputStream(file)) {
                in.transferTo(out);
            }
            Imported imported;
            try (ZipFile zip = new ZipFile(file.toFile())) {
                imported = transaction.execute(_ -> importer.load(zip));
            }
            Map<String, Integer> counts = new java.util.LinkedHashMap<>(imported.rows());
            imported.skipped().forEach((table, count) -> counts.put(table + ".skipped", count));
            if (imported.downloadOnly() > 0) {
                counts.put(DOWNLOAD_ONLY_COUNT, imported.downloadOnly());
            }
            transaction.executeWithoutResult(_ -> transfers.done(transfer.id(), null, null, counts,
                    clock.instant(), null));
            files.delete(transfer.storageKey());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } finally {
            delete(file);
        }
    }

    /** Deletes the files of expired exports; one that cannot be deleted is tried again and stops nothing. */
    void cleanUp() {
        for (Transfer transfer : transaction.execute(_ -> transfers.expired(clock.instant()))) {
            try {
                files.delete(transfer.storageKey());
                transaction.executeWithoutResult(_ -> transfers.forgetFile(transfer.id()));
            } catch (RuntimeException e) {
                LOG.warn("File of export {} not deleted: {}", transfer.id(), e.getClass().getSimpleName());
            }
        }
    }

    List<Long> organizationIds() {
        return transfers.organizationIds();
    }

    @Transactional(readOnly = true)
    Optional<Long> startedBy(long id) {
        return transfers.find(id).map(Transfer::startedBy);
    }

    List<Long> queued() {
        return transaction.execute(_ -> transfers.queued());
    }

    private static String problemOf(ConflictException e) {
        Object code = e.getBody().getProperties() == null ? null : e.getBody().getProperties().get("code");
        return code == null ? "OTHER" : code.toString();
    }

    private static Path temporary() {
        try {
            // Random name, readable by the own user only (rw------- on POSIX; the Windows temp folder is in the user
            // profile); deleted after the transfer.
            return Files.createTempFile("opentenancy-transfer-", ".zip"); // NOSONAR java:S5443
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static void delete(Path file) {
        try {
            Files.deleteIfExists(file);
        } catch (IOException e) {
            LOG.warn("Temporary transfer file not deleted: {}", e.getClass().getSimpleName());
        }
    }
}
