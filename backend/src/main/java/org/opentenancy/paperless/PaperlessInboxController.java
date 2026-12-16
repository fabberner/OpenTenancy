package org.opentenancy.paperless;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import org.opentenancy.documents.DocumentCategory;
import org.opentenancy.paperless.PaperlessClient.Download;
import org.opentenancy.paperless.PaperlessInboxRepository.Filing;
import org.opentenancy.paperless.PaperlessInboxService.InboxDocument;
import org.opentenancy.paperless.PaperlessInboxService.InboxPage;
import org.opentenancy.paperless.PaperlessInboxService.Suggestion;
import org.opentenancy.paperless.PaperlessInboxService.Target;
import org.opentenancy.shared.api.ApiPaths;
import org.opentenancy.shared.security.Permissions;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * The document inbox from Paperless-ngx (requirement 164): documents with the inbox tag, read live, filed with a
 * property, unit, contact or lease, or ignored. Without a connection every call answers 409 PAPERLESS_NOT_CONNECTED.
 */
@RestController
@RequestMapping(ApiPaths.BASE + "/paperless/documents")
@Tag(name = "Paperless")
@PreAuthorize(Permissions.DOCUMENT_INBOX)
class PaperlessInboxController {

    record PaperlessSuggestionResponse(
            Long contactId,
            String contactName,
            Long propertyId,
            String propertyName,
            DocumentCategory category) {

        static PaperlessSuggestionResponse of(Suggestion s) {
            return new PaperlessSuggestionResponse(s.contactId(), s.contactName(), s.propertyId(), s.propertyName(),
                    s.category());
        }

        @Override
        public String toString() {
            return "PaperlessSuggestionResponse[redacted]";
        }
    }

