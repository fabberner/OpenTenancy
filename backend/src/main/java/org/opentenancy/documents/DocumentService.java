package org.opentenancy.documents;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.LocalDate;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.opentenancy.shared.api.ConcurrentModificationException;
import org.opentenancy.shared.api.ConflictException;
import org.opentenancy.shared.api.FieldValidationException;
import org.opentenancy.shared.api.PageQuery;
import org.opentenancy.shared.api.PageResponse;
import org.opentenancy.shared.api.ProblemCodes;
import org.opentenancy.shared.tenant.TenantContext;
import org.opentenancy.shared.process.ProcessSignal;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.InputStreamSource;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.server.ResponseStatusException;

/** Business rules for stored documents (requirement 005). */
@Service
@Transactional
class DocumentService {

    /** Maximum size of one file (requirement 005). */
    static final long MAX_SIZE_BYTES = 20L * 1024 * 1024;

    private static final Logger LOG = LoggerFactory.getLogger(DocumentService.class);
    private static final int MAX_FILE_NAME_LENGTH = 255;
    private static final String THUMBNAIL_SUFFIX = ".thumb";
    /** Formats that can be stored as pictures; HEIC cannot be decoded on the server (requirement 049). */
    private static final Set<FileType> PICTURE_TYPES = Set.of(FileType.JPEG, FileType.PNG, FileType.WEBP);
    private static final Set<String> IMAGE_MIME_TYPES = Set.of(FileType.JPEG.mimeType(), FileType.PNG.mimeType(),
            FileType.WEBP.mimeType());

    private final DocumentRepository documents;
    private final DocumentStorage storage;
    private final ApplicationEventPublisher events;
    private final Clock clock;
    private final DocumentTextRepository texts;

    DocumentService(DocumentRepository documents, DocumentStorage storage, ApplicationEventPublisher events,
            Clock clock, DocumentTextRepository texts) {
        this.documents = documents;
        this.storage = storage;
        this.events = events;
        this.clock = clock;
        this.texts = texts;
    }

    /** An uploaded file: name as sent by the browser, size and content. */
    record Upload(String originalFileName, long size, InputStreamSource content) {

        @Override
        public String toString() {
            return "Upload[size=" + size + ", redacted]";
        }
    }

    /** A document with its content; the caller closes the stream. */
    record Content(Document document, InputStream stream) {
    }

    @Transactional(readOnly = true)
    PageResponse<Document> listByProperty(long propertyId, boolean includeUnits, Long unitId,
            DocumentCategory category, boolean maySeeContactDocuments, PageQuery query) {
        requireProperty(propertyId);
        return documents.findByProperty(propertyId, includeUnits, unitId, category, maySeeContactDocuments, query);
    }

    /** The document list of the organization (requirement 005); contact documents only for personal data readers. */
    @Transactional(readOnly = true)
    PageResponse<DocumentListEntry> list(DocumentCategory category, Long propertyId, boolean includeContacts,
            PageQuery query) {
        return documents.findAll(category, propertyId, includeContacts, query);
    }

    @Transactional(readOnly = true)
    PageResponse<DocumentListEntry> list(DocumentCategory category, Long propertyId, boolean includeContacts,
            LocalDate from, LocalDate to, PageQuery query) {
        return documents.findAll(category, propertyId, includeContacts, from, to, query);
    }

    @Transactional(readOnly = true)
    PageResponse<Document> listByContact(long contactId, DocumentCategory category, PageQuery query) {
        requireContact(contactId);
        return documents.findByContact(contactId, category, query);
    }

    @Transactional(readOnly = true)
    PageResponse<Document> listByLease(long leaseId, DocumentCategory category, boolean maySeeContactDocuments, PageQuery query) {
        documents.leaseProperty(leaseId).orElseThrow(DocumentService::notFound);
        return documents.findByLease(leaseId, category, maySeeContactDocuments, query);
    }

    @Transactional(readOnly = true)
    PageResponse<Document> listByTicket(long ticketId, DocumentCategory category, boolean maySeeContactDocuments, PageQuery query) {
        documents.ticketProperty(ticketId).orElseThrow(DocumentService::notFound);
        return documents.findByTicket(ticketId, category, maySeeContactDocuments, query);
    }

    /**
     * Stores the file and then its metadata. If writing the metadata fails, the file is removed again, so no
     * orphaned object stays behind.
     */
    Document upload(DocumentTarget target, Upload upload, DocumentMetadata metadata) {
        return upload(target, upload, metadata, false);
    }

    /**
     * Stores the file; with {@code shareWithPortal} it is visible in the portal at once (documents generated for the
     * tenant, decision 92).
     */
    Document upload(DocumentTarget target, Upload upload, DocumentMetadata metadata, boolean shareWithPortal) {
        return upload(target, upload, metadata, shareWithPortal ? PortalAudience.TENANTS : PortalAudience.NONE);
    }

