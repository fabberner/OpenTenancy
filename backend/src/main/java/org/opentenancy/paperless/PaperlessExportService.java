package org.opentenancy.paperless;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.opentenancy.documents.DocumentArchive;
import org.opentenancy.documents.DocumentArchive.Attachment;
import org.opentenancy.paperless.PaperlessClient.Endpoint;
import org.opentenancy.paperless.PaperlessClient.Task;
import org.opentenancy.paperless.PaperlessConnectionRepository.Connection;
import org.opentenancy.paperless.PaperlessExportRepository.Candidate;
import org.opentenancy.paperless.PaperlessExportRepository.Filter;
import org.opentenancy.paperless.PaperlessExportRepository.Item;
import org.opentenancy.paperless.PaperlessExportRepository.ItemStatus;
import org.opentenancy.paperless.PaperlessExportRepository.Metadata;
import org.opentenancy.paperless.PaperlessExportRepository.Progress;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.JsonNode;

/**
 * Sends documents from OpenTenancy to Paperless-ngx (requirement 169, decisions 449–452): an export is created with
 * one item per document (skipped ones with their reason); a job uploads the open items one at a time, waits for
 * Paperless to consume them and records the Paperless ID on the document. Nothing but IDs and problem codes is logged.
 */
@Service
class PaperlessExportService {

    /** Tag every exported document carries in Paperless (decision 450). */
    static final String EXPORT_TAG = "opentenancy-export";
    /** Attempts per document before it is FAILED. */
    static final int MAX_ATTEMPTS = 3;
    /** Paperless consumes a file in seconds; after this the task is taken as lost. */
    static final Duration TASK_TIMEOUT = Duration.ofMinutes(10);
    /** Exports that finished this long ago still show in the banner of the document list. */
    static final Duration SHOW_FINISHED = Duration.ofMinutes(10);
    /** Categories whose documents hold personal data of tenants (decision 452): a warning, not a block. */
    static final Set<String> PERSONAL_CATEGORIES = Set.of("CONTRACT", "PROOF", "HOUSING_ENTITLEMENT", "PROTOCOL",
            "CORRESPONDENCE");

    private static final Logger LOG = LoggerFactory.getLogger(PaperlessExportService.class);
    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Europe/Berlin");

    /** Why a document is not sent. */
    enum SkipReason {
        /** Filed from Paperless or sent before: it is there already (decision 451). */
        IN_PAPERLESS,
        /** A picture of the gallery (decision 451). */
        PICTURE,
        /** An attachment of a portal request; it belongs to the request. */
        REQUEST_ATTACHMENT,
        /** Waiting in another export. */
        QUEUED
    }

    /** What an export would send: counts for the confirmation dialog. */
    record Preview(int total, int toSend, int personalData, Map<SkipReason, Integer> skipped) {
    }

    private final PaperlessConnectionService connections;
    private final PaperlessClient client;
    private final PaperlessExportRepository exports;
    private final DocumentArchive archive;
    private final TransactionTemplate transactions;
    private final Clock clock;

    PaperlessExportService(PaperlessConnectionService connections, PaperlessClient client,
            PaperlessExportRepository exports, DocumentArchive archive, TransactionTemplate transactions,
            Clock clock) {
        this.connections = connections;
        this.client = client;
        this.exports = exports;
        this.archive = archive;
        this.transactions = transactions;
        this.clock = clock;
    }

    Preview preview(List<Long> documentIds) {
        connections.require();
        return summary(exports.candidates(documentIds));
    }

    /** The documents that do not belong to a contact (for users without personal data, decision 71). */
    List<Long> withoutContactDocuments(List<Long> documentIds) {
        return exports.candidates(documentIds).stream().filter(c -> c.contactId() == null)
                .map(Candidate::documentId).toList();
    }

    Preview preview(Filter filter) {
        connections.require();
        return summary(exports.candidates(filter));
    }

