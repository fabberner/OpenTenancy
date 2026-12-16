package org.opentenancy.portal;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import org.opentenancy.accounting.OwnerDevelopment;
import org.opentenancy.reports.OwnerReports;
import org.opentenancy.shared.api.ApiPaths;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** The page "Development" of the owner portal (requirement 073); no export in the portal. */
@RestController
@RequestMapping(ApiPaths.BASE + "/portal/owner/development")
@Tag(name = "Portal")
class PortalDevelopmentController {

    private final PortalDevelopmentService service;

    PortalDevelopmentController(PortalDevelopmentService service) {
        this.service = service;
    }

    record DevelopmentUnit(
            @Schema(requiredMode = RequiredMode.REQUIRED) long unitId,
            @Schema(requiredMode = RequiredMode.REQUIRED) String name,
            @Schema(requiredMode = RequiredMode.REQUIRED) String propertyName) {
    }

    record DevelopmentPeriod(
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "2026 or 2026-11") String period,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal income,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "By expense group, HOUSE_MONEY for WEG units")
            Map<String, BigDecimal> expenses,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Including VAT") BigDecimal managementFee,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal result,
            @Schema(requiredMode = RequiredMode.REQUIRED) boolean beforeOwnership) {

        static DevelopmentPeriod of(OwnerDevelopment.Period p) {
            return new DevelopmentPeriod(p.period(), p.income(), p.expenses(), p.managementFee(), p.result(),
                    p.beforeOwnership());
        }
    }

    record DevelopmentUnitYear(
            @Schema(requiredMode = RequiredMode.REQUIRED) long unitId,
            @Schema(requiredMode = RequiredMode.REQUIRED) String unitName,
            @Schema(requiredMode = RequiredMode.REQUIRED) String propertyName,
            @Schema(requiredMode = RequiredMode.REQUIRED) int year,
            @Schema(requiredMode = RequiredMode.REQUIRED) int vacantDays,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal lostBaseRent,
            @Schema(description = "Operating and heating costs per m² and month from final statements")
            BigDecimal costsPerSqmMonth) {

        static DevelopmentUnitYear of(OwnerReports.UnitYear u) {
            return new DevelopmentUnitYear(u.unitId(), u.unitName(), u.propertyName(), u.year(), u.vacantDays(),
                    u.lostBaseRent(), u.costsPerSqmMonth());
        }
    }

    record PortalDevelopmentResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) List<DevelopmentUnit> units,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<DevelopmentPeriod> years,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<DevelopmentPeriod> months,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<DevelopmentUnitYear> unitYears) {
    }

    @GetMapping
    @Operation(operationId = "getPortalDevelopment",
            summary = "Income and expenses (last 5 years and 12 months), vacancy and costs of the owner's rented units")
    PortalDevelopmentResponse development(PortalAuthentication authentication,
            @RequestParam(required = false) Long unitId) {
        PortalDevelopmentService.Development d = service.of(authentication, unitId);
        return new PortalDevelopmentResponse(
                d.units().stream().map(u -> new DevelopmentUnit(u.unitId(), u.name(), u.propertyName())).toList(),
                d.finances().years().stream().map(DevelopmentPeriod::of).toList(),
                d.finances().months().stream().map(DevelopmentPeriod::of).toList(),
                d.unitYears().stream().map(DevelopmentUnitYear::of).toList());
    }
}
