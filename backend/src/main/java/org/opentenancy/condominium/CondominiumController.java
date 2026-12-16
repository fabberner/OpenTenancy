package org.opentenancy.condominium;

import java.math.BigDecimal;
import java.net.URI;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;

import org.opentenancy.accounting.UnitAccountLedger;
import org.opentenancy.condominium.BudgetCalculator.Key;
import org.opentenancy.condominium.CondominiumRepository.Budget;
import org.opentenancy.condominium.CondominiumRepository.BudgetStatus;
import org.opentenancy.condominium.CondominiumRepository.Community;
import org.opentenancy.condominium.CondominiumRepository.CommunityData;
import org.opentenancy.condominium.CondominiumRepository.LineData;
import org.opentenancy.condominium.CondominiumRepository.LineKind;
import org.opentenancy.condominium.CondominiumRepository.Reserve;
import org.opentenancy.condominium.CondominiumRepository.SpecialLevy;
import org.opentenancy.condominium.CondominiumRepository.UnitAccount;
import org.opentenancy.condominium.CondominiumRepository.UnitRow;
import org.opentenancy.condominium.CondominiumRepository.VotingPrinciple;
import org.opentenancy.condominium.CondominiumService.BudgetDetails;
import org.opentenancy.shared.api.ApiPaths;
import org.opentenancy.shared.security.Permissions;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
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
 * WEG community, budgets, house money, special levies and unit accounts (requirement 029): every role reads;
 * CONDOMINIUM_WRITE changes; ACCOUNTING_APPROVE activates budgets and charges special levies.
 */
@RestController
@RequestMapping(ApiPaths.BASE)
@Tag(name = "Condominium")
class CondominiumController {

    private final CondominiumService service;

    CondominiumController(CondominiumService service) {
        this.service = service;
    }

    record CommunityRequest(
            @NotBlank @Size(max = 200) String name,
            @NotNull @DecimalMin(value = "0", inclusive = false) @Digits(integer = 10, fraction = 4)
            BigDecimal totalShares,
            @NotNull VotingPrinciple votingPrinciple,
            LocalDate managementStart,
            LocalDate managementEnd,
            @Schema(description = "A sale needs the administrator's consent (§ 12 WEG, requirement 063)")
            Boolean saleConsentRequired,
            @Schema(description = "Required for updates") Integer version) {

        CommunityData data() {
            return new CommunityData(name.strip(), totalShares, votingPrinciple, managementStart, managementEnd,
                    Boolean.TRUE.equals(saleConsentRequired));
        }
    }

