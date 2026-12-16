package org.opentenancy.accounting;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import org.opentenancy.accounting.DatevPostings.BillFact;
import org.opentenancy.accounting.DatevPostings.BillPaymentFact;
import org.opentenancy.accounting.DatevPostings.ChargeFact;
import org.opentenancy.accounting.DatevPostings.Creditor;
import org.opentenancy.accounting.DatevPostings.Debtor;
import org.opentenancy.accounting.DatevPostings.EventKind;
import org.opentenancy.accounting.DatevPostings.Mapped;
import org.opentenancy.accounting.DatevPostings.MappingKind;
import org.opentenancy.accounting.DatevPostings.PaymentFact;
import org.opentenancy.accounting.DatevPostings.Posting;
import org.opentenancy.accounting.DatevWriter.Booking;
import org.opentenancy.accounting.DatevWriter.Client;
import org.opentenancy.accounting.DatevWriter.Contact;
import org.junit.jupiter.api.Test;

/** Posting rules and file format of the DATEV export (requirement 024, reference example of {@code phase-5.md}). */
class DatevTest {

    private static final LocalDate MARCH = LocalDate.of(2027, 3, 1);

    @Test
    void chargesGoFromTheDebtorToTheRevenueAccount() {
        Posting rent = DatevPostings.charge(new ChargeFact(1, 3, "M-000003", "RENT", "BASE_RENT", money("800.00"),
                LocalDate.of(2027, 3, 3), MARCH));

        assertThat(rent.debit()).isEqualTo(new Debtor(3));
        assertThat(rent.credit()).isEqualTo(new Mapped(MappingKind.RENT_COMPONENT, "BASE_RENT"));
        assertThat(rent.amount()).isEqualByComparingTo("800.00");
        assertThat(rent.date()).isEqualTo(LocalDate.of(2027, 3, 3));
        assertThat(rent.document()).isEqualTo("M-000003-202703");
        assertThat(rent.text()).isEqualTo("Nettokaltmiete 03/2027 M-000003");
    }

    @Test
    void correctionsAndDepositsAndOtherCharges() {
        Posting correction = DatevPostings.charge(new ChargeFact(2, 3, "M-000003", "RENT", "UTILITY_PREPAYMENT",
                money("-20.00"), LocalDate.of(2027, 3, 3), MARCH));
        Posting deposit = DatevPostings.charge(new ChargeFact(3, 3, "M-000003", "DEPOSIT", null, money("2400.00"),
                LocalDate.of(2027, 3, 3), MARCH));
        Posting fee = DatevPostings.charge(new ChargeFact(4, 3, "M-000003", "DUNNING_FEE", null, money("5.00"),
                LocalDate.of(2027, 3, 20), MARCH));

        assertThat(correction.debit()).isEqualTo(new Mapped(MappingKind.RENT_COMPONENT, "UTILITY_PREPAYMENT"));
        assertThat(correction.credit()).isEqualTo(new Debtor(3));
        assertThat(correction.amount()).isEqualByComparingTo("20.00");
        assertThat(deposit.kind()).isEqualTo(EventKind.DEPOSIT);
        assertThat(deposit.credit()).isEqualTo(Mapped.of(MappingKind.DEPOSIT_LIABILITY));
        assertThat(fee.credit()).isEqualTo(new Mapped(MappingKind.CHARGE_TYPE, "DUNNING_FEE"));
        assertThat(fee.text()).isEqualTo("Mahngebühr 03/2027 M-000003");
    }

    @Test
    void paymentsBillsAndPayouts() {
        Posting received = DatevPostings.leasePayment(new PaymentFact(10, 1L, money("1000.00"),
                LocalDate.of(2027, 3, 4), "DEMO-IN-1", 3L, "M-000003"));
        Posting cash = DatevPostings.leasePayment(new PaymentFact(11, null, money("50.00"),
                LocalDate.of(2027, 3, 5), null, 3L, "M-000003"));
        Posting unknown = DatevPostings.unassignedPayment(new PaymentFact(12, 1L, money("70.00"),
                LocalDate.of(2027, 3, 6), "X Y Z", null, null));
        Posting bill = DatevPostings.bill(new BillFact(20, 12L, 7, "Hauswart", money("238.00"),
                LocalDate.of(2027, 3, 31), "R-2027/031 a"));
        Posting withoutVendor = DatevPostings.bill(new BillFact(21, null, 7, "Hauswart", money("10.00"),
                LocalDate.of(2027, 3, 31), null));
        Posting paid = DatevPostings.billPayment(new BillPaymentFact(30, 1L, money("238.00"),
                LocalDate.of(2027, 4, 2), 12L, "R-2027/031"));
        Posting payout = DatevPostings.ownerPayout(new PaymentFact(31, 1L, money("1500.00"),
                LocalDate.of(2027, 3, 31), null, null, null));
        Posting other = DatevPostings.otherPayment(new PaymentFact(32, 1L, money("9.90"),
                LocalDate.of(2027, 3, 31), "FEE-1", null, null));

        assertThat(received.debit()).isEqualTo(new Mapped(MappingKind.BANK_ACCOUNT, "1"));
        assertThat(received.credit()).isEqualTo(new Debtor(3));
        assertThat(received.document()).isEqualTo("DEMO-IN-1");
        assertThat(cash.debit()).isEqualTo(Mapped.of(MappingKind.CASH));
        assertThat(cash.document()).isEqualTo("Z11");
        assertThat(unknown.credit()).isEqualTo(Mapped.of(MappingKind.CLEARING_UNASSIGNED));
        assertThat(unknown.document()).isEqualTo("XYZ");
        assertThat(bill.debit()).isEqualTo(new Mapped(MappingKind.COST_TYPE, "7"));
        assertThat(bill.credit()).isEqualTo(new Creditor(12));
        assertThat(bill.document()).isEqualTo("R-2027/031a");
        assertThat(withoutVendor.credit()).isEqualTo(Mapped.of(MappingKind.CLEARING_OTHER));
        assertThat(paid.debit()).isEqualTo(new Creditor(12));
        assertThat(paid.credit()).isEqualTo(new Mapped(MappingKind.BANK_ACCOUNT, "1"));
        assertThat(payout.debit()).isEqualTo(Mapped.of(MappingKind.CLEARING_OWNER_PAYOUT));
        assertThat(other.debit()).isEqualTo(Mapped.of(MappingKind.CLEARING_OTHER));
        assertThat(DatevPostings.document("x".repeat(40))).hasSize(36);
        assertThat(DatevPostings.text("y".repeat(70))).hasSize(60);
    }

