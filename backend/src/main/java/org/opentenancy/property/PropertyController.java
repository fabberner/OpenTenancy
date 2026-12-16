package org.opentenancy.property;

import java.net.URI;

import org.opentenancy.organization.UserAuthentication;
import org.opentenancy.property.PropertyApi.BuildingRequest;
import org.opentenancy.property.PropertyApi.BuildingResponse;
import org.opentenancy.property.PropertyApi.PropertyRequest;
import org.opentenancy.property.PropertyApi.PropertyResponse;
import org.opentenancy.property.PropertyApi.PropertySummaryResponse;
import org.opentenancy.property.PropertyApi.VersionRequest;
import org.opentenancy.property.PropertyService.PropertyDetails;
import org.opentenancy.shared.api.ApiPaths;
import org.opentenancy.shared.api.FieldValidationException;
import org.opentenancy.shared.api.PageQuery;
import org.opentenancy.shared.api.PageResponse;
import org.opentenancy.shared.security.Permission;
import org.opentenancy.shared.security.Permissions;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springdoc.core.annotations.ParameterObject;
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

/** Properties (Liegenschaften) and their buildings (requirement 001). */
@RestController
@RequestMapping(ApiPaths.BASE + "/properties")
@Tag(name = "Properties")
class PropertyController {

    private final PropertyService service;

    PropertyController(PropertyService service) {
        this.service = service;
    }

    @GetMapping
    @Operation(operationId = "listProperties",
            summary = "Properties of the organization; search in name, street, postal code and city")
    PageResponse<PropertySummaryResponse> list(@Valid @ParameterObject PageQuery query,
            @RequestParam(defaultValue = "false") boolean includeArchived,
            @Parameter(description = "Only properties of this responsible user (\"my properties\")")
            @RequestParam(required = false) Long responsibleUserId,
            @Parameter(description = "Only rental properties or only condominiums (WEG)")
            @RequestParam(required = false) PropertyKind kind,
            UserAuthentication authentication) {
        return service.list(query, includeArchived, responsibleUserId, kind,
                authentication.user().has(Permission.PERSONAL_DATA_READ)).map(PropertySummaryResponse::of);
    }

    @GetMapping("/{id}")
    @Operation(operationId = "getProperty", summary = "Property with its buildings")
    PropertyResponse get(@PathVariable long id) {
        return response(service.get(id));
    }

    @PostMapping
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "createProperty", summary = "Create a property and its first building")
    ResponseEntity<PropertyResponse> create(@Valid @RequestBody PropertyRequest request) {
        PropertyResponse created = response(service.create(request.name(), request.address(), request.description(),
                request.cappingLimit(), request.responsibleUserId()));
        return ResponseEntity.created(URI.create(ApiPaths.BASE + "/properties/" + created.id())).body(created);
    }

    @PutMapping("/{id}")
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "updateProperty", summary = "Change a property (not archived)")
    PropertyResponse update(@PathVariable long id, @Valid @RequestBody PropertyRequest request) {
        return response(service.update(id, requireVersion(request.version()), request.name(), request.address(),
                request.description(), request.cappingLimit(), request.responsibleUserId()));
    }

    @PostMapping("/{id}/archive")
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "archiveProperty", summary = "Archive a property; it becomes read-only")
    PropertyResponse archive(@PathVariable long id, @Valid @RequestBody VersionRequest request) {
        return response(service.archive(id, request.version()));
    }

    @PostMapping("/{id}/restore")
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "restoreProperty", summary = "Restore an archived property")
    PropertyResponse restore(@PathVariable long id, @Valid @RequestBody VersionRequest request) {
        return response(service.restore(id, request.version()));
    }

    /** The cover picture of the property or one of its units (requirement 049). */
    @Schema(name = "CoverPictureRequest")
    record CoverRequest(
            @Schema(description = "An own picture of the property; empty removes the cover") Long documentId,
            @Schema(description = "A unit of the property; empty for the property itself") Long unitId) {
    }

    @PutMapping("/{id}/cover-picture")
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "setCoverPicture", summary = "Set or remove the cover picture of a property or unit")
    ResponseEntity<Void> setCover(@PathVariable long id, @RequestBody CoverRequest request) {
        service.setCover(id, request.unitId(), request.documentId());
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/{id}")
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "deleteProperty", summary = "Delete a property without units, with its buildings")
    ResponseEntity<Void> delete(@PathVariable long id, @RequestParam int version) {
        service.delete(id, version);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{id}/buildings")
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "createBuilding", summary = "Add a building to a property")
    ResponseEntity<BuildingResponse> createBuilding(@PathVariable long id,
            @Valid @RequestBody BuildingRequest request) {
        BuildingResponse created = BuildingResponse.of(service.createBuilding(id, request.toData()));
        return ResponseEntity.created(URI.create(ApiPaths.BASE + "/properties/" + id + "/buildings/" + created.id()))
                .body(created);
    }

    @PutMapping("/{id}/buildings/{buildingId}")
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "updateBuilding", summary = "Change a building")
    BuildingResponse updateBuilding(@PathVariable long id, @PathVariable long buildingId,
            @Valid @RequestBody BuildingRequest request) {
        return BuildingResponse.of(service.updateBuilding(id, buildingId, requireVersion(request.version()),
                request.toData()));
    }

    @DeleteMapping("/{id}/buildings/{buildingId}")
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "deleteBuilding", summary = "Delete a building without units (not the last one)")
    ResponseEntity<Void> deleteBuilding(@PathVariable long id, @PathVariable long buildingId,
            @RequestParam int version) {
        service.deleteBuilding(id, buildingId, version);
        return ResponseEntity.noContent().build();
    }

    private static PropertyResponse response(PropertyDetails details) {
        return PropertyResponse.of(details.property(), details.buildings());
    }

    private static int requireVersion(Integer version) {
        if (version == null) {
            throw new FieldValidationException("version", "NotNull");
        }
        return version;
    }
}
