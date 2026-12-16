package org.opentenancy.portal;

import java.net.URI;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import org.opentenancy.organization.UserAuthentication;
import org.opentenancy.portal.DispatchRepository.Candidate;
import org.opentenancy.portal.DispatchRepository.Dispatch;
import org.opentenancy.portal.DispatchRepository.DispatchDocument;
import org.opentenancy.portal.DispatchRepository.Filter;
import org.opentenancy.portal.DispatchRepository.Recipient;
import org.opentenancy.portal.DispatchService.Details;
import org.opentenancy.portal.DispatchService.NewDispatch;
import org.opentenancy.portal.DispatchService.RecipientChoice;
import org.opentenancy.shared.api.ApiPaths;
import org.opentenancy.shared.api.PageQuery;
import org.opentenancy.shared.api.PageResponse;
import org.opentenancy.shared.security.Permission;
import org.opentenancy.shared.security.Permissions;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.format.annotation.DateTimeFormat;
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
 * Documents sent to tenants and owners in the portals (requirement 092). Every staff user sees the list; names and
 * read times of recipients need PERSONAL_DATA_READ; sending and withdrawing need PORTAL_INVITE, as sharing a document
 * with the portal.
 */
@RestController
@RequestMapping(ApiPaths.BASE + "/dispatches")
@Tag(name = "Dispatches")
class DispatchController {

    private final DispatchService service;

    DispatchController(DispatchService service) {
        this.service = service;
    }

    enum DispatchStatus {
        ACTIVE,
        WITHDRAWN
    }

    record RecipientChoiceRequest(
            @Size(max = DispatchService.MAX_RECIPIENTS) List<Long> contactIds,
            @Size(max = 100) List<Long> leaseIds,
            @Schema(description = "All current tenants of this property") Long tenantsOfPropertyId,
            @Schema(description = "Only the tenants of these units of tenantsOfPropertyId") @Size(max = 500)
            List<Long> unitIds,
            @Schema(description = "All current owners of this property") Long ownersOfPropertyId) {

        RecipientChoice toChoice() {
            return new RecipientChoice(contactIds, leaseIds, tenantsOfPropertyId, unitIds, ownersOfPropertyId);
        }
    }

    record DispatchRequest(
            @Schema(description = "Property for the filter of the list; derived from the recipients when empty")
            Long propertyId,
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull @Size(max = DispatchService.SUBJECT_MAX)
            String subject,
            @Size(max = DispatchService.NOTE_MAX) String note,
            @Size(max = DispatchService.MAX_TAGS) List<String> tags,
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull @Size(min = 1, max = DispatchService.MAX_DOCUMENTS)
            List<Long> documentIds,
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull @Valid RecipientChoiceRequest recipients) {

        @Override
        public String toString() {
            return "DispatchRequest[redacted]";
        }
    }

    record WithdrawRequest(@Schema(requiredMode = RequiredMode.REQUIRED) @NotNull Integer version) {
    }

