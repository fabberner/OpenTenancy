package org.opentenancy.accounting;

import java.math.BigDecimal;
import java.net.URI;
import java.time.LocalDate;
import java.util.List;

import org.opentenancy.accounting.BillRepository.BillData;
import org.opentenancy.accounting.BillRepository.BillView;
import org.opentenancy.accounting.BillRepository.Filter;
import org.opentenancy.accounting.BillRepository.PaymentCandidate;
import org.opentenancy.shared.api.ApiPaths;
import org.opentenancy.shared.api.FieldValidationException;
import org.opentenancy.shared.api.PageQuery;
import org.opentenancy.shared.api.PageResponse;
import org.opentenancy.shared.security.Permissions;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springdoc.core.annotations.ParameterObject;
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
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** Bills (operating cost receipts) of properties (requirement 012). */
@RestController
@RequestMapping(ApiPaths.BASE)
@Tag(name = "Bills")
class BillController {

    private final BillService service;

    BillController(BillService service) {
        this.service = service;
    }

    record BillRequest(
            @NotNull Long propertyId,
            @Schema(description = "Optional scope: one building of the property") Long buildingId,
            @Schema(description = "Optional scope: one unit of the property") Long unitId,
            Long vendorContactId,
            @NotNull Long costTypeId,
            @Size(max = 100) String invoiceNumber,
            @NotNull LocalDate invoiceDate,
            LocalDate receivedDate,
            LocalDate servicePeriodFrom,
            LocalDate servicePeriodTo,
            @NotNull @DecimalMin("0.01") @Digits(integer = 10, fraction = 2) BigDecimal grossAmount,
            @NotNull @DecimalMin("0.00") @Digits(integer = 10, fraction = 2) BigDecimal apportionableAmount,
            @Schema(description = "Labour cost for § 35a EStG, part of the apportionable amount")
            @DecimalMin("0.00") @Digits(integer = 10, fraction = 2) BigDecimal laborCost,
            @Schema(description = "Paid date if no payment is linked") LocalDate paidDate,
            @Size(max = 2000) String description,
            @Schema(description = "A document of the property, category BILL") Long documentId,
            @Schema(description = "A ticket of the property whose contractor invoice this is") Long ticketId,
            @Schema(description = "Fuel bills: litres of oil or kg of pellets bought (stock valuation)")
            @DecimalMin(value = "0", inclusive = false) @Digits(integer = 11, fraction = 3) BigDecimal fuelQuantity,
            @Schema(description = "Fuel bills: energy in kWh (split of combined heating and hot water)")
            @DecimalMin(value = "0", inclusive = false) @Digits(integer = 11, fraction = 3) BigDecimal fuelEnergyKwh,
            @Schema(description = "Fuel bills: CO₂ emissions in kg as stated on the bill")
            @DecimalMin("0") @Digits(integer = 11, fraction = 3) BigDecimal co2Kg,
            @Schema(description = "Fuel bills: CO₂ costs included in the amount")
            @DecimalMin("0.00") @Digits(integer = 10, fraction = 2) BigDecimal co2Costs,
            @Schema(description = "WEG: paid from this reserve by resolution (withdrawal, not allocated)")
            Long reserveId,
            @Schema(description = "Maintenance: deducted over 2-5 years for tax (§ 82b EStDV)") @Min(2) @Max(5)
            Integer spreadYears,
            @Schema(description = "A service contract of the property this bill belongs to (requirement 174); "
                    + "kept on updates when empty") Long serviceContractId,
            @Schema(description = "Required for updates") Integer version) {

        BillData data() {
            return new BillData(propertyId, buildingId, unitId, vendorContactId, costTypeId, blankToNull(invoiceNumber),
                    invoiceDate, receivedDate, servicePeriodFrom, servicePeriodTo, grossAmount, apportionableAmount,
                    laborCost, paidDate, blankToNull(description), documentId, ticketId,
                    new BillRepository.Fuel(fuelQuantity, fuelEnergyKwh, co2Kg, co2Costs), reserveId, spreadYears,
                    serviceContractId);
        }

        @Override
        public String toString() {
            return "BillRequest[propertyId=" + propertyId + ", costTypeId=" + costTypeId + ", redacted]";
        }
    }

