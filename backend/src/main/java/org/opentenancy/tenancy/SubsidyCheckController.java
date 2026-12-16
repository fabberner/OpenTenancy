package org.opentenancy.tenancy;

import java.time.LocalDate;
import java.util.List;

import org.opentenancy.shared.api.ApiPaths;
import org.opentenancy.shared.security.Permissions;
import org.opentenancy.tenancy.SubsidyCheck.Warning;
import org.opentenancy.tenancy.SubsidyChecks.Exemption;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** The WBS check of leases of subsidized apartments and the exemptions of the housing office (requirement 048). */
@RestController
@RequestMapping(ApiPaths.BASE)
@Tag(name = "Leases")
class SubsidyCheckController {

    private static final String LEASE = "/leases/{id}";

    @Schema(name = "SubsidyExemption")
    record ExemptionResponse(@Schema(requiredMode = RequiredMode.REQUIRED) LocalDate grantedOn,
            @Schema(requiredMode = RequiredMode.REQUIRED) String reason, Long documentId,
            @Schema(requiredMode = RequiredMode.REQUIRED) int version) {

        static ExemptionResponse of(Exemption e) {
            return e == null ? null : new ExemptionResponse(e.grantedOn(), e.reason(), e.documentId(), e.version());
        }
    }

    @Schema(name = "SubsidyCheckResult")
    record CheckResponse(@Schema(requiredMode = RequiredMode.REQUIRED) boolean subsidized,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<Warning> warnings, ExemptionResponse exemption) {
    }

    @Schema(name = "SubsidyExemptionRequest")
    record ExemptionRequest(@NotNull LocalDate grantedOn, @NotBlank @Size(max = 1000) String reason,
            Long documentId, Integer version) {

        @Override
        public String toString() {
            return "ExemptionRequest[redacted]";
        }
    }

    private final SubsidyChecks checks;

    SubsidyCheckController(SubsidyChecks checks) {
        this.checks = checks;
    }

    @GetMapping(LEASE + "/subsidy-check")
    @Operation(operationId = "getSubsidyCheck",
            summary = "The WBS check of a lease of subsidized apartments: warnings and the exemption")
    CheckResponse check(@PathVariable long id) {
        SubsidyChecks.Result result = checks.check(id);
        return new CheckResponse(result.subsidized(), result.warnings(), ExemptionResponse.of(result.exemption()));
    }

    @GetMapping("/leases/subsidy-warnings")
    @Operation(operationId = "listSubsidyWarnings",
            summary = "IDs of the current leases of subsidized apartments whose WBS check shows warnings")
    List<Long> warnings() {
        return checks.leasesWithWarnings().stream().map(SubsidyChecks.LeaseWarning::leaseId).toList();
    }

    @PutMapping(LEASE + "/subsidy-exemption")
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "saveSubsidyExemption",
            summary = "Record or change the exemption of the housing office; it removes the WBS warnings")
    ExemptionResponse saveExemption(@PathVariable long id, @Valid @RequestBody ExemptionRequest request) {
        return ExemptionResponse.of(checks.saveExemption(id, request.grantedOn(), request.reason().strip(),
                request.documentId(), request.version()));
    }

    @DeleteMapping(LEASE + "/subsidy-exemption")
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "deleteSubsidyExemption", summary = "Remove the exemption of the housing office")
    ResponseEntity<Void> deleteExemption(@PathVariable long id, @RequestParam int version) {
        checks.deleteExemption(id, version);
        return ResponseEntity.noContent().build();
    }
}
