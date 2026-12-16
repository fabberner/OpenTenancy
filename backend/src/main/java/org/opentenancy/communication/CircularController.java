package org.opentenancy.communication;

import java.net.URI;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Set;

import org.opentenancy.communication.CircularAudience.Channel;
import org.opentenancy.communication.CircularRepository.Circular;
import org.opentenancy.communication.CircularRepository.Filter;
import org.opentenancy.communication.CircularRepository.Recipient;
import org.opentenancy.communication.CircularService.Draft;
import org.opentenancy.communication.CircularService.Preview;
import org.opentenancy.communication.LetterController.ParagraphResponse;
import org.opentenancy.documents.DocumentArchive.Attachment;
import org.opentenancy.shared.api.ApiPaths;
import org.opentenancy.shared.api.PageQuery;
import org.opentenancy.shared.api.PageResponse;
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
import jakarta.validation.constraints.Size;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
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

/**
 * Circulars to the tenants of a property and stairwell notices (requirement 178). Everyone reads; the roles that write
 * letters send and withdraw.
 */
@RestController
@RequestMapping(ApiPaths.BASE + "/circulars")
@Tag(name = "Circulars")
class CircularController {

    private final CircularService service;

    CircularController(CircularService service) {
        this.service = service;
    }

    record CircularRequest(
            @NotNull Long propertyId,
            @Schema(description = "The circular template the text comes from") Long templateId,
            @NotBlank @Size(max = 200) String subject,
            @NotBlank @Size(max = 10000) String body,
            @Schema(description = "Value of {{circular.date}}") LocalDate eventDate,
            @Schema(description = "Value of {{circular.from}}", type = "string", example = "08:00")
            LocalTime fromTime,
            @Schema(description = "Value of {{circular.to}}", type = "string", example = "12:00") LocalTime toTime,
            @Schema(description = "Value of {{circular.place}}") @Size(max = 200) String place,
            @Schema(description = "Tenants on this date; default today") LocalDate referenceDate,
            @Schema(description = "Shown in the portal from; default today") LocalDate visibleFrom,
            @Schema(description = "Shown in the portal until; default the day after the event date or 14 days")
            LocalDate visibleTo,
            @NotEmpty Set<Channel> channels,
            boolean includeOwners,
            @Schema(description = "Only these buildings (with unitIds: or these units); empty: the whole property")
            Set<Long> buildingIds,
            Set<Long> unitIds,
            Long appointmentId,
            Long inspectionId) {

        Draft draft() {
            return new Draft(propertyId, templateId, subject, body, eventDate, fromTime, toTime, place,
                    referenceDate, visibleFrom, visibleTo, channels, includeOwners,
                    buildingIds == null ? Set.of() : buildingIds, unitIds == null ? Set.of() : unitIds,
                    appointmentId, inspectionId);
        }

        @Override
        public String toString() {
            return "CircularRequest[propertyId=" + propertyId + ", redacted]";
        }
    }

    record HouseholdResponse(Long leaseId, Long contactId,
            @Schema(requiredMode = RequiredMode.REQUIRED) String name,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Empty: the household gets nothing")
            List<Channel> channels,
            @Schema(requiredMode = RequiredMode.REQUIRED) String language) {

        @Override
        public String toString() {
            return "HouseholdResponse[redacted]";
        }
    }

