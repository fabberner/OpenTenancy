package org.opentenancy.property;

import java.net.URI;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;

import org.opentenancy.organization.UserAuthentication;
import org.opentenancy.property.UnitApi.UnitRequest;
import org.opentenancy.property.UnitApi.UnitResponse;
import org.opentenancy.shared.api.ApiPaths;
import org.opentenancy.shared.api.FieldValidationException;
import org.opentenancy.shared.security.Permissions;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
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
import org.springframework.web.server.ResponseStatusException;

/** Units of a property (requirement 002). */
@RestController
@RequestMapping(ApiPaths.BASE + "/properties/{propertyId}/units")
@Tag(name = "Units")
class UnitController {

    private final UnitService service;
    private final SubsidyEnds subsidyEnds;
    private final Clock clock;

    UnitController(UnitService service, SubsidyEnds subsidyEnds, Clock clock) {
        this.service = service;
        this.subsidyEnds = subsidyEnds;
        this.clock = clock;
    }

    private LocalDate today() {
        return LocalDate.now(clock);
    }

    /** "Binding ended" or "binding extended until …" (requirement 048, decision 143). */
    record SubsidyEndRequest(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) @NotNull SubsidyEnds.Outcome outcome,
            @Schema(description = "New end of the binding (EXTENDED only)") LocalDate extendedUntil,
            @Size(max = 500) String note,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) @NotNull Integer version) {

        SubsidyEnds.Confirmation confirmation() {
            return new SubsidyEnds.Confirmation(outcome, extendedUntil, note, version);
        }
    }

    @PostMapping("/{unitId}/subsidy-end")
    @PreAuthorize(Permissions.SUBSIDY_CONFIRM)
    @Operation(operationId = "confirmSubsidyEnd",
            summary = "Confirm the end of the subsidy binding of a unit or its extension")
    UnitResponse confirmSubsidyEnd(@PathVariable long propertyId, @PathVariable long unitId,
            @Valid @RequestBody SubsidyEndRequest request, UserAuthentication authentication) {
        if (subsidyEnds.propertyOf(unitId) != propertyId) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        subsidyEnds.confirmByStaff(unitId, request.confirmation(), authentication.user().userId());
        return service.list(propertyId).stream().filter(u -> u.id() == unitId).findFirst()
                .map(u -> UnitResponse.of(u, today())).orElseThrow();
    }

    @GetMapping
    @Operation(operationId = "listUnits", summary = "Units of all buildings of a property")
    List<UnitResponse> list(@PathVariable long propertyId) {
        return service.list(propertyId).stream().map(u -> UnitResponse.of(u, today())).toList();
    }

    @PostMapping
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "createUnit", summary = "Add a unit to a building of the property")
    ResponseEntity<UnitResponse> create(@PathVariable long propertyId, @Valid @RequestBody UnitRequest request) {
        UnitResponse created = UnitResponse.of(service.create(propertyId, request.toData()), today());
        return ResponseEntity.created(URI.create(ApiPaths.BASE + "/properties/" + propertyId + "/units/"
                + created.id())).body(created);
    }

    @PutMapping("/{unitId}")
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "updateUnit", summary = "Change a unit or move it to another building of the property")
    UnitResponse update(@PathVariable long propertyId, @PathVariable long unitId,
            @Valid @RequestBody UnitRequest request) {
        if (request.version() == null) {
            throw new FieldValidationException("version", "NotNull");
        }
        return UnitResponse.of(service.update(propertyId, unitId, request.version(), request.toData()), today());
    }

    @DeleteMapping("/{unitId}")
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "deleteUnit", summary = "Delete a unit")
    ResponseEntity<Void> delete(@PathVariable long propertyId, @PathVariable long unitId,
            @RequestParam int version) {
        service.delete(propertyId, unitId, version);
        return ResponseEntity.noContent().build();
    }
}