    record PaperlessFilingResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "FILED or IGNORED") String outcome,
            @Schema(description = "The document stored in OpenTenancy") Long documentId,
            @Schema(description = "The bill recorded from it (requirement 165)") Long billId,
            @Schema(requiredMode = RequiredMode.REQUIRED,
                    description = "Whether Paperless took the tag change; otherwise it can be tried again")
            boolean tagsUpdated,
            @Schema(requiredMode = RequiredMode.REQUIRED) Instant at) {

        static PaperlessFilingResponse of(Filing f) {
            return f == null ? null : new PaperlessFilingResponse(f.outcome().name(), f.documentId(), f.billId(),
                    f.tagsUpdated(), f.at());
        }
    }

    record PaperlessDocumentResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "The ID in Paperless-ngx") long id,
            String title,
            @Schema(description = "The date of the document in Paperless") LocalDate created,
            @Schema(description = "When it was added to Paperless") Instant added,
            Long correspondentId,
            String correspondent,
            Long documentTypeId,
            String documentType,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Paperless tags except the inbox tag")
            List<String> tags,
            Integer pageCount,
            String mimeType,
            @Schema(requiredMode = RequiredMode.REQUIRED) PaperlessSuggestionResponse suggestion,
            @Schema(description = "Filed or ignored before") PaperlessFilingResponse filing) {

        static PaperlessDocumentResponse of(InboxDocument d) {
            return new PaperlessDocumentResponse(d.id(), d.title(), d.created(), d.added(), d.correspondentId(),
                    d.correspondent(), d.documentTypeId(), d.documentType(), d.tags(), d.pageCount(), d.mimeType(),
                    PaperlessSuggestionResponse.of(d.suggestion()), PaperlessFilingResponse.of(d.filing()));
        }

        @Override
        public String toString() {
            return "PaperlessDocumentResponse[id=" + id + ", redacted]";
        }
    }

    record PaperlessInboxResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) List<PaperlessDocumentResponse> items,
            @Schema(requiredMode = RequiredMode.REQUIRED) int totalItems,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Paperless has no inbox tag yet")
            boolean inboxTagMissing) {

        static PaperlessInboxResponse of(InboxPage page) {
            return new PaperlessInboxResponse(page.items().stream().map(PaperlessDocumentResponse::of).toList(),
                    page.totalItems(), page.inboxTagMissing());
        }
    }

    record PaperlessCountResponse(@Schema(requiredMode = RequiredMode.REQUIRED) int count) {
    }

    record PaperlessFileRequest(
            Long propertyId,
            @Schema(description = "With propertyId: a unit of the property") Long unitId,
            Long contactId,
            Long leaseId,
            @Schema(description = "A ticket made from the document (requirement 170)") Long ticketId,
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull DocumentCategory category,
            @Schema(description = "Empty: the Paperless title") @Size(max = 2000) String description,
            @Schema(description = "File although it was filed before or the same file is stored already")
            boolean confirmed) {

        @Override
        public String toString() {
            return "PaperlessFileRequest[category=" + category + ", redacted]";
        }
    }

    record PaperlessFiledResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long documentId,
            @Schema(requiredMode = RequiredMode.REQUIRED) boolean tagsUpdated) {
    }

    record PaperlessTagsResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED,
                    description = "Whether Paperless took the tag change; otherwise it can be tried again")
            boolean tagsUpdated) {
    }

    record PaperlessBillProposalResponse(
            String title,
            String invoiceNumber,
            LocalDate invoiceDate,
            LocalDate receivedDate,
            BigDecimal grossAmount,
            @Schema(description = "The amount in Paperless when it was not taken over (another currency, unreadable)")
            String amountNotTaken,
            Long vendorContactId,
            String vendorName,
            @Schema(description = "ASSIGNED (remembered) or SIMILAR (similar name)") String vendorSource,
            Long propertyId,
            @Schema(description = "TAG (Paperless tag) or LAST_BILL") String propertySource,
            Long buildingId,
            Long unitId,
            @Schema(description = "Cost type of the vendor's last bill") Long costTypeId,
            @Schema(description = "Whether the vendor's last bill passed anything on; false: it was not apportionable")
            Boolean apportionable,
            @Schema(description = "The correspondent in Paperless") String correspondent,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Custom fields of the connection without a "
                    + "value on the document, or missing in Paperless-ngx (requirement 218)")
            List<PaperlessBillService.MissingField> missingFields,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "The configured names of the missing custom "
                    + "fields, in the order of missingFields, for the hint of the bill dialog")
            List<String> missingFieldNames) {

        static PaperlessBillProposalResponse of(PaperlessBillService.Proposal p) {
            return new PaperlessBillProposalResponse(p.title(), p.invoiceNumber(), p.invoiceDate(), p.receivedDate(),
                    p.grossAmount(), p.amountNotTaken(), p.vendorContactId(), p.vendorName(),
                    p.vendorSource() == null ? null : p.vendorSource().name(), p.propertyId(),
                    p.propertySource() == null ? null : p.propertySource().name(), p.buildingId(), p.unitId(),
                    p.costTypeId(), p.apportionable(), p.correspondent(), p.missingFields(),
                    p.missingFieldNames());
        }

        @Override
        public String toString() {
            return "PaperlessBillProposalResponse[redacted]";
        }
    }

    record PaperlessBillFilingRequest(
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "The bill saved with the file")
            @NotNull Long billId) {
    }

    private final PaperlessInboxService service;
    private final PaperlessBillService bills;

    PaperlessInboxController(PaperlessInboxService service, PaperlessBillService bills) {
        this.service = service;
        this.bills = bills;
    }

    @GetMapping("/{id}/bill-proposal")
    @PreAuthorize(Permissions.DOCUMENT_INBOX + " and " + Permissions.ACCOUNTING_WRITE)
    @Operation(operationId = "getPaperlessBillProposal",
            summary = "Values of the Paperless document for a new bill (requirement 165)")
    PaperlessBillProposalResponse billProposal(@PathVariable long id) {
        return PaperlessBillProposalResponse.of(bills.proposal(id));
    }

    @PostMapping("/{id}/bill-filing")
    @PreAuthorize(Permissions.DOCUMENT_INBOX + " and " + Permissions.ACCOUNTING_WRITE)
    @Operation(operationId = "filePaperlessBill",
            summary = "Record that the document was saved as a bill and switch its tags in Paperless")
    PaperlessTagsResponse billFiling(@PathVariable long id, @Valid @RequestBody PaperlessBillFilingRequest request) {
        return new PaperlessTagsResponse(bills.billFiled(id, request.billId()));
    }

    @GetMapping
    @Operation(operationId = "listPaperlessInbox",
            summary = "The documents with the inbox tag in Paperless-ngx, newest first, with suggestions")
    PaperlessInboxResponse list(@RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
            @RequestParam(required = false) @Size(max = 200) String q) {
        return PaperlessInboxResponse.of(service.list(page, size, q));
    }

    @GetMapping("/count")
    @Operation(operationId = "countPaperlessInbox", summary = "How many documents wait in the inbox (0 without one)")
    PaperlessCountResponse count() {
        return new PaperlessCountResponse(service.count());
    }

    @GetMapping(path = "/{id}/file", produces = MediaType.APPLICATION_OCTET_STREAM_VALUE)
    @Operation(operationId = "getPaperlessDocumentFile", summary = "The file of a Paperless document, for the preview",
            responses = @ApiResponse(responseCode = "200", content = @Content(
                    mediaType = MediaType.APPLICATION_OCTET_STREAM_VALUE,
                    schema = @Schema(type = "string", format = "binary"))))
    ResponseEntity<byte[]> file(@PathVariable long id) {
        Download download = service.file(id);
        // Always a download, never rendered as a page of this origin; the frontend shows previews as blobs.
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(download.contentType()))
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename(PaperlessInboxService.fileName(download, "paperless-" + id),
                                StandardCharsets.UTF_8).build().toString())
                .header("X-Content-Type-Options", "nosniff")
                .header("Content-Security-Policy", "default-src 'none'; sandbox")
                .cacheControl(CacheControl.noStore())
                .body(download.content());
    }

    @GetMapping(path = "/{id}/thumbnail", produces = MediaType.APPLICATION_OCTET_STREAM_VALUE)
    @Operation(operationId = "getPaperlessDocumentThumbnail", summary = "The small preview of a Paperless document",
            responses = @ApiResponse(responseCode = "200", content = @Content(
                    mediaType = MediaType.APPLICATION_OCTET_STREAM_VALUE,
                    schema = @Schema(type = "string", format = "binary"))))
    ResponseEntity<byte[]> thumbnail(@PathVariable long id) {
        Download download = service.thumbnail(id);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(download.contentType()))
                .header("X-Content-Type-Options", "nosniff")
                .header("Content-Security-Policy", "default-src 'none'; sandbox")
                .cacheControl(CacheControl.noStore())
                .body(download.content());
    }

    @PostMapping("/{id}/filing")
    @PreAuthorize(Permissions.DOCUMENT_INBOX + " and " + Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "filePaperlessDocument",
            summary = "File the document with a property, unit, contact or lease and switch its tags in Paperless")
    PaperlessFiledResponse file(@PathVariable long id, @Valid @RequestBody PaperlessFileRequest request) {
        PaperlessInboxService.Filed filed = service.file(id,
                new Target(request.propertyId(), request.unitId(), request.contactId(), request.leaseId(),
                        request.ticketId()),
                request.category(), request.description(), request.confirmed());
        return new PaperlessFiledResponse(filed.documentId(), filed.tagsUpdated());
    }

    @PostMapping("/{id}/ignore")
    @Operation(operationId = "ignorePaperlessDocument",
            summary = "Take the document out of the inbox without filing it (tag \"ignored\" in Paperless)")
    PaperlessTagsResponse ignore(@PathVariable long id) {
        return new PaperlessTagsResponse(service.ignore(id));
    }

    @PostMapping("/{id}/retry-tags")
    @Operation(operationId = "retryPaperlessTags", summary = "Switch the tags in Paperless again after it failed")
    PaperlessTagsResponse retryTags(@PathVariable long id) {
        return new PaperlessTagsResponse(service.retryTags(id));
    }
}
