package org.opentenancy.property;

import java.math.BigDecimal;
import java.net.URI;
import java.time.LocalDate;
import java.util.List;

import org.opentenancy.property.ContractTerms.NoticeTo;
import org.opentenancy.property.ContractTerms.NoticeUnit;
import org.opentenancy.property.ServiceContractRepository.AmountPeriod;
import org.opentenancy.property.ServiceContractRepository.ContractData;
import org.opentenancy.property.ServiceContractRepository.Status;
import org.opentenancy.property.ServiceContractService.Details;
import org.opentenancy.property.ServiceContractService.FirstAmount;
import org.opentenancy.shared.api.ApiPaths;
import org.opentenancy.shared.api.FieldValidationException;
import org.opentenancy.shared.api.PageQuery;
import org.opentenancy.shared.api.PageResponse;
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

/** Service contracts (requirement 174): read by all staff, written with MASTER_DATA_WRITE (decision 477). */
@RestController
@RequestMapping(ApiPaths.BASE + "/service-contracts")
@Tag(name = "Service contracts")
class ServiceContractController {

    private final ServiceContractService service;

    ServiceContractController(ServiceContractService service) {
        this.service = service;
    }

    record ServiceContractRequest(
            @NotNull Long propertyId,
            @NotNull Long contactId,
            @NotBlank @Size(max = 200) String subject,
            @Size(max = 50) String trade,
            @Size(max = 100) String contractNumber,
            Long costTypeId,
            Boolean apportionable,
            @NotNull LocalDate startDate,
            @Schema(description = "Fixed end date") LocalDate endDate,
            @Min(1) @Max(600) Integer minimumTermMonths,
            @Schema(description = "Automatic renewal in months; 0 or empty: none") @Min(0) @Max(120)
            Integer renewalMonths,
            @Min(1) @Max(366) Integer noticeAmount,
            NoticeUnit noticeUnit,
            @Schema(description = "Notice to the end of the term (default), a month, a quarter or a year")
            NoticeTo noticeTo,
            @Size(max = 2000) String notes,
            List<@NotNull Long> buildingIds,
            List<@NotNull Long> unitIds,
            @Schema(description = "New contracts: the amount from the start date")
            @DecimalMin("0.00") @Digits(integer = 10, fraction = 2) BigDecimal amount,
            AmountPeriod amountPeriod,
            @Schema(description = "Required for updates") Integer version) {

        ContractData data() {
            return new ContractData(propertyId, contactId, subject.strip(), blank(trade), blank(contractNumber),
                    costTypeId, Boolean.TRUE.equals(apportionable), startDate, endDate, minimumTermMonths,
                    renewalMonths == null ? 0 : renewalMonths, noticeAmount, noticeUnit,
                    noticeTo == null ? NoticeTo.TERM : noticeTo, blank(notes));
        }

        List<Long> buildings() {
            return buildingIds == null ? List.of() : buildingIds.stream().distinct().toList();
        }

        List<Long> units() {
            return unitIds == null ? List.of() : unitIds.stream().distinct().toList();
        }

        private static String blank(String value) {
            return value == null || value.isBlank() ? null : value.strip();
        }
    }

    record ScopePlaceResponse(Long buildingId, Long unitId, String name) {
    }

