package org.opentenancy.transfer;

import java.time.Instant;

import org.opentenancy.organization.UserAuthentication;
import org.opentenancy.shared.api.ApiPaths;
import org.opentenancy.shared.security.Permissions;
import org.opentenancy.transfer.ExportScheduleRepository.Settings;
import org.opentenancy.transfer.ExportScheduleService.Overview;
import org.opentenancy.transfer.TransferController.TransferResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The automatic export into the folder of the installation (requirement 206, ADR-063), for administrators. */
@RestController
@RequestMapping(ApiPaths.BASE + "/transfers/schedule")
@Tag(name = "Transfers")
@PreAuthorize(Permissions.ORGANIZATION_ADMIN)
class ExportScheduleController {

    record ExportScheduleResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) boolean enabled,
            @Schema(requiredMode = RequiredMode.REQUIRED) ExportFrequency frequency,
            @Schema(requiredMode = RequiredMode.REQUIRED) boolean includeDocuments,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "How many exports stay in the folder") int keep,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Whether the files are protected")
            boolean passwordSet,
            @Schema(requiredMode = RequiredMode.REQUIRED,
                    description = "Whether the installation can store a password (APP_SECRET_KEY)")
            boolean passwordPossible,
            @Schema(requiredMode = RequiredMode.REQUIRED) ExportFolder.State folder,
            @Schema(description = "Path of the folder as the operator set it") String folderPath,
            @Schema(description = "When the next export is due; null while it is switched off") Instant nextRun,
            @Schema(description = "Null until the settings are saved for the first time") Integer version) {

        static ExportScheduleResponse of(Overview o) {
            return new ExportScheduleResponse(o.settings().enabled(), o.settings().frequency(),
                    o.settings().includeDocuments(), o.settings().keep(), o.passwordSet(), o.passwordPossible(),
                    o.folder(), o.folderLabel(), o.nextRun(), o.version());
        }
    }

    record ExportScheduleRequest(
            @NotNull Boolean enabled,
            @NotNull ExportFrequency frequency,
            @NotNull Boolean includeDocuments,
            @NotNull @Min(1) @Max(100) Integer keep,
            @Schema(description = "New password: 10 to 100 printable ASCII characters without spaces; empty keeps it")
            String password,
            @Schema(description = "Write the next exports without a password") Boolean removePassword,
            Integer version) {

        @Override
        public String toString() {
            return "ExportScheduleRequest[<redacted>]";
        }
    }

    private final ExportScheduleService service;

    ExportScheduleController(ExportScheduleService service) {
        this.service = service;
    }

    @GetMapping
    @Operation(operationId = "getExportSchedule", summary = "The automatic export and the state of its folder")
    ExportScheduleResponse get() {
        return ExportScheduleResponse.of(service.overview());
    }

    @PutMapping
    @Operation(operationId = "updateExportSchedule",
            summary = "Save the automatic export; switching it on starts the first export")
    ExportScheduleResponse update(UserAuthentication authentication, @Valid @RequestBody ExportScheduleRequest request) {
        return ExportScheduleResponse.of(service.save(authentication.user().userId(), request.version(),
                new Settings(request.enabled(), request.frequency(), request.includeDocuments(), request.keep()),
                request.password(), Boolean.TRUE.equals(request.removePassword())));
    }

    @PostMapping("/run")
    @Operation(operationId = "runExportSchedule", summary = "Export into the folder now")
    ResponseEntity<TransferResponse> run(UserAuthentication authentication) {
        return ResponseEntity.status(HttpStatus.ACCEPTED)
                .body(TransferResponse.of(service.runNow(authentication.user().userId())));
    }
}
