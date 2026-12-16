package org.opentenancy.property;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

import org.opentenancy.property.UnitValidation.AreaRequiredForType;
import org.opentenancy.property.UnitValidation.HalfSteps;
import org.opentenancy.property.UnitValidation.SubsidyBindingDate;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Request and response bodies of the unit API. */
final class UnitApi {

    private UnitApi() {
    }

    @AreaRequiredForType
    @SubsidyBindingDate
    @Schema(description = "Values that do not apply to the type are ignored: living details for parking spaces, "
            + "garages, cellars and other units; subsidized housing for all types except APARTMENT.")
    record UnitRequest(
            @NotNull UnitType type,
            @NotBlank @Size(max = 100) String name,
            @NotNull Long buildingId,
            @Size(max = 50) @Schema(description = "Free text, e.g. EG, 1. OG, DG") String floor,
            @DecimalMin(value = "0", inclusive = false) @DecimalMax("99999999.99") @Digits(integer = 8, fraction = 2)
            BigDecimal areaSqm,
            @DecimalMin("0.5") @DecimalMax("99.5") @HalfSteps BigDecimal numberOfRooms,
            @Min(0) @Max(20) Integer numberOfBathrooms,
            @Min(0) @Max(20) Integer numberOfBalconies,
            @Min(1) @Max(10) Integer numberOfFloors,
            Boolean hasGarden,
            Boolean hasKitchenRoom,
            Boolean hasBuiltInKitchen,
            @PlausibleYear(earliest = 1800) Integer yearOfLastRenovation,
            Boolean subsidizedHousing,
            LocalDate subsidyBindingUntil,
            @Size(max = 2000) String description,
            @Schema(description = "Heated area if it differs from the area, e.g. without conservatory (heating costs)")
            @DecimalMin(value = "0", inclusive = false) @DecimalMax("999999.99") @Digits(integer = 6, fraction = 2)
            BigDecimal heatedAreaSqm,
            @Schema(description = "Required for updates: version of the loaded unit") Integer version) {

        UnitRequest {
            name = strip(name);
            floor = strip(floor);
            description = strip(description);
        }

        UnitData toData() {
            return new UnitData(buildingId, type, name, floor, areaSqm, numberOfRooms, numberOfBathrooms,
                    numberOfBalconies, numberOfFloors, Boolean.TRUE.equals(hasGarden),
                    Boolean.TRUE.equals(hasKitchenRoom), Boolean.TRUE.equals(hasBuiltInKitchen), yearOfLastRenovation,
                    Boolean.TRUE.equals(subsidizedHousing), subsidyBindingUntil, description, heatedAreaSqm).forType();
        }
    }

    record UnitResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) long buildingId,
            @Schema(requiredMode = RequiredMode.REQUIRED) UnitType type,
            @Schema(requiredMode = RequiredMode.REQUIRED) String name,
            String floor,
            BigDecimal areaSqm,
            BigDecimal numberOfRooms,
            Integer numberOfBathrooms,
            Integer numberOfBalconies,
            Integer numberOfFloors,
            @Schema(requiredMode = RequiredMode.REQUIRED) boolean hasGarden,
            @Schema(requiredMode = RequiredMode.REQUIRED) boolean hasKitchenRoom,
            @Schema(requiredMode = RequiredMode.REQUIRED) boolean hasBuiltInKitchen,
            Integer yearOfLastRenovation,
            @Schema(requiredMode = RequiredMode.REQUIRED) boolean subsidizedHousing,
            LocalDate subsidyBindingUntil,
            String description,
            BigDecimal heatedAreaSqm,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Binding date passed, end not confirmed yet")
            boolean subsidyEndPending,
            @Schema(description = "The confirmed end of the subsidy binding") LocalDate subsidyEndedOn,
            Instant subsidyEndConfirmedAt,
            @Schema(description = "User who confirmed; empty if an owner confirmed in the portal")
            String subsidyEndConfirmedBy,
            @Schema(requiredMode = RequiredMode.REQUIRED) boolean subsidyEndConfirmedInPortal,
            String subsidyEndNote,
            @Schema(requiredMode = RequiredMode.REQUIRED) int version,
            @Schema(description = "Cover picture (requirement 049)") Long coverDocumentId) {

        static UnitResponse of(Unit unit, LocalDate today) {
            UnitData d = unit.data();
            return new UnitResponse(unit.id(), d.buildingId(), d.type(), d.name(), d.floor(), d.areaSqm(),
                    d.numberOfRooms(), d.numberOfBathrooms(), d.numberOfBalconies(), d.numberOfFloors(),
                    d.hasGarden(), d.hasKitchenRoom(), d.hasBuiltInKitchen(), d.yearOfLastRenovation(),
                    d.subsidizedHousing(), d.subsidyBindingUntil(), d.description(), d.heatedAreaSqm(),
                    unit.subsidyEndPending(today), unit.subsidyEnd().endedOn(), unit.subsidyEnd().confirmedAt(),
                    unit.subsidyEnd().confirmedByUser(), unit.subsidyEnd().confirmedInPortal(),
                    unit.subsidyEnd().note(), unit.version(), unit.coverDocumentId());
        }
    }

    private static String strip(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }
}
