package org.opentenancy.documents;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.web.multipart.MultipartFile;

/** Request and response bodies of the document API (requirement 005). */
final class DocumentApi {

    private DocumentApi() {
    }

    /** Multipart form of an upload: the file plus its metadata. */
    record DocumentUploadForm(
            @Schema(requiredMode = RequiredMode.REQUIRED, type = "string", format = "binary")
            @NotNull MultipartFile file,
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull DocumentCategory category,
            @Schema(description = "A unit of the property; empty for the whole property (property documents only)")
            Long unitId,
            @Size(max = 2000) String description,
            LocalDate retentionUntil,
            @Schema(description = "Valid until, e.g. of an energy certificate or insurance policy (requirement 047)")
            LocalDate validUntil,
            @Schema(description = "Pictures only (requirement 049): a built-in type or an entry of the selection list")
            @Size(max = 50) String pictureType,
            @Schema(description = "Pictures only") @Size(max = 200) String caption) {

        DocumentMetadata metadata() {
            return new DocumentMetadata(category, blankToNull(description), retentionUntil, validUntil, pictureType,
                    caption);
        }

        @Override
        public String toString() {
            return "DocumentUploadForm[category=" + category + ", redacted]";
        }
    }

    record DocumentUpdateRequest(
            @NotNull DocumentCategory category,
            @Size(max = 2000) String description,
            LocalDate retentionUntil,
            LocalDate validUntil,
            @Schema(description = "Pictures only (requirement 049)") @Size(max = 50) String pictureType,
            @Schema(description = "Pictures only") @Size(max = 200) String caption,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Version of the loaded document")
            @NotNull Integer version) {

        DocumentMetadata metadata() {
            return new DocumentMetadata(category, blankToNull(description), retentionUntil, validUntil, pictureType,
                    caption);
        }

        @Override
        public String toString() {
            return "DocumentUpdateRequest[category=" + category + ", redacted]";
        }
    }

