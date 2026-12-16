package org.opentenancy.documents;

import java.time.Instant;
import java.util.Arrays;
import java.util.List;

import org.opentenancy.documents.DocumentService.Content;
import org.opentenancy.documents.DocumentService.Upload;
import org.opentenancy.shared.api.ConflictException;
import org.opentenancy.shared.api.FieldValidationException;
import org.opentenancy.shared.api.ProblemCodes;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.stereotype.Component;

/**
 * Attachments of requests from the portal (requirement 059, decision 172): at most five per request, PDF or pictures;
 * pictures are re-encoded without metadata (requirement 049). They are documents of the request, never shared with
 * other portal users; the caller checks access to the request.
 */
@Component
public class RequestAttachments {

    /** Attachments per request (decision 172). */
    public static final int MAX_ATTACHMENTS = 5;
    /** Size of one attachment. */
    public static final long MAX_BYTES = 20L * 1024 * 1024;

    private final DocumentService documents;

    RequestAttachments(DocumentService documents) {
        this.documents = documents;
    }

    /** An attachment; the file name can contain personal data. */
    public record Attachment(long id, String fileName, String mimeType, long sizeBytes, Instant createdAt) {

        @Override
        public String toString() {
            return "Attachment[id=" + id + ", redacted]";
        }
    }

    public List<Attachment> of(long requestId) {
        return documents.listOfRequest(requestId).stream().map(RequestAttachments::toAttachment).toList();
    }

    public Attachment store(long requestId, String originalFileName, byte[] content) {
        if (content.length == 0 || content.length > MAX_BYTES) {
            throw new FieldValidationException("file", "FileSize");
        }
        if (documents.countOfRequest(requestId) >= MAX_ATTACHMENTS) {
            throw new ConflictException(ProblemCodes.PORTAL_LIMIT, "A request has at most 5 attachments.");
        }
        String name = originalFileName == null || originalFileName.isBlank() ? "attachment"
                : DocumentService.fileName(originalFileName);
        FileType type = FileType.sniff(Arrays.copyOf(content, Math.min(content.length, FileType.HEADER_LENGTH)))
                .orElseThrow(() -> new FieldValidationException("file", "FileType"));
        DocumentCategory category = switch (type) {
            case PDF -> DocumentCategory.OTHER;
            case JPEG, PNG, WEBP -> DocumentCategory.PICTURE;
            default -> throw new FieldValidationException("file", "FileType");
        };
        // The name gets the extension of the content, so a photo named after another type is still accepted.
        int dot = name.lastIndexOf('.');
        String base = dot > 0 ? name.substring(0, dot) : name;
        name = (base.length() > 200 ? base.substring(0, 200) : base) + "." + type.extension();
        Upload upload = new Upload(name, content.length, new ByteArrayResource(content));
        return toAttachment(documents.upload(DocumentTarget.portalRequest(requestId), upload,
                new DocumentMetadata(category, null, null)));
    }

    /**
     * Moves an attachment to the gallery of a property or unit (pictures get the picture type), e.g. the photo of an
     * approved meter reading (requirement 060); false if the document is no attachment of the request.
     */
    public boolean moveTo(long requestId, long documentId, long propertyId, Long unitId, String pictureType) {
        return documents.moveRequestDocument(requestId, documentId, propertyId, unitId, pictureType);
    }

    /** Moves an attachment to the documents of a contact as proof, e.g. of a name change (requirement 061). */
    public boolean moveToContact(long requestId, long documentId, long contactId) {
        return documents.moveRequestDocumentToContact(requestId, documentId, contactId);
    }

    /** The file of an attachment; the caller closes the stream. */
    public PortalDocuments.SharedContent content(long requestId, long documentId) {
        Content content = documents.contentOfRequest(requestId, documentId);
        Document d = content.document();
        return new PortalDocuments.SharedContent(d.fileName(), d.mimeType(), d.sizeBytes(), content.stream());
    }

    private static Attachment toAttachment(Document d) {
        return new Attachment(d.id(), d.fileName(), d.mimeType(), d.sizeBytes(), d.createdAt());
    }
}
