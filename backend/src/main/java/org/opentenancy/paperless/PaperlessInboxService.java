package org.opentenancy.paperless;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.opentenancy.documents.DocumentArchive;
import org.opentenancy.documents.DocumentCategory;
import org.opentenancy.paperless.PaperlessClient.Download;
import org.opentenancy.paperless.PaperlessClient.Endpoint;
import org.opentenancy.paperless.PaperlessConnectionRepository.Connection;
import org.opentenancy.paperless.PaperlessInboxRepository.Filing;
import org.opentenancy.paperless.PaperlessInboxRepository.InboxState;
import org.opentenancy.paperless.PaperlessInboxRepository.Outcome;
import org.opentenancy.paperless.PaperlessInboxRepository.PropertyName;
import org.opentenancy.shared.api.ConflictException;
import org.opentenancy.shared.api.FieldValidationException;
import org.opentenancy.shared.api.ProblemCodes;
import org.jooq.exception.IntegrityConstraintViolationException;
import org.opentenancy.shared.crypto.SecretUnreadableException;
import org.opentenancy.shared.jobs.OperatingProblem;
import org.opentenancy.shared.jobs.OperatingProblems;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;

/**
 * The document inbox from Paperless-ngx (requirement 164, decisions 424–430): documents with the inbox tag, read live,
 * with suggestions where they belong; filing copies the file into OpenTenancy and switches the tags in Paperless.
 */
@Service
public class PaperlessInboxService {

    /** Where a document goes: exactly one of property (with unit), contact, lease or ticket (requirement 170). */
    record Target(Long propertyId, Long unitId, Long contactId, Long leaseId, Long ticketId) {

        Target {
            int set = (propertyId == null ? 0 : 1) + (contactId == null ? 0 : 1) + (leaseId == null ? 0 : 1)
                    + (ticketId == null ? 0 : 1);
            if (set != 1 || (unitId != null && propertyId == null)) {
                throw new FieldValidationException("target", "OneObject");
            }
        }
    }

    /** What OpenTenancy suggests for a document; every part may be empty. */
    record Suggestion(Long contactId, String contactName, Long propertyId, String propertyName,
            DocumentCategory category) {

        @Override
        public String toString() {
            return "Suggestion[contact=" + contactId + ", property=" + propertyId + ", category=" + category + "]";
        }
    }

    /** A document waiting in the inbox. Title, correspondent and tags can be personal data. */
    record InboxDocument(long id, String title, LocalDate created, Instant added, Long correspondentId,
            String correspondent, Long documentTypeId, String documentType, List<String> tags, Integer pageCount,
            String mimeType, Suggestion suggestion, Filing filing) {

        @Override
        public String toString() {
            return "InboxDocument[id=" + id + ", redacted]";
        }
    }

    /** A page of the inbox; {@code inboxTagMissing} when Paperless has no inbox tag yet. */
    record InboxPage(List<InboxDocument> items, int totalItems, boolean inboxTagMissing) {
    }

    /** The result of a filing: the new document and whether Paperless took the tag change. */
    record Filed(long documentId, boolean tagsUpdated) {
    }

    /** How long Paperless-ngx may be away before administrators are told (decision 597). */
    private static final Duration TOLERATED = Duration.ofHours(1);

    private final PaperlessConnectionService connections;
    private final PaperlessInboxRepository inbox;
    private final PaperlessClient client;
    private final DocumentArchive archive;
    private final TransactionTemplate transactions;
    private final OperatingProblems problems;
    private final Clock clock;

    PaperlessInboxService(PaperlessConnectionService connections, PaperlessInboxRepository inbox,
            PaperlessClient client, DocumentArchive archive, TransactionTemplate transactions,
            OperatingProblems problems, Clock clock) {
        this.connections = connections;
        this.inbox = inbox;
        this.client = client;
        this.archive = archive;
        this.transactions = transactions;
        this.problems = problems;
        this.clock = clock;
    }

    /**
     * The tag of documents sent from OpenTenancy, if Paperless has it: they are left out of the inbox even when
     * someone adds the inbox tag (requirement 169). Filed documents tagged again by hand still show, marked as filed
     * before (requirement 164).
     */
    private Long exportTag(Endpoint endpoint) {
        return client.tagId(endpoint, PaperlessExportService.EXPORT_TAG).orElse(null);
    }

