package org.opentenancy.portal;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;

import org.opentenancy.documents.PortalDocuments.SharedContent;
import org.opentenancy.portal.DispatchController.DispatchDocumentResponse;
import org.opentenancy.portal.DispatchService.PortalDispatchDetails;
import org.opentenancy.shared.api.ApiPaths;
import org.opentenancy.shared.api.PageQuery;
import org.opentenancy.shared.api.PageResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Documents sent by the management (requirement 092): the portal user sees the dispatches addressed to their own
 * contact that are not withdrawn; opening one or downloading its documents stores the first read time.
 */
@RestController
@RequestMapping(ApiPaths.BASE + "/portal/dispatches")
@Tag(name = "Portal")
class PortalDispatchController {

    private final DispatchService service;

    PortalDispatchController(DispatchService service) {
        this.service = service;
    }

    record PortalDispatchResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) String subject,
            String note,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<String> tags,
            @Schema(requiredMode = RequiredMode.REQUIRED) Instant sentAt,
            @Schema(description = "First opening by the portal user; empty while unread") Instant readAt,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<DispatchDocumentResponse> documents) {

        static PortalDispatchResponse of(PortalDispatchDetails d) {
            var dispatch = d.dispatch();
            return new PortalDispatchResponse(dispatch.id(), dispatch.subject(), dispatch.note(), dispatch.tags(),
                    dispatch.sentAt(), dispatch.readAt(),
                    d.documents().stream().map(DispatchDocumentResponse::of).toList());
        }

        @Override
        public String toString() {
            return "PortalDispatchResponse[id=" + id + ", redacted]";
        }
    }

    record PortalDispatchSummary(@Schema(requiredMode = RequiredMode.REQUIRED) int unread) {
    }

    @GetMapping
    @Operation(operationId = "listPortalDispatches", summary = "Documents sent to the portal user, newest first")
    PageResponse<PortalDispatchResponse> list(PortalAuthentication authentication,
            @Valid @ParameterObject PageQuery query) {
        return service.forPortal(authentication.contactId(), query).map(PortalDispatchResponse::of);
    }

    @GetMapping("/summary")
    @Operation(operationId = "getPortalDispatchSummary", summary = "Number of unread dispatches")
    PortalDispatchSummary summary(PortalAuthentication authentication) {
        return new PortalDispatchSummary(service.unread(authentication.contactId()));
    }

    @PostMapping("/{id}/read")
    @Operation(operationId = "markPortalDispatchRead", summary = "Store that the portal user opened the dispatch")
    ResponseEntity<Void> read(PortalAuthentication authentication, @PathVariable long id) {
        service.markRead(authentication.contactId(), id);
        return ResponseEntity.noContent().build();
    }

    @GetMapping(path = "/{id}/documents/{documentId}/content", produces = MediaType.APPLICATION_OCTET_STREAM_VALUE)
    @Operation(operationId = "downloadPortalDispatchDocument", summary = "The file of a document of a dispatch",
            responses = @ApiResponse(responseCode = "200", content = @io.swagger.v3.oas.annotations.media.Content(
                    mediaType = MediaType.APPLICATION_OCTET_STREAM_VALUE,
                    schema = @Schema(type = "string", format = "binary"))))
    ResponseEntity<InputStreamResource> download(PortalAuthentication authentication, @PathVariable long id,
            @PathVariable long documentId) {
        SharedContent content = service.content(authentication.contactId(), id, documentId);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(content.mimeType()))
                .contentLength(content.sizeBytes())
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename(content.fileName(), StandardCharsets.UTF_8).build().toString())
                .header("X-Content-Type-Options", "nosniff")
                .header("Content-Security-Policy", "default-src 'none'; sandbox")
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(new InputStreamResource(content.stream()));
    }
}
