package org.opentenancy.accounting;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Map;

/**
 * The posting rules of the DATEV export (requirement 024, decision 82): accrual basis with a debtor per lease and a
 * creditor per vendor, no VAT (decision 81). Each event of the period becomes one posting with debit account,
 * credit account, date, document field and text. Posting texts carry references only, no names (data
 * minimization); names are in the master data file.
 */
final class DatevPostings {

    private static final DateTimeFormatter MONTH = DateTimeFormatter.ofPattern("MM/yyyy");
    private static final DateTimeFormatter MONTH_KEY = DateTimeFormatter.ofPattern("yyyyMM");

    /** Kinds of accounts in the mapping (table {@code datev_account_mapping}). */
    enum MappingKind {
        RENT_COMPONENT,
        CHARGE_TYPE,
        COST_TYPE,
        BANK_ACCOUNT,
        CASH,
        CLEARING_UNASSIGNED,
        CLEARING_OWNER_PAYOUT,
        CLEARING_OTHER,
        DEPOSIT_LIABILITY
    }

    enum EventKind {
        CHARGE,
        DEPOSIT,
        LEASE_PAYMENT,
        UNASSIGNED_PAYMENT,
        BILL,
        BILL_PAYMENT,
        OWNER_PAYOUT,
        OTHER_PAYMENT
    }

    /** An account of a posting before its number is known. */
    sealed interface Account permits Mapped, Debtor, Creditor {
    }

    /** An account from the mapping; {@code key} is empty for kinds with one account. */
    record Mapped(MappingKind kind, String key) implements Account {

        static Mapped of(MappingKind kind) {
            return new Mapped(kind, "");
        }

        static Mapped bank(Long bankAccountId) {
            return bankAccountId == null ? of(MappingKind.CASH)
                    : new Mapped(MappingKind.BANK_ACCOUNT, bankAccountId.toString());
        }
    }

    /** The personal account of a lease. */
    record Debtor(long leaseId) implements Account {
    }

    /** The personal account of a vendor. */
    record Creditor(long vendorContactId) implements Account {
    }

    /** A posting: {@code amount} is positive; debit is the "Konto", credit the "Gegenkonto" (Soll). */
    record Posting(EventKind kind, BigDecimal amount, Account debit, Account credit, LocalDate date, String document,
            String text) {
    }

    record ChargeFact(long id, long leaseId, String reference, String type, String rentComponent, BigDecimal amount,
            LocalDate dueDate, LocalDate periodFrom) {
    }

    record PaymentFact(long id, Long bankAccountId, BigDecimal amount, LocalDate bookingDate, String bankReference,
            Long leaseId, String reference) {
    }

    record BillFact(long id, Long vendorContactId, long costTypeId, String costTypeName, BigDecimal amount,
            LocalDate invoiceDate, String invoiceNumber) {
    }

    /** An outgoing payment linked to a bill. */
    record BillPaymentFact(long paymentId, Long bankAccountId, BigDecimal amount, LocalDate bookingDate,
            Long vendorContactId, String invoiceNumber) {
    }

    private static final Map<String, String> COMPONENTS = Map.of(
            "BASE_RENT", "Nettokaltmiete",
            "UTILITY_PREPAYMENT", "BK-Vorauszahlung",
            "HEATING_PREPAYMENT", "HK-Vorauszahlung",
            "UTILITY_FLAT_RATE", "BK-Pauschale",
            "PARKING", "Stellplatz",
            "FURNITURE_SURCHARGE", "Möblierungszuschlag",
            "SUBLETTING_SURCHARGE", "Untervermietungszuschlag",
            "OTHER", "Sonstige Miete");
    private static final Map<String, String> CHARGE_TYPES = Map.of(
            "STATEMENT_BALANCE", "NK-Abrechnung",
            "DUNNING_FEE", "Mahngebühr",
            "OTHER", "Sonstige Forderung",
            "DEPOSIT", "Kaution");

    private DatevPostings() {
    }