    /** A page (from 0) of the inbox, newest first, with suggestions and what happened to each before. */
    InboxPage list(int page, int size, String title) {
        Connection connection = connections.require();
        Endpoint endpoint = connections.endpoint(connection);
        InboxPage result;
        try {
            Optional<Long> tag = client.tagId(endpoint, connection.settings().inboxTag());
            if (tag.isEmpty()) {
                result = new InboxPage(List.of(), 0, true);
            } else {
                JsonNode found = client.taggedDocuments(endpoint, tag.get(), exportTag(endpoint),
                        page + 1, size, title);
                result = new InboxPage(documents(endpoint, found.path("results"), tag.get()),
                        found.path("count").asInt(), false);
            }
        } catch (PaperlessProblem e) {
            record(null, e.kind().name());
            throw PaperlessConnectionService.problem(e);
        }
        record(null, null);
        return result;
    }

    /** How many documents wait in the inbox (for the badge of the menu); 0 without a connection or tag. */
    int count() {
        Optional<Connection> connection = connections.find();
        if (connection.isEmpty()) {
            return 0;
        }
        Endpoint endpoint = connections.endpoint(connection.get());
        return PaperlessConnectionService.run(() -> client.tagId(endpoint, connection.get().settings().inboxTag())
                .map(tag -> client.countTagged(endpoint, tag, exportTag(endpoint))).orElse(0));
    }

    /**
     * The document, if it is in the inbox: the connection's token may read all of Paperless-ngx, so other documents
     * are not found. Read anew each time, because the tags change there.
     */
    JsonNode requireInInbox(Connection connection, Endpoint endpoint, long id) {
        return PaperlessConnectionService.run(() -> {
            JsonNode document = client.document(endpoint, id);
            Set<Long> tags = new HashSet<>();
            document.path("tags").forEach(tag -> tags.add(tag.asLong()));
            boolean inbox = client.tagId(endpoint, connection.settings().inboxTag()).filter(tags::contains).isPresent();
            Long exported = exportTag(endpoint);
            if (!inbox || (exported != null && tags.contains(exported))) {
                throw new ConflictException(ProblemCodes.PAPERLESS_NOT_FOUND, "The document is not in the inbox.");
            }
            return document;
        });
    }

    /** The file of a document, for the preview. */
    Download file(long id) {
        Connection connection = connections.require();
        Endpoint endpoint = connections.endpoint(connection);
        requireInInbox(connection, endpoint, id);
        return PaperlessConnectionService.run(() -> client.download(endpoint, id));
    }

    Download thumbnail(long id) {
        Connection connection = connections.require();
        Endpoint endpoint = connections.endpoint(connection);
        requireInInbox(connection, endpoint, id);
        return PaperlessConnectionService.run(() -> client.thumbnail(endpoint, id));
    }

    /**
     * Files a document with the target (decisions 426–428): copies the archived file into OpenTenancy, records the
     * filing and the learned assignments, then switches the tags in Paperless. A document filed before, or a file
     * stored already, needs {@code confirmed}.
     */
    Filed file(long id, Target target, DocumentCategory category, String description, boolean confirmed) {
        Connection connection = connections.require();
        Endpoint endpoint = connections.endpoint(connection);
        Optional<Filing> before = inbox.filing(id);
        if (!confirmed && before.filter(f -> f.outcome() == Outcome.FILED && f.documentId() != null).isPresent()) {
            throw new ConflictException(ProblemCodes.PAPERLESS_ALREADY_FILED, "The document was filed before.");
        }
        JsonNode document = requireInInbox(connection, endpoint, id);
        Download download = PaperlessConnectionService.run(() -> client.download(endpoint, id));
        if (!confirmed && archive.sameContent(download.content()).isPresent()) {
            throw new ConflictException(ProblemCodes.PAPERLESS_SAME_CONTENT, "The file is stored already.");
        }
        String title = text(document, "title");
        String fileName = fileName(download, title);
        String chosenDescription = description == null || description.isBlank() ? title : description.strip();
        long documentId;
        try {
            documentId = transactions.execute(_ -> {
                long stored = archive.storeFromPaperless(target.propertyId(), target.unitId(), target.contactId(),
                        target.leaseId(), target.ticketId(), fileName, download.content(), category,
                        chosenDescription, id);
                if (before.isPresent()) {
                    inbox.update(id, Outcome.FILED, shorten(title), stored, null);
                } else {
                    inbox.insert(id, Outcome.FILED, shorten(title), stored, null);
                }
                learn(document, target.contactId(), category);
                return stored;
            });
        } catch (IntegrityConstraintViolationException | DataIntegrityViolationException _) {
            throw new ConflictException(ProblemCodes.PAPERLESS_ALREADY_FILED, "The document was filed meanwhile.");
        }
        return new Filed(documentId, switchTags(connection, endpoint, id, Outcome.FILED));
    }

