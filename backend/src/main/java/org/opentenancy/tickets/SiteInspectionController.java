package org.opentenancy.tickets;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.opentenancy.shared.api.ApiPaths;
import org.opentenancy.shared.api.PageQuery;
import org.opentenancy.shared.api.PageResponse;
import org.opentenancy.shared.security.Permissions;
import org.opentenancy.tickets.SiteInspectionRepository.Item;
import org.opentenancy.tickets.SiteInspectionRepository.ItemData;
import org.opentenancy.tickets.SiteInspectionRepository.Photo;
import org.opentenancy.tickets.SiteInspectionRepository.Result;
import org.opentenancy.tickets.SiteInspectionRepository.SiteInspection;
import org.opentenancy.tickets.SiteInspectionRepository.Status;
import org.opentenancy.tickets.SiteInspectionService.DefectAction;
import org.opentenancy.tickets.SiteInspectionService.DefectDecision;
import org.opentenancy.tickets.SiteInspectionService.Device;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * Site inspections (requirement 179): read by all staff; started, carried out and completed by ADMIN, MANAGER and
 * CLERK (TASK_WRITE and MASTER_DATA_WRITE, decision 499). Changes name the device that owns the walk-through.
 */
@RestController
@Tag(name = "Site inspections")
class SiteInspectionController {

    private static final String PATH = ApiPaths.BASE + "/site-inspections";
    private static final String WRITE = Permissions.TASK_WRITE + " and " + Permissions.MASTER_DATA_WRITE;

    private final SiteInspectionService service;

    SiteInspectionController(SiteInspectionService service) {
        this.service = service;
    }

    record StartSiteInspectionRequest(
            @NotNull Long templateId,
            @Schema(description = "Buildings walked through; empty: all") List<@NotNull Long> buildingIds,
            @Schema(description = "The planned inspection this walk-through completes") Long inspectionId,
            @NotBlank @Size(max = 64) String deviceId,
            @NotBlank @Size(max = 100) String deviceName) {
    }

    record DeviceRequest(@NotBlank @Size(max = 64) String deviceId, @NotBlank @Size(max = 100) String deviceName) {
    }

    record SiteInspectionItemRequest(
            @Schema(description = "Order of extra defects") @Min(0) Integer position,
            @Schema(description = "Only for extra defects") @Size(max = 200) String section,
            @Schema(description = "Only for extra defects; required when it is new") @Size(max = 500) String text,
            @Schema(description = "Empty: not answered yet") Result result,
            @Size(max = 2000) String note,
            @Schema(description = "Free text, e.g. 'cellar corridor'") @Size(max = 200) String place,
            Long buildingId, Long unitId, TicketPriority priority) {

        ItemData data() {
            return new ItemData(position == null ? 10_000 : position, section, text == null ? null : text.strip(),
                    result, note, place, buildingId, unitId, priority);
        }
    }

    record DefectDecisionDto(@NotNull UUID clientId, @NotNull DefectAction action,
            @Schema(description = "The open ticket of the property for ADD") Long ticketId) {
    }

    record CompleteSiteInspectionRequest(
            @NotBlank @Size(max = 64) String deviceId,
            @Size(max = 500) String participants,
            @Size(max = 200) String weather,
            @Schema(description = "Per defect; a defect without decision becomes a ticket")
            List<@Valid @NotNull DefectDecisionDto> defects) {
    }

    record SiteInspectionPhotoDto(@Schema(requiredMode = RequiredMode.REQUIRED) UUID clientId, Long documentId) {

        static SiteInspectionPhotoDto of(Photo p) {
            return new SiteInspectionPhotoDto(p.clientId(), p.documentId());
        }
    }

