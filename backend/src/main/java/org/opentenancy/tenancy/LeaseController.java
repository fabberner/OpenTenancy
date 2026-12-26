package org.opentenancy.tenancy;

import java.net.URI;
import java.time.LocalDate;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.List;

import org.opentenancy.organization.UserAuthentication;
import org.opentenancy.shared.api.ApiPaths;
import org.opentenancy.shared.api.PageQuery;
import org.opentenancy.shared.api.PageResponse;
import org.opentenancy.shared.security.Permissions;
import org.opentenancy.tenancy.LeaseApi.DepositRequest;
import org.opentenancy.tenancy.LeaseApi.LeaseCreateRequest;
import org.opentenancy.tenancy.LeaseApi.LeaseResponse;
import org.opentenancy.tenancy.LeaseApi.LeaseSummaryResponse;
import org.opentenancy.tenancy.LeaseApi.LeaseUpdateRequest;
import org.opentenancy.tenancy.LeaseApi.OccupancyRequest;
import org.opentenancy.tenancy.LeaseApi.PartyRequest;
import org.opentenancy.tenancy.LeaseApi.RentTermRequest;
import org.opentenancy.tenancy.LeaseApi.VersionRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springdoc.core.annotations.ParameterObject;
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

/** Leases with parties, rent terms, deposit and occupancy (requirement 006). */
@RestController
@RequestMapping(ApiPaths.BASE)
@Tag(name = "Leases")
class LeaseController {

    private static final String LEASE = "/leases/{id}";

    private final LeaseService service;

    LeaseController(LeaseService service) {
        this.service = service;
    }

    @GetMapping("/leases")
    @Operation(operationId = "listLeases", summary = "Leases, searchable by reference, property, unit and tenant",
            description = "Sortable by property, startDate, endDate, reference, tenant. Several statuses: any of them.")
    PageResponse<LeaseSummaryResponse> list(@Valid @ParameterObject PageQuery query,
            @RequestParam(required = false) List<LeaseStatus> status,
            @Parameter(description = "Several: leases of any of the properties (e.g. those of a bank account)")
            @RequestParam(required = false) List<Long> propertyId) {
        return service.list(query, status == null ? List.of() : status, propertyId == null ? List.of() : propertyId)
                .map(s -> LeaseSummaryResponse.of(s, service.today()));
    }

    @GetMapping("/properties/{propertyId}/leases")
    @Operation(operationId = "listPropertyLeases", summary = "All leases of a property, newest first")
    List<LeaseSummaryResponse> listByProperty(@PathVariable long propertyId) {
        return service.listByProperty(propertyId).stream().map(s -> LeaseSummaryResponse.of(s, service.today()))
                .toList();
    }

    /** One entry of the unit's history: a lease or a vacancy (requirement 058). */
    record OccupancyEntryResponse(
            @Schema(description = "The lease; empty for a vacancy") LeaseSummaryResponse lease,
            @Schema(description = "Start of the lease or vacancy") LocalDate from,
            @Schema(description = "End; empty if open-ended") LocalDate to,
            @Schema(description = "Days of a vacancy (so far, if it has not ended)") Long days) {
    }

