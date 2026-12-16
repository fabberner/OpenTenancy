package org.opentenancy.shared.bulk;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.opentenancy.shared.api.ApiPaths;
import org.opentenancy.shared.api.PageQuery;
import org.opentenancy.shared.api.PageResponse;
import org.opentenancy.shared.bulk.BulkAction.Document;
import org.opentenancy.shared.bulk.BulkRunRepository.Item;
import org.opentenancy.shared.bulk.BulkRunRepository.ItemStatus;
import org.opentenancy.shared.bulk.BulkRunRepository.Run;
import org.opentenancy.shared.bulk.BulkRunRepository.RunStatus;
import org.opentenancy.shared.security.Permissions;
import org.opentenancy.shared.tenant.TenantContext;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Bulk runs (requirement 026): preview, start, stop, progress and results. Every role reads; starting needs
 * {@code BULK_EXECUTE} and the permission of the single action.
 */
@RestController
@RequestMapping(ApiPaths.BASE + "/bulk-runs")
@Tag(name = "Bulk runs")
class BulkRunController {

    private final BulkRunService service;

    BulkRunController(BulkRunService service) {
        this.service = service;
    }

    record PreviewRequest(
            @NotNull BulkKind kind,
            @Schema(description = "Parameters of the kind, e.g. receivedDate, perSquareMeter, justification, "
                    + "periodFrom, channel") Map<@Size(max = 50) String, @Size(max = 2000) String> parameters,
            @Schema(description = "IDs of leases, rent increases, properties or statement runs; empty for the "
                    + "default selection of the kind") @Size(max = BulkRunService.MAX_ITEMS) List<Long> selection) {

        @Override
        public String toString() {
            return "PreviewRequest[kind=" + kind + "]";
        }
    }

    record StartRequest(@NotNull Integer version) {
    }

