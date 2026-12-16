package org.opentenancy.accounting;

import java.math.BigDecimal;
import java.net.URI;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.Objects;
import java.util.stream.Stream;

import org.opentenancy.accounting.StatementRepository.ExternalShare;
import org.opentenancy.accounting.StatementRepository.LineRow;
import org.opentenancy.accounting.StatementRepository.Run;
import org.opentenancy.accounting.StatementRepository.RunStatus;
import org.opentenancy.accounting.StatementRepository.StatementRow;
import org.opentenancy.accounting.StatementService.ExternalView;
import org.opentenancy.accounting.StatementService.StatementDetails;
import org.opentenancy.jurisdiction.Jurisdiction;
import org.opentenancy.shared.api.ApiPaths;
import org.opentenancy.shared.api.PageQuery;
import org.opentenancy.shared.api.PageResponse;
import org.opentenancy.shared.security.Permissions;
import org.opentenancy.tenancy.LeaseBillingQuery;
import org.opentenancy.tenancy.LeasePayer;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Utility statement runs and statements (requirements 014, 015). */
@RestController
@RequestMapping(ApiPaths.BASE)
@Tag(name = "Utility statements")
class StatementController {

    private final StatementService service;
    private final StatementSendingService sending;
    private final LeaseBillingQuery leases;

    StatementController(StatementService service, StatementSendingService sending, LeaseBillingQuery leases) {
        this.service = service;
        this.sending = sending;
        this.leases = leases;
    }

    record StatementRunRequest(@NotNull Long propertyId, @NotNull LocalDate periodFrom,
            @NotNull LocalDate periodTo) {
    }