    record UnitOccupancyResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Newest first") List<OccupancyEntryResponse> entries,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "An activated lease covers today") boolean let,
            @Schema(description = "Vacant today since this day; empty if let or never let") LocalDate vacantSince,
            @Schema(description = "Vacant today and let again from this day") LocalDate letFrom,
            @Schema(description = "The activated lease covering today") Long currentLeaseId) {
    }

    @GetMapping("/units/{unitId}/occupancy")
    @Operation(operationId = "getUnitOccupancy",
            summary = "Leases of a unit with the vacancy periods between them, newest first")
    UnitOccupancyResponse unitOccupancy(@PathVariable long unitId) {
        LeaseService.UnitOccupancy occupancy = service.occupancyOfUnit(unitId);
        LocalDate today = service.today();
        Map<Long, LeaseSummary> byId = occupancy.leases().stream()
                .collect(Collectors.toMap(s -> s.lease().id(), s -> s));
        List<OccupancyEntryResponse> entries = occupancy.timeline().entries().stream()
                .map(e -> new OccupancyEntryResponse(
                        e.vacancy() ? null : LeaseSummaryResponse.of(byId.get(e.leaseId()), today),
                        e.from(), e.to(), e.days()))
                .toList();
        Long current = occupancy.leases().stream()
                .filter(s -> s.lease().activated() && s.lease().covers(today))
                .map(s -> s.lease().id()).findFirst().orElse(null);
        OccupancyTimeline.State state = occupancy.timeline().state();
        return new UnitOccupancyResponse(entries, state.let(), state.vacantSince(), state.letFrom(), current);
    }

    @GetMapping("/contacts/{contactId}/leases")
    @Operation(operationId = "listContactLeases", summary = "All leases the contact is a tenant or guarantor of")
    List<LeaseSummaryResponse> listByContact(@PathVariable long contactId) {
        return service.listByContact(contactId).stream().map(s -> LeaseSummaryResponse.of(s, service.today()))
                .toList();
    }

    @GetMapping(LEASE)
    @Operation(operationId = "getLease", summary = "A lease with units, parties, rent, deposit and occupancy")
    LeaseResponse get(@PathVariable long id, UserAuthentication authentication) {
        return LeaseResponse.of(service.get(id), service.today(), authentication.user().seesIbans());
    }

    @PostMapping("/leases")
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "createLease", summary = "Create a lease as draft or activated")
    ResponseEntity<LeaseResponse> create(@Valid @RequestBody LeaseCreateRequest request) {
        LeaseResponse created = response(service.create(request));
        return ResponseEntity.created(URI.create(ApiPaths.BASE + "/leases/" + created.id())).body(created);
    }

    @PutMapping(LEASE)
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "updateLease", summary = "Change period, dates, units and other fields of a lease")
    LeaseResponse update(@PathVariable long id, @Valid @RequestBody LeaseUpdateRequest request) {
        return response(service.update(id, request));
    }

    @PostMapping(LEASE + "/activate")
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "activateLease", summary = "Activate a draft")
    LeaseResponse activate(@PathVariable long id, @Valid @RequestBody VersionRequest request) {
        return response(service.activate(id, request.version()));
    }

    @DeleteMapping(LEASE)
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "deleteLease", summary = "Delete a lease without documents and bookings")
    ResponseEntity<Void> delete(@PathVariable long id, @RequestParam int version) {
        service.delete(id, version);
        return ResponseEntity.noContent().build();
    }

    @PostMapping(LEASE + "/parties")
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "addLeaseParty", summary = "Add a tenant or guarantor")
    LeaseResponse addParty(@PathVariable long id, @Valid @RequestBody PartyRequest request) {
        return response(service.addParty(id, request));
    }

    @PutMapping(LEASE + "/parties/{partyId}")
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "updateLeaseParty", summary = "Change a tenant or guarantor, e.g. the move-out date")
    LeaseResponse updateParty(@PathVariable long id, @PathVariable long partyId,
            @Valid @RequestBody PartyRequest request) {
        return response(service.updateParty(id, partyId, request));
    }

    @DeleteMapping(LEASE + "/parties/{partyId}")
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "deleteLeaseParty", summary = "Remove a tenant or guarantor")
    LeaseResponse deleteParty(@PathVariable long id, @PathVariable long partyId, @RequestParam int version) {
        return response(service.deleteParty(id, partyId, version));
    }

    @PostMapping(LEASE + "/rent-terms")
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "addRentTerm", summary = "Change the rent from a date on")
    LeaseResponse addRentTerm(@PathVariable long id, @Valid @RequestBody RentTermRequest request) {
        return response(service.addRentTerm(id, request));
    }

    @PutMapping(LEASE + "/rent-terms/{termId}")
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "updateRentTerm", summary = "Change a rent term and its components")
    LeaseResponse updateRentTerm(@PathVariable long id, @PathVariable long termId,
            @Valid @RequestBody RentTermRequest request) {
        return response(service.updateRentTerm(id, termId, request));
    }

    @DeleteMapping(LEASE + "/rent-terms/{termId}")
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "deleteRentTerm", summary = "Delete a rent term other than the initial one")
    LeaseResponse deleteRentTerm(@PathVariable long id, @PathVariable long termId, @RequestParam int version) {
        return response(service.deleteRentTerm(id, termId, version));
    }

    @PutMapping(LEASE + "/deposit")
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "saveDeposit", summary = "Record or change the deposit")
    LeaseResponse saveDeposit(@PathVariable long id, @Valid @RequestBody DepositRequest request) {
        return response(service.saveDeposit(id, request));
    }

    @DeleteMapping(LEASE + "/deposit")
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "deleteDeposit", summary = "Remove the deposit")
    LeaseResponse deleteDeposit(@PathVariable long id, @RequestParam int version) {
        return response(service.deleteDeposit(id, version));
    }

    @PostMapping(LEASE + "/occupancy")
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "addOccupancy", summary = "Number of persons from a date on")
    LeaseResponse addOccupancy(@PathVariable long id, @Valid @RequestBody OccupancyRequest request) {
        return response(service.addOccupancy(id, request));
    }

    @PutMapping(LEASE + "/occupancy/{periodId}")
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "updateOccupancy", summary = "Change a number of persons")
    LeaseResponse updateOccupancy(@PathVariable long id, @PathVariable long periodId,
            @Valid @RequestBody OccupancyRequest request) {
        return response(service.updateOccupancy(id, periodId, request));
    }

    @DeleteMapping(LEASE + "/occupancy/{periodId}")
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "deleteOccupancy", summary = "Delete a number of persons")
    LeaseResponse deleteOccupancy(@PathVariable long id, @PathVariable long periodId, @RequestParam int version) {
        return response(service.deleteOccupancy(id, periodId, version));
    }

    private LeaseResponse response(LeaseDetails details) {
        return LeaseResponse.of(details, service.today(), true);
    }
}