    record AmountResponse(@Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) LocalDate validFrom,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal amount,
            @Schema(requiredMode = RequiredMode.REQUIRED) AmountPeriod period,
            @Schema(requiredMode = RequiredMode.REQUIRED) int version) {
    }

    record ContractDocumentResponse(@Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) String fileName,
            @Schema(requiredMode = RequiredMode.REQUIRED) String category, LocalDate validUntil) {
    }

    record ServiceContractResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) long propertyId,
            @Schema(requiredMode = RequiredMode.REQUIRED) String propertyName,
            @Schema(requiredMode = RequiredMode.REQUIRED) long contactId,
            @Schema(requiredMode = RequiredMode.REQUIRED) String contactName,
            @Schema(requiredMode = RequiredMode.REQUIRED) String subject,
            String trade, String contractNumber, Long costTypeId, String costTypeName,
            @Schema(requiredMode = RequiredMode.REQUIRED) boolean apportionable,
            @Schema(requiredMode = RequiredMode.REQUIRED) LocalDate startDate,
            LocalDate endDate, Integer minimumTermMonths,
            @Schema(requiredMode = RequiredMode.REQUIRED) int renewalMonths,
            Integer noticeAmount, NoticeUnit noticeUnit,
            @Schema(requiredMode = RequiredMode.REQUIRED) NoticeTo noticeTo,
            LocalDate noticeDate, String notes,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<ScopePlaceResponse> scope,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<AmountResponse> amounts,
            @Schema(requiredMode = RequiredMode.REQUIRED) Status status,
            @Schema(description = "The day the contract ends without notice (fixed end, notice given or a minimum "
                    + "term without renewal)") LocalDate endWithoutNotice,
            @Schema(description = "Running contracts: the next possible end by notice") LocalDate nextEnd,
            @Schema(description = "The last day the notice for the next end must be received; empty: any day")
            LocalDate lastNoticeDay,
            @Schema(description = "The amount valid today") AmountResponse currentAmount,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<ContractDocumentResponse> documents,
            @Schema(requiredMode = RequiredMode.REQUIRED) int version) {

        static ServiceContractResponse of(Details d) {
            var c = d.contract();
            var data = c.data();
            return new ServiceContractResponse(c.id(), data.propertyId(), c.propertyName(), data.contactId(),
                    c.contactName(), data.subject(), data.trade(), data.contractNumber(), data.costTypeId(),
                    c.costTypeName(), data.apportionable(), data.startDate(), data.endDate(),
                    data.minimumTermMonths(), data.renewalMonths(), data.noticeAmount(), data.noticeUnit(),
                    data.noticeTo(), c.noticeDate(), data.notes(),
                    c.scope().stream().map(s -> new ScopePlaceResponse(s.buildingId(), s.unitId(), s.name())).toList(),
                    c.amounts().stream().map(ServiceContractController::amount).toList(), d.status(),
                    d.endWithoutNotice(), d.nextEnd() == null ? null : d.nextEnd().end(),
                    d.nextEnd() == null ? null : d.nextEnd().lastNoticeDay(),
                    d.currentAmount() == null ? null : amount(d.currentAmount()),
                    d.documents().stream().map(x -> new ContractDocumentResponse(x.id(), x.fileName(), x.category(),
                            x.validUntil())).toList(), c.version());
        }

        @Override
        public String toString() {
            return "ServiceContractResponse[id=" + id + ", redacted]";
        }
    }

    private static AmountResponse amount(ServiceContractRepository.Amount a) {
        return new AmountResponse(a.id(), a.validFrom(), a.amount(), a.period(), a.version());
    }

    record NoticeRequest(@NotNull LocalDate noticeDate, @NotNull LocalDate endDate, @NotNull Integer version) {
    }

    record NoticeSuggestionResponse(LocalDate endDate) {
    }

    record AmountRequest(@NotNull LocalDate validFrom,
            @NotNull @DecimalMin("0.00") @Digits(integer = 10, fraction = 2) BigDecimal amount,
            @NotNull AmountPeriod period) {
    }

    record DocumentLinkRequest(@NotNull Long documentId) {
    }

    @GetMapping
    @Operation(operationId = "listServiceContracts",
            summary = "Service contracts; search in subject, provider, contract number and property",
            description = "Sortable by subject, provider, property, startDate.")
    PageResponse<ServiceContractResponse> list(@Valid @ParameterObject PageQuery query,
            @RequestParam(required = false) Long propertyId, @RequestParam(required = false) Long contactId,
            @RequestParam(required = false) String trade, @RequestParam(required = false) Status status) {
        return service.list(propertyId, contactId, trade, status, query).map(ServiceContractResponse::of);
    }

    @GetMapping("/{id}")
    @Operation(operationId = "getServiceContract", summary = "A service contract with its amounts and documents")
    ServiceContractResponse get(@PathVariable long id) {
        return ServiceContractResponse.of(service.get(id));
    }

    @PostMapping
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "createServiceContract", summary = "Record a service contract")
    ResponseEntity<ServiceContractResponse> create(@Valid @RequestBody ServiceContractRequest request) {
        if (request.amount() != null && request.amountPeriod() == null) {
            throw new FieldValidationException("amountPeriod", "NotNull");
        }
        long id = service.create(request.data(), request.buildings(), request.units(),
                new FirstAmount(request.amount(), request.amountPeriod()));
        return ResponseEntity.created(URI.create(ApiPaths.BASE + "/service-contracts/" + id))
                .body(ServiceContractResponse.of(service.get(id)));
    }

    @PutMapping("/{id}")
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "updateServiceContract", summary = "Change a service contract")
    ServiceContractResponse update(@PathVariable long id, @Valid @RequestBody ServiceContractRequest request) {
        if (request.version() == null) {
            throw new FieldValidationException("version", "NotNull");
        }
        service.update(id, request.version(), request.data(), request.buildings(), request.units());
        return ServiceContractResponse.of(service.get(id));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "deleteServiceContract", summary = "Delete a contract without bills")
    ResponseEntity<Void> delete(@PathVariable long id, @RequestParam int version) {
        service.delete(id, version);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/{id}/notice-suggestion")
    @Operation(operationId = "suggestServiceContractEnd",
            summary = "The end a notice received on the day reaches, from the contract terms")
    NoticeSuggestionResponse suggestion(@PathVariable long id, @RequestParam LocalDate noticeDate) {
        return new NoticeSuggestionResponse(service.suggestedEnd(id, noticeDate));
    }

    @PostMapping("/{id}/notice")
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "recordServiceContractNotice", summary = "Record the notice and the end of a contract")
    ServiceContractResponse notice(@PathVariable long id, @Valid @RequestBody NoticeRequest request) {
        service.recordNotice(id, request.version(), request.noticeDate(), request.endDate());
        return ServiceContractResponse.of(service.get(id));
    }

    @PostMapping("/{id}/amounts")
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "addServiceContractAmount", summary = "A new amount from a date (price change)")
    ServiceContractResponse addAmount(@PathVariable long id, @Valid @RequestBody AmountRequest request) {
        service.addAmount(id, request.validFrom(), request.amount(), request.period());
        return ServiceContractResponse.of(service.get(id));
    }

    @DeleteMapping("/{id}/amounts/{amountId}")
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "deleteServiceContractAmount", summary = "Remove an amount of a contract")
    ServiceContractResponse deleteAmount(@PathVariable long id, @PathVariable long amountId,
            @RequestParam int version) {
        service.deleteAmount(id, amountId, version);
        return ServiceContractResponse.of(service.get(id));
    }

    @PostMapping("/{id}/documents")
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "linkServiceContractDocument",
            summary = "Link a document of the contract's property to the contract")
    ServiceContractResponse linkDocument(@PathVariable long id, @Valid @RequestBody DocumentLinkRequest request) {
        service.linkDocument(id, request.documentId());
        return ServiceContractResponse.of(service.get(id));
    }

    @DeleteMapping("/{id}/documents/{documentId}")
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "unlinkServiceContractDocument",
            summary = "Remove a document from the contract (the document stays with the property)")
    ServiceContractResponse unlinkDocument(@PathVariable long id, @PathVariable long documentId) {
        service.unlinkDocument(id, documentId);
        return ServiceContractResponse.of(service.get(id));
    }
}
