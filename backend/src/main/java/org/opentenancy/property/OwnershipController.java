package org.opentenancy.property;

import java.net.URI;
import java.time.LocalDate;
import java.util.List;

import org.opentenancy.property.OwnershipApi.OwnershipRequest;
import org.opentenancy.property.OwnershipApi.OwnershipResponse;
import org.opentenancy.property.OwnershipApi.PropertyOwnershipsResponse;
import org.opentenancy.property.OwnershipApi.ShareTotalResponse;
import org.opentenancy.property.OwnershipService.PropertyOwnerships;
import org.opentenancy.shared.api.ApiPaths;
import org.opentenancy.shared.api.FieldValidationException;
import org.opentenancy.shared.security.Permissions;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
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

/** Owners of a property or of its units (requirement 004). */
@RestController
@RequestMapping(ApiPaths.BASE)
@Tag(name = "Ownerships")
class OwnershipController {

    private static final String PROPERTY_OWNERSHIPS = "/properties/{propertyId}/ownerships";

    private final OwnershipService service;

    OwnershipController(OwnershipService service) {
        this.service = service;
    }

    @GetMapping(PROPERTY_OWNERSHIPS)
    @Operation(operationId = "listPropertyOwnerships",
            summary = "Owners of the property and its units, with the sum of the current shares per scope")
    PropertyOwnershipsResponse listByProperty(@PathVariable long propertyId) {
        LocalDate today = service.today();
        PropertyOwnerships result = service.listByProperty(propertyId, today);
        return new PropertyOwnershipsResponse(
                result.ownerships().stream().map(o -> OwnershipResponse.of(o, today)).toList(),
                result.shareTotals().stream().map(ShareTotalResponse::of).toList());
    }

    @GetMapping("/contacts/{contactId}/ownerships")
    @Operation(operationId = "listContactOwnerships", summary = "Properties and units the contact owns or owned")
    List<OwnershipResponse> listByOwner(@PathVariable long contactId) {
        LocalDate today = service.today();
        return service.listByOwner(contactId, today).stream().map(o -> OwnershipResponse.of(o, today)).toList();
    }

    @PostMapping(PROPERTY_OWNERSHIPS)
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "createOwnership", summary = "Add an owner of the property or of one of its units")
    ResponseEntity<OwnershipResponse> create(@PathVariable long propertyId,
            @Valid @RequestBody OwnershipRequest request) {
        OwnershipResponse created = OwnershipResponse.of(service.create(propertyId, request.toData()),
                service.today());
        return ResponseEntity.created(URI.create(ApiPaths.BASE + "/properties/" + propertyId + "/ownerships/"
                + created.id())).body(created);
    }

    @PutMapping(PROPERTY_OWNERSHIPS + "/{ownershipId}")
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "updateOwnership", summary = "Change an ownership, including owner and scope")
    OwnershipResponse update(@PathVariable long propertyId, @PathVariable long ownershipId,
            @Valid @RequestBody OwnershipRequest request) {
        if (request.version() == null) {
            throw new FieldValidationException("version", "NotNull");
        }
        return OwnershipResponse.of(service.update(propertyId, ownershipId, request.version(), request.toData()),
                service.today());
    }

    @DeleteMapping(PROPERTY_OWNERSHIPS + "/{ownershipId}")
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "deleteOwnership", summary = "Delete an ownership")
    ResponseEntity<Void> delete(@PathVariable long propertyId, @PathVariable long ownershipId,
            @RequestParam int version) {
        service.delete(propertyId, ownershipId, version);
        return ResponseEntity.noContent().build();
    }
}
