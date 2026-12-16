package org.opentenancy.accounting;

import java.util.List;

import org.opentenancy.accounting.StatementPositionRepository.Position;
import org.opentenancy.accounting.StatementPositionService.Positions;
import org.opentenancy.shared.api.ApiPaths;
import org.opentenancy.shared.security.Permissions;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Statement positions (requirement 074): the default in the settings and the own positions of a property. */
@RestController
@RequestMapping(ApiPaths.BASE)
@Tag(name = "Statement positions")
class StatementPositionController {

    private static final String DEFAULTS = "/statement-positions";
    private static final String OF_PROPERTY = "/properties/{propertyId}/statement-positions";

    private final StatementPositionService service;

    StatementPositionController(StatementPositionService service) {
        this.service = service;
    }

    record StatementPositionDto(
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotBlank @Size(max = 200) String nameDe,
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotBlank @Size(max = 200) String nameEn,
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull List<@NotNull Long> costTypeIds,
            @Schema(description = "Responses: all cost types of the position use the same key and units; otherwise "
                    + "the statement lists them separately") Boolean consistent) {
    }

    record StatementPositionsRequest(
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull @Size(max = 200)
            List<@Valid @NotNull StatementPositionDto> positions) {

        List<Position> toPositions() {
            return positions.stream().map(p -> new Position(p.nameDe(), p.nameEn(), p.costTypeIds())).toList();
        }
    }

    record StatementPositionsResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "The property has own positions")
            boolean own,
            @Schema(requiredMode = RequiredMode.REQUIRED,
                    description = "The organization stored a default; otherwise the preset applies")
            boolean defaultStored,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<StatementPositionDto> positions) {

        static StatementPositionsResponse of(Positions p) {
            return new StatementPositionsResponse(p.own(), p.defaultStored(), p.positions().stream()
                    .map(s -> new StatementPositionDto(s.nameDe(), s.nameEn(), s.costTypeIds(), s.consistent()))
                    .toList());
        }
    }

    @GetMapping(DEFAULTS)
    @Operation(operationId = "getDefaultStatementPositions", summary = "The default statement positions")
    StatementPositionsResponse defaults() {
        return StatementPositionsResponse.of(service.defaults());
    }

    @PutMapping(DEFAULTS)
    @PreAuthorize(Permissions.ACCOUNTING_SETTINGS)
    @Operation(operationId = "saveDefaultStatementPositions", summary = "Change the default statement positions")
    StatementPositionsResponse saveDefaults(@Valid @RequestBody StatementPositionsRequest request) {
        return StatementPositionsResponse.of(service.saveDefaults(request.toPositions()));
    }

    @DeleteMapping(DEFAULTS)
    @PreAuthorize(Permissions.ACCOUNTING_SETTINGS)
    @Operation(operationId = "resetDefaultStatementPositions", summary = "Use the preset positions again")
    StatementPositionsResponse resetDefaults() {
        return StatementPositionsResponse.of(service.resetDefaults());
    }

    @GetMapping(OF_PROPERTY)
    @Operation(operationId = "getPropertyStatementPositions",
            summary = "The statement positions of a property (own or the default) with the rule check")
    StatementPositionsResponse property(@PathVariable long propertyId) {
        return StatementPositionsResponse.of(service.property(propertyId));
    }

    @PutMapping(OF_PROPERTY)
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "savePropertyStatementPositions", summary = "Own statement positions for the property")
    StatementPositionsResponse saveOwn(@PathVariable long propertyId,
            @Valid @RequestBody StatementPositionsRequest request) {
        return StatementPositionsResponse.of(service.saveOwn(propertyId, request.toPositions()));
    }

    @DeleteMapping(OF_PROPERTY)
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "usePropertyDefaultStatementPositions",
            summary = "The property uses the default positions again")
    StatementPositionsResponse useDefault(@PathVariable long propertyId) {
        return StatementPositionsResponse.of(service.useDefault(propertyId));
    }
}
