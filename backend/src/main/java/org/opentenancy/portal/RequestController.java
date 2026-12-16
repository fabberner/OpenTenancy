package org.opentenancy.portal;

import java.util.List;

import org.opentenancy.organization.UserAuthentication;
import org.opentenancy.portal.PortalRequestRepository.Filter;
import org.opentenancy.portal.RequestApi.DecisionRequest;
import org.opentenancy.portal.RequestApi.RequestCountResponse;
import org.opentenancy.portal.RequestApi.RequestResponse;
import org.opentenancy.portal.RequestApi.RequestSummaryResponse;
import org.opentenancy.portal.RequestApi.StaffMessageRequest;
import org.opentenancy.shared.api.ApiPaths;
import org.opentenancy.shared.api.PageQuery;
import org.opentenancy.shared.api.PageResponse;
import org.opentenancy.shared.request.RequestType;
import org.opentenancy.shared.security.Permission;
import org.opentenancy.shared.security.Permissions;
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
import org.springframework.core.io.InputStreamResource;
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

/** Requests from the portal for the management (requirement 059, decisions 169-171). */
@RestController
@RequestMapping(ApiPaths.BASE + "/requests")
@Tag(name = "Requests")
class RequestController {

    private final PortalRequestService service;

    RequestController(PortalRequestService service) {
        this.service = service;
    }

    @GetMapping
    @Operation(operationId = "listRequests", summary = "Requests from the portal, searchable by requester, property "
            + "and lease", description = "Sortable by submittedAt (default: newest first), status, type.")
    PageResponse<RequestSummaryResponse> list(@Valid @ParameterObject PageQuery query,
            @RequestParam(required = false) @Schema(description = "Open (true) or decided and withdrawn (false)")
            Boolean open,
            @RequestParam(required = false) RequestStatus status,
            @RequestParam(required = false) RequestType type,
            @RequestParam(required = false) Long propertyId,
            @RequestParam(required = false) Long leaseId,
            @RequestParam(required = false) Long contactId) {
        return service.list(new Filter(open, status, type, propertyId, leaseId, contactId), query)
                .map(l -> RequestSummaryResponse.of(l.request(), l.openTasks()));
    }

    @GetMapping("/count")
    @Operation(operationId = "countOpenRequests", summary = "The number of open requests, for the menu badge")
    RequestCountResponse count() {
        return new RequestCountResponse(service.countOpen());
    }

    @GetMapping("/{id}")
    @Operation(operationId = "getRequest", summary = "A request with its data, messages, notes and attachments")
    RequestResponse get(@PathVariable long id) {
        return RequestResponse.of(service.get(id));
    }

    @PostMapping("/{id}/review")
    @PreAuthorize(Permissions.REQUEST_DECIDE)
    @Operation(operationId = "reviewRequest", summary = "Mark a submitted request as in review")
    RequestResponse review(@PathVariable long id) {
        return RequestResponse.of(service.review(id));
    }

    @PostMapping("/{id}/messages")
    @PreAuthorize(Permissions.REQUEST_DECIDE)
    @Operation(operationId = "writeRequestMessage",
            summary = "Write a message or question to the requester, or an internal note")
    RequestResponse message(@PathVariable long id, @Valid @RequestBody StaffMessageRequest request) {
        return RequestResponse.of(service.message(id, request.text(), request.isInternal(), request.isQuestion()));
    }

    @PostMapping("/{id}/decision")
    @PreAuthorize(Permissions.REQUEST_DECIDE)
    @Operation(operationId = "decideRequest", summary = "Approve (carrying out the request) or reject a request",
            description = "Rejections need an answer; types with legal declarations need REQUEST_DECIDE_LEGAL.")
    RequestResponse decide(@PathVariable long id, @Valid @RequestBody DecisionRequest request,
            UserAuthentication authentication) {
        boolean legal = authentication.getAuthorities().stream()
                .anyMatch(a -> Permission.REQUEST_DECIDE_LEGAL.name().equals(a.getAuthority()));
        return RequestResponse.of(service.decide(id, request.version(), request.approve(), request.answer(),
                request.decision(), authentication.user().userId(), legal, request.followUpList()));
    }

    record BulkApprovalRequest(
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull @Size(max = 200) List<Long> ids) {
    }

    record BulkApprovalResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) int approved,
            @Schema(requiredMode = RequiredMode.REQUIRED) int skipped) {
    }

    @PostMapping("/bulk-approval")
    @PreAuthorize(Permissions.REQUEST_DECIDE)
    @Operation(operationId = "approvePlausibleRequests",
            summary = "Approve the selected meter reading requests whose readings are all plausible")
    BulkApprovalResponse approvePlausible(@Valid @RequestBody BulkApprovalRequest request,
            UserAuthentication authentication) {
        PortalRequestService.BulkResult result = service.approvePlausible(request.ids(),
                authentication.user().userId());
        return new BulkApprovalResponse(result.approved(), result.skipped());
    }

    @GetMapping(path = "/{id}/attachments/{documentId}", produces = MediaType.APPLICATION_OCTET_STREAM_VALUE)
    @Operation(operationId = "downloadRequestAttachment", summary = "The file of an attachment of a request",
            responses = @ApiResponse(responseCode = "200", content = @Content(
                    mediaType = MediaType.APPLICATION_OCTET_STREAM_VALUE,
                    schema = @Schema(type = "string", format = "binary"))))
    ResponseEntity<InputStreamResource> attachment(@PathVariable long id, @PathVariable long documentId) {
        return RequestApi.download(service.staffAttachment(id, documentId));
    }
}
