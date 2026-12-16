package org.opentenancy.portal;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.List;
import java.util.Set;

import org.opentenancy.metering.ConsumptionInformationService;
import org.opentenancy.metering.ConsumptionInformationService.TenantMonth;
import org.opentenancy.metering.MeteredService;
import org.opentenancy.metering.MonthlyInformation;
import org.opentenancy.metering.UnitOfMeasure;
import org.opentenancy.shared.api.ApiPaths;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The monthly consumption information in the tenant portal (§ 6a HeizkostenV, requirement 183): the months of the
 * tenant's units while the lease ran, with the comparisons; the PDF is a shared document of the lease.
 */
@RestController
@RequestMapping(ApiPaths.BASE + "/portal")
@Tag(name = "Portal")
class PortalConsumptionController {

    private final PortalScope scopes;
    private final ConsumptionInformationService information;

    PortalConsumptionController(PortalScope scopes, ConsumptionInformationService information) {
        this.scopes = scopes;
        this.information = information;
    }

    record PortalConsumptionLine(
            @Schema(requiredMode = RequiredMode.REQUIRED) MeteredService service,
            @Schema(requiredMode = RequiredMode.REQUIRED) UnitOfMeasure unitOfMeasure,
            @Schema(requiredMode = RequiredMode.REQUIRED) boolean converted,
            BigDecimal amount,
            BigDecimal previousMonth,
            Integer changeToPreviousMonth,
            BigDecimal previousYear,
            Integer changeToPreviousYear,
            @Schema(description = "Average user of the metering company") BigDecimal benchmark,
            Integer changeToBenchmark,
            @Schema(requiredMode = RequiredMode.REQUIRED) boolean estimated,
            @Schema(requiredMode = RequiredMode.REQUIRED) boolean errors) {

        static PortalConsumptionLine of(MonthlyInformation.Line l) {
            return new PortalConsumptionLine(l.service(), l.unitOfMeasure(), l.converted(), l.amount(),
                    l.previousMonth(), l.changeToPreviousMonth(), l.previousYear(), l.changeToPreviousYear(),
                    l.benchmark(), l.changeToBenchmark(), l.estimated(), l.errors());
        }
    }

    record PortalConsumptionMonth(
            @Schema(requiredMode = RequiredMode.REQUIRED) YearMonth period,
            @Schema(requiredMode = RequiredMode.REQUIRED) long leaseId,
            @Schema(requiredMode = RequiredMode.REQUIRED) String unitName,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<PortalConsumptionLine> lines,
            @Schema(description = "The information as PDF, a shared document") Long documentId) {

        static PortalConsumptionMonth of(TenantMonth m) {
            return new PortalConsumptionMonth(m.information().period(), m.leaseId(), m.unitName(),
                    m.information().lines().stream().map(PortalConsumptionLine::of).toList(), m.documentId());
        }
    }

    @GetMapping("/consumption")
    @Operation(operationId = "listPortalConsumption",
            summary = "Monthly consumption information of the tenant's units, newest first (§ 6a HeizkostenV)")
    List<PortalConsumptionMonth> list(PortalAuthentication authentication) {
        Set<Long> leaseIds = scopes.of(authentication).leaseIds();
        return information.forTenant(leaseIds).stream().map(PortalConsumptionMonth::of).toList();
    }
}