    /** A charge: debtor to revenue (deposits to the liability account); corrections the other way round. */
    static Posting charge(ChargeFact c) {
        boolean deposit = "DEPOSIT".equals(c.type());
        Account revenue = deposit ? Mapped.of(MappingKind.DEPOSIT_LIABILITY)
                : "RENT".equals(c.type()) ? new Mapped(MappingKind.RENT_COMPONENT, c.rentComponent())
                : new Mapped(MappingKind.CHARGE_TYPE, c.type());
        Account debtor = new Debtor(c.leaseId());
        boolean credit = c.amount().signum() < 0;
        String label = "RENT".equals(c.type()) ? COMPONENTS.getOrDefault(c.rentComponent(), c.rentComponent())
                : CHARGE_TYPES.getOrDefault(c.type(), c.type());
        return new Posting(deposit ? EventKind.DEPOSIT : EventKind.CHARGE, c.amount().abs(),
                credit ? revenue : debtor, credit ? debtor : revenue, c.dueDate(),
                document(c.reference() + "-" + MONTH_KEY.format(c.periodFrom())),
                text(label + " " + MONTH.format(c.periodFrom()) + " " + c.reference()));
    }

    /** An incoming payment assigned to a lease (allocated or credit): bank to debtor. */
    static Posting leasePayment(PaymentFact p) {
        return new Posting(EventKind.LEASE_PAYMENT, p.amount(), Mapped.bank(p.bankAccountId()),
                new Debtor(p.leaseId()), p.bookingDate(), paymentDocument(p), text("Zahlung " + p.reference()));
    }

    /** An incoming payment without lease: bank to the clearing account. */
    static Posting unassignedPayment(PaymentFact p) {
        return new Posting(EventKind.UNASSIGNED_PAYMENT, p.amount(), Mapped.bank(p.bankAccountId()),
                Mapped.of(MappingKind.CLEARING_UNASSIGNED), p.bookingDate(), paymentDocument(p),
                "Zahlungseingang ohne Mietvertrag");
    }

    /** A bill: expense account of the cost type to the vendor's creditor (clearing account without vendor). */
    static Posting bill(BillFact b) {
        return new Posting(EventKind.BILL, b.amount(), new Mapped(MappingKind.COST_TYPE, Long.toString(b.costTypeId())),
                vendor(b.vendorContactId()), b.invoiceDate(), document(b.invoiceNumber()),
                text(b.costTypeName() + (b.invoiceNumber() == null ? "" : " " + b.invoiceNumber())));
    }

    /** An outgoing payment of a bill: creditor to bank. */
    static Posting billPayment(BillPaymentFact p) {
        return new Posting(EventKind.BILL_PAYMENT, p.amount(), vendor(p.vendorContactId()),
                Mapped.bank(p.bankAccountId()), p.bookingDate(), document(p.invoiceNumber()),
                text("Zahlung Rechnung" + (p.invoiceNumber() == null ? "" : " " + p.invoiceNumber())));
    }

    /** A payout to an owner (requirement 023): owner clearing account to bank. */
    static Posting ownerPayout(PaymentFact p) {
        return new Posting(EventKind.OWNER_PAYOUT, p.amount(), Mapped.of(MappingKind.CLEARING_OWNER_PAYOUT),
                Mapped.bank(p.bankAccountId()), p.bookingDate(), paymentDocument(p), "Auszahlung an Eigentümer");
    }

    /** Any other outgoing payment: clearing account to bank. */
    static Posting otherPayment(PaymentFact p) {
        return new Posting(EventKind.OTHER_PAYMENT, p.amount(), Mapped.of(MappingKind.CLEARING_OTHER),
                Mapped.bank(p.bankAccountId()), p.bookingDate(), paymentDocument(p), "Zahlungsausgang ohne Zuordnung");
    }

    private static Account vendor(Long vendorContactId) {
        return vendorContactId == null ? Mapped.of(MappingKind.CLEARING_OTHER) : new Creditor(vendorContactId);
    }

    private static String paymentDocument(PaymentFact p) {
        String reference = document(p.bankReference());
        return reference.isEmpty() ? "Z" + p.id() : reference;
    }

    /** "Belegfeld 1": letters, digits and {@code $&%*+-/} only, at most 36 characters. */
    static String document(String value) {
        if (value == null) {
            return "";
        }
        String cleaned = value.replaceAll("[^a-zA-Z0-9$&%*+\\-/]", "");
        return cleaned.length() > 36 ? cleaned.substring(0, 36) : cleaned;
    }

    /** "Buchungstext": at most 60 characters. */
    static String text(String value) {
        String trimmed = value.strip();
        return trimmed.length() > 60 ? trimmed.substring(0, 60) : trimmed;
    }
}