    /** Takes the document out of the inbox without filing it (decision 427). */
    boolean ignore(long id) {
        Connection connection = connections.require();
        Endpoint endpoint = connections.endpoint(connection);
        JsonNode document = requireInInbox(connection, endpoint, id);
        transactions.executeWithoutResult(_ -> {
            if (inbox.filing(id).isPresent()) {
                inbox.update(id, Outcome.IGNORED, shorten(text(document, "title")), null, null);
            } else {
                inbox.insert(id, Outcome.IGNORED, shorten(text(document, "title")), null, null);
            }
        });
        return switchTags(connection, endpoint, id, Outcome.IGNORED);
    }

    /** Tries the tag change again for a document filed or ignored while Paperless did not take it. */
    boolean retryTags(long id) {
        Connection connection = connections.require();
        Filing filing = inbox.filing(id).orElseThrow(() -> new ConflictException(ProblemCodes.PAPERLESS_NOT_FOUND,
                "The document was neither filed nor ignored."));
        return switchTags(connection, connections.endpoint(connection), id, filing.outcome());
    }

    /**
     * Looks for new documents in the inbox (the job, every five minutes; decision 430): returns how many arrived since
     * the newest one notified. The first fetch only remembers where the inbox stands.
     */
    NewDocuments poll() {
        Optional<Connection> connection = connections.find();
        if (connection.isEmpty()) {
            problems.solve(OperatingProblem.PAPERLESS);
            return NewDocuments.NONE;
        }
        InboxState state = inbox.state();
        try {
            Endpoint endpoint = connections.endpoint(connection.get());
            Optional<Long> tag = client.tagId(endpoint, connection.get().settings().inboxTag());
            List<Long> ids = new ArrayList<>();
            if (tag.isPresent()) {
                client.taggedDocuments(endpoint, tag.get(), exportTag(endpoint), 1, 100, null)
                        .path("results")
                        .forEach(d -> ids.add(d.path("id").asLong()));
            }
            problems.solve(OperatingProblem.PAPERLESS);
            long newest = ids.stream().mapToLong(Long::longValue).max().orElse(0);
            if (state.lastNotifiedDocumentId() == null) {
                record(newest, null);
                return NewDocuments.NONE;
            }
            long since = state.lastNotifiedDocumentId();
            int arrived = (int) ids.stream().filter(i -> i > since).count();
            record(arrived > 0 ? newest : null, null);
            return new NewDocuments(arrived, newest);
        } catch (PaperlessProblem e) {
            record(null, e.kind().name());
            if (state.lastFetchAt() == null || state.lastFetchAt().isBefore(clock.instant().minus(TOLERATED))) {
                problems.report(OperatingProblem.PAPERLESS, 0, null);
            }
            return NewDocuments.NONE;
        } catch (SecretUnreadableException _) {
            // Named for all connections together (OperatingProblem.SECRET_KEY).
            record(null, "SECRET_UNREADABLE");
            return NewDocuments.NONE;
        }
    }

    /** Documents that arrived since the last notification; {@code newest} names the notification's record. */
    record NewDocuments(int count, long newest) {

        static final NewDocuments NONE = new NewDocuments(0, 0);
    }

    /** The last successful fetch, for the page and the status. */
    InboxState state() {
        return inbox.state();
    }

    private void record(Long lastNotified, String problem) {
        transactions.executeWithoutResult(_ -> inbox.fetched(clock.instant(), problem, lastNotified));
    }

    /** Replaces the inbox tag by the filed or ignored tag; false when Paperless did not take it. */
    boolean switchTags(Connection connection, Endpoint endpoint, long id, Outcome outcome) {
        try {
            String target = outcome == Outcome.FILED ? connection.settings().filedTag()
                    : connection.settings().ignoredTag();
            long add = client.tagId(endpoint, target).orElseGet(() -> client.createTag(endpoint, target));
            List<Long> remove = client.tagId(endpoint, connection.settings().inboxTag()).map(List::of)
                    .orElse(List.of());
            client.modifyTags(endpoint, id, List.of(add), remove);
            transactions.executeWithoutResult(_ -> inbox.tagsUpdated(id));
            return true;
        } catch (PaperlessProblem _) {
            // The filing stays; the page offers to try again.
            return false;
        }
    }