    /** Stores the file; shared with the audience at once unless NONE (decision 92, requirement 032). */
    Document upload(DocumentTarget target, Upload upload, DocumentMetadata metadata, PortalAudience audience) {
        requireCategoryFits(target, metadata.category());
        boolean shareWithPortal = audience != PortalAudience.NONE;
        if (target.isContact()) {
            requireContact(target.contactId());
        } else if (target.leaseId() != null) {
            requireChangeableProperty(documents.leaseProperty(target.leaseId()).orElseThrow(DocumentService::notFound));
        } else if (target.ticketId() != null) {
            requireChangeableProperty(documents.ticketProperty(target.ticketId())
                    .orElseThrow(DocumentService::notFound));
        } else if (target.portalRequestId() != null) {
            // Attachments of a request: the request module checked the requester (requirement 059).
            documents.requireRequest(target.portalRequestId());
        } else {
            requireChangeableProperty(target.propertyId());
            if (target.unitId() != null && !documents.unitOfProperty(target.unitId(), target.propertyId())) {
                throw new FieldValidationException("unitId", "UnitOfProperty");
            }
        }
        String fileName = fileName(upload.originalFileName());
        if (upload.size() <= 0 || upload.size() > MAX_SIZE_BYTES) {
            throw new FieldValidationException("file", "FileSize");
        }
        FileType type = FileType.detect(fileName, header(upload)).orElseThrow(
                () -> new FieldValidationException("file", "FileType"));
        if (type == FileType.EML && metadata.category() != DocumentCategory.CORRESPONDENCE) {
            throw new FieldValidationException("file", "FileType");
        }
        if (type == FileType.XML && metadata.category() != DocumentCategory.BILL) {
            // Requirement 182: XML files are kept only as e-invoices.
            throw new FieldValidationException("file", "FileType");
        }
        byte[] thumbnail = null;
        Upload toStore = upload;
        if (metadata.category() == DocumentCategory.PICTURE) {
            // Requirement 049: pictures are stored without metadata, upright, as JPEG, with a thumbnail.
            if (!PICTURE_TYPES.contains(type)) {
                throw new FieldValidationException("file", "PictureFormat");
            }
            PictureProcessor.Processed processed = PictureProcessor.process(bytes(upload));
            fileName = PictureProcessor.jpegName(fileName);
            toStore = new Upload(fileName, processed.picture().length, new ByteArrayResource(processed.picture()));
            type = FileType.JPEG;
            thumbnail = processed.thumbnail();
        }

        String storageKey = TenantContext.currentTenant().orElseThrow() + "/" + UUID.randomUUID();
        String sha256 = store(storageKey, toStore, type);
        try {
            if (thumbnail != null) {
                storage.put(storageKey + THUMBNAIL_SUFFIX, new ByteArrayInputStream(thumbnail), thumbnail.length,
                        FileType.JPEG.mimeType());
            }
            long id = documents.insert(target, fileName, type, toStore.size(), sha256, storageKey, metadata, audience,
                    shareWithPortal ? clock.instant() : null);
            if ((type == FileType.PDF || type == FileType.XML) && EInvoiceFiles.detect(bytes(toStore))) {
                documents.markEInvoice(id);
            }
            // Its text is read in the background (requirement 167).
            texts.create(id, DocumentTextStatus.initial(metadata.category(), type));
            if (shareWithPortal) {
                publishShared(id, target, metadata.category());
            }
            signal(target, metadata.category(), id);
            return documents.find(id).orElseThrow();
        } catch (RuntimeException e) {
            deleteQuietly(storageKey);
            deleteQuietly(storageKey + THUMBNAIL_SUFFIX);
            throw e;
        }
    }

    /** A document of the category completes an upload step of a process on its object (requirement 062). */
    private void signal(DocumentTarget target, DocumentCategory category, long id) {
        if (target.leaseId() != null) {
            events.publishEvent(ProcessSignal.lease("UPLOAD_DOCUMENT", category.name(), target.leaseId(),
                    "DOCUMENT", id));
        } else if (target.ticketId() != null) {
            events.publishEvent(new ProcessSignal("UPLOAD_DOCUMENT", category.name(),
                    documents.ticketProperty(target.ticketId()).orElse(null), null, null, target.ticketId(),
                    "DOCUMENT", id));
        } else if (target.propertyId() != null) {
            events.publishEvent(new ProcessSignal("UPLOAD_DOCUMENT", category.name(), target.propertyId(),
                    target.unitId(), null, null, "DOCUMENT", id));
        }
    }

