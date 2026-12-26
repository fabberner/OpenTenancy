package org.opentenancy.communication;

import java.net.URI;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;

import org.opentenancy.communication.LetterRepository.Channel;
import org.opentenancy.communication.LetterRepository.Filter;
import org.opentenancy.communication.LetterRepository.Letter;
import org.opentenancy.communication.LetterService.Draft;
import org.opentenancy.communication.LetterService.Preview;
import org.opentenancy.communication.LetterService.SerialResult;
import org.opentenancy.communication.LetterService.Target;
import org.opentenancy.communication.LetterService.Written;
import org.opentenancy.communication.TemplateRenderer.Paragraph;
import org.opentenancy.organization.UserAuthentication;
import org.opentenancy.shared.api.ApiPaths;
import org.opentenancy.shared.api.PageQuery;
import org.opentenancy.shared.api.PageResponse;
import org.opentenancy.shared.language.Language;
import org.opentenancy.shared.security.Permission;
import org.opentenancy.shared.security.Permissions;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Letters from templates as PDF or email, serial letters to the tenants of a property (requirement 019). Everyone
 * reads; ADMIN, MANAGER and ACCOUNTANT write.
 */
@RestController
@RequestMapping(ApiPaths.BASE)
@Tag(name = "Letters")
class LetterController {

    private final LetterService service;

    LetterController(LetterService service) {
        this.service = service;
    }

    @Schema(name = "LetterDraftRequest")
    record DraftRequest(
            @Schema(description = "The template the text comes from; decides the placeholders") Long templateId,
            @Schema(description = "Without template: the category whose placeholders the text uses")
            TemplateCategory category,
            @NotBlank @Size(max = 200) String subject,
            @NotBlank @Size(max = 10000) String body,
            @Schema(description = "Exactly one of leaseId, contactId, ticketId (its contractor), rentIncreaseId")
            Long leaseId,
            Long contactId,
            Long ticketId,
            Long rentIncreaseId,
            @Schema(description = "de or en; empty: the correspondence language of the recipient")
            @Pattern(regexp = "de|en") String language) {

        Target target() {
            return new Target(leaseId, contactId, ticketId, rentIncreaseId);
        }

        Draft draft() {
            return new Draft(templateId, subject, body);
        }

        @Override
        public String toString() {
            return "DraftRequest[templateId=" + templateId + ", redacted]";
        }
    }

    record LetterRequest(
            @Valid @NotNull DraftRequest draft,
            @NotNull Channel channel,
            @Schema(description = "English letters: also archive and send the German version (decision 163)")
            Boolean attachGermanCopy) {
    }

    record SerialLetterRequest(
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull Long templateId,
            @NotBlank @Size(max = 200) String subject,
            @NotBlank @Size(max = 10000) String body,
            @NotNull Channel channel,
            @Schema(description = "Empty: all current leases of the property") List<Long> leaseIds) {

        @Override
        public String toString() {
            return "SerialLetterRequest[templateId=" + templateId + ", redacted]";
        }
    }