    /** Creates the export of these documents; returns its ID. */
    long create(List<Long> documentIds) {
        connections.require();
        List<Candidate> candidates = exports.candidates(documentIds);
        if (candidates.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        return create(false, candidates);
    }

    /** Creates a bulk export (administrators, decision 449); returns its ID. */
    long create(Filter filter) {
        connections.require();
        return create(true, exports.candidates(filter));
    }

    private long create(boolean bulk, List<Candidate> candidates) {
        return transactions.execute(_ -> {
            long id = exports.createExport(bulk, candidates.size());
            for (Candidate candidate : candidates) {
                Optional<SkipReason> skip = skipReason(candidate);
                exports.addItem(id, candidate.documentId(), skip.isPresent() ? ItemStatus.SKIPPED : ItemStatus.OPEN,
                        skip.map(Enum::name).orElse(null));
            }
            exports.finishDone(clock.instant());
            return id;
        });
    }

    Progress progress(long exportId) {
        return exports.progress(exportId).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    Optional<Progress> current() {
        return exports.current(clock.instant().minus(SHOW_FINISHED)).flatMap(exports::progress);
    }

    List<PaperlessExportRepository.Failure> failures(long exportId) {
        progress(exportId);
        return exports.failures(exportId);
    }

    void retry(long exportId) {
        progress(exportId);
        exports.retry(exportId);
    }

    private static Preview summary(List<Candidate> candidates) {
        Map<SkipReason, Integer> skipped = new LinkedHashMap<>();
        int personal = 0;
        for (Candidate candidate : candidates) {
            Optional<SkipReason> skip = skipReason(candidate);
            if (skip.isPresent()) {
                skipped.merge(skip.get(), 1, Integer::sum);
            } else if (personalData(candidate)) {
                personal++;
            }
        }
        int skippedTotal = skipped.values().stream().mapToInt(Integer::intValue).sum();
        return new Preview(candidates.size(), candidates.size() - skippedTotal, personal, skipped);
    }

    static Optional<SkipReason> skipReason(Candidate candidate) {
        if (candidate.paperlessDocumentId() != null) {
            return Optional.of(SkipReason.IN_PAPERLESS);
        }
        if ("PICTURE".equals(candidate.category())) {
            return Optional.of(SkipReason.PICTURE);
        }
        if (candidate.portalRequestId() != null) {
            return Optional.of(SkipReason.REQUEST_ATTACHMENT);
        }
        return candidate.queued() ? Optional.of(SkipReason.QUEUED) : Optional.empty();
    }

    /** Personal data of tenants (decision 452): the categories above and every document of a contact. */
    static boolean personalData(Candidate candidate) {
        return PERSONAL_CATEGORIES.contains(candidate.category()) || candidate.contactId() != null;
    }

    // --- Sending (job) -------------------------------------------------------------------------------------------

    /**
     * Sends the open items of the bound organization one at a time until {@code until}: first the items Paperless is
     * consuming are checked, then the next one is uploaded. Returns the number of documents sent. Stops on a
     * connection problem; the items wait for the next run.
     */
    int send(Instant until) {
        Optional<Connection> connection = connections.find();
        if (connection.isEmpty()) {
            return 0;
        }
        Endpoint endpoint = connections.endpoint(connection.get());
        int sent = 0;
        // An item that failed waits for the next run instead of using up its attempts at once.
        Set<Long> tried = new HashSet<>();
        try {
            Tags tags = null;
            while (clock.instant().isBefore(until)) {
                Optional<Item> consuming = exports.next(ItemStatus.SENDING);
                if (consuming.isPresent()) {
                    Optional<Boolean> done = check(endpoint, consuming.get());
                    if (done.isEmpty()) {
                        // Paperless is still consuming it: wait a moment, then look again.
                        pause();
                        continue;
                    }
                    sent += done.get() ? 1 : 0;
                    continue;
                }
                Optional<Item> open = exports.next(ItemStatus.OPEN, tried);
                if (open.isEmpty()) {
                    break;
                }
                tried.add(open.get().id());
                if (tags == null) {
                    tags = tags(endpoint, connection.get());
                }
                upload(endpoint, tags, open.get());
            }
        } catch (PaperlessProblem e) {
            LOG.warn("Sending documents to Paperless-ngx stopped: {}", e.kind());
        }
        exports.finishDone(clock.instant());
        return sent;
    }

    /** The tags every sent document gets, created when missing (decision 450). */
    private record Tags(long export, long filed, Map<Long, String> all) {
    }

    private Tags tags(Endpoint endpoint, Connection connection) {
        long export = client.tagId(endpoint, EXPORT_TAG).orElseGet(() -> client.createTag(endpoint, EXPORT_TAG));
        String filedName = connection.settings().filedTag();
        long filed = client.tagId(endpoint, filedName).orElseGet(() -> client.createTag(endpoint, filedName));
        Map<Long, String> all = new LinkedHashMap<>();
        client.objects(endpoint, "tags").forEach((id, tag) -> all.put(id, tag.path("name").asString("")));
        return new Tags(export, filed, all);
    }

    private void upload(Endpoint endpoint, Tags tags, Item item) {
        Optional<Metadata> metadata = exports.metadata(item.documentId());
        if (metadata.isEmpty()) {
            exports.failed(item.id(), "DELETED", 1);
            return;
        }
        Metadata m = metadata.get();
        Attachment file = archive.attachment(item.documentId());
        List<Long> tagIds = new ArrayList<>(List.of(tags.export(), tags.filed()));
        if (m.propertyName() != null) {
            tagIds.add(tagId(endpoint, tags, m.propertyName()));
        }
        Long correspondent = m.contactId() == null ? null : exports.correspondentOf(m.contactId())
                .or(() -> byName(endpoint, "correspondents", m.contactName())).orElse(null);
        Long documentType = exports.documentTypeOf(m.category()).orElse(null);
        String title = m.description() != null && !m.description().isBlank() ? shorten(m.description())
                : withoutExtension(m.fileName());
        LocalDate created = LocalDate.ofInstant(m.createdAt(), BUSINESS_ZONE);
        try {
            String task = client.upload(endpoint, new PaperlessClient.Upload(file.fileName(), file.mimeType(),
                    file.content(), title, created, tagIds, correspondent, documentType));
            exports.sending(item.id(), task);
        } catch (PaperlessProblem e) {
            if (e.kind() == PaperlessProblem.Kind.CONNECTION || e.kind() == PaperlessProblem.Kind.AUTHENTICATION) {
                throw e;
            }
            LOG.warn("Paperless-ngx refused document {}: {}", item.documentId(), e.kind());
            exports.failed(item.id(), "REFUSED_" + e.kind().name(), MAX_ATTEMPTS);
        }
    }

    /**
     * Checks a task: true when the document is in Paperless (sent, or found as duplicate), false when it failed,
     * empty while Paperless is still consuming it.
     */
    private Optional<Boolean> check(Endpoint endpoint, Item item) {
        Optional<Task> task = client.task(endpoint, item.taskId());
        if (task.isEmpty() || !task.get().finished()) {
            if (item.updatedAt().isBefore(clock.instant().minus(TASK_TIMEOUT))) {
                exports.failed(item.id(), "TIMEOUT", MAX_ATTEMPTS);
                return Optional.of(false);
            }
            return Optional.empty();
        }
        Long paperlessId = task.get().documentId();
        if ("FAILURE".equals(task.get().status())) {
            if (!task.get().duplicate()) {
                LOG.warn("Paperless-ngx could not consume document {}", item.documentId());
                exports.failed(item.id(), "NOT_CONSUMED", MAX_ATTEMPTS);
                return Optional.of(false);
            }
            // The file is there already: take that document (decision 451).
            paperlessId = client.documentByChecksum(endpoint, md5(archive.attachment(item.documentId()).content()))
                    .orElse(null);
        }
        if (paperlessId == null) {
            exports.failed(item.id(), "NOT_FOUND", MAX_ATTEMPTS);
            return Optional.of(false);
        }
        long id = paperlessId;
        customFields(endpoint, item.documentId(), id);
        transactions.executeWithoutResult(_ -> {
            archive.markFromPaperless(item.documentId(), id);
            exports.sent(item.id(), id);
        });
        return Optional.of(true);
    }

    /** Invoice number and amount of a bill document, when Paperless has fields of those names (decision 450). */
    private void customFields(Endpoint endpoint, long documentId, long paperlessId) {
        Optional<Metadata> metadata = exports.metadata(documentId);
        if (metadata.isEmpty() || (metadata.get().invoiceNumber() == null && metadata.get().grossAmount() == null)) {
            return;
        }
        var settings = connections.require().settings();
        Map<Long, JsonNode> fields = client.objects(endpoint, "custom_fields");
        Map<Long, String> values = new LinkedHashMap<>();
        fields.forEach((id, field) -> {
            String name = field.path("name").asString("");
            if (name.equalsIgnoreCase(settings.invoiceNumberField()) && metadata.get().invoiceNumber() != null) {
                values.put(id, metadata.get().invoiceNumber());
            } else if (name.equalsIgnoreCase(settings.amountField()) && metadata.get().grossAmount() != null) {
                BigDecimal amount = metadata.get().grossAmount().setScale(2, RoundingMode.HALF_UP);
                values.put(id, "EUR" + amount.toPlainString());
            }
        });
        if (!values.isEmpty()) {
            try {
                client.setCustomFields(endpoint, paperlessId, values);
            } catch (PaperlessProblem e) {
                // The document is in Paperless; the fields are a convenience.
                LOG.warn("Custom fields of Paperless document {} not set: {}", paperlessId, e.kind());
            }
        }
    }

    private long tagId(Endpoint endpoint, Tags tags, String name) {
        return tags.all().entrySet().stream().filter(e -> e.getValue().equalsIgnoreCase(name))
                .map(Map.Entry::getKey).findFirst()
                .orElseGet(() -> {
                    long id = client.createTag(endpoint, name);
                    tags.all().put(id, name);
                    return id;
                });
    }

    /** An object (correspondent) of this name, only if Paperless has it: nothing is created (decision 450). */
    private Optional<Long> byName(Endpoint endpoint, String kind, String name) {
        if (name == null || name.isBlank()) {
            return Optional.empty();
        }
        return client.objects(endpoint, kind).entrySet().stream()
                .filter(e -> e.getValue().path("name").asString("").strip().equalsIgnoreCase(name.strip()))
                .map(Map.Entry::getKey).findFirst();
    }

    private static String shorten(String text) {
        String line = text.strip().replaceAll("\\s+", " ");
        return line.length() > 128 ? line.substring(0, 128) : line;
    }

    private static String withoutExtension(String fileName) {
        int dot = fileName.lastIndexOf('.');
        return dot > 0 ? fileName.substring(0, dot) : fileName;
    }

    static String md5(byte[] content) {
        try {
            // Paperless identifies the original file only by its MD5 checksum; not used for security here.
            MessageDigest digest = MessageDigest.getInstance("MD5"); // NOSONAR java:S4790
            return HexFormat.of().formatHex(digest.digest(content)).toLowerCase(Locale.ROOT);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void pause() {
        try {
            Thread.sleep(1500);
        } catch (InterruptedException _) {
            Thread.currentThread().interrupt();
        }
    }
}
