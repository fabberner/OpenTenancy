package org.opentenancy.tickets;

import java.math.BigDecimal;
import java.net.URI;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import org.opentenancy.shared.api.ApiPaths;
import org.opentenancy.shared.api.FieldValidationException;
import org.opentenancy.shared.api.PageQuery;
import org.opentenancy.shared.api.PageResponse;
import org.opentenancy.shared.security.Permissions;
import org.opentenancy.tickets.TicketRepository.EventView;
import org.opentenancy.tickets.TicketRepository.Filter;
import org.opentenancy.tickets.TicketRepository.TicketData;
import org.opentenancy.tickets.TicketRepository.TicketView;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Damage reports and contractor orders (requirement 018). Everyone reads; ADMIN and MANAGER process. */
@RestController
@RequestMapping(ApiPaths.BASE)
@Tag(name = "Tickets")
class TicketController {

    private final TicketService service;

    TicketController(TicketService service) {
        this.service = service;
    }

    record TicketRequest(
            @NotNull Long propertyId,
            @Schema(description = "At most one of buildingId and unitId") Long buildingId,
            Long unitId,
            @Schema(description = "A component of the building or unit; sets the place if none is given")
            Long componentId,
            @NotBlank @Size(max = 200) String title,
            @Size(max = 4000) String description,
            @NotNull TicketPriority priority,
            @Schema(description = "Who reported the damage (tenant, caretaker, owner)") Long reportedByContactId,
            @NotNull LocalDate reportedAt,
            Long assigneeId,
            Long vendorContactId,
            @DecimalMin("0.00") @Digits(integer = 10, fraction = 2) BigDecimal costLimit,
            @Schema(description = "Required for updates") Integer version,
            @Schema(description = "Only when creating: a stored document the ticket was made from (requirement 170); "
                    + "it stays where it is and is listed with the ticket as well") Long documentId) {

        TicketData data() {
            return new TicketData(propertyId, buildingId, unitId, componentId, title.strip(), blankToNull(description),
                    priority, reportedByContactId, reportedAt, assigneeId, vendorContactId, costLimit);
        }

        @Override
        public String toString() {
            return "TicketRequest[propertyId=" + propertyId + ", priority=" + priority + ", redacted]";
        }
    }

