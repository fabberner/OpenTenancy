package org.opentenancy.documents;

import java.math.BigDecimal;
import java.net.URI;
import java.time.LocalDate;
import java.util.List;

import org.opentenancy.documents.PictureGroupRepository.Group;
import org.opentenancy.documents.PictureGroupRepository.GroupData;
import org.opentenancy.documents.PictureGroupRepository.GroupPicture;
import org.opentenancy.documents.PictureGroupRepository.LinkedBill;
import org.opentenancy.documents.PictureGroupRepository.Phase;
import org.opentenancy.documents.PictureGroupService.Assignment;
import org.opentenancy.documents.PictureGroupService.GroupDetails;
import org.opentenancy.shared.api.ApiPaths;
import org.opentenancy.shared.api.FieldValidationException;
import org.opentenancy.shared.security.Permissions;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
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
 * Picture groups of properties and units (requirement 095): everybody reads them, MASTER_DATA_WRITE changes them
 * and puts pictures into them, as for pictures.
 */
@RestController
@RequestMapping(ApiPaths.BASE)
@Tag(name = "Documents")
class PictureGroupController {

    private final PictureGroupService service;

    PictureGroupController(PictureGroupService service) {
        this.service = service;
    }

    record PictureGroupRequest(
            @Schema(description = "A unit of the property; empty for the whole property") Long unitId,
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull @Size(max = 120) String title,
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull LocalDate dateFrom,
            @Schema(description = "End of a period; empty for a single day") LocalDate dateTo,
            @Size(max = 2000) String description,
            Long ticketId,
            @Size(max = PictureGroupService.MAX_BILLS) List<Long> billIds,
            @Schema(description = "Shown to the owners in the portal (decision 281)") Boolean portalVisible,
            @Schema(description = "Required for updates") Integer version) {

        GroupData data() {
            return new GroupData(unitId, title, dateFrom, dateTo, description, ticketId,
                    Boolean.TRUE.equals(portalVisible));
        }

        @Override
        public String toString() {
            return "PictureGroupRequest[redacted]";
        }
    }

    record GroupPictureRequest(@NotNull Long documentId, Phase phase) {
    }

    record AssignRequest(
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull @Size(min = 1, max = 200)
            List<@Valid GroupPictureRequest> pictures) {
    }

