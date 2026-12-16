package org.opentenancy.property;

import java.net.URI;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import org.opentenancy.property.ReadingRequestRepository.Progress;
import org.opentenancy.property.ReadingRequestService.WithProgress;
import org.opentenancy.shared.api.ApiPaths;
import org.opentenancy.shared.security.Permissions;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Reading requests to the tenants of a property or building (requirement 060, decision 183). */
@RestController
@RequestMapping(ApiPaths.BASE)
@Tag(name = "Meters")
class ReadingRequestController {

    private final ReadingRequestService service;

    ReadingRequestController(ReadingRequestService service) {
        this.service = service;
    }

    record ReadingRequestCreate(
            @Schema(description = "One building; empty for the whole property") Long buildingId,
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull LocalDate readingDate,
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull LocalDate deadline,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "REGULAR (annual) or SPECIAL (interim)")
            @NotNull @Pattern(regexp = "REGULAR|SPECIAL") String reason) {
    }

    record ReadingRequestVersion(@Schema(requiredMode = RequiredMode.REQUIRED) @NotNull Integer version) {
    }

    record UnitProgressResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long unitId,
            @Schema(requiredMode = RequiredMode.REQUIRED) String unitName,
            Long leaseId,
            @Schema(requiredMode = RequiredMode.REQUIRED) Progress progress) {
    }

    record ReadingRequestResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) long propertyId,
            Long buildingId,
            String buildingName,
            @Schema(requiredMode = RequiredMode.REQUIRED) LocalDate readingDate,
            @Schema(requiredMode = RequiredMode.REQUIRED) LocalDate deadline,
            @Schema(requiredMode = RequiredMode.REQUIRED) String reason,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "OPEN or CLOSED") String status,
            Instant remindedAt,
            @Schema(requiredMode = RequiredMode.REQUIRED) long missing,
            @Schema(requiredMode = RequiredMode.REQUIRED) long reported,
            @Schema(requiredMode = RequiredMode.REQUIRED) long approved,
            @Schema(requiredMode = RequiredMode.REQUIRED) long rejected,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<UnitProgressResponse> units,
            @Schema(requiredMode = RequiredMode.REQUIRED) int version) {

        static ReadingRequestResponse of(WithProgress w) {
            var r = w.request();
            return new ReadingRequestResponse(r.id(), r.propertyId(), r.buildingId(), r.buildingName(),
                    r.readingDate(), r.deadline(), r.reason(), r.status(), r.remindedAt(),
                    w.count(Progress.MISSING), w.count(Progress.REPORTED), w.count(Progress.APPROVED),
                    w.count(Progress.REJECTED),
                    w.units().stream().map(u -> new UnitProgressResponse(u.unitId(), u.unitName(), u.leaseId(),
                            u.progress())).toList(),
                    r.version());
        }
    }

    @GetMapping("/properties/{propertyId}/reading-requests")
    @Operation(operationId = "listReadingRequests", summary = "Reading requests of a property with their progress")
    List<ReadingRequestResponse> list(@PathVariable long propertyId) {
        return service.ofProperty(propertyId).stream().map(ReadingRequestResponse::of).toList();
    }

    @PostMapping("/properties/{propertyId}/reading-requests")
    @PreAuthorize(Permissions.REQUEST_DECIDE)
    @Operation(operationId = "createReadingRequest",
            summary = "Ask the tenants of the property or a building to report their meter readings")
    ResponseEntity<ReadingRequestResponse> create(@PathVariable long propertyId,
            @Valid @RequestBody ReadingRequestCreate request) {
        ReadingRequestResponse created = ReadingRequestResponse.of(service.create(propertyId, request.buildingId(),
                request.readingDate(), request.deadline(), request.reason()));
        return ResponseEntity.created(URI.create(ApiPaths.BASE + "/reading-requests/" + created.id()))
                .body(created);
    }

    @GetMapping("/reading-requests/{id}")
    @Operation(operationId = "getReadingRequest", summary = "A reading request with the progress per unit")
    ReadingRequestResponse get(@PathVariable long id) {
        return ReadingRequestResponse.of(service.get(id));
    }

    @PostMapping("/reading-requests/{id}/reminder")
    @PreAuthorize(Permissions.REQUEST_DECIDE)
    @Operation(operationId = "remindReadingRequest",
            summary = "Remind the tenants of the units still missing, once, after the deadline")
    ReadingRequestResponse remind(@PathVariable long id, @Valid @RequestBody ReadingRequestVersion request) {
        return ReadingRequestResponse.of(service.remind(id, request.version()));
    }

    @PostMapping("/reading-requests/{id}/closing")
    @PreAuthorize(Permissions.REQUEST_DECIDE)
    @Operation(operationId = "closeReadingRequest", summary = "Close a reading request")
    ReadingRequestResponse close(@PathVariable long id, @Valid @RequestBody ReadingRequestVersion request) {
        return ReadingRequestResponse.of(service.close(id, request.version()));
    }
}