    record TicketResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "T-000001") String reference,
            @Schema(requiredMode = RequiredMode.REQUIRED) long propertyId,
            @Schema(requiredMode = RequiredMode.REQUIRED) String propertyName,
            @Schema(requiredMode = RequiredMode.REQUIRED) boolean propertyArchived,
            @Schema(description = "Set for tickets of a whole building; empty for units") Long buildingId,
            @Schema(description = "The building of the place, also for units") String buildingName,
            Long unitId,
            String unitName,
            Long componentId,
            String componentName,
            @Schema(requiredMode = RequiredMode.REQUIRED) String title,
            String description,
            @Schema(requiredMode = RequiredMode.REQUIRED) TicketPriority priority,
            @Schema(requiredMode = RequiredMode.REQUIRED) TicketStatus status,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Statuses the ticket can change to")
            List<TicketStatus> nextStatuses,
            Long reportedByContactId,
            String reportedByName,
            @Schema(requiredMode = RequiredMode.REQUIRED) LocalDate reportedAt,
            Long assigneeId,
            String assigneeName,
            Long vendorContactId,
            String vendorName,
            BigDecimal costLimit,
            Instant orderedAt,
            Instant doneAt,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Linked bills that are not void")
            int billCount,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Gross sum of the linked bills")
            BigDecimal billTotal,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Created by staff or reported in the portal")
            TicketSource source,
            @Schema(requiredMode = RequiredMode.REQUIRED) int version) {

        static TicketResponse of(TicketView t) {
            return new TicketResponse(t.id(), t.reference(), t.propertyId(), t.propertyName(), t.propertyArchived(),
                    t.buildingId(), t.buildingName(), t.unitId(), t.unitName(), t.componentId(), t.componentName(),
                    t.title(), t.description(), t.priority(), t.status(),
                    t.status().next().stream().sorted().toList(), t.reportedByContactId(), t.reportedByName(),
                    t.reportedAt(), t.assigneeId(), t.assigneeName(), t.vendorContactId(), t.vendorName(),
                    t.costLimit(), t.orderedAt(), t.doneAt(), t.billCount(), t.billTotal(), t.source(), t.version());
        }

        @Override
        public String toString() {
            return "TicketResponse[id=" + id + ", status=" + status + ", redacted]";
        }
    }

    record TicketStatusRequest(
            @NotNull TicketStatus status,
            @Schema(description = "Optional note, kept in the history") @Size(max = 4000) String note,
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull Integer version) {

        @Override
        public String toString() {
            return "TicketStatusRequest[status=" + status + ", redacted]";
        }
    }

    record TicketCommentRequest(
            @NotBlank @Size(max = 4000) String text,
            @Schema(description = "The reporter sees the comment in the portal (default: no)")
            Boolean visibleToReporter) {

        @Override
        public String toString() {
            return "TicketCommentRequest[redacted]";
        }
    }

    record TicketOrderRequest(
            @NotNull Long vendorContactId,
            @DecimalMin("0.00") @Digits(integer = 10, fraction = 2) BigDecimal costLimit,
            @Schema(description = "Access, contact person on site") @Size(max = 4000) String note,
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull Integer version) {

        @Override
        public String toString() {
            return "TicketOrderRequest[vendorContactId=" + vendorContactId + ", redacted]";
        }
    }

    record TicketEventResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) TicketEventType type,
            String text,
            @Schema(description = "Previous status, assignee or contractor") String oldValue,
            @Schema(description = "New status, assignee, contractor, cost limit or bill") String newValue,
            Long documentId,
            @Schema(requiredMode = RequiredMode.REQUIRED) Instant createdAt,
            String authorName,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Shown to the reporter in the portal")
            boolean visibleToReporter,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Written by the reporter in the portal")
            boolean fromPortal) {

        static TicketEventResponse of(EventView e) {
            return new TicketEventResponse(e.id(), e.type(), e.text(), e.oldValue(), e.newValue(), e.documentId(),
                    e.createdAt(), e.authorName(), e.visibleToReporter(), e.fromPortal());
        }

        @Override
        public String toString() {
            return "TicketEventResponse[id=" + id + ", type=" + type + ", redacted]";
        }
    }

    @GetMapping("/tickets")
    @Operation(operationId = "listTickets", summary = "Tickets, searchable by number, title and description",
            description = "Without sort: open tickets first, then by priority and age. Sortable by number, "
                    + "reportedAt, priority.")
    PageResponse<TicketResponse> list(@Valid @ParameterObject PageQuery query,
            @Schema(description = "true: only open tickets, false: only done and cancelled ones")
            @RequestParam(required = false) Boolean open,
            @RequestParam(required = false) TicketStatus status,
            @RequestParam(required = false) TicketPriority priority,
            @RequestParam(required = false) Long propertyId,
            @RequestParam(required = false) Long unitId,
            @RequestParam(required = false) Long vendorContactId,
            @RequestParam(required = false) @Schema(description = "Only tickets done since this many days (board)")
            @jakarta.validation.constraints.Min(1) @jakarta.validation.constraints.Max(365) Integer doneWithinDays,
            @RequestParam(required = false) @Schema(description = "Only tickets assigned to this user")
            Long assigneeId,
            @RequestParam(required = false) @Schema(description = "true: only tickets without assignee")
            Boolean unassigned) {
        java.time.Instant doneSince = doneWithinDays == null ? null
                : service.today().minusDays(doneWithinDays)
                        .atStartOfDay(java.time.ZoneId.of("Europe/Berlin")).toInstant();
        return service.list(new Filter(open, status, priority, propertyId, unitId, vendorContactId, doneSince,
                assigneeId, unassigned), query)
                .map(TicketResponse::of);
    }

    @GetMapping("/tickets/{id}")
    @Operation(operationId = "getTicket", summary = "One ticket with the sum of its bills")
    TicketResponse get(@PathVariable long id) {
        return TicketResponse.of(service.get(id));
    }

    @PostMapping("/tickets")
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "createTicket", summary = "Record a damage report")
    ResponseEntity<TicketResponse> create(@Valid @RequestBody TicketRequest request) {
        TicketResponse created = TicketResponse.of(service.create(request.data(), request.documentId()));
        return ResponseEntity.created(URI.create(ApiPaths.BASE + "/tickets/" + created.id())).body(created);
    }

    @PutMapping("/tickets/{id}")
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "updateTicket",
            summary = "Change an open ticket; a new assignee or contractor is recorded in the history")
    TicketResponse update(@PathVariable long id, @Valid @RequestBody TicketRequest request) {
        if (request.version() == null) {
            throw new FieldValidationException("version", "NotNull");
        }
        return TicketResponse.of(service.update(id, request.version(), request.data()));
    }

    @PostMapping("/tickets/{id}/status")
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "changeTicketStatus",
            summary = "Change the status (NEW → IN_PROGRESS ⇄ WAITING → DONE, CANCELLED; closed ones reopen)")
    TicketResponse changeStatus(@PathVariable long id, @Valid @RequestBody TicketStatusRequest request) {
        return TicketResponse.of(service.changeStatus(id, request.version(), request.status(),
                blankToNull(request.note())));
    }

    @PostMapping("/tickets/{id}/order")
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "orderTicket",
            summary = "Order the contractor with an optional cost limit; a new ticket is in progress afterwards")
    TicketResponse order(@PathVariable long id, @Valid @RequestBody TicketOrderRequest request) {
        return TicketResponse.of(service.order(id, request.version(), request.vendorContactId(),
                request.costLimit(), blankToNull(request.note())));
    }

    @PostMapping("/handover-protocols/{protocolId}/tickets")
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "createTicketsFromHandover",
            summary = "One ticket per defect of a completed move-out protocol (defects with a ticket are skipped)")
    List<TicketResponse> fromHandover(@PathVariable long protocolId) {
        return service.fromHandover(protocolId).stream().map(TicketResponse::of).toList();
    }

    @GetMapping("/tickets/{id}/events")
    @Operation(operationId = "listTicketEvents", summary = "The history of the ticket, newest first")
    List<TicketEventResponse> events(@PathVariable long id) {
        return service.events(id).stream().map(TicketEventResponse::of).toList();
    }

    @PostMapping("/tickets/{id}/events")
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "commentTicket", summary = "Add a comment to the history")
    TicketResponse comment(@PathVariable long id, @Valid @RequestBody TicketCommentRequest request) {
        return TicketResponse.of(service.comment(id, request.text().strip(),
                Boolean.TRUE.equals(request.visibleToReporter())));
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }
}