    record StatementWarningResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) String code,
            Long unitId,
            String unitName,
            Long leaseId,
            String leaseReference,
            Long costTypeId,
            String costTypeName,
            @Schema(description = "PLAUSIBILITY for the checks of requirement 076, empty for completeness warnings")
            String group,
            @Schema(requiredMode = RequiredMode.REQUIRED,
                    description = "Compared values as plain numbers (amount, previous, percent, …) or meterType")
            Map<String, String> params,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Bills concerned (possible duplicates)")
            List<Long> billIds,
            @Schema(description = "Identifies a plausibility warning for marking it as checked") String subject,
            @Schema(description = "Marked as checked") StatementCheckAckResponse acknowledged) {
    }

    record StatementCheckAckResponse(
            String note,
            String by,
            @Schema(requiredMode = RequiredMode.REQUIRED) Instant at) {
    }

    record StatementCheckAckRequest(@Size(max = 1000) String note) {
    }

    /** A finding of the completeness check (requirement 148). */
    record CompletenessFindingResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) StatementCompleteness.Group group,
            @Schema(requiredMode = RequiredMode.REQUIRED) StatementCompleteness.Severity severity,
            @Schema(requiredMode = RequiredMode.REQUIRED) String code,
            Long unitId,
            String unitName,
            Long leaseId,
            String leaseReference,
            Long costTypeId,
            String costTypeName,
            @Schema(requiredMode = RequiredMode.REQUIRED) Map<String, String> params,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<Long> billIds,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "For accepting an error with a note")
            String subject,
            @Schema(description = "The error was accepted with this note") StatementCheckAckResponse accepted,
            @Schema(requiredMode = RequiredMode.REQUIRED,
                    description = "An error neither fixed nor accepted: the flow does not continue")
            boolean blocking) {
    }

    record StatementCheckSettingsDto(
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull @DecimalMin("0.1") @DecimalMax("1000")
            @Digits(integer = 4, fraction = 1) BigDecimal costChangePercent,
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull @DecimalMin("0.1") @DecimalMax("1000")
            @Digits(integer = 4, fraction = 1) BigDecimal leaseChangePercent,
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull @DecimalMin("0.1") @DecimalMax("100")
            @Digits(integer = 3, fraction = 1) BigDecimal coverageLowPercent,
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull @DecimalMin("100.1") @DecimalMax("1000")
            @Digits(integer = 4, fraction = 1) BigDecimal coverageHighPercent,
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull @DecimalMin("1.01") @DecimalMax("99")
            @Digits(integer = 2, fraction = 2) BigDecimal consumptionHigh,
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull @DecimalMin("0.01") @DecimalMax("0.99")
            @Digits(integer = 1, fraction = 2) BigDecimal consumptionLow,
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull @Min(0) @Max(90) Integer duplicateDays,
            @Schema(requiredMode = RequiredMode.REQUIRED,
                    description = "Changes against the previous year marked in the letter from this percentage")
            @NotNull @DecimalMin("0.1") @DecimalMax("100") @Digits(integer = 3, fraction = 1)
            BigDecimal markChangePercent,
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull Boolean costChange,
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull Boolean costMissing,
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull Boolean duplicates,
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull Boolean leaseChange,
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull Boolean coverage,
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull Boolean consumption,
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull Boolean persons) {

        static StatementCheckSettingsDto of(StatementPlausibility.Settings s) {
            return new StatementCheckSettingsDto(s.costChangePercent(), s.leaseChangePercent(),
                    s.coverageLowPercent(), s.coverageHighPercent(), s.consumptionHigh(), s.consumptionLow(),
                    s.duplicateDays(), s.markChangePercent(), s.costChange(), s.costMissing(), s.duplicates(),
                    s.leaseChange(), s.coverage(), s.consumption(), s.persons());
        }

        StatementPlausibility.Settings toSettings() {
            return new StatementPlausibility.Settings(costChangePercent, leaseChangePercent, coverageLowPercent,
                    coverageHighPercent, consumptionHigh, consumptionLow, duplicateDays, markChangePercent,
                    costChange, costMissing, duplicates, leaseChange, coverage, consumption, persons);
        }
    }

    /** The steps of the calculation per HeizkostenV (requirement 028), shown in the check tab. */
    record HeatingStepsResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal totalCosts,
            BigDecimal fuelEnergyKwh,
            @Schema(description = "Energy for hot water: heat meter or formula of § 9 (2)") BigDecimal hotWaterEnergyKwh,
            @Schema(requiredMode = RequiredMode.REQUIRED) boolean formula,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal hotWaterShare,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal heatingCosts,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal hotWaterCosts,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal heatedArea,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal heatingUnits,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal hotWaterM3,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal heatingConsumptionRate,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal heatingAreaRate,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal hotWaterConsumptionRate,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal hotWaterAreaRate,
            @Schema(requiredMode = RequiredMode.REQUIRED) boolean heatingByAreaOnly,
            @Schema(requiredMode = RequiredMode.REQUIRED) boolean hotWaterByAreaOnly,
            BigDecimal co2KgPerSqm,
            Integer co2TenantPercent) {

        static HeatingStepsResponse of(HeatingCostCalculator.Steps s) {
            return s == null ? null : new HeatingStepsResponse(s.totalCosts(), s.fuelEnergyKwh(),
                    s.hotWaterEnergyKwh(), s.formula(), s.hotWaterShare(), s.heatingCosts(), s.hotWaterCosts(),
                    s.heatedArea(), s.heatingUnits(), s.hotWaterM3(), rate(s.heatingConsumptionRate()),
                    rate(s.heatingAreaRate()), rate(s.hotWaterConsumptionRate()), rate(s.hotWaterAreaRate()),
                    s.heatingByAreaOnly(), s.hotWaterByAreaOnly(), s.co2KgPerSqm(), s.co2TenantPercent());
        }

        private static BigDecimal rate(BigDecimal value) {
            return value.setScale(6, java.math.RoundingMode.HALF_UP).stripTrailingZeros();
        }
    }

    /** The heating part of a statement line (requirement 028). */
    record HeatingLineResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal area,
            BigDecimal heatingUnits,
            BigDecimal hotWaterM3,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal heatingConsumption,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal heatingArea,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal hotWaterConsumption,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal hotWaterArea,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal gross,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal co2Costs,
            Integer co2TenantPercent,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Deducted: the landlord bears it")
            BigDecimal co2LandlordShare) {

        static HeatingLineResponse of(StatementCalculator.HeatingDetails d) {
            return d == null ? null : new HeatingLineResponse(d.area(), d.heatingUnits(), d.hotWaterM3(),
                    d.heatingConsumption(), d.heatingArea(), d.hotWaterConsumption(), d.hotWaterArea(), d.gross(),
                    d.co2Costs(), d.co2TenantPercent(), d.co2LandlordShare());
        }
    }

    record StatementRunResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) long propertyId,
            @Schema(requiredMode = RequiredMode.REQUIRED) String propertyName,
            @Schema(requiredMode = RequiredMode.REQUIRED) LocalDate periodFrom,
            @Schema(requiredMode = RequiredMode.REQUIRED) LocalDate periodTo,
            @Schema(requiredMode = RequiredMode.REQUIRED) RunStatus status,
            Instant calculatedAt,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<StatementWarningResponse> warnings,
            @Schema(requiredMode = RequiredMode.REQUIRED) int statementCount,
            @Schema(description = "Last day the statements must reach the tenants (§ 556 (3) BGB); empty outside "
                    + "Germany (requirement 064)")
            LocalDate deadline,
            @Schema(requiredMode = RequiredMode.REQUIRED) int version,
            @Schema(description = "Steps of the heating calculation per HeizkostenV, if any") HeatingStepsResponse heating,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Of the property (requirement 064)")
            Jurisdiction jurisdiction,
            @Schema(requiredMode = RequiredMode.REQUIRED, minimum = "1", maximum = "6",
                    description = "Furthest step of the flow the run reached (requirement 147)")
            int currentStep) {
    }

    record StatementStepRequest(@Min(1) @Max(6) int step) {
    }

    record StatementCostResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long costTypeId,
            @Schema(requiredMode = RequiredMode.REQUIRED) String costTypeName,
            @Schema(requiredMode = RequiredMode.REQUIRED) AllocationKey allocationKey,
            @Schema(requiredMode = RequiredMode.REQUIRED) UnitScope unitScope,
            @Schema(description = "Name of the building or unit the bills are restricted to") String scopeName,
            @Schema(requiredMode = RequiredMode.REQUIRED,
                    description = "Sum of the bills' shares in the period (service period principle)")
            BigDecimal amount,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal laborCost,
            @Schema(requiredMode = RequiredMode.REQUIRED) int bills,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Statement position (requirement 074)")
            String positionNameDe,
            @Schema(requiredMode = RequiredMode.REQUIRED) String positionNameEn,
            @Schema(requiredMode = RequiredMode.REQUIRED) int positionOrder) {
    }

    record ExternalCostTypeResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) String name,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Bills of the cost type in the period")
            BigDecimal billTotal,
            @Schema(description = "Total of the metering service statement") BigDecimal externalTotal,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal entered) {
    }

    record StatementOccupancyResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long unitId,
            @Schema(requiredMode = RequiredMode.REQUIRED) String unitName,
            @Schema(description = "Empty for vacancy") Long leaseId,
            String leaseReference,
            List<String> tenantNames,
            @Schema(requiredMode = RequiredMode.REQUIRED) LocalDate periodFrom,
            @Schema(requiredMode = RequiredMode.REQUIRED) LocalDate periodTo) {

        @Override
        public String toString() {
            return "StatementOccupancyResponse[unitId=" + unitId + ", leaseId=" + leaseId + ", redacted]";
        }
    }

    record ExternalShareDto(
            @NotNull Long unitId,
            @Schema(description = "Empty for vacancy") Long leaseId,
            @NotNull LocalDate periodFrom,
            @NotNull LocalDate periodTo,
            @NotNull Long costTypeId,
            @NotNull @DecimalMin("0") @Digits(integer = 10, fraction = 2) BigDecimal amount,
            @DecimalMin("0") @Digits(integer = 10, fraction = 2) BigDecimal laborCost) {
    }

    record ExternalTotalDto(
            @NotNull Long costTypeId,
            @NotNull @DecimalMin("0") @Digits(integer = 10, fraction = 2) BigDecimal amount) {
    }

    record ExternalSharesResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) List<ExternalCostTypeResponse> costTypes,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<StatementOccupancyResponse> occupancies,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<ExternalShareDto> shares) {
    }

    record ExternalSharesRequest(
            @NotNull List<@Valid @NotNull ExternalTotalDto> totals,
            @NotNull List<@Valid @NotNull ExternalShareDto> shares) {
    }

    record StatementSummaryResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) long runId,
            @Schema(description = "Empty for the owner's vacancy statement") Long leaseId,
            String leaseReference,
            List<String> tenantNames,
            List<String> unitNames,
            @Schema(requiredMode = RequiredMode.REQUIRED) LocalDate periodFrom,
            @Schema(requiredMode = RequiredMode.REQUIRED) LocalDate periodTo,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal totalCosts,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal totalPrepayments,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Positive: additional payment, negative: credit")
            BigDecimal balance,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal laborCost,
            BigDecimal proposedPrepayment,
            BigDecimal acceptedPrepayment,
            @Schema(requiredMode = RequiredMode.REQUIRED,
                    description = "False for leases without prepayments: no statement is sent") boolean billed,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "DRAFT, SENT or CORRECTED") String status,
            @Schema(requiredMode = RequiredMode.REQUIRED) int statementVersion,
            LocalDate sentDate,
            Long documentId,
            @Schema(requiredMode = RequiredMode.REQUIRED,
                    description = "Sent after the deadline: an additional payment of a residential lease is not charged")
            boolean deadlineMissed,
            @Schema(description = "The statement this version corrects") Long correctsStatementId,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Its email was not delivered and it was not "
                    + "posted: the deadline is open") boolean undelivered,
            @Schema(description = "When the letter went by post after its email failed") LocalDate postedDate,
            @Schema(requiredMode = RequiredMode.REQUIRED) int version) {

        static StatementSummaryResponse of(StatementRow s, LeasePayer payer, Set<Long> undelivered) {
            return new StatementSummaryResponse(s.id(), s.runId(), s.leaseId(),
                    payer == null ? null : payer.reference(), payer == null ? null : payer.tenantNames(),
                    payer == null ? null : payer.unitNames(), s.periodFrom(), s.periodTo(), s.totalCosts(),
                    s.totalPrepayments(), s.balance(), s.laborCost(), s.proposedPrepayment(), s.acceptedPrepayment(),
                    s.billed(), s.status(), s.statementVersion(), s.sentDate(), s.documentId(), s.deadlineMissed(),
                    s.correctsStatementId(), s.postedDate() == null && undelivered.contains(s.id()), s.postedDate(),
                    s.version());
        }

        @Override
        public String toString() {
            return "StatementSummaryResponse[id=" + id + ", redacted]";
        }
    }

    record StatementLineResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long costTypeId,
            @Schema(requiredMode = RequiredMode.REQUIRED) String costTypeName,
            @Schema(requiredMode = RequiredMode.REQUIRED) AllocationKey allocationKey,
            String scopeName,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal totalAmount,
            @Schema(requiredMode = RequiredMode.REQUIRED,
                    description = "Key units × days; consumption for CONSUMPTION; euros for DIRECT")
            BigDecimal totalBasis,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal basis,
            @Schema(requiredMode = RequiredMode.REQUIRED) int days,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal amount,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal laborCost,
            @Schema(description = "Heating per HeizkostenV: parts and CO₂ split") HeatingLineResponse heating,
            @Schema(description = "Statement position when calculated (requirement 074)") String positionNameDe,
            String positionNameEn,
            Integer positionOrder,
            @Schema(description = "Part of a mixed key: its percentage of the cost type") BigDecimal percent) {
    }

    record StatementResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) StatementSummaryResponse statement,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<StatementLineResponse> lines) {
    }

    record StatementPrepaymentRequest(
            @NotNull @DecimalMin("0") @Digits(integer = 10, fraction = 2) BigDecimal amount,
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull Integer version) {
    }

    record StatementEmailRequest(@Schema(requiredMode = RequiredMode.REQUIRED) @NotNull Integer version) {
    }

    record StatementEmailResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) StatementSummaryResponse statement,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Tenants who got no email (send by post)")
            List<String> withoutEmail) {

        @Override
        public String toString() {
            return "StatementEmailResponse[redacted]";
        }
    }

    record StatementSendingRequest(
            @NotNull LocalDate sentDate,
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull Integer version) {
    }

    record StatementPostingRequest(
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Between the sending date and today")
            @NotNull LocalDate postedDate,
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull Integer version) {
    }

    record StatementDeadlineResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long propertyId,
            @Schema(requiredMode = RequiredMode.REQUIRED) String propertyName,
            @Schema(requiredMode = RequiredMode.REQUIRED) LocalDate periodFrom,
            @Schema(requiredMode = RequiredMode.REQUIRED) LocalDate periodTo,
            @Schema(requiredMode = RequiredMode.REQUIRED) LocalDate deadline,
            @Schema(description = "The run of the period, if started") Long runId,
            RunStatus runStatus,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Statements to be sent") int statements,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Without those not delivered") int sent,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Sent by email, but not delivered")
            int undelivered,
            @Schema(requiredMode = RequiredMode.REQUIRED) StatementSendingService.DeadlineState state) {
    }

    record StatementRunVersionRequest(@Schema(requiredMode = RequiredMode.REQUIRED) @NotNull Integer version) {
    }

    // Runs

    @GetMapping("/statement-runs")
    @Operation(operationId = "listStatementRuns", summary = "Utility statement runs, newest period first",
            description = "Filterable by property, status and year of the period start; searches the property name (q). "
                    + "Sortable by periodFrom, property, deadline.")
    @Transactional(readOnly = true)
    PageResponse<StatementRunResponse> list(@Valid @ParameterObject PageQuery query,
            @RequestParam(required = false) Long propertyId,
            @RequestParam(required = false) StatementRepository.RunStatus status,
            @RequestParam(required = false) @Min(2000) @Max(2100) Integer year) {
        PageQuery sorted = query.sort() == null ? new PageQuery(query.page(), query.size(), "periodFrom,desc",
                query.q()) : query;
        return service.list(propertyId, status, year, sorted).map(this::runResponse);
    }

    @PostMapping("/statement-runs")
    @PreAuthorize(Permissions.STATEMENT_PREPARE)
    @Operation(operationId = "createStatementRun", summary = "Start a utility statement run for a property and period")
    ResponseEntity<StatementRunResponse> create(@Valid @RequestBody StatementRunRequest request) {
        StatementRunResponse created = runResponse(service.create(request.propertyId(), request.periodFrom(),
                request.periodTo()));
        return ResponseEntity.created(URI.create(ApiPaths.BASE + "/statement-runs/" + created.id())).body(created);
    }

    @GetMapping("/statement-runs/{id}")
    @Operation(operationId = "getStatementRun", summary = "One run with the warnings of its last calculation")
    @Transactional(readOnly = true)
    StatementRunResponse get(@PathVariable long id) {
        return runResponse(service.get(id));
    }

    @DeleteMapping("/statement-runs/{id}")
    @PreAuthorize(Permissions.STATEMENT_PREPARE)
    @Operation(operationId = "deleteStatementRun", summary = "Delete a draft run with its statements")
    ResponseEntity<Void> delete(@PathVariable long id, @RequestParam int version) {
        service.delete(id, version);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/statement-check-settings")
    @Operation(operationId = "getStatementCheckSettings",
            summary = "Thresholds and switches of the plausibility checks (requirement 076)")
    StatementCheckSettingsDto checkSettings() {
        return StatementCheckSettingsDto.of(service.checkSettings());
    }

    @PutMapping("/statement-check-settings")
    @PreAuthorize(Permissions.ACCOUNTING_SETTINGS)
    @Operation(operationId = "saveStatementCheckSettings", summary = "Change the plausibility checks")
    StatementCheckSettingsDto saveCheckSettings(@Valid @RequestBody StatementCheckSettingsDto request) {
        return StatementCheckSettingsDto.of(service.saveCheckSettings(request.toSettings()));
    }

    @GetMapping("/statement-runs/{id}/completeness")
    @Operation(operationId = "getStatementCompleteness",
            summary = "What is missing or unusual before calculating, by group and severity (requirement 148)")
    List<CompletenessFindingResponse> completeness(@PathVariable long id) {
        Run run = service.get(id);
        List<StatementCompleteness.Finding> findings = service.completeness(id);
        Map<Long, String> costTypes = service.costTypeNames();
        Map<Long, String> units = service.unitNames(run.propertyId());
        Map<Long, LeasePayer> payers = payers(findings.stream().map(StatementCompleteness.Finding::leaseId).toList());
        return findings.stream().map(f -> new CompletenessFindingResponse(f.group(), f.severity(), f.code(),
                f.unitId(), units.get(f.unitId()), f.leaseId(),
                f.leaseId() == null || payers.get(f.leaseId()) == null ? null : payers.get(f.leaseId()).reference(),
                f.costTypeId(), costTypes.get(f.costTypeId()), f.params(), f.billIds(), f.subject(),
                f.accepted() == null ? null
                        : new StatementCheckAckResponse(f.accepted().note(), f.accepted().by(), f.accepted().at()),
                f.blocking())).toList();
    }

    @PutMapping("/statement-runs/{id}/checks/{subject}")
    @PreAuthorize(Permissions.STATEMENT_PREPARE)
    @Operation(operationId = "acknowledgeStatementCheck",
            summary = "Mark a plausibility warning as checked (optional note) or accept a completeness error (note "
                    + "required, requirement 148)")
    StatementRunResponse acknowledge(@PathVariable long id, @PathVariable String subject,
            @Valid @RequestBody StatementCheckAckRequest request) {
        service.acknowledge(id, subject, request.note());
        return runResponse(service.get(id));
    }

    @DeleteMapping("/statement-runs/{id}/checks/{subject}")
    @PreAuthorize(Permissions.STATEMENT_PREPARE)
    @Operation(operationId = "unacknowledgeStatementCheck", summary = "Mark a plausibility warning as unchecked")
    StatementRunResponse unacknowledge(@PathVariable long id, @PathVariable String subject) {
        service.unacknowledge(id, subject);
        return runResponse(service.get(id));
    }

    @GetMapping("/statement-runs/{id}/costs")
    @Operation(operationId = "listStatementRunCosts",
            summary = "Costs per cost type and bill scope in the period, with the key that applies")
    @Transactional(readOnly = true)
    List<StatementCostResponse> costs(@PathVariable long id) {
        Run run = service.get(id);
        Map<String, String> scopes = scopeNames(run.propertyId());
        Map<Long, StatementPositionService.Placement> positions = service.placements(run.propertyId());
        return service.costs(id).stream().map(c -> {
            StatementPositionService.Placement p = positions.getOrDefault(c.costTypeId(),
                    new StatementPositionService.Placement(c.costTypeName(), c.costTypeName(), Integer.MAX_VALUE));
            return new StatementCostResponse(c.costTypeId(), c.costTypeName(), c.key(), c.scope(),
                    scopeName(scopes, c.buildingId(), c.unitId()), c.amount(), c.laborCost(), c.bills(), p.nameDe(),
                    p.nameEn(), p.order());
        }).sorted(Comparator.comparingInt(StatementCostResponse::positionOrder)).toList();
    }

    @PostMapping("/statement-runs/{id}/calculation")
    @PreAuthorize(Permissions.STATEMENT_PREPARE)
    @Operation(operationId = "calculateStatementRun", summary = "Calculate the draft statements of the run")
    StatementRunResponse calculate(@PathVariable long id) {
        return runResponse(service.calculate(id));
    }

    @PutMapping("/statement-runs/{id}/step")
    @PreAuthorize(Permissions.STATEMENT_PREPARE)
    @Operation(operationId = "advanceStatementRunStep",
            summary = "Remember the furthest step of the flow the run reached (requirement 147)")
    StatementRunResponse advanceStep(@PathVariable long id, @Valid @RequestBody StatementStepRequest request) {
        return runResponse(service.advanceStep(id, request.step()));
    }

    @PostMapping("/statement-runs/{id}/finalization")
    @PreAuthorize(Permissions.ACCOUNTING_APPROVE)
    @Operation(operationId = "finalizeStatementRun",
            summary = "Calculate once more and fix the run; the statements can then be sent")
    StatementRunResponse finalizeRun(@PathVariable long id,
            @Valid @RequestBody StatementRunVersionRequest request) {
        return runResponse(service.finalizeRun(id, request.version()));
    }

    // Metering service

    @GetMapping("/statement-runs/{id}/external-shares")
    @Operation(operationId = "getExternalShares",
            summary = "Amounts of the metering service with the occupant periods of the units as proposal")
    @Transactional(readOnly = true)
    ExternalSharesResponse external(@PathVariable long id) {
        return externalResponse(service.external(id));
    }

    @PutMapping("/statement-runs/{id}/external-shares")
    @PreAuthorize(Permissions.STATEMENT_PREPARE)
    @Operation(operationId = "saveExternalShares", summary = "Replace the amounts and totals of the metering service")
    ExternalSharesResponse saveExternal(@PathVariable long id, @Valid @RequestBody ExternalSharesRequest request) {
        Map<Long, BigDecimal> totals = new LinkedHashMap<>();
        request.totals().forEach(t -> totals.put(t.costTypeId(), t.amount()));
        List<ExternalShare> shares = request.shares().stream().map(s -> new ExternalShare(s.unitId(), s.leaseId(),
                s.periodFrom(), s.periodTo(), s.costTypeId(), s.amount(), s.laborCost())).toList();
        return externalResponse(service.saveExternal(id, shares, totals));
    }

    // Statements

    @GetMapping("/statement-runs/{id}/statements")
    @Operation(operationId = "listStatements", summary = "Statements of the run: leases first, then the owner's")
    @Transactional(readOnly = true)
    List<StatementSummaryResponse> statements(@PathVariable long id) {
        List<StatementRow> rows = service.statements(id);
        Map<Long, LeasePayer> payers = payers(rows.stream().map(StatementRow::leaseId).toList());
        Set<Long> undelivered = sending.undelivered(rows.stream().map(StatementRow::id).toList());
        return rows.stream().map(s -> StatementSummaryResponse.of(s, payers.get(s.leaseId()), undelivered)).toList();
    }

    @GetMapping("/statements/{id}")
    @Operation(operationId = "getStatement", summary = "One statement with its lines")
    @Transactional(readOnly = true)
    StatementResponse statement(@PathVariable long id) {
        StatementDetails details = service.statement(id);
        StatementRow s = details.statement();
        Map<Long, String> costTypes = service.costTypeNames();
        Map<String, String> scopes = scopeNames(service.get(s.runId()).propertyId());
        List<StatementLineResponse> lines = details.lines().stream().map(l -> line(l, costTypes, scopes)).toList();
        return new StatementResponse(summary(s), lines);
    }

    @PutMapping("/statements/{id}/prepayment")
    @PreAuthorize(Permissions.ACCOUNTING_APPROVE)
    @Operation(operationId = "acceptStatementPrepayment",
            summary = "Set the new monthly prepayment; it applies from the month after next following sending")
    StatementSummaryResponse acceptPrepayment(@PathVariable long id,
            @Valid @RequestBody StatementPrepaymentRequest request) {
        return summary(service.acceptPrepayment(id, request.version(), request.amount()));
    }

    // Letters, sending, corrections (requirement 016)

    @PostMapping("/statements/{id}/letter")
    @PreAuthorize(Permissions.STATEMENT_PREPARE)
    @Operation(operationId = "writeStatementLetter",
            summary = "Write the letter of a statement of a final run and store it as document of the lease")
    StatementSummaryResponse writeLetter(@PathVariable long id) {
        return summary(sending.letter(id));
    }

    @GetMapping(path = "/statements/{id}/letter", produces = MediaType.APPLICATION_PDF_VALUE)
    @Operation(operationId = "downloadStatementLetter", summary = "The letter of a statement (written if missing)",
            responses = @ApiResponse(responseCode = "200", content = @Content(
                    mediaType = MediaType.APPLICATION_PDF_VALUE, schema = @Schema(type = "string", format = "binary"))))
    ResponseEntity<byte[]> letter(@PathVariable long id) {
        return pdf(sending.letterContent(id), "Nebenkostenabrechnung.pdf");
    }

    @GetMapping(path = "/statement-runs/{id}/letters", produces = MediaType.APPLICATION_PDF_VALUE)
    @Operation(operationId = "downloadStatementLetters",
            summary = "The letters of all statements to be sent as one PDF for printing",
            responses = @ApiResponse(responseCode = "200", content = @Content(
                    mediaType = MediaType.APPLICATION_PDF_VALUE, schema = @Schema(type = "string", format = "binary"))))
    ResponseEntity<byte[]> letters(@PathVariable long id) {
        return pdf(sending.letters(id), "Nebenkostenabrechnungen.pdf");
    }

    @PostMapping("/statements/{id}/sending")
    @PreAuthorize(Permissions.ACCOUNTING_APPROVE)
    @Operation(operationId = "sendStatement", summary = "Record the sending: balance charge, new prepayment, letter")
    StatementSummaryResponse send(@PathVariable long id, @Valid @RequestBody StatementSendingRequest request) {
        return summary(sending.send(id, request.version(), request.sentDate()));
    }

    @PostMapping("/statements/{id}/email")
    @PreAuthorize(Permissions.ACCOUNTING_APPROVE)
    @Operation(operationId = "emailStatement",
            summary = "Email the letter to all current tenants; a draft is sent with today as sending date")
    StatementEmailResponse email(@PathVariable long id, @Valid @RequestBody StatementEmailRequest request) {
        StatementSendingService.Emailed emailed = sending.email(id, request.version());
        return new StatementEmailResponse(summary(emailed.statement()), emailed.withoutEmail());
    }

    @PostMapping("/statements/{id}/posting")
    @PreAuthorize(Permissions.ACCOUNTING_APPROVE)
    @Operation(operationId = "postStatement",
            summary = "Record that a sent statement went by post, e.g. after its email was not delivered")
    StatementSummaryResponse posted(@PathVariable long id, @Valid @RequestBody StatementPostingRequest request) {
        return summary(sending.posted(id, request.version(), request.postedDate()));
    }

    @PostMapping("/statements/{id}/correction")
    @PreAuthorize(Permissions.ACCOUNTING_APPROVE)
    @Operation(operationId = "correctStatement",
            summary = "Calculate the statement again as next version; it replaces the sent one when sent")
    ResponseEntity<StatementSummaryResponse> correct(@PathVariable long id) {
        StatementSummaryResponse created = summary(sending.correct(id));
        return ResponseEntity.created(URI.create(ApiPaths.BASE + "/statements/" + created.id())).body(created);
    }

    @GetMapping("/statement-deadlines")
    @Operation(operationId = "listStatementDeadlines",
            summary = "Per property the statement period due next with its deadline and state")
    List<StatementDeadlineResponse> deadlines() {
        return sending.deadlines().stream().map(d -> new StatementDeadlineResponse(d.propertyId(), d.propertyName(),
                d.periodFrom(), d.periodTo(), d.deadline(), d.runId(), d.runStatus(), d.statements(), d.sent(),
                d.undelivered(), d.state())).toList();
    }

    private StatementSummaryResponse summary(StatementRow s) {
        return StatementSummaryResponse.of(s, payers(Stream.of(s.leaseId()).toList()).get(s.leaseId()),
                sending.undelivered(List.of(s.id())));
    }

    private static ResponseEntity<byte[]> pdf(byte[] content, String fileName) {
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(fileName).build().toString())
                .header("X-Content-Type-Options", "nosniff")
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(content);
    }

    private StatementRunResponse runResponse(Run run) {
        Map<Long, String> costTypes = service.costTypeNames();
        Map<Long, String> units = service.unitNames(run.propertyId());
        Map<Long, LeasePayer> payers = payers(run.warnings().stream().map(w -> w.leaseId()).toList());
        Map<String, StatementCheckAckResponse> acks = new LinkedHashMap<>();
        service.acks(run.id()).forEach(a -> acks.put(a.subject(), new StatementCheckAckResponse(a.note(), a.by(),
                a.at())));
        List<StatementWarningResponse> warnings = run.warnings().stream()
                .map(w -> new StatementWarningResponse(w.code(), w.unitId(), units.get(w.unitId()), w.leaseId(),
                        w.leaseId() == null || payers.get(w.leaseId()) == null ? null
                                : payers.get(w.leaseId()).reference(),
                        w.costTypeId(), costTypes.get(w.costTypeId()), w.group(),
                        w.params() == null ? Map.of() : w.params(), w.billIds() == null ? List.of() : w.billIds(),
                        w.subject(), w.subject() == null ? null : acks.get(w.subject())))
                .toList();
        return new StatementRunResponse(run.id(), run.propertyId(), run.propertyName(), run.periodFrom(),
                run.periodTo(), run.status(), run.calculatedAt(), warnings, run.statementCount(),
                sending.law(run.propertyId()).deadline(run.periodTo()).orElse(null), run.version(),
                HeatingStepsResponse.of(run.heating()), sending.jurisdiction(run.propertyId()), run.currentStep());
    }

    private ExternalSharesResponse externalResponse(ExternalView view) {
        Map<Long, LeasePayer> payers = payers(view.occupancies().stream().map(o -> o.leaseId()).toList());
        return new ExternalSharesResponse(
                view.costTypes().stream().map(c -> new ExternalCostTypeResponse(c.id(), c.name(), c.billTotal(),
                        c.externalTotal(), c.entered())).toList(),
                view.occupancies().stream().map(o -> new StatementOccupancyResponse(o.unitId(), o.unitName(), o.leaseId(),
                        o.leaseReference(), o.leaseId() == null || payers.get(o.leaseId()) == null ? null
                                : payers.get(o.leaseId()).tenantNames(), o.from(), o.to())).toList(),
                view.shares().stream().map(s -> new ExternalShareDto(s.unitId(), s.leaseId(), s.periodFrom(),
                        s.periodTo(), s.costTypeId(), s.amount(), s.laborCost())).toList());
    }

    private static StatementLineResponse line(LineRow l, Map<Long, String> costTypes, Map<String, String> scopes) {
        return new StatementLineResponse(l.costTypeId(), costTypes.get(l.costTypeId()), l.key(),
                scopeName(scopes, l.buildingId(), l.unitId()), l.totalAmount(), l.totalBasis(), l.basis(), l.days(),
                l.amount(), l.laborCost(), HeatingLineResponse.of(l.heating()), l.positionNameDe(),
                l.positionNameEn(), l.positionOrder(), l.percent());
    }

    /** Names of the units ("u<id>") and buildings ("b<id>") of the property, for bill scopes. */
    private Map<String, String> scopeNames(long propertyId) {
        Map<String, String> names = new LinkedHashMap<>();
        service.unitNames(propertyId).forEach((id, name) -> names.put("u" + id, name));
        service.buildingNames(propertyId).forEach((id, name) -> names.put("b" + id, name));
        return names;
    }

    private static String scopeName(Map<String, String> scopes, Long buildingId, Long unitId) {
        if (unitId != null) {
            return scopes.get("u" + unitId);
        }
        return buildingId == null ? null : scopes.get("b" + buildingId);
    }

    private Map<Long, LeasePayer> payers(Collection<Long> leaseIds) {
        List<Long> ids = leaseIds.stream().filter(Objects::nonNull).distinct().toList();
        return ids.isEmpty() ? Map.of() : leases.payers(ids);
    }
}
