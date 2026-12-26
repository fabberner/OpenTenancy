package org.opentenancy.tickets;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import org.opentenancy.organization.UserAuthentication;
import org.opentenancy.shared.api.ApiPaths;
import org.opentenancy.shared.security.Permission;
import org.opentenancy.shared.security.Permissions;
import org.opentenancy.tickets.ContractorOrderRepository.Message;
import org.opentenancy.tickets.ContractorOrderRepository.Slot;
import org.opentenancy.tickets.ContractorOrderRepository.Status;
import org.opentenancy.tickets.ContractorOrderService.PhotoUpload;
import org.opentenancy.tickets.ContractorOrderService.PublicOrder;
import org.opentenancy.tickets.ContractorOrderService.SlotProposal;
import org.opentenancy.tickets.ContractorOrderService.StaffOrder;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * The contractor link (requirement 184, ADR-058): staff endpoints on the ticket and the public endpoints of the link
 * under {@code /api/v1/public/orders/{token}}. Unknown or expired links answer 404.
 */
@RestController
@Tag(name = "Contractor orders")
class ContractorOrderController {

    private static final String PUBLIC = ApiPaths.BASE + "/public/orders/{token}";

    private final ContractorOrderService service;

    ContractorOrderController(ContractorOrderService service) {
        this.service = service;
    }

