package org.opentenancy.accounting;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * Basic checks of a read e-invoice (requirement 182, decision 519): the mandatory content of § 14 (4) UStG and the
 * arithmetic. They give warnings; the bill can still be saved. Not a validation against the XRechnung schematron.
 */
final class EInvoiceChecks {

    /** A warning: its code and, for missing content, the fields. */
    record Warning(Code code, List<String> fields) {

        Warning {
            fields = fields == null ? List.of() : List.copyOf(fields);
        }

        static Warning of(Code code) {
            return new Warning(code, List.of());
        }
    }

    enum Code {
        /** Mandatory content of § 14 (4) UStG is missing. */
        MISSING_FIELDS,
        /** The line net amounts do not add up to the stated line total. */
        LINES_TOTAL,
        /** The stated VAT differs from rate × tax basis. */
        TAX_AMOUNT,
        /** Tax basis plus VAT differs from the stated gross amount. */
        GRAND_TOTAL,
        /** The due date lies in the past. */
        DUE_IN_PAST,
        /** Not in euro: the amount is not taken over. */
        CURRENCY,
        /** A credit note: it corrects an earlier bill and is not recorded as a new one. */
        CREDIT_NOTE
    }

    /** One cent per VAT rate may differ by rounding; one cent for sums. */
    private static final BigDecimal CENT = new BigDecimal("0.01");

    private EInvoiceChecks() {
    }

    static List<Warning> check(EInvoice invoice, LocalDate today) {
        List<Warning> warnings = new ArrayList<>();
        if (invoice.creditNote()) {
            warnings.add(Warning.of(Code.CREDIT_NOTE));
        }
        if (invoice.currency() != null && !"EUR".equalsIgnoreCase(invoice.currency())) {
            warnings.add(Warning.of(Code.CURRENCY));
        }
        List<String> missing = missing(invoice);
        if (!missing.isEmpty()) {
            warnings.add(new Warning(Code.MISSING_FIELDS, missing));
        }
        EInvoice.Totals totals = invoice.totals();
        if (differs(totals.calculatedLineTotal(), totals.lineTotal(), CENT) && !invoice.lines().isEmpty()) {
            warnings.add(Warning.of(Code.LINES_TOTAL));
        }
        long rates = invoice.lines().stream().map(EInvoice.Line::vatPercent).distinct().count();
        BigDecimal taxTolerance = CENT.multiply(BigDecimal.valueOf(Math.max(1, rates)));
        if (differs(totals.calculatedVat(), totals.vatTotal(), taxTolerance)) {
            warnings.add(Warning.of(Code.TAX_AMOUNT));
        }
        if (totals.taxBasis() != null && totals.grandTotal() != null
                && differs(totals.taxBasis().add(totals.vatTotal() == null ? BigDecimal.ZERO : totals.vatTotal()),
                        totals.grandTotal(), CENT)) {
            warnings.add(Warning.of(Code.GRAND_TOTAL));
        }
        if (invoice.dueDate() != null && invoice.dueDate().isBefore(today) && !invoice.creditNote()) {
            warnings.add(Warning.of(Code.DUE_IN_PAST));
        }
        return List.copyOf(warnings);
    }

    /**
     * Mandatory content of an invoice (§ 14 (4) UStG) that is empty. The delivery date is not required: many invoices
     * leave it out when it equals the invoice date (§ 31 (4) UStDV allows a reference).
     */
    static List<String> missing(EInvoice invoice) {
        List<String> missing = new ArrayList<>();
        EInvoice.Party seller = invoice.seller();
        if (seller.name() == null) {
            missing.add("sellerName");
        }
        if (seller.street() == null || seller.zip() == null || seller.city() == null) {
            missing.add("sellerAddress");
        }
        if (seller.vatId() == null && seller.taxId() == null) {
            missing.add("sellerTaxNumber");
        }
        if (invoice.buyerName() == null) {
            missing.add("buyerName");
        }
        if (invoice.number() == null) {
            missing.add("invoiceNumber");
        }
        if (invoice.issueDate() == null) {
            missing.add("issueDate");
        }
        if (invoice.lines().isEmpty() || invoice.lines().stream().anyMatch(l -> l.name() == null)) {
            missing.add("lines");
        }
        if (invoice.lines().stream().anyMatch(l -> l.vatPercent() == null)) {
            missing.add("vatRate");
        }
        if (invoice.totals().vatTotal() == null) {
            missing.add("vatTotal");
        }
        return missing;
    }

    private static boolean differs(BigDecimal calculated, BigDecimal stated, BigDecimal tolerance) {
        return calculated != null && stated != null && calculated.subtract(stated).abs().compareTo(tolerance) > 0;
    }
}
