package org.opentenancy.communication;

import java.time.Clock;
import java.time.Instant;
import java.util.List;

import org.opentenancy.communication.EmailRepository.Email;
import org.opentenancy.communication.EmailRepository.Filter;
import org.opentenancy.shared.api.ApiPaths;
import org.opentenancy.shared.api.ConcurrentModificationException;
import org.opentenancy.shared.api.ConflictException;
import org.opentenancy.shared.api.PageQuery;
import org.opentenancy.shared.api.PageResponse;
import org.opentenancy.shared.api.ProblemCodes;
import org.opentenancy.documents.DocumentArchive;
import org.opentenancy.shared.security.Permissions;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** Sent and queued emails with their delivery status; failed ones can be retried (requirement 019, ADR-014). */
@RestController
@RequestMapping(ApiPaths.BASE)
@Tag(name = "Letters")
class EmailController {

    private final EmailRepository emails;
    private final Clock clock;
    private final DocumentArchive documents;

    EmailController(EmailRepository emails, Clock clock, DocumentArchive documents) {
        this.emails = emails;
        this.clock = clock;
        this.documents = documents;
    }

    record EmailAttachmentResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long documentId,
            @Schema(description = "Empty when the document was deleted since") String fileName) {

        @Override
        public String toString() {
            return "EmailAttachmentResponse[documentId=" + documentId + ", redacted]";
        }
    }

    /** One email of the outbox with its text and attachments (requirement 134). */
    record EmailDetailResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) EmailResponse email,
            @Schema(requiredMode = RequiredMode.REQUIRED) String text,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<EmailAttachmentResponse> attachments) {

        @Override
        public String toString() {
            return "EmailDetailResponse[id=" + email.id() + ", redacted]";
        }
    }

    record EmailResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) EmailSource source,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "ID of the letter, statement, notice …")
            long sourceId,
            Long leaseId,
            String leaseReference,
            Long contactId,
            String contactName,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<String> recipients,
            @Schema(requiredMode = RequiredMode.REQUIRED) String subject,
            @Schema(requiredMode = RequiredMode.REQUIRED) EmailStatus status,
            @Schema(requiredMode = RequiredMode.REQUIRED) int attempts,
            @Schema(description = "Kind of the last error, without personal data") String lastError,
            @Schema(requiredMode = RequiredMode.REQUIRED) Instant createdAt,
            Instant sentAt,
            @Schema(requiredMode = RequiredMode.REQUIRED) int version) {

        static EmailResponse of(Email e) {
            return new EmailResponse(e.id(), e.source(), e.sourceId(), e.leaseId(), e.leaseReference(), e.contactId(),
                    e.contactName(), e.recipients(), e.subject(), e.status(), e.attempts(), e.lastError(),
                    e.createdAt(), e.sentAt(), e.version());
        }

        @Override
        public String toString() {
            return "EmailResponse[id=" + id + ", status=" + status + ", redacted]";
        }
    }

    record EmailRetryRequest(@Schema(requiredMode = RequiredMode.REQUIRED) @NotNull Integer version) {
    }

    @GetMapping("/emails")
    @Operation(operationId = "listEmails", summary = "Emails of the outbox, newest first")
    @Transactional(readOnly = true)
    PageResponse<EmailResponse> list(@Valid @ParameterObject PageQuery query,
            @RequestParam(required = false) EmailStatus status,
            @RequestParam(required = false) EmailSource source,
            @RequestParam(required = false) Long sourceId,
            @RequestParam(required = false) Long leaseId,
            @RequestParam(required = false) Long contactId) {
        return emails.list(new Filter(status, source, sourceId, leaseId, contactId), query).map(EmailResponse::of);
    }

    @GetMapping("/emails/{id}")
    @Operation(operationId = "getEmail", summary = "One email of the outbox with text and attachments")
    @Transactional(readOnly = true)
    EmailDetailResponse get(@PathVariable long id) {
        Email email = emails.find(id).filter(e -> e.source() != EmailSource.INVITATION)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        return new EmailDetailResponse(EmailResponse.of(email), email.text() == null ? "" : email.text(),
                email.attachmentIds().stream().map(documentId -> new EmailAttachmentResponse(documentId,
                        documents.fileName(documentId).orElse(null))).toList());
    }

    @PostMapping("/emails/{id}/retry")
    @PreAuthorize(Permissions.LETTER_WRITE)
    @Operation(operationId = "retryEmail", summary = "Queue a failed email again")
    @Transactional
    EmailResponse retry(@PathVariable long id, @Valid @RequestBody EmailRetryRequest request) {
        Email email = emails.find(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (email.status() != EmailStatus.FAILED) {
            throw new ConflictException(ProblemCodes.EMAIL_NOT_FAILED, "Only failed emails can be retried.");
        }
        if (!emails.retry(id, request.version(), clock.instant())) {
            throw new ConcurrentModificationException();
        }
        return EmailResponse.of(emails.find(id).orElseThrow());
    }
}