    private void learn(JsonNode document, Long contactId, DocumentCategory category) {
        Long correspondent = id(document, "correspondent");
        if (correspondent != null && contactId != null) {
            inbox.assignCorrespondent(correspondent, contactId);
        }
        Long documentType = id(document, "document_type");
        if (documentType != null) {
            inbox.assignDocumentType(documentType, category);
        }
    }

    private List<InboxDocument> documents(Endpoint endpoint, JsonNode results, long inboxTag) {
        List<JsonNode> list = new ArrayList<>();
        results.forEach(list::add);
        if (list.isEmpty()) {
            return List.of();
        }
        Map<Long, JsonNode> tags = client.objects(endpoint, "tags");
        Map<Long, JsonNode> correspondents = client.objects(endpoint, "correspondents");
        Map<Long, JsonNode> types = client.objects(endpoint, "document_types");
        Map<Long, Long> contacts = inbox.correspondentContacts();
        Map<Long, DocumentCategory> categories = inbox.documentTypeCategories();
        Map<Long, Filing> filings = inbox.filings(list.stream().map(d -> d.path("id").asLong()).toList());
        Set<Long> contactIds = new HashSet<>(contacts.values());
        Map<Long, String> contactNames = contactIds.isEmpty() ? Map.of() : inbox.contactNames(contactIds);
        List<PropertyName> properties = inbox.properties();
        List<InboxDocument> documents = new ArrayList<>();
        for (JsonNode d : list) {
            long id = d.path("id").asLong();
            List<String> tagNames = new ArrayList<>();
            d.path("tags").forEach(t -> {
                if (t.asLong() != inboxTag && tags.containsKey(t.asLong())) {
                    tagNames.add(text(tags.get(t.asLong()), "name"));
                }
            });
            Long correspondent = id(d, "correspondent");
            Long type = id(d, "document_type");
            Long contact = correspondent == null ? null : contacts.get(correspondent);
            PropertyName property = property(tagNames, properties);
            Suggestion suggestion = new Suggestion(contact, contact == null ? null : contactNames.get(contact),
                    property == null ? null : property.id(), property == null ? null : property.name(),
                    type == null ? null : categories.get(type));
            documents.add(new InboxDocument(id, text(d, "title"), date(text(d, "created")), instant(text(d, "added")),
                    correspondent, name(correspondents, correspondent), type, name(types, type), tagNames,
                    d.path("page_count").isNumber() ? d.path("page_count").asInt() : null, text(d, "mime_type"),
                    suggestion, filings.get(id)));
        }
        return documents;
    }

    /** The property named by a Paperless tag: its name or its street with house number, ignoring case. */
    static PropertyName property(List<String> tagNames, List<PropertyName> properties) {
        for (String tag : tagNames) {
            String wanted = tag.strip().toLowerCase(Locale.ROOT);
            for (PropertyName p : properties) {
                if (wanted.equals(lower(p.name())) || wanted.equals(lower(p.street()))) {
                    return p;
                }
            }
        }
        return null;
    }

    /** The file name of the download, or the title with the extension of its type. */
    static String fileName(Download download, String title) {
        String name = download.fileName();
        if (name != null && !name.isBlank()) {
            return name.strip();
        }
        String base = title == null || title.isBlank() ? "paperless" : title.strip();
        return download.contentType().startsWith("application/pdf") ? base + ".pdf" : base;
    }

    private static String lower(String value) {
        return value == null ? null : value.strip().toLowerCase(Locale.ROOT);
    }

    private static String shorten(String title) {
        return title == null ? null : title.length() > 300 ? title.substring(0, 300) : title;
    }

    private static String name(Map<Long, JsonNode> objects, Long id) {
        return id == null || !objects.containsKey(id) ? null : text(objects.get(id), "name");
    }

    static String text(JsonNode node, String field) {
        JsonNode value = node.path(field);
        return value.isString() ? value.asString() : null;
    }

    private static Long id(JsonNode node, String field) {
        JsonNode value = node.path(field);
        return value.isNumber() ? value.asLong() : null;
    }

    static LocalDate date(String value) {
        if (value == null || value.length() < 10) {
            return null;
        }
        try {
            return LocalDate.parse(value.substring(0, 10));
        } catch (DateTimeParseException _) {
            return null;
        }
    }

    private static Instant instant(String value) {
        if (value == null) {
            return null;
        }
        try {
            return java.time.OffsetDateTime.parse(value).toInstant();
        } catch (DateTimeParseException _) {
            return null;
        }
    }
}