    record CommunityResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) long propertyId,
            @Schema(requiredMode = RequiredMode.REQUIRED) String propertyName,
            @Schema(requiredMode = RequiredMode.REQUIRED) String name,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal totalShares,
            @Schema(requiredMode = RequiredMode.REQUIRED) VotingPrinciple votingPrinciple,
            LocalDate managementStart,
            LocalDate managementEnd,
            @Schema(requiredMode = RequiredMode.REQUIRED) boolean saleConsentRequired,
            @Schema(requiredMode = RequiredMode.REQUIRED) boolean propertyArchived,
            @Schema(requiredMode = RequiredMode.REQUIRED) int version) {

        static CommunityResponse of(Community c) {
            return new CommunityResponse(c.id(), c.propertyId(), c.propertyName(), c.name(), c.totalShares(),
                    c.votingPrinciple(), c.managementStart(), c.managementEnd(), c.saleConsentRequired(),
                    c.propertyArchived(), c.version());
        }
    }

    record CommunityUnitResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long unitId,
            @Schema(requiredMode = RequiredMode.REQUIRED) String name,
            @Schema(requiredMode = RequiredMode.REQUIRED) String type,
            @Schema(description = "Co-ownership share (MEA) today") BigDecimal share,
            BigDecimal areaSqm,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<String> owners) {

        static CommunityUnitResponse of(UnitRow u) {
            return new CommunityUnitResponse(u.id(), u.name(), u.type(), u.share(), u.area(), u.owners());
        }

        @Override
        public String toString() {
            return "CommunityUnitResponse[unitId=" + unitId + ", redacted]";
        }
    }

    record ReserveRequest(
            @NotBlank @Size(max = 100) String name,
            @NotNull @Digits(integer = 10, fraction = 2) BigDecimal openingBalance,
            @NotNull LocalDate openingDate) {
    }

    record ReserveResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) String name,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal openingBalance,
            @Schema(requiredMode = RequiredMode.REQUIRED) LocalDate openingDate) {

        static ReserveResponse of(Reserve r) {
            return new ReserveResponse(r.id(), r.name(), r.openingBalance(), r.openingDate());
        }
    }

    record BudgetResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) long communityId,
            @Schema(requiredMode = RequiredMode.REQUIRED) int year,
            @Schema(requiredMode = RequiredMode.REQUIRED) BudgetStatus status,
            LocalDate activeFrom,
            @Schema(requiredMode = RequiredMode.REQUIRED) boolean continues,
            LocalDate resolutionDate,
            String resolutionReference,
            @Schema(requiredMode = RequiredMode.REQUIRED) int version) {

        static BudgetResponse of(Budget b) {
            return new BudgetResponse(b.id(), b.communityId(), b.year(), b.status(), b.activeFrom(), b.continues(),
                    b.resolutionDate(), b.resolutionReference(), b.version());
        }
    }

    record BudgetLineDto(
            @Schema(description = "Read only") Long id,
            @NotNull LineKind kind,
            @Schema(description = "For COST") Long costTypeId,
            String costTypeName,
            @Schema(description = "For RESERVE") Long reserveId,
            String reserveName,
            @Size(max = 200) String description,
            @NotNull @DecimalMin("0.00") @Digits(integer = 10, fraction = 2) BigDecimal amount,
            @NotNull Key allocationKey) {
    }

    record BudgetUnitResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long unitId,
            @Schema(requiredMode = RequiredMode.REQUIRED) String unitName,
            BigDecimal share,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Share per line ID (unrounded)")
            Map<Long, BigDecimal> lines,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal yearTotal,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal monthly) {
    }

    record BudgetDetailsResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) BudgetResponse budget,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<BudgetLineDto> lines,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<BudgetUnitResponse> units,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal monthlyTotal,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal yearTotal,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "IDs of lines no unit has a basis for")
            List<Long> undistributedLines) {

        static BudgetDetailsResponse of(BudgetDetails d) {
            Map<Long, UnitRow> units = d.units().stream()
                    .collect(java.util.stream.Collectors.toMap(UnitRow::id, u -> u));
            return new BudgetDetailsResponse(BudgetResponse.of(d.budget()),
                    d.lines().stream().map(l -> new BudgetLineDto(l.id(), l.kind(), l.costTypeId(), l.costTypeName(),
                            l.reserveId(), l.reserveName(), l.description(), l.amount(), l.key())).toList(),
                    d.preview().units().stream().map(u -> new BudgetUnitResponse(u.unitId(),
                            units.get(u.unitId()).name(), units.get(u.unitId()).share(), u.lines(), u.yearTotal(),
                            u.monthly())).toList(),
                    d.preview().monthlyTotal(), d.preview().yearTotal(),
                    d.preview().warnings().stream().map(BudgetCalculator.Warning::lineId).toList());
        }
    }

    record BudgetCreateRequest(@NotNull @Min(2000) @Max(2200) Integer year) {
    }

    record BudgetLinesRequest(
            @NotNull List<@Valid @NotNull BudgetLineDto> lines,
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull Integer version) {
    }

    record BudgetActivationRequest(
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "First month with house money, e.g. 2027-01")
            @NotNull YearMonth activeFrom,
            @Schema(description = "House money continues after the year until a new budget (Fortgeltung)")
            Boolean continues,
            @NotNull LocalDate resolutionDate,
            @Size(max = 50) String resolutionReference,
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull Integer version) {
    }

    record UnitAccountResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) long unitId,
            @Schema(requiredMode = RequiredMode.REQUIRED) String unitName,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Payment reference W-000001") String reference,
            @Schema(requiredMode = RequiredMode.REQUIRED) LocalDate validFrom,
            LocalDate validTo,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<String> owners) {

        static UnitAccountResponse of(UnitAccount a) {
            return new UnitAccountResponse(a.id(), a.unitId(), a.unitName(), a.reference(), a.validFrom(), a.validTo(),
                    a.owners());
        }

        @Override
        public String toString() {
            return "UnitAccountResponse[id=" + id + ", redacted]";
        }
    }

    record UnitAccountEntryResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) boolean payment,
            @Schema(requiredMode = RequiredMode.REQUIRED) LocalDate date,
            @Schema(description = "HOUSE_MONEY, SPECIAL_LEVY, SETTLEMENT, OTHER") String type,
            LocalDate periodFrom,
            LocalDate periodTo,
            String description,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal amount,
            BigDecimal open,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal balance) {
    }

    record UnitAccountBalanceResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) UnitAccountResponse account,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal charged,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal paid,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal balance,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<UnitAccountEntryResponse> entries) {

        static UnitAccountBalanceResponse of(UnitAccount account, UnitAccountLedger.Account a) {
            return new UnitAccountBalanceResponse(UnitAccountResponse.of(account), a.charged(), a.paid(), a.balance(),
                    a.entries().stream().map(e -> new UnitAccountEntryResponse(e.payment(), e.date(), e.type(),
                            e.periodFrom(), e.periodTo(), e.description(), e.amount(), e.open(), e.balance()))
                            .toList());
        }
    }

    record UnitAccountChargeRequest(
            @NotNull @Digits(integer = 10, fraction = 2) BigDecimal amount,
            @NotNull LocalDate dueDate,
            @NotBlank @Size(max = 500) String description) {
    }

    record OwnerChangeRequest(@NotNull Long unitId, @NotNull LocalDate transferDate) {
    }

    record SpecialLevyRequest(
            @NotBlank @Size(max = 200) String purpose,
            @NotNull @DecimalMin("0.01") @Digits(integer = 10, fraction = 2) BigDecimal amount,
            @NotNull Key allocationKey,
            @Schema(description = "The reserve the levy is for, if any") Long reserveId,
            @NotNull LocalDate dueDate,
            @NotNull LocalDate resolutionDate,
            @Size(max = 50) String resolutionReference) {

        SpecialLevy levy() {
            return new SpecialLevy(0, purpose.strip(), amount, allocationKey, reserveId, dueDate, resolutionDate,
                    resolutionReference == null || resolutionReference.isBlank() ? null : resolutionReference.strip());
        }
    }

    record SpecialLevyResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) String purpose,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal amount,
            @Schema(requiredMode = RequiredMode.REQUIRED) Key allocationKey,
            Long reserveId,
            @Schema(requiredMode = RequiredMode.REQUIRED) LocalDate dueDate,
            @Schema(requiredMode = RequiredMode.REQUIRED) LocalDate resolutionDate,
            String resolutionReference) {

        static SpecialLevyResponse of(SpecialLevy l) {
            return new SpecialLevyResponse(l.id(), l.purpose(), l.amount(), l.key(), l.reserveId(), l.dueDate(),
                    l.resolutionDate(), l.resolutionReference());
        }
    }

    // Community

    @GetMapping("/communities")
    @Operation(operationId = "listCommunities", summary = "WEG communities of the organization")
    List<CommunityResponse> communities() {
        return service.list().stream().map(CommunityResponse::of).toList();
    }

    @GetMapping("/properties/{propertyId}/community")
    @Operation(operationId = "getPropertyCommunity", summary = "The WEG community of the property (404 if none)")
    CommunityResponse ofProperty(@PathVariable long propertyId) {
        return CommunityResponse.of(service.ofProperty(propertyId));
    }

    @PostMapping("/properties/{propertyId}/community")
    @PreAuthorize(Permissions.CONDOMINIUM_WRITE)
    @Operation(operationId = "createCommunity", summary = "Manage the property as WEG community")
    ResponseEntity<CommunityResponse> create(@PathVariable long propertyId,
            @Valid @RequestBody CommunityRequest request) {
        CommunityResponse created = CommunityResponse.of(service.create(propertyId, request.data()));
        return ResponseEntity.created(URI.create(ApiPaths.BASE + "/communities/" + created.id())).body(created);
    }

    @GetMapping("/communities/{id}")
    @Operation(operationId = "getCommunity", summary = "A WEG community")
    CommunityResponse get(@PathVariable long id) {
        return CommunityResponse.of(service.get(id));
    }

    @PutMapping("/communities/{id}")
    @PreAuthorize(Permissions.CONDOMINIUM_WRITE)
    @Operation(operationId = "updateCommunity", summary = "Change the community")
    CommunityResponse update(@PathVariable long id, @Valid @RequestBody CommunityRequest request) {
        if (request.version() == null) {
            throw new org.opentenancy.shared.api.FieldValidationException("version", "NotNull");
        }
        return CommunityResponse.of(service.update(id, request.version(), request.data()));
    }

    @GetMapping("/communities/{id}/units")
    @Operation(operationId = "listCommunityUnits", summary = "Units with co-ownership share, area and owners today")
    List<CommunityUnitResponse> units(@PathVariable long id) {
        return service.units(id).stream().map(CommunityUnitResponse::of).toList();
    }

    @GetMapping("/communities/{id}/reserves")
    @Operation(operationId = "listReserves", summary = "Reserves of the community")
    List<ReserveResponse> reserves(@PathVariable long id) {
        return service.reserves(id).stream().map(ReserveResponse::of).toList();
    }

    @PostMapping("/communities/{id}/reserves")
    @PreAuthorize(Permissions.CONDOMINIUM_WRITE)
    @Operation(operationId = "createReserve", summary = "Add a reserve with its opening balance")
    ResponseEntity<ReserveResponse> addReserve(@PathVariable long id, @Valid @RequestBody ReserveRequest request) {
        return ResponseEntity.status(201).body(ReserveResponse.of(service.addReserve(id, request.name().strip(),
                request.openingBalance(), request.openingDate())));
    }

    // Budgets

    @GetMapping("/communities/{id}/budgets")
    @Operation(operationId = "listBudgets", summary = "Budgets of the community, newest year first")
    List<BudgetResponse> budgets(@PathVariable long id) {
        return service.budgets(id).stream().map(BudgetResponse::of).toList();
    }

    @PostMapping("/communities/{id}/budgets")
    @PreAuthorize(Permissions.CONDOMINIUM_WRITE)
    @Operation(operationId = "createBudget", summary = "Start the draft budget of a year")
    ResponseEntity<BudgetResponse> createBudget(@PathVariable long id,
            @Valid @RequestBody BudgetCreateRequest request) {
        BudgetResponse created = BudgetResponse.of(service.createBudget(id, request.year()));
        return ResponseEntity.created(URI.create(ApiPaths.BASE + "/budgets/" + created.id())).body(created);
    }

    @GetMapping("/budgets/{id}")
    @Operation(operationId = "getBudget", summary = "A budget with lines and house money per unit")
    BudgetDetailsResponse budget(@PathVariable long id) {
        return BudgetDetailsResponse.of(service.budget(id));
    }

    @PutMapping("/budgets/{id}/lines")
    @PreAuthorize(Permissions.CONDOMINIUM_WRITE)
    @Operation(operationId = "saveBudgetLines", summary = "Replace the lines of a draft budget")
    BudgetDetailsResponse saveLines(@PathVariable long id, @Valid @RequestBody BudgetLinesRequest request) {
        return BudgetDetailsResponse.of(service.saveLines(id, request.version(), request.lines().stream()
                .map(l -> new LineData(l.kind(), l.costTypeId(), l.reserveId(),
                        l.description() == null || l.description().isBlank() ? null : l.description().strip(),
                        l.amount(), l.allocationKey())).toList()));
    }

    @DeleteMapping("/budgets/{id}")
    @PreAuthorize(Permissions.CONDOMINIUM_WRITE)
    @Operation(operationId = "deleteBudget", summary = "Delete a draft budget")
    ResponseEntity<Void> deleteBudget(@PathVariable long id, @RequestParam int version) {
        service.deleteBudget(id, version);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/budgets/{id}/activation")
    @PreAuthorize(Permissions.ACCOUNTING_APPROVE)
    @Operation(operationId = "activateBudget",
            summary = "Activate the resolved budget: house money is charged monthly from the month on")
    BudgetDetailsResponse activate(@PathVariable long id, @Valid @RequestBody BudgetActivationRequest request) {
        return BudgetDetailsResponse.of(service.activate(id, request.version(), request.activeFrom(),
                Boolean.TRUE.equals(request.continues()), request.resolutionDate(),
                request.resolutionReference() == null || request.resolutionReference().isBlank() ? null
                        : request.resolutionReference().strip()));
    }

    // Unit accounts

    @GetMapping("/communities/{id}/unit-accounts")
    @Operation(operationId = "listUnitAccounts", summary = "Unit accounts of the community with their owners")
    List<UnitAccountResponse> unitAccounts(@PathVariable long id) {
        return service.unitAccounts(id).stream().map(UnitAccountResponse::of).toList();
    }

    @GetMapping("/unit-accounts/{id}/account")
    @Operation(operationId = "getUnitAccount", summary = "Charges, payments and balance of a unit account")
    UnitAccountBalanceResponse account(@PathVariable long id) {
        return UnitAccountBalanceResponse.of(service.unitAccount(id), service.account(id));
    }

    @PostMapping("/unit-accounts/{id}/charges")
    @PreAuthorize(Permissions.ACCOUNTING_WRITE)
    @Operation(operationId = "createUnitAccountCharge", summary = "A manual charge or correction with reason")
    UnitAccountBalanceResponse charge(@PathVariable long id, @Valid @RequestBody UnitAccountChargeRequest request) {
        return UnitAccountBalanceResponse.of(service.unitAccount(id), service.chargeManual(id, request.amount(),
                request.dueDate(), request.description().strip()));
    }

    @PostMapping("/communities/{id}/owner-changes")
    @PreAuthorize(Permissions.CONDOMINIUM_WRITE)
    @Operation(operationId = "changeUnitOwner",
            summary = "Split the unit account at the transfer date (arrears stay with the former owner)")
    List<UnitAccountResponse> ownerChange(@PathVariable long id, @Valid @RequestBody OwnerChangeRequest request) {
        return service.ownerChange(id, request.unitId(), request.transferDate()).stream()
                .map(UnitAccountResponse::of).toList();
    }

    // Special levies

    @GetMapping("/communities/{id}/special-levies")
    @Operation(operationId = "listSpecialLevies", summary = "Special levies of the community")
    List<SpecialLevyResponse> specialLevies(@PathVariable long id) {
        return service.specialLevies(id).stream().map(SpecialLevyResponse::of).toList();
    }

    @PostMapping("/communities/{id}/special-levies")
    @PreAuthorize(Permissions.ACCOUNTING_APPROVE)
    @Operation(operationId = "chargeSpecialLevy", summary = "Charge a resolved special levy to the owners by key")
    ResponseEntity<SpecialLevyResponse> specialLevy(@PathVariable long id,
            @Valid @RequestBody SpecialLevyRequest request) {
        return ResponseEntity.status(201).body(SpecialLevyResponse.of(service.chargeSpecialLevy(id, request.levy())));
    }
}
