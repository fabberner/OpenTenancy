package org.opentenancy.accounting;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

/**
 * An e-invoice as read (requirement 182, decision 516): the values of the XRechnung or ZUGFeRD invoice that a bill
 * needs, the lines and the totals as stated by the seller. Names and addresses can be personal data.
 */
record EInvoice(
        String typeCode,
        String number,
        LocalDate issueDate,
        LocalDate dueDate,
        LocalDate periodFrom,
        LocalDate periodTo,
        LocalDate deliveryDate,
        Party seller,
        String buyerName,
        String buyerReference,
        String orderReference,
        Address delivery,
        List<Line> lines,
        Totals totals,
        String paymentTerms,
        String currency) {

    /** Type codes of credit notes (UNTDID 1001): credit note, self-billed, factored and forwarder's credit note. */
    private static final Set<String> CREDIT_NOTES = Set.of("381", "261", "396", "532");

    EInvoice {
        lines = lines == null ? List.of() : List.copyOf(lines);
    }

    boolean creditNote() {
        return CREDIT_NOTES.contains(typeCode);
    }

    /** The seller with the values that identify it as vendor. */
    record Party(String name, String vatId, String taxId, String street, String zip, String city, String country,
            List<String> ibans, String email) {

        Party {
            ibans = ibans == null ? List.of() : List.copyOf(ibans);
        }

        @Override
        public String toString() {
            return "Party[redacted]";
        }
    }

    /** A postal address, e.g. where the service was rendered. */
    record Address(String street, String zip, String city) {

        @Override
        public String toString() {
            return "Address[redacted]";
        }
    }

    /** An invoice line: its net amount and VAT rate; labour lines count for § 35a EStG (decision 520). */
    record Line(String name, BigDecimal quantity, String unit, BigDecimal netAmount, BigDecimal vatPercent,
            boolean labour) {

        @Override
        public String toString() {
            return "Line[redacted]";
        }
    }

    /**
     * The totals as stated in the invoice and as calculated from its lines, allowances and charges.
     *
     * @param lineTotal stated sum of the line net amounts
     * @param taxBasis stated net amount the VAT is calculated on
     * @param vatTotal stated VAT
     * @param grandTotal stated gross amount
     * @param duePayable stated amount due (gross less prepaid)
     * @param calculatedLineTotal sum of the line net amounts
     * @param calculatedVat VAT calculated per rate from the tax basis
     */
    record Totals(BigDecimal lineTotal, BigDecimal taxBasis, BigDecimal vatTotal, BigDecimal grandTotal,
            BigDecimal duePayable, BigDecimal calculatedLineTotal, BigDecimal calculatedVat) {
    }

    @Override
    public String toString() {
        return "EInvoice[type=" + typeCode + ", redacted]";
    }
}
