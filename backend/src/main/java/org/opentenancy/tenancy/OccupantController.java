package org.opentenancy.tenancy;

import java.time.LocalDate;
import java.util.List;

import org.opentenancy.shared.api.ApiPaths;
import org.opentenancy.shared.security.Permissions;
import org.opentenancy.shared.validation.PersonName;
import org.opentenancy.tenancy.LeaseOccupantRepository.Occupant;
import org.opentenancy.tenancy.LeaseOccupantRepository.Permission;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Co-residents and permissions of a lease, recorded by staff (requirement 061, decisions 174-176). */
@RestController
@RequestMapping(ApiPaths.BASE + "/leases/{leaseId}")
@Tag(name = "Leases")
class OccupantController {

    private final OccupantService service;

    OccupantController(OccupantService service) {
        this.service = service;
    }

    record OccupantResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) String firstName,
            @Schema(requiredMode = RequiredMode.REQUIRED) String lastName,
            @Schema(requiredMode = RequiredMode.REQUIRED,
                    description = "SPOUSE, PARTNER, CHILD, RELATIVE or OTHER") String relationship,
            @Schema(requiredMode = RequiredMode.REQUIRED) LocalDate movedInOn,
            LocalDate movedOutOn,
            Long portalRequestId,
            @Schema(requiredMode = RequiredMode.REQUIRED) int version) {

        static OccupantResponse of(Occupant o) {
            return new OccupantResponse(o.id(), o.firstName(), o.lastName(), o.relationship(), o.movedInOn(),
                    o.movedOutOn(), o.portalRequestId(), o.version());
        }

        @Override
        public String toString() {
            return "OccupantResponse[id=" + id + ", redacted]";
        }
    }

    record PermissionResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "SUBLEASE or CO_RESIDENT") String kind,
            @Schema(requiredMode = RequiredMode.REQUIRED) String persons,
            @Schema(description = "PART or WHOLE (sublease)") String scope,
            @Schema(requiredMode = RequiredMode.REQUIRED) LocalDate validFrom,
            LocalDate validTo,
            String conditions,
            @Schema(description = "Surcharge note of a sublease permission, printed in the letter (decision 630)")
            String surchargeNote,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "GRANTED or REFUSED") String decision,
            String reason,
            @Schema(description = "The letter") Long documentId,
            Long portalRequestId) {

        static PermissionResponse of(Permission p) {
            return new PermissionResponse(p.id(), p.kind(), p.persons(), p.scope(), p.validFrom(), p.validTo(),
                    p.conditions(), p.surchargeNote(), p.decision(), p.reason(), p.documentId(),
                    p.portalRequestId());
        }

        @Override
        public String toString() {
            return "PermissionResponse[id=" + id + ", redacted]";
        }
    }

    record OccupantsResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) List<OccupantResponse> occupants,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<PermissionResponse> permissions) {
    }

    record MoveInRequest(
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotBlank @Size(max = 100) @PersonName String firstName,
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotBlank @Size(max = 100) @PersonName String lastName,
            @Schema(requiredMode = RequiredMode.REQUIRED)
            @NotNull @Pattern(regexp = "SPOUSE|PARTNER|CHILD|RELATIVE|OTHER") String relationship,
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull LocalDate movedInOn) {

        @Override
        public String toString() {
            return "MoveInRequest[redacted]";
        }
    }

    record MoveOutRequest(
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull LocalDate movedOutOn,
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull Integer version) {
    }

    record SubleaseRequest(
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull Boolean granted,
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotBlank @Size(max = 500) String persons,
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull @Pattern(regexp = "PART|WHOLE") String scope,
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull LocalDate validFrom,
            LocalDate validTo,
            @Size(max = 2000) String conditions,
            @Schema(description = "Required for a refusal") @Size(max = 4000) String reason) {

        @Override
        public String toString() {
            return "SubleaseRequest[granted=" + granted + ", redacted]";
        }
    }

    @GetMapping("/occupants")
    @Operation(operationId = "listLeaseOccupants", summary = "Co-residents and permissions of the lease")
    OccupantsResponse list(@PathVariable long leaseId) {
        OccupantService.Overview overview = service.overview(leaseId);
        return new OccupantsResponse(overview.occupants().stream().map(OccupantResponse::of).toList(),
                overview.permissions().stream().map(PermissionResponse::of).toList());
    }

    @PostMapping("/occupants")
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "addLeaseOccupant",
            summary = "A person moves in: recorded, one person more from the day, a permission letter where needed")
    OccupantsResponse moveIn(@PathVariable long leaseId, @Valid @RequestBody MoveInRequest request) {
        service.moveIn(leaseId, request.firstName().strip(), request.lastName().strip(), request.relationship(),
                request.movedInOn(), null);
        return list(leaseId);
    }

    @PostMapping("/occupants/{occupantId}/move-out")
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "moveOutLeaseOccupant",
            summary = "A person moves out on the day: one person less from the day after")
    OccupantsResponse moveOut(@PathVariable long leaseId, @PathVariable long occupantId,
            @Valid @RequestBody MoveOutRequest request) {
        service.moveOut(leaseId, occupantId, request.version(), request.movedOutOn());
        return list(leaseId);
    }

    @PostMapping("/permissions")
    @PreAuthorize(Permissions.REQUEST_DECIDE_LEGAL)
    @Operation(operationId = "decideLeaseSublease",
            summary = "Grant or refuse a sublease (§§ 540, 553 BGB) with its letter")
    OccupantsResponse sublease(@PathVariable long leaseId, @Valid @RequestBody SubleaseRequest request) {
        if (!request.granted() && (request.reason() == null || request.reason().isBlank())) {
            throw new org.opentenancy.shared.api.FieldValidationException("reason", "NotBlank");
        }
        service.decideSublease(leaseId, request.granted(), request.persons().strip(), request.scope(),
                request.validFrom(), request.validTo(), request.conditions(), null, request.reason(), null);
        return list(leaseId);
    }
}