    record ContractorSlotResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) Instant startsAt,
            @Schema(requiredMode = RequiredMode.REQUIRED) Instant endsAt,
            @Schema(requiredMode = RequiredMode.REQUIRED) boolean confirmed) {

        static List<ContractorSlotResponse> of(List<Slot> slots) {
            return slots.stream().map(s -> new ContractorSlotResponse(s.id(), s.startsAt(), s.endsAt(),
                    s.confirmed())).toList();
        }
    }

    record ContractorMessageResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) Instant at,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Written by the contractor")
            boolean fromContractor,
            @Schema(requiredMode = RequiredMode.REQUIRED) String text) {

        static List<ContractorMessageResponse> of(List<Message> messages) {
            return messages.stream().map(m -> new ContractorMessageResponse(m.at(), m.fromContractor(), m.text()))
                    .toList();
        }

        @Override
        public String toString() {
            return "ContractorMessageResponse[redacted]";
        }
    }

    record ContractorOrderResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) long contactId,
            @Schema(requiredMode = RequiredMode.REQUIRED) String contactName,
            @Schema(requiredMode = RequiredMode.REQUIRED) Status status,
            String declineReason,
            @Schema(requiredMode = RequiredMode.REQUIRED) Instant sentAt,
            @Schema(description = "The link; empty without TASK_WRITE and when the "
                    + "installation cannot decrypt it") String link,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<ContractorSlotResponse> slots,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<ContractorMessageResponse> messages,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "The reporter agreed to pass the contact on")
            boolean contactConsent,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Staff released the reporter's contact")
            boolean contactRelease,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "The link was emailed now")
            boolean emailSent) {

        static ContractorOrderResponse of(StaffOrder s) {
            return of(s, true);
        }

        static ContractorOrderResponse of(StaffOrder s, boolean withLink) {
            var o = s.order();
            return new ContractorOrderResponse(o.id(), o.contactId(), o.contactName(), o.status(), o.declineReason(),
                    o.sentAt(), withLink ? s.link() : null, ContractorSlotResponse.of(s.slots()),
                    ContractorMessageResponse.of(s.messages()), s.release().consent(), s.release().release(),
                    s.emailSent());
        }

        @Override
        public String toString() {
            return "ContractorOrderResponse[id=" + id + ", redacted]";
        }
    }

    record ContractorTextRequest(@NotNull @Size(min = 1, max = 2000) String text) {

        @Override
        public String toString() {
            return "ContractorTextRequest[redacted]";
        }
    }

    record ContactReleaseRequest(@NotNull Boolean release) {
    }

    record PublicOrderResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "False: the order was cancelled")
            boolean active,
            @Schema(requiredMode = RequiredMode.REQUIRED) boolean actionsAllowed,
            @Schema(requiredMode = RequiredMode.REQUIRED) String reference,
            @Schema(requiredMode = RequiredMode.REQUIRED) Status status,
            String title,
            String description,
            String address,
            String unitName,
            String note,
            BigDecimal costLimit,
            LocalDate reportedAt,
            @Schema(requiredMode = RequiredMode.REQUIRED) String management,
            String managementEmail,
            @Schema(description = "Only with the reporter's consent or released by staff") String tenantName,
            String tenantPhone,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<Long> photoIds,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<ContractorSlotResponse> slots,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<ContractorMessageResponse> messages) {

        static PublicOrderResponse of(PublicOrder p) {
            var t = p.ticket();
            if (!p.active()) {
                return new PublicOrderResponse(false, false, t.reference(), p.order().status(), null, null, null,
                        null, null, null, null, p.management().name(), p.management().email(), null, null,
                        List.of(), List.of(), List.of());
            }
            return new PublicOrderResponse(true, p.actionsAllowed(), t.reference(), p.order().status(), t.title(),
                    t.description(), p.address(), t.unitName(), p.note(), t.costLimit(), t.reportedAt(),
                    p.management().name(), p.management().email(),
                    p.tenant() == null ? null : p.tenant().name(), p.tenant() == null ? null : p.tenant().phone(),
                    p.photos(), ContractorSlotResponse.of(p.slots()), ContractorMessageResponse.of(p.messages()));
        }

        @Override
        public String toString() {
            return "PublicOrderResponse[redacted]";
        }
    }

    record PublicDeclineRequest(@NotNull @Size(min = 1, max = 1000) String reason) {
    }

    record PublicSlot(@NotNull Instant startsAt, @NotNull Instant endsAt) {
    }

    record PublicSlotsRequest(@NotNull @Size(min = 1, max = 3) List<@Valid @NotNull PublicSlot> slots) {
    }

    // Staff

    @PostMapping(ApiPaths.BASE + "/tickets/{id}/contractor-link")
    @PreAuthorize(Permissions.TASK_WRITE)
    @Operation(operationId = "sendContractorLink",
            summary = "Send (or renew) the link of the order to the contractor of the ticket")
    ContractorOrderResponse sendLink(@PathVariable long id) {
        return ContractorOrderResponse.of(service.sendLink(id));
    }

    @GetMapping(ApiPaths.BASE + "/tickets/{id}/contractor-order")
    @Operation(operationId = "getContractorOrder", summary = "The contractor order of the ticket, if a link was sent")
    ResponseEntity<ContractorOrderResponse> order(@PathVariable long id, UserAuthentication authentication) {
        boolean withLink = authentication.user().has(Permission.TASK_WRITE);
        return service.ofTicket(id).map(o -> ContractorOrderResponse.of(o, withLink)).map(ResponseEntity::ok)
                .orElse(ResponseEntity.noContent().build());
    }

    @PostMapping(ApiPaths.BASE + "/contractor-orders/{id}/slots/{slotId}/confirm")
    @PreAuthorize(Permissions.TASK_WRITE)
    @Operation(operationId = "confirmContractorSlot",
            summary = "Confirm a proposed date: an appointment of the ticket with contractor and reporter")
    ContractorOrderResponse confirm(@PathVariable long id, @PathVariable long slotId) {
        return ContractorOrderResponse.of(service.confirm(id, slotId));
    }

    @PostMapping(ApiPaths.BASE + "/tickets/{id}/contractor-order/messages")
    @PreAuthorize(Permissions.TASK_WRITE)
    @Operation(operationId = "writeToContractor", summary = "A message to the contractor, emailed with the link")
    ContractorOrderResponse message(@PathVariable long id, @Valid @RequestBody ContractorTextRequest request) {
        return ContractorOrderResponse.of(service.message(id, request.text().strip()));
    }

    @PutMapping(ApiPaths.BASE + "/tickets/{id}/contact-release")
    @PreAuthorize(Permissions.TASK_WRITE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(operationId = "setTicketContactRelease",
            summary = "Release the reporter's name and phone for the contractor (or withdraw it)")
    void release(@PathVariable long id, @Valid @RequestBody ContactReleaseRequest request) {
        service.release(id, request.release());
    }

    // Public

    @GetMapping(PUBLIC)
    @Operation(operationId = "getPublicOrder", summary = "The order of a contractor link")
    ResponseEntity<PublicOrderResponse> view(@PathVariable String token, HttpServletRequest request) {
        return service.view(token, request.getRemoteAddr()).map(PublicOrderResponse::of)
                .map(body -> ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(body))
                .orElse(ResponseEntity.notFound().build());
    }

    @GetMapping(path = PUBLIC + "/photos/{documentId}", produces = MediaType.ALL_VALUE)
    @Operation(operationId = "getPublicOrderPhoto", summary = "A photo of the ticket",
            responses = @ApiResponse(responseCode = "200", content = @io.swagger.v3.oas.annotations.media.Content(
                    mediaType = MediaType.APPLICATION_OCTET_STREAM_VALUE,
                    schema = @Schema(type = "string", format = "binary"))))
    ResponseEntity<byte[]> photo(@PathVariable String token, @PathVariable long documentId,
            HttpServletRequest request) {
        return service.photo(token, documentId, request.getRemoteAddr())
                .map(file -> ResponseEntity.ok().contentType(MediaType.parseMediaType(file.mimeType()))
                        .cacheControl(CacheControl.noStore())
                        .header("X-Content-Type-Options", "nosniff")
                        .header(HttpHeaders.CONTENT_DISPOSITION, "inline").body(file.content()))
                .orElse(ResponseEntity.notFound().build());
    }

    @PostMapping(PUBLIC + "/accept")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(operationId = "acceptPublicOrder", summary = "Accept the order")
    void accept(@PathVariable String token, HttpServletRequest request) {
        service.accept(token, request.getRemoteAddr());
    }

    @PostMapping(PUBLIC + "/decline")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(operationId = "declinePublicOrder", summary = "Decline the order with a reason")
    void decline(@PathVariable String token, @Valid @RequestBody PublicDeclineRequest body,
            HttpServletRequest request) {
        service.decline(token, body.reason(), request.getRemoteAddr());
    }

    @PostMapping(PUBLIC + "/slots")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(operationId = "proposePublicOrderSlots", summary = "Propose one to three dates; replaces open ones")
    void slots(@PathVariable String token, @Valid @RequestBody PublicSlotsRequest body, HttpServletRequest request) {
        service.propose(token, body.slots().stream().map(s -> new SlotProposal(s.startsAt(), s.endsAt())).toList(),
                request.getRemoteAddr());
    }

    @PostMapping(PUBLIC + "/messages")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(operationId = "writePublicOrderMessage", summary = "A message to the management")
    void message(@PathVariable String token, @Valid @RequestBody ContractorTextRequest body,
            HttpServletRequest request) {
        service.write(token, body.text(), request.getRemoteAddr());
    }

    @PostMapping(path = PUBLIC + "/done", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(operationId = "reportPublicOrderDone",
            summary = "Report the work done with a note and up to ten photos (10 MB each)")
    void done(@PathVariable String token, @RequestPart(name = "note", required = false) String note,
            @RequestPart(name = "photos", required = false) List<MultipartFile> photos, HttpServletRequest request) {
        List<PhotoUpload> uploads = new ArrayList<>();
        for (MultipartFile photo : photos == null ? List.<MultipartFile>of() : photos) {
            uploads.add(new PhotoUpload(photo.getOriginalFilename() == null ? "photo.jpg"
                    : photo.getOriginalFilename(), bytes(photo)));
        }
        service.done(token, note, uploads, request.getRemoteAddr());
    }

    @PostMapping(path = PUBLIC + "/invoice", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(operationId = "uploadPublicOrderInvoice", summary = "Upload the invoice (PDF or e-invoice)")
    void invoice(@PathVariable String token, @RequestPart("file") MultipartFile file, HttpServletRequest request) {
        service.invoice(token, file.getOriginalFilename() == null ? "invoice.pdf" : file.getOriginalFilename(),
                bytes(file), request.getRemoteAddr());
    }

    private static byte[] bytes(MultipartFile file) {
        try {
            return file.getBytes();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
