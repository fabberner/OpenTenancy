package org.opentenancy.communication;

import java.time.LocalDate;
import java.util.List;

import org.opentenancy.shared.api.ApiPaths;
import org.opentenancy.shared.security.Permissions;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** The landlord confirmation (§ 19 BMG) created by staff from the lease (requirement 061, decision 177). */
@RestController
@RequestMapping(ApiPaths.BASE + "/leases/{leaseId}/landlord-confirmation")
@Tag(name = "Letters")
class LandlordConfirmationController {

    private final LandlordConfirmations confirmations;

    LandlordConfirmationController(LandlordConfirmations confirmations) {
        this.confirmations = confirmations;
    }

    record ConfirmationRequest(
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull @Pattern(regexp = "MOVE_IN|MOVE_OUT") String event,
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull LocalDate date,
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotEmpty List<String> persons) {

        @Override
        public String toString() {
            return "ConfirmationRequest[event=" + event + ", redacted]";
        }
    }

    record ConfirmationResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "The archived confirmation") long documentId) {
    }

    @GetMapping("/persons")
    @Operation(operationId = "listConfirmationPersons",
            summary = "Tenants and co-residents of the lease on the day, who may be named in the confirmation")
    List<String> persons(@PathVariable long leaseId, @RequestParam LocalDate date) {
        return confirmations.persons(leaseId, date);
    }

    @PostMapping
    @PreAuthorize(Permissions.LETTER_WRITE)
    @Operation(operationId = "createLandlordConfirmation",
            summary = "Create the landlord confirmation, archive it with the lease and share it with the tenants")
    ConfirmationResponse create(@PathVariable long leaseId, @Valid @RequestBody ConfirmationRequest request) {
        return new ConfirmationResponse(confirmations.create(leaseId, request.event(), request.date(),
                request.persons()));
    }
}
