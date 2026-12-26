package org.opentenancy.communication;

import java.net.URI;
import java.time.Instant;
import java.util.List;

import org.opentenancy.accounting.OnlineMandates.PendingMandate;
import org.opentenancy.communication.ConfirmationRepository.Recipient;
import org.opentenancy.communication.ConfirmationRepository.Request;
import org.opentenancy.communication.ConfirmationRepository.Status;
import org.opentenancy.communication.ConfirmationService.Closed;
import org.opentenancy.communication.ConfirmationService.Confirmation;
import org.opentenancy.communication.ConfirmationService.Origin;
import org.opentenancy.communication.ConfirmationService.PublicConfirmation;
import org.opentenancy.communication.ConfirmationService.SendCommand;
import org.opentenancy.communication.ConfirmationService.StaffRecipient;
import org.opentenancy.communication.ConfirmationService.StaffRequest;
import org.opentenancy.organization.CurrentUser;
import org.opentenancy.organization.UserAuthentication;
import org.opentenancy.shared.api.ApiPaths;
import org.opentenancy.shared.api.FieldValidationException;
import org.opentenancy.shared.security.Permission;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Confirmation by link (requirement 185, decisions 531–535): staff send documents of a lease or contact for
 * confirmation and follow the answers; recipients answer without account under
 * {@code /api/v1/public/confirmations/{token}}. Unknown links answer 404.
 */
@RestController
@Tag(name = "Confirmations")
class ConfirmationController {

    private static final String PUBLIC = ApiPaths.BASE + "/public/confirmations/{token}";
    private static final String ANY_SENDER =
            "hasAnyAuthority('MASTER_DATA_WRITE', 'LETTER_WRITE', 'ACCOUNTING_WRITE')";

    private final ConfirmationService service;

    ConfirmationController(ConfirmationService service) {
        this.service = service;
    }

    record ConfirmationLinkRequest(
            @NotNull ConfirmationKind kind,
            @Schema(description = "The PDF to confirm; not for SEPA mandates (the form is generated)") Long documentId,
            Long leaseId,
            Long contactId,
            @Schema(description = "The rent increase (RENT_INCREASE) or the pending mandate (SEPA_MANDATE)")
            Long subjectId,
            @NotEmpty @Size(max = 10) List<Long> recipientContactIds,
            @Size(max = 2000) String message) {
    }

    record ConfirmationLinkRecipientResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) long contactId,
            @Schema(requiredMode = RequiredMode.REQUIRED) String contactName,
            @Schema(requiredMode = RequiredMode.REQUIRED) Status status,
            @Schema(requiredMode = RequiredMode.REQUIRED) Instant sentAt,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "The link went out by email")
            boolean emailed,
            Instant openedAt,
            Instant remindedAt,
            Instant answeredAt,
            String typedName,
            String declineReason,
            @Schema(description = "The confirmed PDF with the proof page") Long resultDocumentId,
            @Schema(description = "The link while it is open; empty when the installation cannot decrypt it, and "
                    + "for users who may not send documents for confirmation")
            String link) {

        static ConfirmationLinkRecipientResponse of(StaffRecipient s, boolean withLinks) {
            Recipient r = s.recipient();
            return new ConfirmationLinkRecipientResponse(r.id(), r.contactId(), r.contactName(), r.status(), r.sentAt(),
                    r.emailed(), r.openedAt(), r.remindedAt(), r.answeredAt(), r.typedName(), r.declineReason(),
                    r.resultDocumentId(), withLinks ? s.link() : null);
        }

        @Override
        public String toString() {
            return "ConfirmationLinkRecipientResponse[id=" + id + ", status=" + status + ", redacted]";
        }
    }

    record ConfirmationLinkResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) ConfirmationKind kind,
            @Schema(requiredMode = RequiredMode.REQUIRED) long documentId,
            @Schema(requiredMode = RequiredMode.REQUIRED) String title,
            Long leaseId,
            Long contactId,
            Long subjectId,
            String message,
            @Schema(requiredMode = RequiredMode.REQUIRED) Instant createdAt,
            Instant withdrawnAt,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<ConfirmationLinkRecipientResponse> recipients) {

        static ConfirmationLinkResponse of(StaffRequest s, boolean withLinks) {
            Request r = s.request();
            return new ConfirmationLinkResponse(r.id(), r.kind(), r.documentId(), r.title(), r.leaseId(), r.contactId(),
                    r.subjectId(), r.message(), r.createdAt(), r.withdrawnAt(),
                    s.recipients().stream().map(p -> ConfirmationLinkRecipientResponse.of(p, withLinks)).toList());
        }

        @Override
        public String toString() {
            return "ConfirmationLinkResponse[id=" + id + ", kind=" + kind + ", redacted]";
        }
    }

    record PublicMandateResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) String reference,
            @Schema(requiredMode = RequiredMode.REQUIRED) String creditor,
            @Schema(description = "The account holder recorded so far") String debtorName) {

        @Override
        public String toString() {
            return "PublicMandateResponse[redacted]";
        }
    }

    record PublicConfirmationResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) ConfirmationKind kind,
            @Schema(requiredMode = RequiredMode.REQUIRED) String title,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "The text the recipient confirms")
            String statement,
            String message,
            @Schema(requiredMode = RequiredMode.REQUIRED) String recipientName,
            @Schema(requiredMode = RequiredMode.REQUIRED) String management,
            String managementEmail,
            @Schema(requiredMode = RequiredMode.REQUIRED) Status status,
            @Schema(requiredMode = RequiredMode.REQUIRED) Instant validUntil,
            @Schema(requiredMode = RequiredMode.REQUIRED) boolean actionsAllowed,
            @Schema(description = "Why no answer is possible any more") Closed closed,
            Instant answeredAt,
            PublicMandateResponse mandate) {

        static PublicConfirmationResponse of(PublicConfirmation v) {
            PendingMandate m = v.mandate();
            return new PublicConfirmationResponse(v.request().kind(), v.request().title(), v.statement(),
                    v.request().message(), v.recipient().contactName(), v.management().name(),
                    v.management().email(), v.recipient().status(),
                    v.recipient().sentAt().plus(ConfirmationService.VALIDITY), v.actionsAllowed(), v.closed(),
                    v.recipient().answeredAt(),
                    m == null ? null : new PublicMandateResponse(m.reference(), m.creditor(), m.debtorName()));
        }

        @Override
        public String toString() {
            return "PublicConfirmationResponse[kind=" + kind + ", redacted]";
        }
    }

    record PublicConfirmRequest(
            @NotNull @Size(max = 200) String typedName,
            @NotNull Boolean accepted,
            @Schema(description = "Signature drawn on screen as PNG data URL") String signature,
            @Size(max = 70) String accountHolder,
            @Size(max = 40) String iban) {

        @Override
        public String toString() {
            return "PublicConfirmRequest[redacted]";
        }
    }

    record PublicConfirmationDeclineRequest(@NotNull @Size(max = 1000) String reason) {

        @Override
        public String toString() {
            return "PublicConfirmationDeclineRequest[redacted]";
        }
    }

    // Staff

    @PostMapping(ApiPaths.BASE + "/confirmations")
    @PreAuthorize(ANY_SENDER)
    @Operation(operationId = "sendForConfirmation",
            summary = "Send a document of a lease or contact for confirmation by link")
    ResponseEntity<ConfirmationLinkResponse> send(@Valid @RequestBody ConfirmationLinkRequest body,
            UserAuthentication authentication) {
        requireSender(body.kind(), authentication);
        StaffRequest created = service.send(new SendCommand(body.kind(), body.documentId(), body.leaseId(),
                body.contactId(), body.subjectId(), body.recipientContactIds(), body.message()),
                authentication.user().has(Permission.PERSONAL_DATA_READ));
        return ResponseEntity.created(URI.create(ApiPaths.BASE + "/confirmations/" + created.request().id()))
                .body(ConfirmationLinkResponse.of(created, true));
    }

    @GetMapping(ApiPaths.BASE + "/confirmations")
    @Operation(operationId = "listConfirmations", summary = "Confirmations of a lease or contact, newest first")
    List<ConfirmationLinkResponse> list(@Parameter @RequestParam(required = false) Long leaseId,
            @Parameter @RequestParam(required = false) Long contactId, UserAuthentication authentication) {
        if ((leaseId == null) == (contactId == null)) {
            throw new FieldValidationException("leaseId", "LeaseOrContact");
        }
        return service.list(leaseId, contactId).stream()
                .map(r -> ConfirmationLinkResponse.of(r, maySend(authentication.user()))).toList();
    }

    @PostMapping(ApiPaths.BASE + "/confirmations/{id}/withdraw")
    @PreAuthorize(ANY_SENDER)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(operationId = "withdrawConfirmation", summary = "Withdraw the request; open links stop working")
    void withdraw(@PathVariable long id) {
        service.withdraw(id);
    }

    @PostMapping(ApiPaths.BASE + "/confirmation-recipients/{id}/resend")
    @PreAuthorize(ANY_SENDER)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(operationId = "resendConfirmation",
            summary = "A new link for the recipient, sent again; the 14 days start again")
    void resend(@PathVariable long id) {
        service.resend(id);
    }

    // Public

    @GetMapping(PUBLIC)
    @Operation(operationId = "getPublicConfirmation", summary = "The document to confirm of a link")
    ResponseEntity<PublicConfirmationResponse> view(@PathVariable String token, HttpServletRequest request) {
        return service.view(token, request.getRemoteAddr()).map(PublicConfirmationResponse::of)
                .map(body -> ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(body))
                .orElse(ResponseEntity.notFound().build());
    }

    @GetMapping(path = PUBLIC + "/document", produces = MediaType.APPLICATION_PDF_VALUE)
    @Operation(operationId = "getPublicConfirmationDocument", summary = "The PDF to confirm",
            responses = @ApiResponse(responseCode = "200", content = @Content(
                    mediaType = MediaType.APPLICATION_PDF_VALUE, schema = @Schema(type = "string", format = "binary"))))
    ResponseEntity<byte[]> document(@PathVariable String token, HttpServletRequest request) {
        return service.document(token, request.getRemoteAddr())
                .map(file -> ResponseEntity.ok().contentType(MediaType.APPLICATION_PDF)
                        .cacheControl(CacheControl.noStore())
                        .header("X-Content-Type-Options", "nosniff")
                        .header(HttpHeaders.CONTENT_DISPOSITION, "inline").body(file.content()))
                .orElse(ResponseEntity.notFound().build());
    }

    @PostMapping(PUBLIC + "/confirm")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(operationId = "confirmPublicConfirmation",
            summary = "Confirm with the typed name, optionally signed; SEPA mandates with holder and IBAN")
    void confirm(@PathVariable String token, @Valid @RequestBody PublicConfirmRequest body,
            HttpServletRequest request) {
        service.confirm(token, new Confirmation(body.typedName(), Boolean.TRUE.equals(body.accepted()),
                body.signature(), body.accountHolder(), body.iban()), origin(request));
    }

    @PostMapping(PUBLIC + "/decline")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(operationId = "declinePublicConfirmation", summary = "Decline with a reason")
    void decline(@PathVariable String token, @Valid @RequestBody PublicConfirmationDeclineRequest body,
            HttpServletRequest request) {
        service.decline(token, body.reason(), origin(request));
    }

    private static Origin origin(HttpServletRequest request) {
        return new Origin(request.getRemoteAddr(), request.getHeader(HttpHeaders.USER_AGENT));
    }

    /** Whether the user may send any kind; only they see the links, which stand for the recipient. */
    static boolean maySend(CurrentUser user) {
        return user.has(Permission.MASTER_DATA_WRITE) || user.has(Permission.LETTER_WRITE)
                || user.has(Permission.ACCOUNTING_WRITE);
    }

    /** Who may send depends on the kind (requirement 185): protocols, letters, mandates. */
    private static void requireSender(ConfirmationKind kind, UserAuthentication authentication) {
        Permission needed = switch (kind) {
            case HANDOVER, KEY_RECEIPT, HOUSE_RULES -> Permission.MASTER_DATA_WRITE;
            case RENT_INCREASE, DOCUMENT -> Permission.LETTER_WRITE;
            case SEPA_MANDATE -> Permission.ACCOUNTING_WRITE;
        };
        if (!authentication.user().has(needed)) {
            throw new AccessDeniedException("Missing permission " + needed);
        }
    }
}