    record LinkedBillResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            String vendorName,
            String invoiceNumber,
            LocalDate invoiceDate,
            BigDecimal amount) {

        static LinkedBillResponse of(LinkedBill b) {
            return new LinkedBillResponse(b.id(), b.vendorName(), b.invoiceNumber(), b.invoiceDate(), b.amount());
        }

        @Override
        public String toString() {
            return "LinkedBillResponse[id=" + id + ", redacted]";
        }
    }

    record GroupPictureResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long documentId,
            @Schema(requiredMode = RequiredMode.REQUIRED) String fileName,
            String caption,
            @Schema(description = "BEFORE, DURING or AFTER") String phase) {

        static GroupPictureResponse of(GroupPicture p) {
            return new GroupPictureResponse(p.documentId(), p.fileName(), p.caption(), p.phase());
        }

        @Override
        public String toString() {
            return "GroupPictureResponse[id=" + documentId + ", redacted]";
        }
    }

    record PictureGroupResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) long propertyId,
            @Schema(requiredMode = RequiredMode.REQUIRED) String propertyName,
            Long unitId,
            String unitName,
            @Schema(requiredMode = RequiredMode.REQUIRED) String title,
            @Schema(requiredMode = RequiredMode.REQUIRED) LocalDate dateFrom,
            LocalDate dateTo,
            String description,
            Long ticketId,
            String ticketReference,
            String ticketTitle,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<LinkedBillResponse> bills,
            @Schema(requiredMode = RequiredMode.REQUIRED) boolean portalVisible,
            @Schema(requiredMode = RequiredMode.REQUIRED) int pictureCount,
            @Schema(description = "The pictures, by phase and date; empty in lists of tickets and bills")
            List<GroupPictureResponse> pictures,
            @Schema(description = "The pictures of the linked ticket, oldest first and without phase (\"From the "
                    + "ticket\", requirement 095); not part of the group; empty in lists of tickets and bills")
            List<GroupPictureResponse> ticketPictures,
            @Schema(requiredMode = RequiredMode.REQUIRED) int version) {

        static PictureGroupResponse of(Group g, List<GroupPicture> pictures, List<GroupPicture> ticketPictures) {
            GroupData d = g.data();
            return new PictureGroupResponse(g.id(), g.propertyId(), g.propertyName(), g.unitId(), g.unitName(),
                    d.title(), d.dateFrom(), d.dateTo(), d.description(), d.ticketId(), g.ticketReference(),
                    g.ticketTitle(), g.bills().stream().map(LinkedBillResponse::of).toList(), d.portalVisible(),
                    g.pictures(), pictures.stream().map(GroupPictureResponse::of).toList(),
                    ticketPictures.stream().map(GroupPictureResponse::of).toList(), g.version());
        }

        static PictureGroupResponse of(GroupDetails details) {
            return of(details.group(), details.pictures(), details.ticketPictures());
        }

        @Override
        public String toString() {
            return "PictureGroupResponse[id=" + id + ", redacted]";
        }
    }

    @GetMapping("/properties/{propertyId}/picture-groups")
    @Operation(operationId = "listPictureGroups", summary = "Picture groups of a property, newest first",
            description = "With unitId only the groups of the unit.")
    List<PictureGroupResponse> list(@PathVariable long propertyId, @RequestParam(required = false) Long unitId) {
        return service.ofProperty(propertyId, unitId).stream().map(PictureGroupResponse::of).toList();
    }

    @PostMapping("/properties/{propertyId}/picture-groups")
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "createPictureGroup", summary = "Create a picture group of the property or a unit")
    ResponseEntity<PictureGroupResponse> create(@PathVariable long propertyId,
            @Valid @RequestBody PictureGroupRequest request) {
        long id = service.create(propertyId, request.data(), request.billIds());
        return ResponseEntity.created(URI.create(ApiPaths.BASE + "/picture-groups/" + id))
                .body(PictureGroupResponse.of(service.get(id)));
    }

    @PutMapping("/picture-groups/{id}")
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "updatePictureGroup", summary = "Change a picture group")
    PictureGroupResponse update(@PathVariable long id, @Valid @RequestBody PictureGroupRequest request) {
        if (request.version() == null) {
            throw new FieldValidationException("version", "NotNull");
        }
        service.update(id, request.version(), request.data(), request.billIds());
        return PictureGroupResponse.of(service.get(id));
    }

    @DeleteMapping("/picture-groups/{id}")
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "deletePictureGroup", summary = "Delete a group; its pictures stay")
    ResponseEntity<Void> delete(@PathVariable long id, @RequestParam int version) {
        service.delete(id, version);
        return ResponseEntity.noContent().build();
    }

    @PutMapping("/picture-groups/{id}/pictures")
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "assignGroupPictures",
            summary = "Put pictures into the group with their phase; they leave their former group")
    PictureGroupResponse assign(@PathVariable long id, @Valid @RequestBody AssignRequest request) {
        service.assign(id, request.pictures().stream()
                .map(p -> new Assignment(p.documentId(), p.phase())).toList());
        return PictureGroupResponse.of(service.get(id));
    }

    @DeleteMapping("/pictures/{documentId}/group")
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "releaseGroupPicture", summary = "Take a picture out of its group")
    ResponseEntity<Void> release(@PathVariable long documentId) {
        service.release(documentId);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/tickets/{ticketId}/picture-groups")
    @Operation(operationId = "listTicketPictureGroups", summary = "Picture groups linked to the ticket")
    List<PictureGroupResponse> ofTicket(@PathVariable long ticketId) {
        return service.ofTicket(ticketId).stream().map(g -> PictureGroupResponse.of(g, List.of(), List.of())).toList();
    }

    @GetMapping("/bills/{billId}/picture-groups")
    @Operation(operationId = "listBillPictureGroups", summary = "Picture groups linked to the bill")
    List<PictureGroupResponse> ofBill(@PathVariable long billId) {
        return service.ofBill(billId).stream().map(g -> PictureGroupResponse.of(g, List.of(), List.of())).toList();
    }
}