    /**
     * The thumbnail of a picture (requirement 049); pictures stored before get theirs on the first request. Other
     * documents have none.
     */
    @Transactional(readOnly = true)
    byte[] thumbnail(long id, boolean maySeeContactDocuments) {
        Document document = get(id, maySeeContactDocuments);
        if (!IMAGE_MIME_TYPES.contains(document.mimeType())) {
            throw notFound();
        }
        try (InputStream stored = storage.find(document.thumbnailKey()).orElse(null)) {
            if (stored != null) {
                return stored.readAllBytes();
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        byte[] thumbnail;
        try (InputStream original = storage.get(document.storageKey())) {
            thumbnail = PictureProcessor.thumbnail(original.readAllBytes());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } catch (FieldValidationException _) {
            // An image that cannot be read has no thumbnail.
            throw notFound();
        }
        storage.put(document.thumbnailKey(), new ByteArrayInputStream(thumbnail), thumbnail.length,
                FileType.JPEG.mimeType());
        return thumbnail;
    }

    @Transactional(readOnly = true)
    Document get(long id, boolean maySeeContactDocuments) {
        Document document = documents.find(id).orElseThrow(DocumentService::notFound);
        if (document.restricted() && !maySeeContactDocuments) {
            throw notFound();
        }
        return document;
    }

    @Transactional(readOnly = true)
    Content content(long id, boolean maySeeContactDocuments) {
        Document document = get(id, maySeeContactDocuments);
        return new Content(document, storage.get(document.storageKey()));
    }

    /** What a ticket made from the document starts with (requirement 170); same visibility as the document. */
    DocumentRepository.TicketProposal ticketProposal(long id, boolean maySeeContactDocuments) {
        get(id, maySeeContactDocuments);
        return documents.ticketProposal(id).orElseThrow(DocumentService::notFound);
    }

    /** The retention date can be extended, but not shortened or removed while it is in the future. */
    Document update(long id, int version, DocumentMetadata metadata) {
        Document document = documents.find(id).orElseThrow(DocumentService::notFound);
        requireChangeable(document);
        requireCategoryFits(document.target(), metadata.category());
        if (metadata.category() == DocumentCategory.PICTURE && document.category() != DocumentCategory.PICTURE
                && !IMAGE_MIME_TYPES.contains(document.mimeType())) {
            throw new FieldValidationException("category", "PictureFormat");
        }
        LocalDate today = LocalDate.now(clock);
        if (document.retainedOn(today) && (metadata.retentionUntil() == null
                || metadata.retentionUntil().isBefore(document.retentionUntil()))) {
            throw new FieldValidationException("retentionUntil", "RetentionNotShortened");
        }
        if (!documents.update(id, version, metadata)) {
            throw new ConcurrentModificationException();
        }
        return documents.find(id).orElseThrow();
    }

    /**
     * Shares a document with the portal or withdraws it (decision 92); recorded in the audit log. Contact documents
     * only for users who may see them.
     */
    Document setPortalAudience(long id, int version, PortalAudience audience, boolean maySeeContactDocuments) {
        Document document = get(id, maySeeContactDocuments);
        requireChangeable(document);
        boolean visible = audience != PortalAudience.NONE;
        if (document.portalAudience() == audience) {
            if (document.version() != version) {
                throw new ConcurrentModificationException();
            }
            return document;
        }
        if (!documents.setPortalAudience(id, version, audience, clock.instant())) {
            throw new ConcurrentModificationException();
        }
        if (visible && !document.portalVisible()) {
            publishShared(id, document.target(), document.category());
        }
        return documents.find(id).orElseThrow();
    }

    @Transactional(readOnly = true)
    PageResponse<Document> listShared(PortalDocumentScope scope, PageQuery query) {
        return documents.findShared(scope, query);
    }

    /** A document shared with the portal and within the scope; otherwise not found. */
    @Transactional(readOnly = true)
    Content sharedContent(long id, PortalDocumentScope scope) {
        Document document = documents.find(id).filter(scope::contains)
                .orElseThrow(DocumentService::notFound);
        return new Content(document, storage.get(document.storageKey()));
    }

    /** Attachments of a portal request (requirement 059); the caller checked access to the request. */
    @Transactional(readOnly = true)
    List<Document> listOfRequest(long requestId) {
        return documents.ofRequest(requestId);
    }

    @Transactional(readOnly = true)
    int countOfRequest(long requestId) {
        return documents.countOfRequest(requestId);
    }

    boolean moveRequestDocumentToContact(long requestId, long documentId, long contactId) {
        return documents.moveRequestDocumentToContact(requestId, documentId, contactId);
    }

    /** Moves an attachment of the request to a property or unit; false if it is not an attachment of it. */
    boolean moveRequestDocument(long requestId, long documentId, long propertyId, Long unitId, String pictureType) {
        return documents.moveRequestDocument(requestId, documentId, propertyId, unitId, pictureType);
    }

    /** The file of an attachment of the request; 404 if the document belongs to something else. */
    @Transactional(readOnly = true)
    Content contentOfRequest(long requestId, long documentId) {
        Document document = documents.find(documentId)
                .filter(d -> Long.valueOf(requestId).equals(d.target().portalRequestId()))
                .orElseThrow(DocumentService::notFound);
        return new Content(document, storage.get(document.storageKey()));
    }

    @Transactional(readOnly = true)
    List<Document> listSharedOfTicket(long ticketId) {
        return documents.findSharedOfTicket(ticketId);
    }

    @Transactional(readOnly = true)
    int countShared(long ticketId, DocumentCategory category) {
        return documents.countShared(ticketId, category);
    }

    private void publishShared(long id, DocumentTarget target, DocumentCategory category) {
        events.publishEvent(new DocumentShared(id, target.propertyId(), target.unitId(), target.contactId(),
                target.leaseId(), target.ticketId(), category));
    }

    /** Deletes the metadata and, after the commit, the file. */
    void delete(long id, int version) {
        Document document = documents.find(id).orElseThrow(DocumentService::notFound);
        requireChangeable(document);
        if (document.retainedOn(LocalDate.now(clock))) {
            throw new ConflictException(ProblemCodes.DOCUMENT_RETAINED,
                    "The document is subject to retention and cannot be deleted yet.");
        }
        if (!documents.delete(id, version)) {
            throw new ConcurrentModificationException();
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                deleteQuietly(document.storageKey());
                deleteQuietly(document.thumbnailKey());
            }
        });
    }

