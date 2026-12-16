package org.opentenancy.dashboard;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import org.opentenancy.dashboard.DashboardService.Dashboard;
import org.opentenancy.dashboard.DashboardService.DeadlineKind;
import org.opentenancy.organization.UserAuthentication;
import org.opentenancy.shared.api.ApiPaths;
import org.opentenancy.tenancy.VacancyQuery.Vacancy;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Key figures for the start page (requirement 021); all roles see the same dashboard (decision 69). */
@RestController
@RequestMapping(ApiPaths.BASE)
@Tag(name = "Dashboard")
class DashboardController {

    private final DashboardService service;

    DashboardController(DashboardService service) {
        this.service = service;
    }

    record VacantUnitResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long unitId,
            @Schema(requiredMode = RequiredMode.REQUIRED) String unitName,
            @Schema(requiredMode = RequiredMode.REQUIRED) String type,
            @Schema(requiredMode = RequiredMode.REQUIRED) long propertyId,
            @Schema(requiredMode = RequiredMode.REQUIRED) String propertyName,
            BigDecimal areaSqm,
            @Schema(description = "Base rent of the unit's last lease; empty if never let") BigDecimal lostBaseRent) {
    }

    record VacancyResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) int residentialUnits,
            @Schema(requiredMode = RequiredMode.REQUIRED) long residentialVacant,
            @Schema(requiredMode = RequiredMode.REQUIRED) int commercialUnits,
            @Schema(requiredMode = RequiredMode.REQUIRED) long commercialVacant,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Parking spaces, garages, cellars, other")
            int otherUnits,
            @Schema(requiredMode = RequiredMode.REQUIRED) long otherVacant,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Apartments and commercial units")
            BigDecimal totalArea,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal vacantArea,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Vacant area / total area in percent")
            BigDecimal vacancyRate,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Per month") BigDecimal lostBaseRent,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<VacantUnitResponse> vacantUnits) {

        static VacancyResponse of(Vacancy v) {
            BigDecimal rate = v.totalArea().signum() == 0 ? BigDecimal.ZERO
                    : v.vacantArea().multiply(BigDecimal.valueOf(100)).divide(v.totalArea(), 1, RoundingMode.HALF_UP);
            return new VacancyResponse(v.residentialUnits(), v.residentialVacant(), v.commercialUnits(),
                    v.commercialVacant(), v.otherUnits(), v.otherVacant(), v.totalArea(), v.vacantArea(), rate,
                    v.lostBaseRent(), v.vacant().stream().map(u -> new VacantUnitResponse(u.unitId(), u.unitName(),
                            u.type(), u.propertyId(), u.propertyName(), u.areaSqm(), u.lostBaseRent())).toList());
        }
    }

    record OpenItemsResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal overdueTotal,
            @Schema(requiredMode = RequiredMode.REQUIRED) int leasesInArrears,
            @Schema(requiredMode = RequiredMode.REQUIRED) int dunningDrafts,
            @Schema(requiredMode = RequiredMode.REQUIRED,
                    description = "Open incoming payments of the whole organization") int paymentsToCheck) {
    }

    record TicketFiguresResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) Map<String, Integer> openByStatus,
            @Schema(requiredMode = RequiredMode.REQUIRED) int urgent) {
    }

    record TaskFiguresResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) int dueForMe,
            @Schema(requiredMode = RequiredMode.REQUIRED) int overdue,
            @Schema(requiredMode = RequiredMode.REQUIRED) int unassigned) {
    }

    record DeadlineResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) LocalDate date,
            @Schema(requiredMode = RequiredMode.REQUIRED) DeadlineKind kind,
            @Schema(description = "Title of a manual task") String title,
            @Schema(description = "Kind of a generated task") String taskKind,
            String subject,
            Long taskId,
            Long propertyId,
            String propertyName,
            Long leaseId,
            String leaseReference) {
    }

    record DashboardResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) VacancyResponse vacancy,
            @Schema(requiredMode = RequiredMode.REQUIRED) OpenItemsResponse openItems,
            @Schema(requiredMode = RequiredMode.REQUIRED) TicketFiguresResponse tickets,
            @Schema(requiredMode = RequiredMode.REQUIRED) TaskFiguresResponse tasks,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Next 60 days, by date")
            List<DeadlineResponse> deadlines) {

        static DashboardResponse of(Dashboard d) {
            return new DashboardResponse(VacancyResponse.of(d.vacancy()),
                    new OpenItemsResponse(d.openItems().overdueTotal(), d.openItems().leasesInArrears(),
                            d.openItems().dunningDrafts(), d.openItems().paymentsToCheck()),
                    new TicketFiguresResponse(d.tickets().openByStatus(), d.tickets().urgent()),
                    new TaskFiguresResponse(d.tasks().dueForMe(), d.tasks().overdue(), d.tasks().unassigned()),
                    d.deadlines().stream().map(x -> new DeadlineResponse(x.date(), x.kind(), x.title(), x.taskKind(),
                            x.subject(), x.taskId(), x.propertyId(), x.propertyName(), x.leaseId(),
                            x.leaseReference())).toList());
        }
    }

    @GetMapping("/dashboard")
    @Operation(operationId = "getDashboard",
            summary = "Vacancy, open items, payments to check, tickets, tasks and deadlines of the next 60 days")
    DashboardResponse dashboard(@RequestParam(required = false) Long propertyId,
            UserAuthentication authentication) {
        return DashboardResponse.of(service.dashboard(propertyId, authentication.user().userId()));
    }
}