    record CandidateResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long contactId,
            @Schema(requiredMode = RequiredMode.REQUIRED) String name,
            @Schema(requiredMode = RequiredMode.REQUIRED) boolean portalAccess,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "An email address for the notice is known")
            boolean email) {

        static CandidateResponse of(Candidate c) {
            return new CandidateResponse(c.contactId(), c.name(), c.portalAccess(), c.email());
        }

        @Override
        public String toString() {
            return "CandidateResponse[redacted]";
        }
    }

    record DispatchResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            Long propertyId,
            String propertyName,
            @Schema(requiredMode = RequiredMode.REQUIRED) String subject,
            String note,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<String> tags,
            @Schema(requiredMode = RequiredMode.REQUIRED) int documentsSent,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Documents sent and not deleted since")
            int documentsPresent,
            @Schema(requiredMode = RequiredMode.REQUIRED) Instant sentAt,
            String sentByName,
            @Schema(requiredMode = RequiredMode.REQUIRED) DispatchStatus status,
            Instant withdrawnAt,
            String withdrawnByName,
            @Schema(requiredMode = RequiredMode.REQUIRED) int recipients,
            @Schema(requiredMode = RequiredMode.REQUIRED) int readers,
            @Schema(requiredMode = RequiredMode.REQUIRED) int version) {

        static DispatchResponse of(Dispatch d) {
            return new DispatchResponse(d.id(), d.propertyId(), d.propertyName(), d.subject(), d.note(), d.tags(),
                    d.documentsSent(), d.documentsPresent(), d.sentAt(), d.sentByName(),
                    d.withdrawn() ? DispatchStatus.WITHDRAWN : DispatchStatus.ACTIVE, d.withdrawnAt(),
                    d.withdrawnByName(), d.recipients(), d.readers(), d.version());
        }

        @Override
        public String toString() {
            return "DispatchResponse[id=" + id + ", redacted]";
        }
    }

    record DispatchDocumentResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long documentId,
            @Schema(requiredMode = RequiredMode.REQUIRED) String fileName,
            @Schema(requiredMode = RequiredMode.REQUIRED) String mimeType,
            @Schema(requiredMode = RequiredMode.REQUIRED) long sizeBytes,
            @Schema(requiredMode = RequiredMode.REQUIRED) String category) {

        static DispatchDocumentResponse of(DispatchDocument d) {
            return new DispatchDocumentResponse(d.documentId(), d.fileName(), d.mimeType(), d.sizeBytes(),
                    d.category());
        }

        @Override
        public String toString() {
            return "DispatchDocumentResponse[id=" + documentId + ", redacted]";
        }
    }

    record RecipientResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long contactId,
            @Schema(requiredMode = RequiredMode.REQUIRED) String name,
            Long leaseId,
            String leaseReference,
            @Schema(requiredMode = RequiredMode.REQUIRED) boolean portalAccess,
            Instant notifiedAt,
            Instant readAt) {

        static RecipientResponse of(Recipient r) {
            return new RecipientResponse(r.contactId(), r.name(), r.leaseId(), r.leaseReference(), r.portalAccess(),
                    r.notifiedAt(), r.readAt());
        }

        @Override
        public String toString() {
            return "RecipientResponse[contact=" + contactId + ", redacted]";
        }
    }

    record DispatchDetailsResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) DispatchResponse dispatch,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<DispatchDocumentResponse> documents,
            @Schema(requiredMode = RequiredMode.REQUIRED,
                    description = "Empty without PERSONAL_DATA_READ; the dispatch has the numbers")
            List<RecipientResponse> recipients) {

        static DispatchDetailsResponse of(Details d, boolean personalData) {
            return new DispatchDetailsResponse(DispatchResponse.of(d.dispatch()),
                    d.documents().stream().map(DispatchDocumentResponse::of).toList(),
                    personalData ? d.recipients().stream().map(RecipientResponse::of).toList() : List.of());
        }
    }

    @GetMapping
    @Operation(operationId = "listDispatches", summary = "Dispatches of documents to the portals, newest first",
            description = "Search in the subject; sortable by sentAt and subject.")
    PageResponse<DispatchResponse> list(@Valid @ParameterObject PageQuery query,
            @RequestParam(required = false) Long propertyId,
            @RequestParam(required = false) @Size(max = 50) String tag,
            @RequestParam(required = false) DispatchStatus status,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @Schema(description = "Only dispatches not read by every recipient")
            @RequestParam(defaultValue = "false") boolean unread) {
        Filter filter = new Filter(propertyId, tag, status == null ? null : status == DispatchStatus.WITHDRAWN,
                from, to, unread);
        return service.list(filter, query).map(DispatchResponse::of);
    }

    @GetMapping("/{id}")
    @Operation(operationId = "getDispatch", summary = "A dispatch with its documents and recipients")
    DispatchDetailsResponse get(@PathVariable long id, UserAuthentication authentication) {
        return DispatchDetailsResponse.of(service.get(id), personalData(authentication));
    }

    @PostMapping("/recipients")
    @PreAuthorize(Permissions.PORTAL_INVITE)
    @Operation(operationId = "resolveDispatchRecipients",
            summary = "The contacts a recipient choice resolves to, with portal access and email")
    List<CandidateResponse> recipients(@Valid @RequestBody RecipientChoiceRequest request) {
        return service.candidates(request.toChoice()).stream().map(CandidateResponse::of).toList();
    }

    @PostMapping
    @PreAuthorize(Permissions.PORTAL_INVITE)
    @Operation(operationId = "sendDispatch", summary = "Send documents to the portals of the recipients")
    ResponseEntity<DispatchDetailsResponse> send(@Valid @RequestBody DispatchRequest request,
            UserAuthentication authentication) {
        long id = service.send(new NewDispatch(request.propertyId(), request.subject(), request.note(),
                request.tags(), request.documentIds(), request.recipients().toChoice()));
        return ResponseEntity.created(URI.create(ApiPaths.BASE + "/dispatches/" + id))
                .body(DispatchDetailsResponse.of(service.get(id), personalData(authentication)));
    }

    @PostMapping("/{id}/withdraw")
    @PreAuthorize(Permissions.PORTAL_INVITE)
    @Operation(operationId = "withdrawDispatch", summary = "Hide the dispatch in the portals; it stays listed")
    DispatchDetailsResponse withdraw(@PathVariable long id, @Valid @RequestBody WithdrawRequest request,
            UserAuthentication authentication) {
        return DispatchDetailsResponse.of(service.withdraw(id, request.version()), personalData(authentication));
    }

    private static boolean personalData(UserAuthentication authentication) {
        return authentication.user().has(Permission.PERSONAL_DATA_READ);
    }
}