    record SpanResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) String text,
            @Schema(requiredMode = RequiredMode.REQUIRED) boolean bold) {
    }

    record ParagraphResponse(@Schema(requiredMode = RequiredMode.REQUIRED) List<SpanResponse> spans) {

        static ParagraphResponse of(Paragraph p) {
            return new ParagraphResponse(p.spans().stream().map(s -> new SpanResponse(s.text(), s.bold())).toList());
        }
    }

    record LetterPreviewResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Address block") List<String> recipient,
            @Schema(requiredMode = RequiredMode.REQUIRED) String subject,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<ParagraphResponse> paragraphs,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Placeholders without value")
            List<String> missing,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<String> emails,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Recipients without email address")
            List<String> withoutEmail,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Language of this preview: de or en")
            String language,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Correspondence language of the recipient")
            String recipientLanguage,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "The tenants have different languages")
            boolean mixedLanguages) {

        static LetterPreviewResponse of(Preview p) {
            return new LetterPreviewResponse(p.recipient(), p.letter().subject(),
                    p.letter().paragraphs().stream().map(ParagraphResponse::of).toList(),
                    List.copyOf(p.letter().missing()), p.emails(), p.withoutEmail(), p.language().code(),
                    p.recipientLanguage().code(), p.mixedLanguages());
        }

        @Override
        public String toString() {
            return "LetterPreviewResponse[redacted]";
        }
    }

    record LetterResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            Long templateId,
            String templateName,
            Long leaseId,
            String leaseReference,
            Long contactId,
            String contactName,
            Long ticketId,
            Long rentIncreaseId,
            @Schema(requiredMode = RequiredMode.REQUIRED) String subject,
            @Schema(requiredMode = RequiredMode.REQUIRED) Channel channel,
            @Schema(description = "The PDF") Long documentId,
            Long emailId,
            @Schema(description = "Delivery status of the email") EmailStatus emailStatus,
            @Schema(requiredMode = RequiredMode.REQUIRED) Instant createdAt,
            String authorName,
            @Schema(description = "Language of the letter: de or en") String language,
            @Schema(description = "The German version of an English letter") Long germanCopyDocumentId) {

        static LetterResponse of(Letter l, UserAuthentication authentication) {
            return new LetterResponse(l.id(), l.templateId(), l.templateName(), l.leaseId(), l.leaseReference(),
                    l.contactId(), l.contactName(), l.ticketId(), l.rentIncreaseId(),
                    AccessCodeText.shown(l.subject(), authentication), l.channel(),
                    l.documentId(), l.emailId(), l.emailStatus(), l.createdAt(), l.authorName(), l.language(),
                    l.germanCopyDocumentId());
        }

        @Override
        public String toString() {
            return "LetterResponse[id=" + id + ", redacted]";
        }
    }

    record LetterWrittenResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) LetterResponse letter,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Placeholders that were empty")
            List<String> missing,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Tenants who got no email")
            List<String> withoutEmail) {

        static LetterWrittenResponse of(Written w, UserAuthentication authentication) {
            return new LetterWrittenResponse(LetterResponse.of(w.letter(), authentication), w.missing(),
                    w.withoutEmail());
        }

        @Override
        public String toString() {
            return "LetterWrittenResponse[redacted]";
        }
    }

    record SerialLetterResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) List<Long> letterIds,
            @Schema(requiredMode = RequiredMode.REQUIRED) int emailed,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Letters to print and send by post")
            List<Long> postLetterIds,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Letters written in German (requirement 217)")
            int german,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Letters written in English") int english) {

        static SerialLetterResponse of(SerialResult r) {
            return new SerialLetterResponse(r.letterIds(), r.emailed(), r.postLetterIds(), r.german(), r.english());
        }
    }

    @GetMapping("/letters")
    @Operation(operationId = "listLetters", summary = "Written letters, newest first, searchable by subject and "
            + "recipient",
            description = "contactId also finds letters to leases in which the contact is a tenant; propertyId finds "
                    + "the letters of the property's leases, tickets and rent increases; from and to (dates, "
                    + "Europe/Berlin, included) limit the date the letter was written (requirement 218).")
    PageResponse<LetterResponse> list(@Valid @ParameterObject PageQuery query,
            @RequestParam(required = false) Long leaseId,
            @RequestParam(required = false) Long contactId,
            @RequestParam(required = false) Long ticketId,
            @RequestParam(required = false) Long rentIncreaseId,
            @RequestParam(required = false) Channel channel,
            @RequestParam(required = false) Long propertyId,
            @RequestParam(required = false) LocalDate from,
            @RequestParam(required = false) LocalDate to,
            @RequestParam(required = false)
            @Schema(description = "Only email letters with this delivery status; post letters have none")
            EmailStatus emailStatus,
            UserAuthentication authentication) {
        return service.list(
                new Filter(leaseId, contactId, ticketId, rentIncreaseId, channel, propertyId, from, to, emailStatus),
                query)
                .map(l -> LetterResponse.of(l, authentication));
    }

    @GetMapping("/letters/{id}")
    @Operation(operationId = "getLetter", summary = "One letter")
    LetterResponse get(@PathVariable long id, UserAuthentication authentication) {
        return LetterResponse.of(service.get(id), authentication);
    }

    @PostMapping("/letters/preview")
    @PreAuthorize(Permissions.LETTER_WRITE)
    @Operation(operationId = "previewLetter",
            summary = "The letter filled in for the recipient, with placeholders that have no value")
    LetterPreviewResponse preview(@Valid @RequestBody DraftRequest request) {
        return LetterPreviewResponse.of(service.preview(request.target(), request.draft(), request.category(),
                Language.of(request.language()).orElse(null)));
    }

    @PostMapping("/letters")
    @PreAuthorize(Permissions.LETTER_WRITE)
    @Operation(operationId = "writeLetter",
            summary = "Write a letter as PDF (archived with the lease, contact or ticket) or send it by email")
    ResponseEntity<LetterWrittenResponse> write(@Valid @RequestBody LetterRequest request,
            UserAuthentication authentication) {
        requireMayIssueCodes(request.draft().subject(), request.draft().body(), authentication);
        Written written = service.write(request.draft().target(), request.draft().draft(), request.channel(),
                Language.of(request.draft().language()).orElse(null), Boolean.TRUE.equals(request.attachGermanCopy()));
        return ResponseEntity.created(URI.create(ApiPaths.BASE + "/letters/" + written.letter().id()))
                .body(LetterWrittenResponse.of(written, authentication));
    }

    @PostMapping("/contacts/{contactId}/portal/access-letter")
    @PreAuthorize(Permissions.PORTAL_INVITE)
    @Operation(operationId = "writePortalAccessLetter",
            summary = "Write the access code letter of the portal for a tenant or owner, filed with the contact")
    ResponseEntity<LetterWrittenResponse> writePortalAccess(@PathVariable long contactId,
            UserAuthentication authentication) {
        Written written = service.writePortalAccess(contactId);
        return ResponseEntity.created(URI.create(ApiPaths.BASE + "/letters/" + written.letter().id()))
                .body(LetterWrittenResponse.of(written, authentication));
    }

    @PostMapping("/properties/{propertyId}/serial-letters")
    @PreAuthorize(Permissions.LETTER_WRITE)
    @Operation(operationId = "writeSerialLetters",
            summary = "One letter per current lease of the property, as PDF or email")
    SerialLetterResponse serial(@PathVariable long propertyId, @Valid @RequestBody SerialLetterRequest request,
            UserAuthentication authentication) {
        requireMayIssueCodes(request.subject(), request.body(), authentication);
        return SerialLetterResponse.of(service.serial(propertyId, request.leaseIds(),
                new Draft(request.templateId(), request.subject(), request.body()), request.channel()));
    }

    @GetMapping(path = "/letters/pdf", produces = MediaType.APPLICATION_PDF_VALUE)
    @Operation(operationId = "downloadLetters", summary = "The PDFs of several letters as one file for printing",
            responses = @ApiResponse(responseCode = "200", content = @Content(
                    mediaType = MediaType.APPLICATION_PDF_VALUE, schema = @Schema(type = "string", format = "binary"))))
    ResponseEntity<byte[]> pdf(@RequestParam @NotEmpty @Size(max = 500) List<Long> ids,
            UserAuthentication authentication) {
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename("Briefe.pdf").build().toString())
                .body(service.merged(ids, authentication.user().has(Permission.PORTAL_INVITE)));
    }

    /** Writing a letter with an access code creates the code, so it needs the same permission as an invitation. */
    private static void requireMayIssueCodes(String subject, String body, UserAuthentication authentication) {
        boolean code = Stream.of(subject, body).filter(Objects::nonNull)
                .anyMatch(text -> TemplateRenderer.placeholders(text).contains(Placeholders.PORTAL_ACCESS_CODE));
        if (code && !authentication.user().has(Permission.PORTAL_INVITE)) {
            throw new AccessDeniedException("Missing permission " + Permission.PORTAL_INVITE);
        }
    }
}
