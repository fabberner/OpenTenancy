package org.opentenancy.transfer;

import java.io.InputStream;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import org.opentenancy.organization.UserAuthentication;
import org.opentenancy.shared.api.ApiPaths;
import org.opentenancy.shared.security.Permissions;
import org.opentenancy.transfer.TransferRepository.Kind;
import org.opentenancy.transfer.TransferRepository.Status;
import org.opentenancy.transfer.TransferRepository.Transfer;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import io.swagger.v3.oas.annotations.parameters.RequestBody;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Full export and import of the organization (requirement 155, ADR-048, decision 409): administrators queue an export
 * and download it for 24 hours, or upload an export into an empty organization.
 */
@RestController
@RequestMapping(ApiPaths.BASE + "/transfers")
@Tag(name = "Transfers")
@PreAuthorize(Permissions.ORGANIZATION_ADMIN)
class TransferController {

    record TransferResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) Kind kind,
            @Schema(requiredMode = RequiredMode.REQUIRED) Status status,
            Long sizeBytes,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Rows per table; \"<table>.skipped\": rows an import "
                    + "could not take over, \"document.downloadOnly\": documents kept as download only, "
                    + "\"document.missing\": documents exported without their file")
            Map<String, Integer> counts,
            @Schema(description = "Problem code of a failed transfer") String problem,
            String startedByName,
            @Schema(requiredMode = RequiredMode.REQUIRED) Instant createdAt,
            Instant finishedAt,
            @Schema(description = "Until when an export can be downloaded") Instant expiresAt,
            @Schema(requiredMode = RequiredMode.REQUIRED) boolean downloadable,
            @Schema(description = "File of an automatic export in the folder; null when it was deleted as too old")
            String fileName) {

        static TransferResponse of(Transfer t) {
            return new TransferResponse(t.id(), t.kind(), t.status(), t.sizeBytes(), t.counts(), t.problem(),
                    t.startedByName(), t.createdAt(), t.finishedAt(), t.expiresAt(),
                    t.kind() == Kind.EXPORT && t.status() == Status.DONE && t.storageKey() != null,
                    t.fileName());
        }
    }

    record TransferOverviewResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) List<TransferResponse> transfers,
            @Schema(requiredMode = RequiredMode.REQUIRED,
                    description = "Whether the organization has no data, so an export can be imported")
            boolean importPossible) {
    }

    private final TransferService service;

    TransferController(TransferService service) {
        this.service = service;
    }

    @GetMapping
    @Operation(operationId = "listTransfers", summary = "The last exports and imports of the organization")
    TransferOverviewResponse list() {
        return new TransferOverviewResponse(service.list().stream().map(TransferResponse::of).toList(),
                service.empty());
    }

    @PostMapping("/exports")
    @Operation(operationId = "requestExport", summary = "Queue a full export of the organization as ZIP")
    ResponseEntity<TransferResponse> export(UserAuthentication authentication) {
        return ResponseEntity.status(HttpStatus.ACCEPTED)
                .body(TransferResponse.of(service.requestExport(authentication.user().userId())));
    }

    @PostMapping(path = "/imports", consumes = "application/zip")
    @Operation(operationId = "requestImport",
            summary = "Upload a full export (the ZIP as request body) and import it into this empty organization",
            requestBody = @RequestBody(required = true, content = @Content(mediaType = "application/zip",
                    schema = @Schema(type = "string", format = "binary"))))
    ResponseEntity<TransferResponse> importExport(UserAuthentication authentication, HttpServletRequest request,
            @Parameter(description = "Password of an export protected with one")
            @RequestHeader(name = "X-Export-Password", required = false) String password) throws java.io.IOException {
        try (InputStream body = request.getInputStream()) {
            return ResponseEntity.status(HttpStatus.ACCEPTED)
                    .body(TransferResponse.of(service.requestImport(authentication.user().userId(), body, password)));
        }
    }

    @GetMapping(path = "/{id}/content", produces = "application/zip")
    @Operation(operationId = "downloadExport", summary = "The ZIP of a finished export")
    ResponseEntity<InputStreamResource> download(@PathVariable long id) {
        return ResponseEntity.ok().contentType(MediaType.parseMediaType("application/zip"))
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename("opentenancy-export-" + id + ".zip").build().toString())
                .body(new InputStreamResource(service.download(id)));
    }
}
