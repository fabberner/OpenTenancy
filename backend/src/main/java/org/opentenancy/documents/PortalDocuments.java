package org.opentenancy.documents;

import java.io.InputStream;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;

import org.opentenancy.documents.DocumentService.Content;
import org.opentenancy.documents.DocumentService.Upload;
import org.opentenancy.shared.api.ConflictException;
import org.opentenancy.shared.api.FieldValidationException;
import org.opentenancy.shared.api.PageQuery;
import org.opentenancy.shared.api.PageResponse;
import org.opentenancy.shared.api.ProblemCodes;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.stereotype.Component;

/**
 * Documents in the portal (requirement 027, ADR-019): only documents shared with the portal and within the portal
 * user's scope, and photos of damage reports.
 */
@Component
public class PortalDocuments {

    /** Photos per damage report from the portal (decision 93). */
    public static final int MAX_PHOTOS = 5;
    /** Size of one photo before re-encoding. */
    public static final long MAX_PHOTO_BYTES = 10L * 1024 * 1024;

    private final DocumentService documents;

    PortalDocuments(DocumentService documents) {
        this.documents = documents;
    }

    /** A shared document as the portal lists it; the file name can contain personal data. */
    public record SharedDocument(long id, Long leaseId, Long ticketId, Long propertyId, String fileName,
            String mimeType, long sizeBytes, DocumentCategory category, String description, Instant sharedAt) {

        @Override
        public String toString() {
            return "SharedDocument[id=" + id + ", redacted]";
        }
    }

    /** The file of a shared document; the caller closes the stream. */
    public record SharedContent(String fileName, String mimeType, long sizeBytes, InputStream stream) {

        @Override
        public String toString() {
            return "SharedContent[redacted]";
        }
    }

    public PageResponse<SharedDocument> list(PortalDocumentScope scope, PageQuery query) {
        return documents.listShared(scope, query).map(PortalDocuments::toShared);
    }

    /** The shared documents (photos) of a ticket, oldest first; the caller checks the scope. */
    public List<SharedDocument> ofTicket(long ticketId) {
        return documents.listSharedOfTicket(ticketId).stream().map(PortalDocuments::toShared).toList();
    }

    public SharedContent content(long id, PortalDocumentScope scope) {
        Content content = documents.sharedContent(id, scope);
        Document d = content.document();
        return new SharedContent(d.fileName(), d.mimeType(), d.sizeBytes(), content.stream());
    }

    /** The file of a document sent to the portal user (requirement 092); the caller checked the dispatch. */
    public SharedContent dispatchedContent(long id) {
        Content content = documents.content(id, true);
        Document d = content.document();
        return new SharedContent(d.fileName(), d.mimeType(), d.sizeBytes(), content.stream());
    }

    /**
     * Stores a photo of a damage report, re-encoded as JPEG without metadata and shared with the portal, so the
     * reporter sees it (decision 93).
     */
    public SharedDocument storeTicketPhoto(long ticketId, String originalFileName, byte[] content) {
        if (content.length == 0 || content.length > MAX_PHOTO_BYTES) {
            throw new FieldValidationException("file", "FileSize");
        }
        if (documents.countShared(ticketId, DocumentCategory.PICTURE) >= MAX_PHOTOS) {
            throw new ConflictException(ProblemCodes.PORTAL_LIMIT, "A damage report has at most 5 photos.");
        }
        // The upload re-encodes the picture without metadata (requirement 049).
        Upload upload = new Upload(photoName(originalFileName, content), content.length,
                new ByteArrayResource(content));
        Document document = documents.upload(DocumentTarget.ticket(ticketId), upload,
                new DocumentMetadata(DocumentCategory.PICTURE, null, null), true);
        return toShared(document);
    }

    /** The name with the extension of the content, so a photo named after another type is still accepted. */
    private static String photoName(String original, byte[] content) {
        String name = original == null || original.isBlank() ? "photo" : DocumentService.fileName(original);
        int dot = name.lastIndexOf('.');
        String base = dot > 0 ? name.substring(0, dot) : name;
        String extension = FileType.sniff(Arrays.copyOf(content, Math.min(content.length, FileType.HEADER_LENGTH)))
                .map(FileType::extension).orElse("jpg");
        return (base.length() > 200 ? base.substring(0, 200) : base) + "." + extension;
    }

    private static SharedDocument toShared(Document d) {
        return new SharedDocument(d.id(), d.target().leaseId(), d.target().ticketId(), d.target().propertyId(),
                d.fileName(), d.mimeType(), d.sizeBytes(), d.category(), d.description(), d.sharedAt());
    }
}