    void linkToNote(long id, long noteId) {
        documents.linkToNote(id, noteId);
    }

    List<Document> filesOfNote(long noteId) {
        return documents.ofNote(noteId);
    }

    /** Deletes the documents of a note with their files (requirement 093); no retention applies to them. */
    void deleteOfNote(long noteId) {
        for (Document document : documents.ofNote(noteId)) {
            documents.deleteById(document.id());
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    deleteQuietly(document.storageKey());
                    deleteQuietly(document.thumbnailKey());
                }
            });
        }
    }

    private void requireChangeable(Document document) {
        if (document.target().propertyId() != null) {
            requireChangeableProperty(document.target().propertyId());
        } else if (document.target().leaseId() != null) {
            documents.leaseProperty(document.target().leaseId()).ifPresent(this::requireChangeableProperty);
        } else if (document.target().ticketId() != null) {
            documents.ticketProperty(document.target().ticketId()).ifPresent(this::requireChangeableProperty);
        }
    }

    private void requireProperty(long propertyId) {
        documents.propertyArchived(propertyId).orElseThrow(DocumentService::notFound);
    }

    private void requireChangeableProperty(long propertyId) {
        if (documents.propertyArchived(propertyId).orElseThrow(DocumentService::notFound)) {
            throw new ConflictException(ProblemCodes.PROPERTY_ARCHIVED,
                    "The property is archived. Restore it before changing it.");
        }
    }

    private void requireContact(long contactId) {
        if (!documents.contactExists(contactId)) {
            throw notFound();
        }
    }

    /** The name without path parts (some browsers send them); never logged. */
    static String fileName(String original) {
        String name = original == null ? "" : original;
        name = name.substring(Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\')) + 1).strip();
        if (name.isEmpty()) {
            throw new FieldValidationException("file", "NotBlank");
        }
        if (name.length() > MAX_FILE_NAME_LENGTH) {
            throw new FieldValidationException("file", "FileNameLength");
        }
        return name;
    }

    private static byte[] bytes(Upload upload) {
        try (InputStream in = upload.content().getInputStream()) {
            return in.readAllBytes();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static byte[] header(Upload upload) {
        try (InputStream in = upload.content().getInputStream()) {
            return in.readNBytes(FileType.HEADER_LENGTH);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Streams the content to the storage and returns its SHA-256 checksum. */
    private String store(String storageKey, Upload upload, FileType type) {
        MessageDigest digest = sha256();
        try (InputStream in = new DigestInputStream(upload.content().getInputStream(), digest)) {
            storage.put(storageKey, in, upload.size(), type.mimeType());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return HexFormat.of().formatHex(digest.digest());
    }

    private void deleteQuietly(String storageKey) {
        try {
            storage.delete(storageKey);
        } catch (RuntimeException e) {
            // Only the key is logged: it contains no name. The orphaned object can be removed later.
            LOG.warn("Could not delete stored document {}", storageKey, e);
        }
    }

    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND);
    }

    /** A housing entitlement certificate belongs to a person (requirement 047): only documents of contacts. */
    private static void requireCategoryFits(DocumentTarget target, DocumentCategory category) {
        if (category == DocumentCategory.HOUSING_ENTITLEMENT && !target.isContact()) {
            throw new FieldValidationException("category", "HousingEntitlementForContact");
        }
    }
}