    /** Entry of the document list: the document and what it belongs to (names for the link). */
    record DocumentListItemResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) DocumentResponse document,
            @Schema(description = "Property of the document, its lease or its ticket") Long propertyId,
            String propertyName,
            String leaseReference,
            String ticketTitle,
            String contactName) {

        static DocumentListItemResponse of(DocumentListEntry entry, LocalDate today) {
            return new DocumentListItemResponse(DocumentResponse.of(entry.document(), today), entry.propertyId(),
                    entry.propertyName(), entry.leaseReference(), entry.ticketTitle(), entry.contactName());
        }

        @Override
        public String toString() {
            return "DocumentListItemResponse[id=" + document.id() + ", redacted]";
        }
    }

    record DocumentResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            Long propertyId,
            @Schema(description = "Empty for documents of the whole property") Long unitId,
            String unitName,
            Long contactId,
            Long leaseId,
            Long ticketId,
            @Schema(requiredMode = RequiredMode.REQUIRED) String fileName,
            @Schema(requiredMode = RequiredMode.REQUIRED) String mimeType,
            @Schema(requiredMode = RequiredMode.REQUIRED) long sizeBytes,
            @Schema(requiredMode = RequiredMode.REQUIRED) DocumentCategory category,
            String description,
            LocalDate retentionUntil,
            @Schema(description = "Valid until (requirement 047)") LocalDate validUntil,
            @Schema(description = "Type of a picture (requirement 049)") String pictureType,
            @Schema(description = "Caption of a picture") String caption,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Retained documents cannot be deleted")
            boolean retained,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Shared with the portal (requirement 027)")
            boolean portalVisible,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Who sees it in the portal (requirement 032)")
            PortalAudience portalAudience,
            @Schema(description = "When it was shared with the portal (UTC)") Instant sharedAt,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Upload time (UTC)") Instant createdAt,
            @Schema(description = "The Paperless-ngx document it was filed from (requirement 164)")
            Long paperlessDocumentId,
            @Schema(description = "Processing of the text for the full-text search (requirement 167)")
            DocumentTextStatus textStatus,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "An e-invoice (XRechnung, ZUGFeRD; requirement 182)")
            boolean eInvoice,
            @Schema(description = "The recorded bill this document belongs to (requirement 170)")
            DocumentBillResponse bill,
            @Schema(requiredMode = RequiredMode.REQUIRED) int version) {

        static DocumentResponse of(Document d, LocalDate today) {
            return new DocumentResponse(d.id(), d.target().propertyId(), d.target().unitId(), d.unitName(),
                    d.target().contactId(), d.target().leaseId(), d.target().ticketId(), d.fileName(), d.mimeType(),
                    d.sizeBytes(), d.category(), d.description(), d.retentionUntil(), d.validUntil(), d.pictureType(),
                    d.caption(), d.retainedOn(today), d.portalVisible(), d.portalAudience(), d.sharedAt(),
                    d.createdAt(), d.paperlessDocumentId(), d.textStatus(), d.eInvoice(),
                    d.bill() == null ? null : DocumentBillResponse.of(d.bill()), d.version());
        }

        @Override
        public String toString() {
            return "DocumentResponse[id=" + id + ", redacted]";
        }
    }

    /** The recorded bill a document belongs to (requirement 170, decision 627). */
    record DocumentBillResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            String invoiceNumber,
            LocalDate invoiceDate) {

        static DocumentBillResponse of(DocumentBill bill) {
            return new DocumentBillResponse(bill.id(), bill.invoiceNumber(), bill.invoiceDate());
        }

        @Override
        public String toString() {
            return "DocumentBillResponse[id=" + id + ", redacted]";
        }
    }

    /** The text of a document (requirement 167): personal data like the file. */
    record DocumentTextResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) DocumentTextStatus status,
            @Schema(description = "TEXT_LAYER (read from the PDF) or OCR (recognized, requirement 168)") String source,
            @Schema(description = "The text; empty while it is processed or when none was found") String content,
            @Schema(description = "Pages of the document") Integer pages,
            @Schema(description = "Only the first pages are read (requirement 167: 100)")
            @NotNull Boolean truncated,
            @Schema(description = "Why it failed: ENCRYPTED, UNREADABLE, OCR_FAILED, ERROR …") String problem,
            @Schema(description = "When the text was read or recognized (UTC)") Instant processedAt) {

        static DocumentTextResponse of(DocumentTextRepository.Text text) {
            return new DocumentTextResponse(text.status(), text.source() == null ? null : text.source().name(),
                    text.content(), text.pages(), text.pages() != null && text.pages() > TextLayerReader.MAX_PAGES,
                    text.problem(), text.processedAt());
        }

        @Override
        public String toString() {
            return "DocumentTextResponse[status=" + status + ", redacted]";
        }
    }

    /** How far the texts of the organization's documents are read (organization settings, requirement 167). */
    record DocumentTextProgressResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) int total,
            @Schema(requiredMode = RequiredMode.REQUIRED) int done,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Waiting for or in processing") int working,
            @Schema(requiredMode = RequiredMode.REQUIRED) int failed,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Pictures and types without text") int skipped,
            @Schema(requiredMode = RequiredMode.REQUIRED,
                    description = "Whether this installation recognizes text in scans (requirement 168)")
            boolean ocrAvailable,
            @Schema(description = "Since when the text recognition does not answer (UTC); empty while it does")
            Instant ocrUnreachableSince) {
    }

    /** The prefill of a ticket made from a document (requirement 170, decision 454); every value may be empty. */
    record TicketProposalResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Description or file name") String title,
            @Schema(description = "The property of the document, its lease or its ticket") Long propertyId,
            Long unitId,
            @Schema(description = "The contact of the document or the first tenant of its lease")
            Long reporterContactId,
            String reporterName,
            @Schema(description = "The start of the recognized text (requirement 167)") String description,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Tickets the document belongs to already")
            List<String> linkedTickets) {

        static TicketProposalResponse of(DocumentRepository.TicketProposal p) {
            return new TicketProposalResponse(p.title(), p.propertyId(), p.unitId(), p.reporterContactId(),
                    p.reporterName(), p.description(), p.linkedTickets());
        }

        @Override
        public String toString() {
            return "TicketProposalResponse[propertyId=" + propertyId + ", redacted]";
        }
    }

    record PortalVisibilityRequest(
            @Schema(description = "Tenants only (requirement 027); ignored if an audience is given") Boolean visible,
            @Schema(description = "Who sees it in the portal (requirement 032)") PortalAudience audience,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Version of the loaded document")
            @NotNull Integer version) {

        PortalAudience effective() {
            if (audience != null) {
                return audience;
            }
            return Boolean.TRUE.equals(visible) ? PortalAudience.TENANTS : PortalAudience.NONE;
        }
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }
}
