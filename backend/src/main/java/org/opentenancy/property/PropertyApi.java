package org.opentenancy.property;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;

import org.opentenancy.jurisdiction.Jurisdiction;
import org.opentenancy.shared.address.Address;
import org.opentenancy.shared.api.FieldValidationException;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Request and response bodies of the property API. */
final class PropertyApi {

    static final int NAME_MAX = 200;
    static final int DESCRIPTION_MAX = 2000;

    private PropertyApi() {
    }

    record PropertyRequest(
            @NotBlank @Size(max = NAME_MAX) String name,
            @NotNull @Valid Address address,
            @Size(max = DESCRIPTION_MAX) String description,
            @Schema(description = "Capping limit of § 558 (3) BGB in percent: 20 (default) or 15")
            Integer cappingLimitPercent,
            @Schema(description = "Responsible user (requirement 022); empty for nobody") Long responsibleUserId,
            @Schema(description = "Required for updates: version of the loaded property") Integer version) {

        PropertyRequest {
            name = strip(name);
            description = strip(description);
        }

        /** 20 % or, in areas with a state ordinance, 15 % (decision 32). */
        int cappingLimit() {
            if (cappingLimitPercent == null) {
                return 20;
            }
            if (cappingLimitPercent != 15 && cappingLimitPercent != 20) {
                throw new FieldValidationException("cappingLimitPercent", "CappingLimit");
            }
            return cappingLimitPercent;
        }
    }

    record BuildingRequest(
            @NotBlank @Size(max = NAME_MAX) String name,
            @Valid @Schema(description = "Own address; null means the address of the property") Address address,
            @PlausibleYear(earliest = 1000, yearsAhead = 5) Integer yearOfConstruction,
            @Schema(description = "Listed building; default false") Boolean historicPreservation,
            @DecimalMin("0") @DecimalMax("99999999.99") @Digits(integer = 8, fraction = 2) BigDecimal residentialAreaSqm,
            @DecimalMin("0") @DecimalMax("99999999.99") @Digits(integer = 8, fraction = 2) BigDecimal commercialAreaSqm,
            @Min(1) @Max(200) Integer numberOfFloors,
            @Size(max = DESCRIPTION_MAX) String description,
            @Schema(description = "Required for updates: version of the loaded building") Integer version) {

        BuildingRequest {
            name = strip(name);
            description = strip(description);
            historicPreservation = Boolean.TRUE.equals(historicPreservation);
        }

        BuildingData toData() {
            return new BuildingData(name, address, yearOfConstruction, historicPreservation, residentialAreaSqm,
                    commercialAreaSqm, numberOfFloors, description);
        }
    }

    record VersionRequest(@NotNull Integer version) {
    }

    record PropertySummaryResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) String name,
            @Schema(requiredMode = RequiredMode.REQUIRED) Address address,
            @Schema(requiredMode = RequiredMode.REQUIRED) int buildingCount,
            @Schema(requiredMode = RequiredMode.REQUIRED) int unitCount,
            @Schema(requiredMode = RequiredMode.REQUIRED) boolean archived,
            Long responsibleUserId,
            @Schema(description = "Cover picture (requirement 049): thumbnail via getThumbnail") Long coverDocumentId,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Number of pinned notes (requirement 125)")
            int pinnedNotes,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Units let today (requirement 137)")
            int occupiedUnits,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Open tickets (requirement 137)")
            int openTickets,
            @Schema(description = "Subject and start of the note pinned last, at most 150 characters; only with access "
                    + "to personal data (requirement 221)")
            String pinnedNote) {

        static PropertySummaryResponse of(PropertySummary summary) {
            return new PropertySummaryResponse(summary.id(), summary.name(), summary.address(),
                    summary.buildingCount(), summary.unitCount(), summary.archived(), summary.responsibleUserId(),
                    summary.coverDocumentId(), summary.pinnedNotes(), summary.occupiedUnits(),
                    summary.openTickets(), summary.pinnedNote());
        }
    }

    record BuildingResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) String name,
            @Schema(description = "Own address; null means the address of the property") Address address,
            Integer yearOfConstruction,
            @Schema(requiredMode = RequiredMode.REQUIRED) boolean historicPreservation,
            BigDecimal residentialAreaSqm,
            BigDecimal commercialAreaSqm,
            Integer numberOfFloors,
            String description,
            @Schema(requiredMode = RequiredMode.REQUIRED) int version) {

        static BuildingResponse of(Building building) {
            return new BuildingResponse(building.id(), building.name(), building.address(),
                    building.yearOfConstruction(), building.historicPreservation(), building.residentialAreaSqm(),
                    building.commercialAreaSqm(), building.numberOfFloors(), building.description(),
                    building.version());
        }
    }

    record PropertyResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) String name,
            @Schema(requiredMode = RequiredMode.REQUIRED) Address address,
            String description,
            @Schema(description = "Set if archived; archived properties are read-only") OffsetDateTime archivedAt,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Capping limit of § 558 (3) BGB in percent")
            int cappingLimitPercent,
            @Schema(description = "Responsible user (requirement 022)") Long responsibleUserId,
            @Schema(requiredMode = RequiredMode.REQUIRED) int version,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<BuildingResponse> buildings,
            @Schema(description = "Cover picture (requirement 049)") Long coverDocumentId,
            @Schema(requiredMode = RequiredMode.REQUIRED,
                    description = "From the country of the address (requirement 064); legal automatics only for DE")
            Jurisdiction jurisdiction) {

        static PropertyResponse of(Property property, List<Building> buildings) {
            return new PropertyResponse(property.id(), property.name(), property.address(), property.description(),
                    property.archivedAt(), property.cappingLimitPercent(), property.responsibleUserId(),
                    property.version(), buildings.stream().map(BuildingResponse::of).toList(),
                    property.coverDocumentId(), Jurisdiction.of(property.address().countryCode()));
        }
    }

    private static String strip(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }
}
