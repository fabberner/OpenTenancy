package org.opentenancy.mail;

import java.time.Instant;
import java.util.List;

import org.opentenancy.communication.Correspondence.Place;
import org.opentenancy.mail.MailConnector.Attachment;
import org.opentenancy.mail.MailConnector.Summary;
import org.opentenancy.mail.MailboxRepository.AuthKind;
import org.opentenancy.mail.MailboxRepository.Mailbox;
import org.opentenancy.mail.MailboxRepository.Security;
import org.opentenancy.mail.MailboxRepository.Settings;
import org.opentenancy.organization.CurrentUser;
import org.opentenancy.organization.UserAuthentication;
import org.opentenancy.shared.api.ApiPaths;
import org.opentenancy.shared.tenant.TenantContext;
import org.opentenancy.shared.api.FieldValidationException;
import org.opentenancy.shared.security.Permission;
import org.opentenancy.shared.security.Permissions;
import org.opentenancy.shared.validation.EmailAddress;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Mailboxes and their inbox (requirement 158, ADR-049): the shared mailboxes of the organization and the user's own;
 * messages are read live from the server. Every staff user reaches it; who may do what is decided per mailbox.
 */
@RestController
@RequestMapping(ApiPaths.BASE + "/mailboxes")
@Tag(name = "Mailboxes")
class MailboxController {

    record MailboxRequest(
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotBlank @Email(regexp = EmailAddress.REGEXP) @Size(max = 200)
            String address,
            @Size(max = 200) String displayName,
            @Schema(description = "Shared mailbox of the organization (administrators); otherwise the user's own")
            boolean shared,
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotBlank @Size(max = 200) String imapHost,
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull @Min(1) @Max(65535) Integer imapPort,
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull Security imapSecurity,
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotBlank @Size(max = 200) String smtpHost,
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull @Min(1) @Max(65535) Integer smtpPort,
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull Security smtpSecurity,
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotBlank @Size(max = 200) String username,
            @Schema(description = "Required for a new mailbox; empty on update keeps the stored one")
            @Size(max = 500) String password,
            @Schema(description = "Required for updates") Integer version) {

        Settings settings() {
            return new Settings(address.strip(), displayName == null || displayName.isBlank() ? null
                    : displayName.strip(), AuthKind.PASSWORD, imapHost.strip(), imapPort, imapSecurity,
                    smtpHost.strip(), smtpPort, smtpSecurity, username.strip());
        }

        @Override
        public String toString() {
            return "MailboxRequest[redacted]";
        }
    }

