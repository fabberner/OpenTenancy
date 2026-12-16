package org.opentenancy.accounting;

import java.math.BigDecimal;
import java.net.URI;
import java.time.LocalDate;
import java.util.List;

import org.opentenancy.accounting.HeatingCostCalculator.Fuel;
import org.opentenancy.accounting.HeatingCostCalculator.HeatingSystem;
import org.opentenancy.accounting.HeatingRepository.SetupData;
import org.opentenancy.accounting.HeatingRepository.SetupRow;
import org.opentenancy.accounting.HeatingRepository.Stock;
import org.opentenancy.shared.api.ApiPaths;
import org.opentenancy.shared.security.Permissions;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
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

/**
 * Heating setup and fuel stocks of a property (requirement 028): every role reads, STATEMENT_PREPARE changes.
 */
@RestController
@RequestMapping(ApiPaths.BASE)
@Tag(name = "Heating")
class HeatingController {

    private final HeatingService service;

    HeatingController(HeatingService service) {
        this.service = service;
    }

    record HeatingSetupRequest(
            @NotNull LocalDate validFrom,
            @NotNull HeatingSystem system,
            @NotNull Fuel fuel,
            @Schema(requiredMode = RequiredMode.REQUIRED, allowableValues = {"HEAT_COST_ALLOCATOR", "HEATING"})
            @NotNull @Pattern(regexp = "HEAT_COST_ALLOCATOR|HEATING") String heatingMeterType,
            @Schema(description = "50–70 in Germany, 0–100 elsewhere; required for heating and combined systems")
            Integer heatingPercent,
            @Schema(description = "50–70 in Germany, 0–100 elsewhere; required for hot water and combined systems")
            Integer hotWaterPercent,
            @Schema(description = "A heat meter of a building of the property") Long hotWaterHeatMeterId,
            @Schema(description = "kWh per litre (oil) or kg (pellets); default 10 resp. 4.8")
            @DecimalMin(value = "0", inclusive = false) @Digits(integer = 5, fraction = 3)
            BigDecimal fuelEnergyKwhPerUnit,
            @Schema(description = "Required for updates") Integer version) {

        SetupData data() {
            return new SetupData(validFrom, system, fuel, heatingMeterType,
                    system == HeatingSystem.HOT_WATER ? null : heatingPercent,
                    system == HeatingSystem.HEATING ? null : hotWaterPercent, hotWaterHeatMeterId,
                    fuel == Fuel.OIL || fuel == Fuel.PELLETS ? fuelEnergyKwhPerUnit : null);
        }
    }

    record HeatingSetupResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) LocalDate validFrom,
            @Schema(requiredMode = RequiredMode.REQUIRED) HeatingSystem system,
            @Schema(requiredMode = RequiredMode.REQUIRED) Fuel fuel,
            @Schema(requiredMode = RequiredMode.REQUIRED) String heatingMeterType,
            Integer heatingPercent,
            Integer hotWaterPercent,
            Long hotWaterHeatMeterId,
            BigDecimal fuelEnergyKwhPerUnit,
            @Schema(requiredMode = RequiredMode.REQUIRED) int version) {

        static HeatingSetupResponse of(SetupRow s) {
            return new HeatingSetupResponse(s.id(), s.validFrom(), s.system(), s.fuel(), s.heatingMeterType(),
                    s.heatingPercent(), s.hotWaterPercent(), s.hotWaterHeatMeterId(), s.fuelEnergyKwhPerUnit(),
                    s.version());
        }
    }

    record FuelStockRequest(
            @NotNull LocalDate date,
            @NotNull @DecimalMin("0") @Digits(integer = 11, fraction = 3) BigDecimal quantity) {
    }

    record FuelStockResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) LocalDate date,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Litres of oil or kg of pellets")
            BigDecimal quantity,
            @Schema(requiredMode = RequiredMode.REQUIRED) int version) {

        static FuelStockResponse of(Stock s) {
            return new FuelStockResponse(s.id(), s.date(), s.quantity(), s.version());
        }
    }

    @GetMapping("/properties/{propertyId}/heating-setups")
    @Operation(operationId = "listHeatingSetups", summary = "Heating setups of the property, newest first")
    List<HeatingSetupResponse> setups(@PathVariable long propertyId) {
        return service.setups(propertyId).stream().map(HeatingSetupResponse::of).toList();
    }

    @PostMapping("/properties/{propertyId}/heating-setups")
    @PreAuthorize(Permissions.STATEMENT_PREPARE)
    @Operation(operationId = "createHeatingSetup", summary = "Set up the central heating of the property from a date")
    ResponseEntity<HeatingSetupResponse> create(@PathVariable long propertyId,
            @Valid @RequestBody HeatingSetupRequest request) {
        HeatingSetupResponse created = HeatingSetupResponse.of(service.create(propertyId, request.data()));
        return ResponseEntity.created(URI.create(ApiPaths.BASE + "/heating-setups/" + created.id())).body(created);
    }

    @PutMapping("/heating-setups/{id}")
    @PreAuthorize(Permissions.STATEMENT_PREPARE)
    @Operation(operationId = "updateHeatingSetup", summary = "Change a heating setup")
    HeatingSetupResponse update(@PathVariable long id, @Valid @RequestBody HeatingSetupRequest request) {
        if (request.version() == null) {
            throw new org.opentenancy.shared.api.FieldValidationException("version", "NotNull");
        }
        return HeatingSetupResponse.of(service.update(id, request.version(), request.data()));
    }

    @DeleteMapping("/heating-setups/{id}")
    @PreAuthorize(Permissions.STATEMENT_PREPARE)
    @Operation(operationId = "deleteHeatingSetup", summary = "Delete a heating setup")
    ResponseEntity<Void> delete(@PathVariable long id, @RequestParam int version) {
        service.delete(id, version);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/properties/{propertyId}/fuel-stocks")
    @Operation(operationId = "listFuelStocks", summary = "Stocks of oil or pellets, newest first")
    List<FuelStockResponse> stocks(@PathVariable long propertyId) {
        return service.stocks(propertyId).stream().map(FuelStockResponse::of).toList();
    }

    @PostMapping("/properties/{propertyId}/fuel-stocks")
    @PreAuthorize(Permissions.STATEMENT_PREPARE)
    @Operation(operationId = "createFuelStock", summary = "Record the stock of oil or pellets on a day")
    ResponseEntity<FuelStockResponse> addStock(@PathVariable long propertyId,
            @Valid @RequestBody FuelStockRequest request) {
        FuelStockResponse created = FuelStockResponse.of(service.addStock(propertyId, request.date(),
                request.quantity()));
        return ResponseEntity.created(URI.create(ApiPaths.BASE + "/properties/" + propertyId + "/fuel-stocks/"
                + created.id())).body(created);
    }

    @DeleteMapping("/properties/{propertyId}/fuel-stocks/{id}")
    @PreAuthorize(Permissions.STATEMENT_PREPARE)
    @Operation(operationId = "deleteFuelStock", summary = "Delete a stock")
    ResponseEntity<Void> deleteStock(@PathVariable long propertyId, @PathVariable long id,
            @RequestParam int version) {
        service.deleteStock(propertyId, id, version);
        return ResponseEntity.noContent().build();
    }
}
