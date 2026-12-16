package org.opentenancy.property;

import java.time.Clock;
import java.time.LocalDate;

import org.opentenancy.jurisdiction.Jurisdiction;
import org.opentenancy.jurisdiction.Jurisdictions;
import org.opentenancy.property.UnitApi.UnitResponse;
import org.opentenancy.shared.api.ApiPaths;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** A unit by its own ID for the unit page (requirement 058); changes stay under the property. */
@RestController
@RequestMapping(ApiPaths.BASE + "/units")
@Tag(name = "Units")
class UnitPageController {

    private final UnitService service;
    private final Jurisdictions jurisdictions;
    private final Clock clock;

    UnitPageController(UnitService service, Jurisdictions jurisdictions, Clock clock) {
        this.service = service;
        this.jurisdictions = jurisdictions;
        this.clock = clock;
    }

    record UnitDetailResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long propertyId,
            @Schema(requiredMode = RequiredMode.REQUIRED) UnitResponse unit,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Of the property (requirement 064)")
            Jurisdiction jurisdiction) {
    }

    @GetMapping("/{unitId}")
    @Operation(operationId = "getUnit", summary = "A unit with the property it belongs to")
    UnitDetailResponse get(@PathVariable long unitId) {
        UnitRepository.UnitWithProperty found = service.get(unitId);
        return new UnitDetailResponse(found.propertyId(), UnitResponse.of(found.unit(), LocalDate.now(clock)),
                jurisdictions.ofProperty(found.propertyId()));
    }
}