    record MailboxResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) String address,
            String displayName,
            @Schema(requiredMode = RequiredMode.REQUIRED) AuthKind authKind,
            @Schema(requiredMode = RequiredMode.REQUIRED) boolean shared,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Whether the user may change it")
            boolean manageable,
            @Schema(requiredMode = RequiredMode.REQUIRED) String imapHost,
            @Schema(requiredMode = RequiredMode.REQUIRED) int imapPort,
            @Schema(requiredMode = RequiredMode.REQUIRED) Security imapSecurity,
            @Schema(requiredMode = RequiredMode.REQUIRED) String smtpHost,
            @Schema(requiredMode = RequiredMode.REQUIRED) int smtpPort,
            @Schema(requiredMode = RequiredMode.REQUIRED) Security smtpSecurity,
            @Schema(requiredMode = RequiredMode.REQUIRED) String username,
            @Schema(requiredMode = RequiredMode.REQUIRED) boolean signInStored,
            Instant lastCheckedAt,
            @Schema(description = "AUTHENTICATION, CONNECTION, NOT_FOUND or OTHER") String lastProblem,
            @Schema(requiredMode = RequiredMode.REQUIRED,
                    description = "Sends the emails of the application (requirement 218)") boolean systemSender,
            @Schema(requiredMode = RequiredMode.REQUIRED) int version) {

        static MailboxResponse of(Mailbox m, CurrentUser user) {
            boolean manageable = !m.shared() || user.permissions().contains(Permission.ORGANIZATION_ADMIN);
            return new MailboxResponse(m.id(), m.address(), m.displayName(), m.authKind(), m.shared(), manageable,
                    m.imapHost(), m.imapPort(), m.imapSecurity(), m.smtpHost(), m.smtpPort(), m.smtpSecurity(),
                    m.username(), m.secret() != null, m.lastCheckedAt(), m.lastProblem(), m.systemSender(),
                    m.version());
        }
    }

    record MessageSummaryResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long uid,
            @Schema(requiredMode = RequiredMode.REQUIRED) String from,
            @Schema(requiredMode = RequiredMode.REQUIRED) String fromAddress,
            @Schema(requiredMode = RequiredMode.REQUIRED) String subject,
            Instant date,
            @Schema(requiredMode = RequiredMode.REQUIRED) boolean seen,
            @Schema(requiredMode = RequiredMode.REQUIRED) boolean attachments,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Taken into the correspondence")
            boolean takenOver) {

        static MessageSummaryResponse of(Summary s) {
            return new MessageSummaryResponse(s.uid(), s.from(), s.fromAddress(), s.subject(), s.date(), s.seen(),
                    s.attachments(), s.takenOver());
        }

        @Override
        public String toString() {
            return "MessageSummaryResponse[uid=" + uid + ", redacted]";
        }
    }

    record MessagePageResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) List<MessageSummaryResponse> items,
            @Schema(requiredMode = RequiredMode.REQUIRED) int totalItems) {
    }

    record AttachmentInfoResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) int index,
            String fileName,
            @Schema(requiredMode = RequiredMode.REQUIRED) String contentType,
            @Schema(requiredMode = RequiredMode.REQUIRED) int size,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "XRechnung or ZUGFeRD invoice (requirement 182)")
            boolean eInvoice) {

        static AttachmentInfoResponse of(Attachment a) {
            return new AttachmentInfoResponse(a.index(), a.fileName(), a.contentType(), a.size(), a.eInvoice());
        }
    }

    record MessageResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long uid,
            @Schema(requiredMode = RequiredMode.REQUIRED) String from,
            @Schema(requiredMode = RequiredMode.REQUIRED) String fromAddress,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<String> to,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<String> cc,
            @Schema(requiredMode = RequiredMode.REQUIRED) String subject,
            Instant date,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Plain text; HTML emails reduced to text")
            String text,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<AttachmentInfoResponse> attachments,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Taken into the correspondence")
            boolean takenOver,
            @Schema(description = "The Message-ID header, for replies") String messageId) {

        static MessageResponse of(MailConnector.Content c) {
            return new MessageResponse(c.uid(), c.from(), c.fromAddress(), c.to(), c.cc(), c.subject(), c.date(),
                    c.text(), c.attachments().stream().map(AttachmentInfoResponse::of).toList(), c.takenOver(),
                    c.messageId());
        }

        @Override
        public String toString() {
            return "MessageResponse[uid=" + uid + ", redacted]";
        }
    }

    record SeenRequest(@Schema(requiredMode = RequiredMode.REQUIRED) boolean seen) {
    }

    record MoveRequest(
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "One of the mailbox's other folders")
            @NotBlank @Size(max = 500) String target) {
    }

    private final MailboxService service;
    private final MailSendService sender;

    private final MailOAuth oauth;
    private final String publicUrl;

    MailboxController(MailboxService service, MailSendService sender, MailOAuth oauth,
            @Value("${app.public-url}") String publicUrl) {
        this.service = service;
        this.sender = sender;
        this.oauth = oauth;
        this.publicUrl = publicUrl.endsWith("/") ? publicUrl.substring(0, publicUrl.length() - 1) : publicUrl;
    }

    @GetMapping
    @Operation(operationId = "listMailboxes", summary = "The shared mailboxes (with PERSONAL_DATA_READ) and the own")
    List<MailboxResponse> list(UserAuthentication authentication) {
        CurrentUser user = authentication.user();
        return service.visible(user).stream().map(m -> MailboxResponse.of(m, user)).toList();
    }

    @PostMapping("/test")
    @Operation(operationId = "testMailbox", summary = "Sign in to IMAP and SMTP with settings that are not saved yet")
    ResponseEntity<Void> test(UserAuthentication authentication, @Valid @RequestBody MailboxRequest request) {
        service.test(authentication.user(), request.settings(), request.password());
        return ResponseEntity.noContent().build();
    }

    @PostMapping
    @Operation(operationId = "createMailbox", summary = "Connect a mailbox")
    ResponseEntity<MailboxResponse> create(UserAuthentication authentication,
            @Valid @RequestBody MailboxRequest request) {
        CurrentUser user = authentication.user();
        return ResponseEntity.status(HttpStatus.CREATED).body(MailboxResponse.of(
                service.create(user, request.shared(), request.settings(), request.password()), user));
    }

    @PutMapping("/{id}")
    @Operation(operationId = "updateMailbox",
            summary = "Change a mailbox; an empty password keeps the stored one while servers and ports stay")
    MailboxResponse update(UserAuthentication authentication, @PathVariable long id,
            @Valid @RequestBody MailboxRequest request) {
        CurrentUser user = authentication.user();
        return MailboxResponse.of(service.update(user, id, request.version() == null ? -1 : request.version(),
                request.settings(), request.password()), user);
    }

    @DeleteMapping("/{id}")
    @Operation(operationId = "deleteMailbox", summary = "Disconnect a mailbox (the mails stay on the server)")
    ResponseEntity<Void> delete(UserAuthentication authentication, @PathVariable long id,
            @RequestParam int version) {
        service.delete(authentication.user(), id, version);
        return ResponseEntity.noContent().build();
    }

    record SystemSenderRequest(
            @Schema(description = "A shared mailbox of the organization; empty: the mail server of the installation")
            Long mailboxId) {
    }

    @PutMapping("/system-sender")
    @PreAuthorize(Permissions.ORGANIZATION_ADMIN)
    @Operation(operationId = "setSystemSenderMailbox",
            summary = "Choose the shared mailbox that sends the emails of the application (requirement 218)")
    ResponseEntity<Void> systemSender(UserAuthentication authentication, @RequestBody SystemSenderRequest request) {
        service.systemSender(authentication.user(), request.mailboxId());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{id}/check")
    @Operation(operationId = "checkMailbox", summary = "Sign in with the stored settings and record the result")
    MailboxResponse check(UserAuthentication authentication, @PathVariable long id) {
        CurrentUser user = authentication.user();
        return MailboxResponse.of(service.check(user, id), user);
    }

    record PlaceDto(Long propertyId, Long unitId, Long contactId, Long leaseId) {

        Place toPlace() {
            int set = (propertyId == null ? 0 : 1) + (unitId == null ? 0 : 1) + (contactId == null ? 0 : 1)
                    + (leaseId == null ? 0 : 1);
            if (set != 1) {
                throw new FieldValidationException("places", "OneObject");
            }
            return new Place(propertyId, unitId, contactId, leaseId);
        }
    }

    record ForwardDto(
            @Schema(description = "The folder of the email; empty: INBOX") @Size(max = 500) String folder,
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull Long uid,
            @Schema(description = "Indexes of the attachments sent along") @Size(max = 50)
            List<@NotNull @Min(0) Integer> attachments) {
    }

    record SendRequest(
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull @Size(min = 1, max = 20)
            List<@NotBlank @Email(regexp = EmailAddress.REGEXP) @Size(max = 200) String> to,
            @Size(max = 20) List<@NotBlank @Email(regexp = EmailAddress.REGEXP) @Size(max = 200) String> cc,
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotBlank @Size(max = 200) String subject,
            @Size(max = 20_000) String text,
            @Schema(description = "Documents sent as attachments, e.g. the PDF of a letter") @Size(max = 20)
            List<@NotNull Long> documentIds,
            @Schema(description = "Where the email is kept; empty: at the contacts with a recipient's address")
            @Size(max = 20) List<@Valid PlaceDto> places,
            @Schema(description = "The Message-ID of the email answered") @Size(max = 998) String inReplyTo,
            @Schema(description = "Forwards attachments of an email of this mailbox (requirement 218)") @Valid
            ForwardDto forward) {

        MailSendService.Outgoing outgoing() {
            return new MailSendService.Outgoing(to, cc == null ? List.of() : cc, subject.strip(), text,
                    documentIds == null ? List.of() : documentIds,
                    places == null ? List.of() : places.stream().map(PlaceDto::toPlace).toList(), inReplyTo,
                    forward == null ? null : new MailSendService.Forward(forward.folder() == null
                            || forward.folder().isBlank() ? "INBOX" : forward.folder(), forward.uid(),
                            forward.attachments() == null ? List.of() : forward.attachments()));
        }

        @Override
        public String toString() {
            return "SendRequest[redacted]";
        }
    }

    record SentResponse(@Schema(description = "The note of the correspondence; empty when no place was known")
            Long noteId) {
    }

    @PostMapping("/{id}/send")
    @PreAuthorize(Permissions.LETTER_WRITE + " and " + Permissions.PERSONAL_DATA_READ)
    @Operation(operationId = "sendMailboxEmail",
            summary = "Send an email with documents through the mailbox; kept in Sent and in the correspondence")
    SentResponse send(UserAuthentication authentication, @PathVariable long id,
            @Valid @RequestBody SendRequest request) {
        return new SentResponse(sender.send(authentication.user(), id, request.outgoing()).noteId());
    }

    record OAuthStartRequest(
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull MailOAuth.Provider provider,
            @Schema(description = "A shared mailbox of the organization (administrators)") boolean shared,
            @Size(max = 200) String displayName,
            @Schema(description = "Sign in again for this mailbox") Long mailboxId) {
    }

    record OAuthStartResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "The provider's login page") String url) {
    }

    @GetMapping("/oauth/providers")
    @Operation(operationId = "listMailboxOAuthProviders",
            summary = "The providers the operator registered for signing in mailboxes (requirement 161)")
    List<MailOAuth.Provider> oauthProviders() {
        return service.oauthProviders();
    }

    @PostMapping("/oauth/start")
    @Operation(operationId = "startMailboxOAuth",
            summary = "Start signing in a Microsoft 365 or Google mailbox; open the returned address in the browser")
    OAuthStartResponse startOAuth(UserAuthentication authentication, @Valid @RequestBody OAuthStartRequest request) {
        return new OAuthStartResponse(service.startOAuth(authentication.user(), request.provider(), request.shared(),
                request.displayName() == null || request.displayName().isBlank() ? null
                        : request.displayName().strip(), request.mailboxId()));
    }

    /**
     * The provider sends the browser back here (no bearer token): the state names the user who started the sign-in;
     * the browser goes on to the inbox with the result.
     */
    @GetMapping(MailOAuth.CALLBACK_PATH_IN_API)
    @Operation(operationId = "completeMailboxOAuth", summary = "Return address of the provider's login (browser)")
    ResponseEntity<Void> oauthCallback(@RequestParam(required = false) String code,
            @RequestParam(required = false) String state, @RequestParam(required = false) String error) {
        MailOAuth.Pending started = oauth.take(state);
        String target;
        if (started == null || code == null || error != null) {
            target = "/inbox?oauth=failed";
        } else {
            try {
                long id = TenantContext.callAsUser(started.tenantId(), started.userId(),
                        () -> service.completeOAuth(started, code));
                target = "/inbox?oauth=connected&mailbox=" + id;
            } catch (RuntimeException _) {
                target = "/inbox?oauth=failed";
            }
        }
        return ResponseEntity.status(HttpStatus.FOUND).location(java.net.URI.create(publicUrl + target)).build();
    }

    @GetMapping("/{id}/folders")
    @Operation(operationId = "listMailboxFolders", summary = "The folders of the mailbox, the inbox first")
    List<String> folders(UserAuthentication authentication, @PathVariable long id) {
        return service.folders(authentication.user(), id);
    }

    @GetMapping("/{id}/messages")
    @Operation(operationId = "listMailboxMessages", summary = "A page of messages of a folder, newest first")
    MessagePageResponse messages(UserAuthentication authentication, @PathVariable long id,
            @RequestParam(defaultValue = "INBOX") String folder, @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size, @RequestParam(required = false) String q) {
        var result = service.messages(authentication.user(), id, folder, page, size, q);
        return new MessagePageResponse(result.items().stream().map(MessageSummaryResponse::of).toList(),
                result.total());
    }

    @GetMapping("/{id}/messages/{uid}")
    @Operation(operationId = "getMailboxMessage", summary = "One message as text; reading marks it as seen")
    MessageResponse message(UserAuthentication authentication, @PathVariable long id, @PathVariable long uid,
            @RequestParam(defaultValue = "INBOX") String folder) {
        return MessageResponse.of(service.message(authentication.user(), id, folder, uid));
    }

    @PutMapping("/{id}/messages/{uid}/seen")
    @Operation(operationId = "setMailboxMessageSeen", summary = "Mark a message as read or unread")
    ResponseEntity<Void> seen(UserAuthentication authentication, @PathVariable long id, @PathVariable long uid,
            @RequestParam(defaultValue = "INBOX") String folder, @RequestBody SeenRequest request) {
        service.seen(authentication.user(), id, folder, uid, request.seen());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{id}/messages/{uid}/move")
    @Operation(operationId = "moveMailboxMessage",
            summary = "Move a message into another folder of the mailbox (requirement 218)",
            description = "400 (field target) for an unknown folder or the source itself; 409 MAIL_MOVE_UNSUPPORTED "
                    + "when the server knows neither MOVE nor UIDPLUS.")
    ResponseEntity<Void> move(UserAuthentication authentication, @PathVariable long id, @PathVariable long uid,
            @RequestParam(defaultValue = "INBOX") String folder, @Valid @RequestBody MoveRequest request) {
        service.move(authentication.user(), id, folder, uid, request.target());
        return ResponseEntity.noContent().build();
    }

    @GetMapping(path = "/{id}/messages/{uid}/eml", produces = "message/rfc822")
    @Operation(operationId = "downloadMailboxMessage",
            summary = "The whole message as .eml file, e.g. to take it into the correspondence",
            responses = @ApiResponse(responseCode = "200", content = @Content(mediaType = "message/rfc822",
                    schema = @Schema(type = "string", format = "binary"))))
    ResponseEntity<byte[]> eml(UserAuthentication authentication, @PathVariable long id, @PathVariable long uid,
            @RequestParam(defaultValue = "INBOX") String folder) {
        return ResponseEntity.ok().contentType(MediaType.parseMediaType("message/rfc822"))
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename("email.eml")
                        .build().toString())
                .body(service.raw(authentication.user(), id, folder, uid));
    }

    @PutMapping("/{id}/messages/{uid}/taken-over")
    @PreAuthorize(Permissions.LETTER_WRITE + " and " + Permissions.PERSONAL_DATA_READ)
    @Operation(operationId = "markMailboxMessageTakenOver",
            summary = "Mark a message as taken into the correspondence (IMAP keyword \"OpenTenancy\")")
    ResponseEntity<Void> takenOver(UserAuthentication authentication, @PathVariable long id, @PathVariable long uid,
            @RequestParam(defaultValue = "INBOX") String folder) {
        service.markTakenOver(authentication.user(), id, folder, uid);
        return ResponseEntity.noContent().build();
    }

    @GetMapping(path = "/{id}/messages/{uid}/attachments/{index}",
            produces = MediaType.APPLICATION_OCTET_STREAM_VALUE)
    @Operation(operationId = "downloadMailboxAttachment", summary = "The file of an attachment",
            responses = @ApiResponse(responseCode = "200", content = @Content(
                    mediaType = MediaType.APPLICATION_OCTET_STREAM_VALUE,
                    schema = @Schema(type = "string", format = "binary"))))
    ResponseEntity<byte[]> attachment(UserAuthentication authentication, @PathVariable long id,
            @PathVariable long uid, @PathVariable int index, @RequestParam(defaultValue = "INBOX") String folder) {
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_OCTET_STREAM)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename("attachment")
                        .build().toString())
                .body(service.attachment(authentication.user(), id, folder, uid, index));
    }
}