    record BillResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) long propertyId,
            @Schema(requiredMode = RequiredMode.REQUIRED) String propertyName,
            Long buildingId,
            Long unitId,
            @Schema(description = "Name of the building or unit of the scope") String scopeName,
            Long vendorContactId,
            String vendorName,
            @Schema(requiredMode = RequiredMode.REQUIRED) long costTypeId,
            @Schema(requiredMode = RequiredMode.REQUIRED) String costTypeName,
            String invoiceNumber,
            @Schema(requiredMode = RequiredMode.REQUIRED) LocalDate invoiceDate,
            LocalDate receivedDate,
            LocalDate servicePeriodFrom,
            LocalDate servicePeriodTo,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal grossAmount,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal apportionableAmount,
            BigDecimal laborCost,
            @Schema(requiredMode = RequiredMode.REQUIRED) BillStatus status,
            Long paymentId,
            LocalDate paidDate,
            String description,
            Long documentId,
            Long ticketId,
            @Schema(description = "T-000001") String ticketReference,
            @Schema(requiredMode = RequiredMode.REQUIRED,
                    description = "Another valid bill of the vendor has the same invoice number")
            boolean possibleDuplicate,
            BigDecimal fuelQuantity,
            BigDecimal fuelEnergyKwh,
            BigDecimal co2Kg,
            BigDecimal co2Costs,
            Long reserveId,
            Integer spreadYears,
            @Schema(description = "The received e-invoice XML when the bill's document is its readable PDF view "
                    + "(requirement 182)") Long eInvoiceDocumentId,
            @Schema(description = "The Paperless-ngx document the bill's file came from (requirement 218)")
            Long paperlessDocumentId,
            @Schema(requiredMode = RequiredMode.REQUIRED) int version) {

        static BillResponse of(BillView b) {
            return new BillResponse(b.id(), b.propertyId(), b.propertyName(), b.buildingId(), b.unitId(),
                    b.scopeName(), b.vendorContactId(), b.vendorName(), b.costTypeId(), b.costTypeName(),
                    b.invoiceNumber(), b.invoiceDate(), b.receivedDate(), b.servicePeriodFrom(), b.servicePeriodTo(),
                    b.grossAmount(), b.apportionableAmount(), b.laborCost(), b.status(), b.paymentId(), b.paidDate(),
                    b.description(), b.documentId(), b.ticketId(),
                    b.ticketNumber() == null ? null : "T-%06d".formatted(b.ticketNumber()), b.possibleDuplicate(),
                    b.fuel().quantity(), b.fuel().energyKwh(), b.fuel().co2Kg(), b.fuel().co2Costs(), b.reserveId(),
                    b.spreadYears(), b.eInvoiceDocumentId(), b.paperlessDocumentId(), b.version());
        }

        @Override
        public String toString() {
            return "BillResponse[id=" + id + ", status=" + status + ", redacted]";
        }
    }

    record BillVersionRequest(@Schema(requiredMode = RequiredMode.REQUIRED) @NotNull Integer version) {
    }

    record BillPaymentRequest(
            @NotNull Long paymentId,
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull Integer version) {
    }

    record BillPaymentSuggestion(
            @Schema(requiredMode = RequiredMode.REQUIRED) long paymentId,
            @Schema(requiredMode = RequiredMode.REQUIRED) LocalDate bookingDate,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal amount,
            String counterpartyName,
            String purpose,
            @Schema(requiredMode = RequiredMode.REQUIRED) boolean amountMatches,
            @Schema(requiredMode = RequiredMode.REQUIRED) boolean ibanMatches) {

        static BillPaymentSuggestion of(PaymentCandidate c) {
            return new BillPaymentSuggestion(c.paymentId(), c.bookingDate(), c.amount(), c.counterpartyName(),
                    c.purpose(), c.amountMatches(), c.ibanMatches());
        }

        @Override
        public String toString() {
            return "BillPaymentSuggestion[paymentId=" + paymentId + ", redacted]";
        }
    }

    @GetMapping("/bills")
    @Operation(operationId = "listBills", summary = "Bills, searchable by vendor, invoice number and description",
            description = "Sortable by invoiceDate, grossAmount, vendor. The year filter matches bills whose service "
                    + "period overlaps the year, or without service period whose invoice date lies in it.")
    @Transactional(readOnly = true)
    PageResponse<BillResponse> list(@Valid @ParameterObject PageQuery query,
            @RequestParam(required = false) Long propertyId,
            @RequestParam(required = false) Long costTypeId,
            @RequestParam(required = false) Integer year,
            @RequestParam(required = false) BillStatus status,
            @RequestParam(required = false) Long ticketId,
            @Parameter(description = "Bills of a service contract (requirement 174)")
            @RequestParam(required = false) Long serviceContractId) {
        return service.list(new Filter(propertyId, costTypeId, year, status, ticketId, serviceContractId), query)
                .map(BillResponse::of);
    }

    @GetMapping("/bills/{id}")
    @Operation(operationId = "getBill", summary = "One bill")
    BillResponse get(@PathVariable long id) {
        return BillResponse.of(service.get(id));
    }

    @PostMapping("/bills")
    @PreAuthorize(Permissions.ACCOUNTING_WRITE)
    @Operation(operationId = "createBill", summary = "Record a bill")
    ResponseEntity<BillResponse> create(@Valid @RequestBody BillRequest request) {
        BillResponse created = BillResponse.of(service.create(request.data()));
        return ResponseEntity.created(URI.create(ApiPaths.BASE + "/bills/" + created.id())).body(created);
    }

    @PutMapping("/bills/{id}")
    @PreAuthorize(Permissions.ACCOUNTING_WRITE)
    @Operation(operationId = "updateBill", summary = "Change a bill")
    BillResponse update(@PathVariable long id, @Valid @RequestBody BillRequest request) {
        return BillResponse.of(service.update(id, version(request.version()), request.data()));
    }

    @PostMapping("/bills/{id}/void")
    @PreAuthorize(Permissions.ACCOUNTING_WRITE)
    @Operation(operationId = "voidBill", summary = "Void a wrong bill; it stays visible but does not count")
    BillResponse voidBill(@PathVariable long id, @Valid @RequestBody BillVersionRequest request) {
        return BillResponse.of(service.voidBill(id, request.version()));
    }

    @PostMapping(path = "/bills/{id}/document", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize(Permissions.ACCOUNTING_WRITE)
    @Operation(operationId = "attachBillDocument",
            summary = "Store the scanned bill as document of the property (category BILL) and link it")
    BillResponse attachDocument(@PathVariable long id, @RequestPart("file") MultipartFile file) {
        return BillResponse.of(service.attachDocument(id, file.getOriginalFilename(), file.getSize(), file));
    }

    @PutMapping("/bills/{id}/payment")
    @PreAuthorize(Permissions.ACCOUNTING_WRITE)
    @Operation(operationId = "linkBillPayment", summary = "Link an open outgoing payment to the bill")
    BillResponse linkPayment(@PathVariable long id, @Valid @RequestBody BillPaymentRequest request) {
        return BillResponse.of(service.linkPayment(id, request.version(), request.paymentId()));
    }

    @DeleteMapping("/bills/{id}/payment")
    @PreAuthorize(Permissions.ACCOUNTING_WRITE)
    @Operation(operationId = "unlinkBillPayment", summary = "Remove the payment from the bill")
    BillResponse unlinkPayment(@PathVariable long id, @RequestParam int version) {
        return BillResponse.of(service.unlinkPayment(id, version));
    }

    @GetMapping("/bills/{id}/payment-suggestions")
    @Operation(operationId = "listBillPaymentSuggestions",
            summary = "Open outgoing payments with the amount of the bill or the IBAN of its vendor")
    List<BillPaymentSuggestion> paymentSuggestions(@PathVariable long id) {
        return service.paymentSuggestions(id).stream().map(BillPaymentSuggestion::of).toList();
    }

    private static int version(Integer version) {
        if (version == null) {
            throw new FieldValidationException("version", "NotNull");
        }
        return version;
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }
}
