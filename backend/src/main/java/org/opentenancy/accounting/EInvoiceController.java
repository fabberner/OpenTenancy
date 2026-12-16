package org.opentenancy.accounting;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.stream.Stream;

import org.opentenancy.accounting.EInvoiceChecks.Code;
import org.opentenancy.accounting.EInvoiceService.Proposal;
import org.opentenancy.accounting.EInvoiceService.Source;
import org.opentenancy.shared.api.ApiPaths;
import org.opentenancy.shared.api.FieldValidationException;
import org.opentenancy.shared.security.Permissions;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** Reading e-invoices into bill proposals (requirement 182). */
@RestController
@RequestMapping(ApiPaths.BASE)
@Tag(name = "Bills")
class EInvoiceController {

    /** Like documents (requirement 005). */
    private static final long MAX_SIZE_BYTES = 20L * 1024 * 1024;

    private final EInvoiceService service;

    EInvoiceController(EInvoiceService service) {
        this.service = service;
    }

    record EInvoiceSeller(String name, String vatId, String taxId, String street, String zip, String city,
            String country, @Schema(requiredMode = RequiredMode.REQUIRED) List<String> ibans, String email) {

        @Override
        public String toString() {
            return "EInvoiceSeller[redacted]";
        }
    }

    record EInvoiceLine(String name, BigDecimal quantity, String unit,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal netAmount, BigDecimal vatPercent,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Labour stated by the seller (§ 35a EStG)")
            boolean labour) {

        @Override
        public String toString() {
            return "EInvoiceLine[redacted]";
        }
    }

    record EInvoiceWarning(@Schema(requiredMode = RequiredMode.REQUIRED) Code code,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Missing mandatory content (§ 14 (4) UStG)")
            List<String> fields) {
    }

    record EInvoiceProposalResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "UNTDID 1001, e.g. 380 invoice, 381 credit note")
            String typeCode,
            @Schema(requiredMode = RequiredMode.REQUIRED) boolean creditNote,
            String invoiceNumber,
            LocalDate invoiceDate,
            LocalDate dueDate,
            LocalDate servicePeriodFrom,
            LocalDate servicePeriodTo,
            LocalDate deliveryDate,
            @Schema(requiredMode = RequiredMode.REQUIRED) EInvoiceSeller seller,
            String buyerName,
            String buyerReference,
            String orderReference,
            String deliveryAddress,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<EInvoiceLine> lines,
            BigDecimal taxBasis,
            BigDecimal vatTotal,
            BigDecimal grandTotal,
            BigDecimal duePayable,
            String paymentTerms,
            String currency,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<EInvoiceWarning> warnings,
            Long vendorContactId,
            String vendorName,
            Source vendorSource,
            Long propertyId,
            Source propertySource,
            Long buildingId,
            Long unitId,
            Long ticketId,
            @Schema(description = "T-000123") String ticketReference,
            Long costTypeId,
            Source costTypeSource,
            @Schema(description = "False: the contract or the vendor's last bill was not apportionable")
            Boolean apportionable,
            Long serviceContractId,
            @Schema(description = "Gross amount for the bill; empty for credit notes and other currencies")
            BigDecimal grossAmount,
            @Schema(description = "Labour cost incl. VAT when the invoice states labour lines (decision 520)")
            BigDecimal laborCost,
            @Schema(description = "A recorded bill of the vendor with the same invoice number") Long duplicateBillId) {

        static EInvoiceProposalResponse of(Proposal p) {
            EInvoice i = p.invoice();
            EInvoice.Party s = i.seller();
            EInvoice.Totals t = i.totals();
            String delivery = i.delivery() == null ? null : String.join(", ", Stream.of(
                    i.delivery().street(), join(i.delivery().zip(), i.delivery().city()))
                    .filter(v -> v != null && !v.isBlank()).toList());
            return new EInvoiceProposalResponse(i.typeCode(), i.creditNote(), i.number(), i.issueDate(), i.dueDate(),
                    i.periodFrom(), i.periodTo(), i.deliveryDate(),
                    new EInvoiceSeller(s.name(), s.vatId(), s.taxId(), s.street(), s.zip(), s.city(), s.country(),
                            s.ibans(), s.email()),
                    i.buyerName(), i.buyerReference(), i.orderReference(), delivery,
                    i.lines().stream().map(l -> new EInvoiceLine(l.name(), l.quantity(), l.unit(), l.netAmount(),
                            l.vatPercent(), l.labour())).toList(),
                    t.taxBasis(), t.vatTotal(), t.grandTotal(), t.duePayable(), i.paymentTerms(), i.currency(),
                    p.warnings().stream().map(w -> new EInvoiceWarning(w.code(), w.fields())).toList(),
                    p.vendorContactId(), p.vendorName(), p.vendorSource(), p.propertyId(), p.propertySource(),
                    p.buildingId(), p.unitId(), p.ticketId(),
                    p.ticketNumber() == null ? null : "T-%06d".formatted(p.ticketNumber()), p.costTypeId(),
                    p.costTypeSource(), p.apportionable(), p.serviceContractId(), p.grossAmount(), p.laborCost(),
                    p.duplicateBillId());
        }

        private static String join(String zip, String city) {
            return ((zip == null ? "" : zip) + " " + (city == null ? "" : city)).strip();
        }

        @Override
        public String toString() {
            return "EInvoiceProposalResponse[redacted]";
        }
    }

    @PostMapping(path = "/e-invoices/read", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize(Permissions.ACCOUNTING_WRITE)
    @Operation(operationId = "readEInvoice",
            summary = "Read an XRechnung or ZUGFeRD invoice into a bill proposal; nothing is stored",
            description = "Field error file/EInvoice when the file is no readable e-invoice.")
    EInvoiceProposalResponse read(@RequestPart("file") MultipartFile file) {
        if (file.isEmpty() || file.getSize() > MAX_SIZE_BYTES) {
            throw new FieldValidationException("file", "FileSize");
        }
        try {
            return EInvoiceProposalResponse.of(service.read(file.getBytes()));
        } catch (EInvoiceReader.NotReadableException _) {
            throw new FieldValidationException("file", "EInvoice");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @GetMapping("/documents/{id}/e-invoice")
    @PreAuthorize(Permissions.ACCOUNTING_WRITE)
    @Operation(operationId = "getDocumentEInvoice", summary = "The bill proposal for a stored e-invoice",
            description = "Field error file/EInvoice when the document is no readable e-invoice.")
    EInvoiceProposalResponse readDocument(@PathVariable long id) {
        try {
            return EInvoiceProposalResponse.of(service.readDocument(id));
        } catch (EInvoiceReader.NotReadableException _) {
            throw new FieldValidationException("file", "EInvoice");
        }
    }
}