    record CountsResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) int total,
            @Schema(requiredMode = RequiredMode.REQUIRED) int pending,
            @Schema(requiredMode = RequiredMode.REQUIRED) int done,
            @Schema(requiredMode = RequiredMode.REQUIRED) int skipped,
            @Schema(requiredMode = RequiredMode.REQUIRED) int failed) {
    }

    record BulkRunResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) BulkKind kind,
            @Schema(requiredMode = RequiredMode.REQUIRED) Map<String, String> parameters,
            @Schema(requiredMode = RequiredMode.REQUIRED) RunStatus status,
            Long startedBy,
            String startedByName,
            Instant startedAt,
            Instant finishedAt,
            @Schema(requiredMode = RequiredMode.REQUIRED) Instant createdAt,
            @Schema(requiredMode = RequiredMode.REQUIRED) CountsResponse counts,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Letters written by the done items, per "
                    + "language (requirement 217)") LettersResponse letters,
            @Schema(requiredMode = RequiredMode.REQUIRED) int version) {

        static BulkRunResponse of(Run r) {
            var c = r.counts();
            return new BulkRunResponse(r.id(), r.kind(), r.parameters(), r.status(), r.startedBy(),
                    r.startedByName(), r.startedAt(), r.finishedAt(), r.createdAt(),
                    new CountsResponse(c.total(), c.pending(), c.done(), c.skipped(), c.failed()),
                    new LettersResponse(r.letters().de(), r.letters().en()), r.version());
        }
    }

    record LettersResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) int de,
            @Schema(requiredMode = RequiredMode.REQUIRED) int en) {
    }

    record BulkRunItemResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) BulkTarget targetType,
            @Schema(requiredMode = RequiredMode.REQUIRED) long targetId,
            @Schema(requiredMode = RequiredMode.REQUIRED) String label,
            @Schema(requiredMode = RequiredMode.REQUIRED) ItemStatus status,
            @Schema(description = "Reason of a skip or error code of a failure") String resultCode,
            @Schema(description = "What was created, e.g. the rent increase or the statement run") Long resultId,
            @Schema(requiredMode = RequiredMode.REQUIRED) Map<String, String> details) {

        static BulkRunItemResponse of(Item i) {
            return new BulkRunItemResponse(i.id(), i.targetType(), i.targetId(), i.label(), i.status(),
                    i.resultCode(), i.resultId(), i.details());
        }
    }

    @GetMapping
    @Operation(operationId = "listBulkRuns", summary = "Bulk runs, newest first (previews not confirmed are left out)")
    PageResponse<BulkRunResponse> list(@Valid @ParameterObject PageQuery query,
            @RequestParam(required = false) BulkKind kind) {
        return service.list(kind, query).map(BulkRunResponse::of);
    }

    @GetMapping("/{id}")
    @Operation(operationId = "getBulkRun", summary = "A bulk run with its progress")
    BulkRunResponse get(@PathVariable long id) {
        return BulkRunResponse.of(service.get(id));
    }

    @GetMapping("/{id}/items")
    @Operation(operationId = "listBulkRunItems", summary = "The items of a bulk run with their result, in order")
    PageResponse<BulkRunItemResponse> items(@PathVariable long id, @Valid @ParameterObject PageQuery query,
            @RequestParam(required = false) ItemStatus status) {
        return service.items(id, status, query).map(BulkRunItemResponse::of);
    }

    @PostMapping("/previews")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize(Permissions.BULK_EXECUTE)
    @Operation(operationId = "previewBulkRun",
            summary = "Compute what a bulk run would do per item, without saving anything but the preview")
    BulkRunResponse preview(@Valid @RequestBody PreviewRequest request, Authentication authentication) {
        return BulkRunResponse.of(service.preview(request.kind(), request.parameters(), request.selection(),
                authorities(authentication)));
    }

    @PostMapping("/{id}/start")
    @PreAuthorize(Permissions.BULK_EXECUTE)
    @Operation(operationId = "startBulkRun", summary = "Confirm the preview or continue a stopped run")
    BulkRunResponse start(@PathVariable long id, @Valid @RequestBody StartRequest request,
            Authentication authentication) {
        long userId = TenantContext.currentUser().orElseThrow();
        return BulkRunResponse.of(service.start(id, request.version(), userId, authorities(authentication)));
    }

    @PostMapping("/{id}/stop")
    @PreAuthorize(Permissions.BULK_EXECUTE)
    @Operation(operationId = "stopBulkRun", summary = "Stop after the current item; done items stay done")
    BulkRunResponse stop(@PathVariable long id, Authentication authentication) {
        return BulkRunResponse.of(service.stop(id, authorities(authentication)));
    }

    @PostMapping("/{id}/items/{itemId}/retry")
    @PreAuthorize(Permissions.BULK_EXECUTE)
    @Operation(operationId = "retryBulkRunItem", summary = "Process a failed item once more")
    BulkRunItemResponse retry(@PathVariable long id, @PathVariable long itemId, Authentication authentication) {
        return BulkRunItemResponse.of(service.retry(id, itemId, authorities(authentication)));
    }

    @GetMapping(path = "/{id}/document", produces = MediaType.APPLICATION_PDF_VALUE)
    @Operation(operationId = "getBulkRunDocument", summary = "The file of the run, e.g. all letters as one PDF",
            responses = @ApiResponse(responseCode = "200", content = @Content(mediaType = "application/pdf",
                    schema = @Schema(type = "string", format = "binary"))))
    ResponseEntity<byte[]> document(@PathVariable long id) {
        Document document = service.document(id).orElse(null);
        if (document == null) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(document.fileName()).build().toString())
                .header("X-Content-Type-Options", "nosniff")
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(document.content());
    }

    private static Set<String> authorities(Authentication authentication) {
        return authentication.getAuthorities().stream().map(GrantedAuthority::getAuthority)
                .collect(Collectors.toSet());
    }
}