    record SiteInspectionItemDto(
            @Schema(requiredMode = RequiredMode.REQUIRED) UUID clientId,
            @Schema(requiredMode = RequiredMode.REQUIRED) int position,
            @Schema(requiredMode = RequiredMode.REQUIRED) String section,
            @Schema(requiredMode = RequiredMode.REQUIRED) String text,
            String hint,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "A defect added on site") boolean extra,
            Result result, String note, String place, Long buildingId, Long unitId, TicketPriority priority,
            Long ticketId, Integer ticketNumber,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<SiteInspectionPhotoDto> photos) {

        static SiteInspectionItemDto of(Item i) {
            return new SiteInspectionItemDto(i.clientId(), i.position(), i.section(), i.text(), i.hint(), i.extra(),
                    i.result(), i.note(), i.place(), i.buildingId(), i.unitId(), i.priority(), i.ticketId(),
                    i.ticketNumber(), i.photos().stream().map(SiteInspectionPhotoDto::of).toList());
        }
    }

    record SiteInspectionResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) long propertyId,
            @Schema(requiredMode = RequiredMode.REQUIRED) String propertyName,
            @Schema(requiredMode = RequiredMode.REQUIRED) String templateName,
            @Schema(requiredMode = RequiredMode.REQUIRED) String language,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<Long> buildingIds,
            @Schema(requiredMode = RequiredMode.REQUIRED) Status status,
            @Schema(requiredMode = RequiredMode.REQUIRED) String deviceId,
            @Schema(requiredMode = RequiredMode.REQUIRED) String deviceName,
            @Schema(requiredMode = RequiredMode.REQUIRED) Instant deviceSince,
            String deviceUserName, String participants, String weather, Instant completedAt,
            @Schema(description = "The protocol PDF") Long documentId,
            Long inspectionId,
            @Schema(requiredMode = RequiredMode.REQUIRED) Instant createdAt,
            @Schema(requiredMode = RequiredMode.REQUIRED) int defects,
            @Schema(requiredMode = RequiredMode.REQUIRED) int answered,
            @Schema(requiredMode = RequiredMode.REQUIRED) int itemCount,
            @Schema(description = "Only in the detail") List<SiteInspectionItemDto> items,
            @Schema(description = "Tickets created or extended on completion") List<Long> ticketIds,
            @Schema(requiredMode = RequiredMode.REQUIRED) int version) {

        static SiteInspectionResponse of(SiteInspection s, List<Item> items, List<Long> ticketIds) {
            return new SiteInspectionResponse(s.id(), s.propertyId(), s.propertyName(), s.templateName(),
                    s.language(), s.buildingIds(), s.status(), s.deviceId(), s.deviceName(), s.deviceSince(),
                    s.deviceUserName(), s.participants(), s.weather(), s.completedAt(), s.documentId(),
                    s.inspectionId(), s.createdAt(), s.defects(), s.answered(), s.items(),
                    items == null ? null : items.stream().map(SiteInspectionItemDto::of).toList(), ticketIds,
                    s.version());
        }
    }

    record SiteInspectionPhotoResponse(@Schema(requiredMode = RequiredMode.REQUIRED) long documentId) {
    }

    @GetMapping(ApiPaths.BASE + "/properties/{propertyId}/site-inspections")
    @Operation(operationId = "listSiteInspections", summary = "Site inspections of a property, newest first")
    PageResponse<SiteInspectionResponse> list(@PathVariable long propertyId, @ParameterObject PageQuery query) {
        return service.list(propertyId, query).map(s -> SiteInspectionResponse.of(s, null, null));
    }

    @PostMapping(ApiPaths.BASE + "/properties/{propertyId}/site-inspections")
    @PreAuthorize(WRITE)
    @Operation(operationId = "startSiteInspection",
            summary = "Start a walk-through on this device; the checklist of the template is copied")
    ResponseEntity<SiteInspectionResponse> start(@PathVariable long propertyId,
            @Valid @RequestBody StartSiteInspectionRequest request) {
        long id = service.start(propertyId, request.templateId(),
                request.buildingIds() == null ? List.of() : request.buildingIds(), request.inspectionId(),
                new Device(request.deviceId(), request.deviceName()));
        return ResponseEntity.created(URI.create(PATH + "/" + id)).body(detail(id));
    }

    @GetMapping(PATH + "/{id}")
    @Operation(operationId = "getSiteInspection", summary = "A walk-through with all items and photos")
    SiteInspectionResponse get(@PathVariable long id) {
        return detail(id);
    }

    @PutMapping(PATH + "/{id}/items/{clientId}")
    @PreAuthorize(WRITE)
    @Operation(operationId = "saveSiteInspectionItem",
            summary = "Save the result of a point or an extra defect; repeated sends are harmless")
    ResponseEntity<Void> saveItem(@PathVariable long id, @PathVariable UUID clientId,
            @RequestParam @NotBlank String deviceId, @Valid @RequestBody SiteInspectionItemRequest request) {
        service.saveItem(id, clientId, request.data(), new Device(deviceId, null));
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping(PATH + "/{id}/items/{clientId}")
    @PreAuthorize(WRITE)
    @Operation(operationId = "deleteSiteInspectionItem", summary = "Remove an extra defect with its photos")
    ResponseEntity<Void> deleteItem(@PathVariable long id, @PathVariable UUID clientId,
            @RequestParam @NotBlank String deviceId) {
        service.deleteItem(id, clientId, new Device(deviceId, null));
        return ResponseEntity.noContent().build();
    }

    @PutMapping(path = PATH + "/{id}/items/{clientId}/photos/{photoClientId}",
            consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize(WRITE)
    @Operation(operationId = "uploadSiteInspectionPhoto",
            summary = "Store a photo of an item as picture of the property; a repeated upload is ignored")
    SiteInspectionPhotoResponse photo(@PathVariable long id, @PathVariable UUID clientId,
            @PathVariable UUID photoClientId, @RequestParam @NotBlank String deviceId,
            @RequestPart("file") MultipartFile file) {
        try {
            return new SiteInspectionPhotoResponse(service.savePhoto(id, clientId, photoClientId,
                    file.getOriginalFilename(), file.getBytes(), new Device(deviceId, null)));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @DeleteMapping(PATH + "/{id}/items/{clientId}/photos/{photoClientId}")
    @PreAuthorize(WRITE)
    @Operation(operationId = "deleteSiteInspectionPhoto", summary = "Remove a photo; unknown photos are ignored")
    ResponseEntity<Void> deletePhoto(@PathVariable long id, @PathVariable UUID clientId,
            @PathVariable UUID photoClientId, @RequestParam @NotBlank String deviceId) {
        service.deletePhoto(id, clientId, photoClientId, new Device(deviceId, null));
        return ResponseEntity.noContent().build();
    }

    @PostMapping(PATH + "/{id}/take-over")
    @PreAuthorize(WRITE)
    @Operation(operationId = "takeOverSiteInspection",
            summary = "Continue the walk-through on this device; the other device stops syncing")
    SiteInspectionResponse takeOver(@PathVariable long id, @Valid @RequestBody DeviceRequest request) {
        service.takeOver(id, new Device(request.deviceId(), request.deviceName()));
        return detail(id);
    }

    @PostMapping(PATH + "/{id}/complete")
    @PreAuthorize(WRITE)
    @Operation(operationId = "completeSiteInspection",
            summary = "Complete: tickets for the defects, protocol PDF, planned inspection completed")
    SiteInspectionResponse complete(@PathVariable long id, @Valid @RequestBody CompleteSiteInspectionRequest request) {
        var completed = service.complete(id, request.participants(), request.weather(),
                request.defects() == null ? List.of() : request.defects().stream()
                        .map(d -> new DefectDecision(d.clientId(), d.action(), d.ticketId())).toList(),
                new Device(request.deviceId(), null));
        return SiteInspectionResponse.of(completed.inspection(), service.items(id), completed.ticketIds());
    }

    @PostMapping(PATH + "/{id}/cancel")
    @PreAuthorize(WRITE)
    @Operation(operationId = "cancelSiteInspection", summary = "Cancel the walk-through; its photos are deleted")
    SiteInspectionResponse cancel(@PathVariable long id) {
        service.cancel(id);
        return detail(id);
    }

    private SiteInspectionResponse detail(long id) {
        return SiteInspectionResponse.of(service.get(id), service.items(id), null);
    }
}
