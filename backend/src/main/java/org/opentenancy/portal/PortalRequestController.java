package org.opentenancy.portal;

import java.net.URI;
import java.time.LocalDate;
import java.util.List;

import org.opentenancy.communication.LandlordConfirmations;
import org.opentenancy.portal.RequestApi.AttachmentForm;
import org.opentenancy.portal.RequestApi.AttachmentResponse;
import org.opentenancy.portal.RequestApi.MessageRequest;
import org.opentenancy.portal.RequestApi.PortalRequestResponse;
import org.opentenancy.portal.RequestApi.PortalRequestSummary;
import org.opentenancy.portal.RequestApi.RequestCreate;
import org.opentenancy.portal.RequestApi.VersionRequest;
import org.opentenancy.shared.api.ApiPaths;
import org.opentenancy.shared.request.RequestType;
import org.opentenancy.tenancy.PortalOccupantQuery;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Requests of tenants and owners in the portal (requirement 059, decisions 168-172). */
@RestController
@RequestMapping(ApiPaths.BASE + "/portal")
@Tag(name = "Portal")
class PortalRequestController {

    private final PortalRequestService service;
    private final PortalScope scopes;
    private final PortalOccupantQuery occupants;
    private final LandlordConfirmations confirmations;

    PortalRequestController(PortalRequestService service, PortalScope scopes, PortalOccupantQuery occupants,
            LandlordConfirmations confirmations) {
        this.service = service;
        this.scopes = scopes;
        this.occupants = occupants;
        this.confirmations = confirmations;
    }

    record PortalOccupantResponse(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String firstName,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String lastName,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String relationship,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) LocalDate movedInOn) {

        @Override
        public String toString() {
            return "PortalOccupantResponse[id=" + id + ", redacted]";
        }
    }

    @GetMapping("/leases/{leaseId}/occupants")
    @Operation(operationId = "listPortalOccupants", summary = "Co-residents of the lease who have not moved out")
    List<PortalOccupantResponse> occupants(PortalAuthentication authentication, @PathVariable long leaseId) {
        scopes.of(authentication).requireLease(leaseId);
        return occupants.current(leaseId).stream().map(o -> new PortalOccupantResponse(o.id(), o.firstName(),
                o.lastName(), o.relationship(), o.movedInOn())).toList();
    }

    @GetMapping("/leases/{leaseId}/confirmation-persons")
    @Operation(operationId = "listPortalConfirmationPersons",
            summary = "Tenants and co-residents on the day, who may be named in a landlord confirmation")
    List<String> confirmationPersons(PortalAuthentication authentication, @PathVariable long leaseId,
            @RequestParam LocalDate date) {
        scopes.of(authentication).requireLease(leaseId);
        return confirmations.persons(leaseId, date);
    }

    @GetMapping("/request-types")
    @Operation(operationId = "listPortalRequestTypes", summary = "The request types the portal user may use")
    List<RequestType> types(PortalAuthentication authentication) {
        return service.types(authentication);
    }

    @GetMapping("/requests")
    @Operation(operationId = "listPortalRequests",
            summary = "Own requests and those of co-tenants about the shared dwelling, newest first")
    List<PortalRequestSummary> list(PortalAuthentication authentication) {
        return service.listOwn(authentication).stream().map(PortalRequestSummary::of).toList();
    }

    @PostMapping("/requests")
    @Operation(operationId = "createPortalRequest", summary = "Send a request to the management")
    ResponseEntity<PortalRequestResponse> create(PortalAuthentication authentication,
            @Valid @RequestBody RequestCreate request) {
        PortalRequestResponse created = PortalRequestResponse.of(service.submit(authentication, request.type(),
                request.leaseId(), request.propertyId(), request.unitId(), request.payload()));
        return ResponseEntity.created(URI.create(ApiPaths.BASE + "/portal/requests/" + created.id()))
                .body(created);
    }

    @GetMapping("/requests/{id}")
    @Operation(operationId = "getPortalRequest", summary = "A request with its messages and the answer")
    PortalRequestResponse get(PortalAuthentication authentication, @PathVariable long id) {
        return PortalRequestResponse.of(service.getOwn(authentication, id));
    }

    @PostMapping("/requests/{id}/withdrawal")
    @Operation(operationId = "withdrawPortalRequest", summary = "Withdraw an open request")
    PortalRequestResponse withdraw(PortalAuthentication authentication, @PathVariable long id,
            @Valid @RequestBody VersionRequest request) {
        return PortalRequestResponse.of(service.withdraw(authentication, id, request.version()));
    }

    @PostMapping("/requests/{id}/messages")
    @Operation(operationId = "replyPortalRequest",
            summary = "Write a message on an open request; it answers an open question")
    PortalRequestResponse reply(PortalAuthentication authentication, @PathVariable long id,
            @Valid @RequestBody MessageRequest request) {
        return PortalRequestResponse.of(service.reply(authentication, id, request.text()));
    }

    @PostMapping(path = "/requests/{id}/attachments", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(operationId = "addPortalRequestAttachment",
            summary = "Attach a PDF or picture (up to 20 MB, at most 5) to an open own request",
            description = "Pictures are stored re-encoded as JPEG without metadata (no location data).")
    ResponseEntity<AttachmentResponse> attach(PortalAuthentication authentication, @PathVariable long id,
            @Valid @ModelAttribute AttachmentForm form) {
        AttachmentResponse stored = AttachmentResponse.of(service.attach(authentication, id,
                form.file().getOriginalFilename(), form.bytes()));
        return ResponseEntity.created(URI.create(ApiPaths.BASE + "/portal/requests/" + id + "/attachments/"
                + stored.id())).body(stored);
    }

    @GetMapping(path = "/requests/{id}/attachments/{documentId}", produces = MediaType.APPLICATION_OCTET_STREAM_VALUE)
    @Operation(operationId = "downloadPortalRequestAttachment", summary = "The file of an attachment of a request",
            responses = @ApiResponse(responseCode = "200", content = @Content(
                    mediaType = MediaType.APPLICATION_OCTET_STREAM_VALUE,
                    schema = @Schema(type = "string", format = "binary"))))
    ResponseEntity<InputStreamResource> attachment(PortalAuthentication authentication, @PathVariable long id,
            @PathVariable long documentId) {
        return RequestApi.download(service.attachment(authentication, id, documentId));
    }
}
