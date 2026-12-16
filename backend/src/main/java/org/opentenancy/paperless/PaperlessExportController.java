package org.opentenancy.paperless;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import org.opentenancy.documents.DocumentCategory;
import org.opentenancy.organization.UserAuthentication;
import org.opentenancy.paperless.PaperlessExportRepository.Failure;
import org.opentenancy.paperless.PaperlessExportRepository.Filter;
import org.opentenancy.paperless.PaperlessExportRepository.Progress;
import org.opentenancy.paperless.PaperlessExportService.Preview;
import org.opentenancy.paperless.PaperlessExportService.SkipReason;
import org.opentenancy.shared.api.ApiPaths;
import org.opentenancy.shared.security.Permission;
import org.opentenancy.shared.security.Permissions;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Sending documents from OpenTenancy to Paperless-ngx (requirement 169, decisions 449–452): some documents by users
 * who may change documents, a bulk export by administrators. Without a connection every call answers 409
 * PAPERLESS_NOT_CONNECTED.
 */
@RestController
@RequestMapping(ApiPaths.BASE + "/paperless")
@Tag(name = "Paperless")
class PaperlessExportController {

    record PaperlessExportRequest(
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotEmpty @Size(max = 500) List<Long> documentIds) {
    }

    record PaperlessBulkExportRequest(
            @Schema(description = "Documents of this property, its units, leases and tickets") Long propertyId,
            DocumentCategory category,
            @Schema(description = "Uploaded from (day in Europe/Berlin)") LocalDate from,
            @Schema(description = "Uploaded until (day in Europe/Berlin)") LocalDate to) {

        Filter filter() {
            return new Filter(propertyId, category == null ? null : category.name(), from, to);
        }
    }

    record PaperlessExportPreviewResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Documents chosen or matching") int total,
            @Schema(requiredMode = RequiredMode.REQUIRED) int toSend,
            @Schema(requiredMode = RequiredMode.REQUIRED,
                    description = "Documents to send with personal data of tenants (decision 452)") int personalData,
            @Schema(requiredMode = RequiredMode.REQUIRED,
                    description = "Not sent, by reason: IN_PAPERLESS, PICTURE, REQUEST_ATTACHMENT, QUEUED")
            Map<SkipReason, Integer> skipped) {

        static PaperlessExportPreviewResponse of(Preview p) {
            return new PaperlessExportPreviewResponse(p.total(), p.toSend(), p.personalData(), p.skipped());
        }
    }

    record PaperlessExportFailureResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long documentId,
            @Schema(requiredMode = RequiredMode.REQUIRED) String fileName,
            @Schema(description = "REFUSED_…, NOT_CONSUMED, NOT_FOUND, TIMEOUT, DELETED") String problem) {

        @Override
        public String toString() {
            return "PaperlessExportFailureResponse[documentId=" + documentId + ", redacted]";
        }
    }

    record PaperlessExportResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) boolean bulk,
            @Schema(requiredMode = RequiredMode.REQUIRED) int total,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Waiting or being sent") int open,
            @Schema(requiredMode = RequiredMode.REQUIRED) int sent,
            @Schema(requiredMode = RequiredMode.REQUIRED) int failed,
            @Schema(requiredMode = RequiredMode.REQUIRED) int skipped,
            Instant finishedAt,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<PaperlessExportFailureResponse> failures) {

        static PaperlessExportResponse of(Progress p, List<Failure> failures) {
            return new PaperlessExportResponse(p.id(), p.bulk(), p.total(), p.open(), p.sent(), p.failed(),
                    p.skipped(), p.finishedAt(), failures.stream()
                            .map(f -> new PaperlessExportFailureResponse(f.documentId(), f.fileName(), f.problem()))
                            .toList());
        }
    }

    private final PaperlessExportService exports;

    PaperlessExportController(PaperlessExportService exports) {
        this.exports = exports;
    }

    @PostMapping("/exports/preview")
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "previewPaperlessExport",
            summary = "What sending these documents to Paperless-ngx would do (requirement 169)")
    PaperlessExportPreviewResponse preview(@Valid @RequestBody PaperlessExportRequest request,
            UserAuthentication authentication) {
        return PaperlessExportPreviewResponse.of(exports.preview(visible(request.documentIds(), authentication)));
    }

    @PostMapping("/exports")
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "createPaperlessExport",
            summary = "Send documents to Paperless-ngx in the background (requirement 169)")
    ResponseEntity<PaperlessExportResponse> create(@Valid @RequestBody PaperlessExportRequest request,
            UserAuthentication authentication) {
        long id = exports.create(visible(request.documentIds(), authentication));
        return ResponseEntity.status(HttpStatus.CREATED).body(response(id));
    }

    @PostMapping("/bulk-exports/preview")
    @PreAuthorize(Permissions.ORGANIZATION_ADMIN)
    @Operation(operationId = "previewPaperlessBulkExport",
            summary = "What a bulk export with these filters would send (administrators, decision 449)")
    PaperlessExportPreviewResponse previewBulk(@Valid @RequestBody PaperlessBulkExportRequest request) {
        return PaperlessExportPreviewResponse.of(exports.preview(request.filter()));
    }

    @PostMapping("/bulk-exports")
    @PreAuthorize(Permissions.ORGANIZATION_ADMIN)
    @Operation(operationId = "createPaperlessBulkExport",
            summary = "Send all documents matching the filters to Paperless-ngx (administrators, decision 449)")
    ResponseEntity<PaperlessExportResponse> createBulk(@Valid @RequestBody PaperlessBulkExportRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(response(exports.create(request.filter())));
    }

    @GetMapping("/exports/current")
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "getCurrentPaperlessExport",
            summary = "The export running now or finished in the last minutes; 204 if there is none")
    ResponseEntity<PaperlessExportResponse> current() {
        return exports.current().map(p -> ResponseEntity.ok(PaperlessExportResponse.of(p, exports.failures(p.id()))))
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    @GetMapping("/exports/{id}")
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "getPaperlessExport", summary = "Progress of an export with the documents that failed")
    PaperlessExportResponse get(@PathVariable long id) {
        return response(id);
    }

    @PostMapping("/exports/{id}/retry")
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "retryPaperlessExport", summary = "Send the documents of an export again that failed")
    PaperlessExportResponse retry(@PathVariable long id) {
        exports.retry(id);
        return response(id);
    }

    private PaperlessExportResponse response(long id) {
        return PaperlessExportResponse.of(exports.progress(id), exports.failures(id));
    }

    /** Documents of contacts only for users who may see them (decision 71); others are left out. */
    private List<Long> visible(List<Long> documentIds, UserAuthentication authentication) {
        return authentication.user().has(Permission.PERSONAL_DATA_READ) ? documentIds
                : exports.withoutContactDocuments(documentIds);
    }
}
