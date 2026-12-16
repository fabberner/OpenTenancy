package org.opentenancy.accounting;

import java.math.BigDecimal;
import java.net.URI;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import org.opentenancy.accounting.DatevPostings.EventKind;
import org.opentenancy.accounting.DatevPostings.MappingKind;
import org.opentenancy.accounting.DatevRepository.ClientData;
import org.opentenancy.accounting.DatevRepository.DatevClient;
import org.opentenancy.accounting.DatevRepository.Export;
import org.opentenancy.accounting.DatevService.ExportFile;
import org.opentenancy.accounting.DatevService.Preview;
import org.opentenancy.accounting.DatevService.Slot;
import org.opentenancy.shared.api.ApiPaths;
import org.opentenancy.shared.security.Permissions;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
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

/** DATEV clients, account mapping, preview and export (requirement 024); administrators and accountants only. */
@RestController
@RequestMapping(ApiPaths.BASE + "/datev/clients")
@Tag(name = "DATEV export")
@PreAuthorize(Permissions.DATEV_EXPORT)
class DatevController {

    private final DatevService service;

    DatevController(DatevService service) {
        this.service = service;
    }

    record ClientResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) String name,
            @Schema(requiredMode = RequiredMode.REQUIRED) int consultantNumber,
            @Schema(requiredMode = RequiredMode.REQUIRED) int clientNumber,
            @Schema(requiredMode = RequiredMode.REQUIRED) String chartOfAccounts,
            @Schema(requiredMode = RequiredMode.REQUIRED) int accountLength,
            @Schema(requiredMode = RequiredMode.REQUIRED) int fiscalYearStartMonth,
            @Schema(requiredMode = RequiredMode.REQUIRED) int debtorRangeStart,
            @Schema(requiredMode = RequiredMode.REQUIRED) int creditorRangeStart,
            @Schema(requiredMode = RequiredMode.REQUIRED,
                    description = "Empty: all properties not assigned to another client") List<Long> propertyIds,
            @Schema(requiredMode = RequiredMode.REQUIRED) int version) {

        static ClientResponse of(DatevClient c) {
            return new ClientResponse(c.id(), c.name(), c.consultantNumber(), c.clientNumber(), c.chartOfAccounts(),
                    c.accountLength(), c.fiscalYearStartMonth(), c.debtorRangeStart(), c.creditorRangeStart(),
                    c.propertyIds(), c.version());
        }
    }

    record ClientRequest(
            @NotBlank @Size(max = 100) @Schema(requiredMode = RequiredMode.REQUIRED) String name,
            @NotNull @Min(1001) @Max(9999999) @Schema(requiredMode = RequiredMode.REQUIRED) Integer consultantNumber,
            @NotNull @Min(1) @Max(99999) @Schema(requiredMode = RequiredMode.REQUIRED) Integer clientNumber,
            @NotNull @Pattern(regexp = "SKR03|SKR04") @Schema(requiredMode = RequiredMode.REQUIRED)
            String chartOfAccounts,
            @NotNull @Min(4) @Max(8) @Schema(requiredMode = RequiredMode.REQUIRED) Integer accountLength,
            @NotNull @Min(1) @Max(12) @Schema(requiredMode = RequiredMode.REQUIRED) Integer fiscalYearStartMonth,
            @NotNull @Min(1) @Max(999999999) @Schema(requiredMode = RequiredMode.REQUIRED) Integer debtorRangeStart,
            @NotNull @Min(1) @Max(999999999) @Schema(requiredMode = RequiredMode.REQUIRED) Integer creditorRangeStart,
            @NotNull @Schema(requiredMode = RequiredMode.REQUIRED) List<@NotNull Long> propertyIds,
            @Schema(description = "Required for updates") Integer version) {

        ClientData data() {
            return new ClientData(name.strip(), consultantNumber, clientNumber, chartOfAccounts, accountLength,
                    fiscalYearStartMonth, debtorRangeStart, creditorRangeStart);
        }
    }

    record SlotDto(
            @Schema(requiredMode = RequiredMode.REQUIRED) MappingKind kind,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Component, charge type, cost type ID or "
                    + "bank account ID; empty for kinds with one account") String key,
            @Schema(description = "Name of the cost type or bank account") String label,
            @Min(1) @Max(999999999) Long accountNumber) {

        static SlotDto of(Slot s) {
            return new SlotDto(s.kind(), s.key(), s.label(), s.accountNumber());
        }

        Slot slot() {
            return new Slot(kind, key, label, accountNumber);
        }
    }

    record WarningResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) String code,
            @Schema(requiredMode = RequiredMode.REQUIRED) Map<String, String> params) {
    }

    record PreviewResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) Map<EventKind, Integer> counts,
            @Schema(requiredMode = RequiredMode.REQUIRED) int postingCount,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal totalAmount,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Missing accounts; they block the export")
            List<SlotDto> missing,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<WarningResponse> warnings,
            @Schema(requiredMode = RequiredMode.REQUIRED) int newDebtors,
            @Schema(requiredMode = RequiredMode.REQUIRED) int newCreditors) {

        static PreviewResponse of(Preview p) {
            return new PreviewResponse(p.counts(), p.postingCount(), p.totalAmount(),
                    p.missing().stream().map(SlotDto::of).toList(),
                    p.warnings().stream().map(w -> new WarningResponse(w.code(), w.params())).toList(),
                    p.newDebtors(), p.newCreditors());
        }
    }

    record ExportRequest(
            @NotNull @Schema(requiredMode = RequiredMode.REQUIRED) LocalDate from,
            @NotNull @Schema(requiredMode = RequiredMode.REQUIRED) LocalDate to) {
    }

    record ExportResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) LocalDate periodFrom,
            @Schema(requiredMode = RequiredMode.REQUIRED) LocalDate periodTo,
            @Schema(requiredMode = RequiredMode.REQUIRED) int postingCount,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal totalAmount,
            @Schema(requiredMode = RequiredMode.REQUIRED) Instant exportedAt,
            String exportedBy) {

        static ExportResponse of(Export e) {
            return new ExportResponse(e.id(), e.periodFrom(), e.periodTo(), e.postingCount(), e.totalAmount(),
                    e.exportedAt(), e.exportedBy());
        }
    }

    @GetMapping
    @Operation(operationId = "listDatevClients", summary = "DATEV clients of the organization")
    List<ClientResponse> clients() {
        return service.clients().stream().map(ClientResponse::of).toList();
    }

    @PostMapping
    @Operation(operationId = "createDatevClient", summary = "Create a DATEV client")
    ResponseEntity<ClientResponse> create(@Valid @RequestBody ClientRequest request) {
        ClientResponse created = ClientResponse.of(service.create(request.data(), request.propertyIds()));
        return ResponseEntity.created(URI.create(ApiPaths.BASE + "/datev/clients/" + created.id())).body(created);
    }

    @PutMapping("/{id}")
    @Operation(operationId = "updateDatevClient", summary = "Change a DATEV client")
    ClientResponse update(@PathVariable long id, @Valid @RequestBody ClientRequest request) {
        if (request.version() == null) {
            throw new org.opentenancy.shared.api.FieldValidationException("version", "NotNull");
        }
        return ClientResponse.of(service.update(id, request.version(), request.data(), request.propertyIds()));
    }

    @DeleteMapping("/{id}")
    @Operation(operationId = "deleteDatevClient", summary = "Delete a DATEV client with its mapping and log")
    ResponseEntity<Void> delete(@PathVariable long id, @RequestParam int version) {
        service.delete(id, version);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/{id}/accounts")
    @Operation(operationId = "listDatevAccounts", summary = "All accounts the export can need, with the mapping")
    List<SlotDto> accounts(@PathVariable long id) {
        return service.slots(id).stream().map(SlotDto::of).toList();
    }

    @PutMapping("/{id}/accounts")
    @Operation(operationId = "saveDatevAccounts", summary = "Replace the account mapping")
    List<SlotDto> saveAccounts(@PathVariable long id, @Valid @RequestBody List<@Valid SlotDto> slots) {
        return service.saveMappings(id, slots.stream().map(SlotDto::slot).toList()).stream().map(SlotDto::of)
                .toList();
    }

    @GetMapping("/{id}/preview")
    @Operation(operationId = "previewDatevExport", summary = "Postings, warnings and missing accounts of a period")
    PreviewResponse preview(@PathVariable long id, @RequestParam LocalDate from, @RequestParam LocalDate to) {
        return PreviewResponse.of(service.preview(id, from, to));
    }

    @PostMapping(path = "/{id}/exports", produces = "application/zip")
    @Operation(operationId = "createDatevExport",
            summary = "Export a period: ZIP with posting batch and debtor/creditor master data",
            responses = @ApiResponse(responseCode = "200", content = @Content(mediaType = "application/zip",
                    schema = @Schema(type = "string", format = "binary"))))
    ResponseEntity<byte[]> export(@PathVariable long id, @Valid @RequestBody ExportRequest request) {
        ExportFile file = service.export(id, request.from(), request.to());
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType("application/zip"))
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(file.fileName()).build().toString())
                .header("X-Content-Type-Options", "nosniff")
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(file.content());
    }

    @GetMapping("/{id}/exports")
    @Operation(operationId = "listDatevExports", summary = "Exports of the client, newest first")
    List<ExportResponse> exports(@PathVariable long id) {
        return service.exports(id).stream().map(ExportResponse::of).toList();
    }
}