    record CircularPreviewResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) String subject,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<ParagraphResponse> paragraphs,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Placeholders without value")
            List<String> missing,
            @Schema(requiredMode = RequiredMode.REQUIRED) String language,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<HouseholdResponse> households,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "One stairwell notice per building")
            List<String> buildings,
            @Schema(requiredMode = RequiredMode.REQUIRED) LocalDate visibleFrom,
            @Schema(requiredMode = RequiredMode.REQUIRED) LocalDate visibleTo) {

        static CircularPreviewResponse of(Preview p) {
            return new CircularPreviewResponse(p.subject(),
                    p.text().paragraphs().stream().map(ParagraphResponse::of).toList(), p.missing(), p.language(),
                    p.households().stream().map(h -> new HouseholdResponse(h.leaseId(), h.contactId(), h.name(),
                            h.channels().stream().sorted().toList(), h.language())).toList(),
                    p.buildings(), p.visibleFrom(), p.visibleTo());
        }

        @Override
        public String toString() {
            return "CircularPreviewResponse[redacted]";
        }
    }

    record CircularResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) long propertyId,
            @Schema(requiredMode = RequiredMode.REQUIRED) String propertyName,
            @Schema(requiredMode = RequiredMode.REQUIRED) String subject,
            @Schema(requiredMode = RequiredMode.REQUIRED) String body,
            @Schema(requiredMode = RequiredMode.REQUIRED) String language,
            String templateCode,
            @Schema(requiredMode = RequiredMode.REQUIRED) LocalDate referenceDate,
            @Schema(requiredMode = RequiredMode.REQUIRED) LocalDate visibleFrom,
            @Schema(requiredMode = RequiredMode.REQUIRED) LocalDate visibleTo,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<Channel> channels,
            @Schema(requiredMode = RequiredMode.REQUIRED) boolean includeOwners,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<Long> buildingIds,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<Long> unitIds,
            @Schema(requiredMode = RequiredMode.REQUIRED) CircularRepository.Status status,
            Long appointmentId,
            Long inspectionId,
            @Schema(requiredMode = RequiredMode.REQUIRED) boolean hasLetters,
            @Schema(requiredMode = RequiredMode.REQUIRED) boolean hasNotice,
            @Schema(requiredMode = RequiredMode.REQUIRED) Instant createdAt,
            @Schema(requiredMode = RequiredMode.REQUIRED) int recipients,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Portal recipients who opened it")
            int read,
            @Schema(requiredMode = RequiredMode.REQUIRED) int version) {

        static CircularResponse of(Circular c) {
            return new CircularResponse(c.id(), c.propertyId(), c.propertyName(), c.subject(), c.body(),
                    c.language(), c.templateCode(), c.referenceDate(), c.visibleFrom(), c.visibleTo(), c.channels(),
                    c.includeOwners(), c.buildingIds(), c.unitIds(), c.status(), c.appointmentId(), c.inspectionId(),
                    c.lettersDocumentId() != null, c.noticeDocumentId() != null, c.createdAt(), c.recipients(),
                    c.read(), c.version());
        }

        @Override
        public String toString() {
            return "CircularResponse[id=" + id + ", redacted]";
        }
    }

    record CircularRecipientResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            Long leaseId,
            Long contactId,
            @Schema(requiredMode = RequiredMode.REQUIRED) String name,
            @Schema(requiredMode = RequiredMode.REQUIRED) Channel channel,
            @Schema(requiredMode = RequiredMode.REQUIRED) String language,
            @Schema(description = "Email: PENDING, SENT or FAILED") String emailStatus,
            @Schema(description = "Portal: when the recipient opened it") Instant readAt) {

        static CircularRecipientResponse of(Recipient r) {
            return new CircularRecipientResponse(r.id(), r.leaseId(), r.contactId(), r.name(), r.channel(),
                    r.language(), r.emailStatus(), r.readAt());
        }

        @Override
        public String toString() {
            return "CircularRecipientResponse[id=" + id + ", redacted]";
        }
    }

    record WithdrawRequest(@NotNull Integer version) {
    }

    @GetMapping
    @Operation(operationId = "listCirculars", summary = "Sent circulars, newest first")
    PageResponse<CircularResponse> list(@Valid @ParameterObject PageQuery query,
            @RequestParam(required = false) Long propertyId, @RequestParam(required = false) Long appointmentId,
            @RequestParam(required = false) Long inspectionId) {
        return service.list(new Filter(propertyId, appointmentId, inspectionId), query).map(CircularResponse::of);
    }

    @PostMapping("/preview")
    @PreAuthorize(Permissions.LETTER_WRITE)
    @Operation(operationId = "previewCircular", summary = "The rendered text and who gets the circular how")
    CircularPreviewResponse preview(@Valid @RequestBody CircularRequest request) {
        return CircularPreviewResponse.of(service.preview(request.draft()));
    }

    @PostMapping
    @PreAuthorize(Permissions.LETTER_WRITE)
    @Operation(operationId = "sendCircular", summary = "Send a circular through the chosen channels")
    ResponseEntity<CircularResponse> send(@Valid @RequestBody CircularRequest request) {
        long id = service.send(request.draft());
        return ResponseEntity.created(URI.create(ApiPaths.BASE + "/circulars/" + id))
                .body(CircularResponse.of(service.get(id)));
    }

    @GetMapping("/{id}")
    @Operation(operationId = "getCircular", summary = "A sent circular")
    CircularResponse get(@PathVariable long id) {
        return CircularResponse.of(service.get(id));
    }

    @GetMapping("/{id}/recipients")
    @Operation(operationId = "listCircularRecipients", summary = "Households and channels with read and email status")
    List<CircularRecipientResponse> recipients(@PathVariable long id) {
        return service.recipients(id).stream().map(CircularRecipientResponse::of).toList();
    }

    @PostMapping("/{id}/withdraw")
    @PreAuthorize(Permissions.LETTER_WRITE)
    @Operation(operationId = "withdrawCircular", summary = "Remove the circular from the portal")
    CircularResponse withdraw(@PathVariable long id, @Valid @RequestBody WithdrawRequest request) {
        service.withdraw(id, request.version());
        return CircularResponse.of(service.get(id));
    }

    @GetMapping(path = "/{id}/letters.pdf", produces = MediaType.APPLICATION_PDF_VALUE)
    @Operation(operationId = "downloadCircularLetters", summary = "The letters for households without email or portal",
            responses = @ApiResponse(responseCode = "200", content = @Content(
                    mediaType = MediaType.APPLICATION_PDF_VALUE, schema = @Schema(type = "string", format = "binary"))))
    ResponseEntity<byte[]> letters(@PathVariable long id) {
        return pdf(service.file(id, false));
    }

    @GetMapping(path = "/{id}/notice.pdf", produces = MediaType.APPLICATION_PDF_VALUE)
    @Operation(operationId = "downloadCircularNotice", summary = "The stairwell notices, one page per building",
            responses = @ApiResponse(responseCode = "200", content = @Content(
                    mediaType = MediaType.APPLICATION_PDF_VALUE, schema = @Schema(type = "string", format = "binary"))))
    ResponseEntity<byte[]> notice(@PathVariable long id) {
        return pdf(service.file(id, true));
    }

    private static ResponseEntity<byte[]> pdf(Attachment file) {
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(file.fileName()).build().toString())
                .body(file.content());
    }
}