    @Test
    void theBookingFileMatchesTheReferenceFile() throws IOException {
        Client client = new Client(1001, 4711, "SKR04", 4, LocalDate.of(2027, 1, 1));
        byte[] file = DatevWriter.bookings(client, MARCH, LocalDate.of(2027, 3, 31), "Miete 03/2027",
                LocalDateTime.of(2027, 4, 5, 10, 30, 0, 123_000_000), List.of(
                        new Booking(money("800.00"), 10003, 4105, LocalDate.of(2027, 3, 3), "M-000003-202703",
                                "Nettokaltmiete 03/2027 M-000003"),
                        new Booking(money("1000"), 1800, 10003, LocalDate.of(2027, 3, 4), "DEMO-IN-1",
                                "Zahlung M-000003 – „Müller“")));

        try (InputStream reference = getClass().getResourceAsStream("/datev/EXTF_Buchungsstapel.csv")) {
            assertThat(file).isEqualTo(reference.readAllBytes());
        }
        assertThat(DatevWriter.bookingColumnCount()).isEqualTo(125);
    }

    @Test
    void textsThatStartLikeAFormulaAreNeutralized() {
        Client client = new Client(1001, 4711, "SKR04", 4, LocalDate.of(2027, 1, 1));
        byte[] file = DatevWriter.bookings(client, MARCH, LocalDate.of(2027, 3, 31), "Miete 03/2027",
                LocalDateTime.of(2027, 4, 5, 10, 30), List.of(
                        new Booking(money("10"), 1800, 10003, LocalDate.of(2027, 3, 4), "DEMO-IN-2",
                                "=HYPERLINK(\"http://example.org\")"),
                        new Booking(money("10"), 1800, 10003, LocalDate.of(2027, 3, 4), "DEMO-IN-3", "-Miete")));

        String content = new String(file, DatevWriter.ENCODING);
        // Requirement 089: a leading apostrophe, so a spreadsheet shows the text instead of evaluating it.
        assertThat(content).contains("\"'=HYPERLINK(\"\"http://example.org\"\")\"").contains("\"'-Miete\"")
                .doesNotContain(";\"=HYPERLINK");
    }

    @Test
    void theMasterDataFileHasEveryColumnAndTheAddresseeType() {
        Client client = new Client(1001, 4711, "SKR03", 5, LocalDate.of(2027, 1, 1));
        byte[] file = DatevWriter.contacts(client, LocalDateTime.of(2027, 4, 5, 10, 30), List.of(
                new Contact(10003, Contact.Kind.UNSPECIFIED, null, null, null, "Schulz, Anna / Schulz, Jonas",
                        "M-000003", "Lindenstraße 12", "10969", "Berlin", null),
                new Contact(70012, Contact.Kind.COMPANY, "Hausmeisterservice Schmidt GmbH", null, null, null, null,
                        null, null, null, null)));

        String[] lines = new String(file, DatevWriter.ENCODING).split("\r\n");
        assertThat(lines[0]).startsWith("\"EXTF\";700;16;\"Debitoren/Kreditoren\";5;20270405103000000;")
                .endsWith(";\"03\";;;;");
        assertThat(lines[1].split(";", -1)).hasSize(254).startsWith("\"Konto\"", "\"Name (Adressatentyp Unternehmen)\"");
        String[] debtor = lines[2].split(";", -1);
        assertThat(debtor).hasSize(254);
        assertThat(debtor[0]).isEqualTo("10003");
        assertThat(debtor[5]).isEqualTo("\"Schulz, Anna / Schulz, Jonas\"");
        assertThat(debtor[6]).isEqualTo("\"0\"");
        assertThat(debtor[7]).isEqualTo("\"M-000003\"");
        assertThat(debtor[15]).isEqualTo("\"Lindenstraße 12\"");
        assertThat(debtor[19]).isEqualTo("\"DE\"");
        assertThat(lines[3]).startsWith("70012;\"Hausmeisterservice Schmidt GmbH\";;;;;\"2\";");
        assertThat(DatevWriter.contactColumnCount()).isEqualTo(254);
    }

    private static BigDecimal money(String value) {
        return new BigDecimal(value);
    }
}
