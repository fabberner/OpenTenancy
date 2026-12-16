package org.opentenancy.accounting;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import org.junit.jupiter.api.Test;

/** CAMT.053 and CSV bank statements with anonymized sample files (requirement 008). */
class StatementParserTest {

    @Test
    void readsBookedCamt053EntriesWithCounterpartyPurposeAndReference() throws IOException {
        Camt053Parser.Statement statement = Camt053Parser.parse(resource("camt053-v2.xml"));

        assertThat(statement.accountIban()).isEqualTo("DE02120300000000202051");
        List<StatementTransaction> transactions = statement.transactions();
        // The pending entry (PDNG) is skipped; the batch with two transactions gives two payments.
        assertThat(transactions).hasSize(4);
        assertThat(transactions.getFirst()).isEqualTo(new StatementTransaction(LocalDate.of(2026, 11, 3),
                LocalDate.of(2026, 11, 3), new BigDecimal("1155.00"), PaymentDirection.IN, "Jonas Schulz",
                "DE89370400440532013000", "Miete November M-000001", "REF-0001"));
        assertThat(transactions.get(1)).satisfies(t -> {
            assertThat(t.direction()).isEqualTo(PaymentDirection.OUT);
            assertThat(t.counterpartyName()).isEqualTo("Hausmeisterservice Schmidt GmbH");
            assertThat(t.counterpartyIban()).isEqualTo("DE75512108001245126199");
        });
        assertThat(transactions.subList(2, 4)).extracting(StatementTransaction::amount,
                StatementTransaction::bankReference).containsExactly(
                        tuple(new BigDecimal("840.00"), "REF-0004/1"),
                        tuple(new BigDecimal("610.00"), "REF-0004/2"));
    }

    @Test
    void readsNewerVersionsWithStatusCodeDateTimeAndPartyElements() throws IOException {
        StatementTransaction transaction = Camt053Parser.parse(resource("camt053-v8.xml")).transactions()
                .getFirst();

        assertThat(transaction.bookingDate()).isEqualTo(LocalDate.of(2026, 11, 4));
        assertThat(transaction.counterpartyName()).isEqualTo("NEUMANN LENA");
        assertThat(transaction.purpose()).isEqualTo("Miete 11/2026");
        assertThat(transaction.bankReference()).isEqualTo("V8-0001");
    }

    @Test
    void readsZipArchivesOfStatements() throws IOException {
        ByteArrayOutputStream zip = new ByteArrayOutputStream();
        try (ZipOutputStream out = new ZipOutputStream(zip)) {
            out.putNextEntry(new ZipEntry("2026-11-04.xml"));
            out.write(resource("camt053-v2.xml"));
            out.putNextEntry(new ZipEntry("2026-11-05.xml"));
            out.write(resource("camt053-v8.xml"));
            out.putNextEntry(new ZipEntry("readme.txt"));
            out.write("ignored".getBytes(StandardCharsets.US_ASCII));
        }

        assertThat(Camt053Parser.parse(zip.toByteArray()).transactions()).hasSize(5);
    }

    @Test
    void rejectsOtherFilesAndExternalEntities() {
        assertThatThrownBy(() -> Camt053Parser.parse("no xml".getBytes(StandardCharsets.US_ASCII)))
                .isInstanceOf(IllegalArgumentException.class);
        String xxe = """
                <?xml version="1.0"?>
                <!DOCTYPE d [<!ENTITY x SYSTEM "file:///etc/passwd">]>
                <Document><Ntry><Amt>&x;</Amt></Ntry></Document>
                """;
        assertThatThrownBy(() -> Camt053Parser.parse(xxe.getBytes(StandardCharsets.US_ASCII)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void readsSemicolonCsvInIso88591WithGermanNumbersAndQuotedFields() {
        // Typical savings bank export: semicolons, quoted fields, German dates and amounts, ISO-8859-1.
        String csv = """
                "Auftragskonto";"Buchungstag";"Valutadatum";"Beguenstigter/Zahlungspflichtiger";"Kontonummer/IBAN";"Verwendungszweck";"Betrag"
                "DE02120300000000202051";"03.11.26";"03.11.26";"Schulz, Jonas";"DE89 3704 0044 0532 0130 00";"Miete; November M-000001";"1.155,00"
                "DE02120300000000202051";"04.11.26";"04.11.26";"Hausmeisterservice Schmidt GmbH";"DE75512108001245126199";"Rechnung ""4711""\";"-89,90"

                "DE02120300000000202051";"05.11.26";"";"Müller";"";"Kaution
                zweite Zeile";"500"
                """;
        CsvMapping mapping = new CsvMapping(";", "ISO-8859-1", "dd.MM.yy", ",", "Buchungstag", "Valutadatum",
                "Betrag", "Beguenstigter/Zahlungspflichtiger", "Kontonummer/IBAN", "Verwendungszweck", null);

        List<StatementTransaction> transactions = CsvStatementParser.parse(
                csv.getBytes(Charset.forName("ISO-8859-1")), mapping);

        assertThat(transactions).containsExactly(
                new StatementTransaction(LocalDate.of(2026, 11, 3), LocalDate.of(2026, 11, 3),
                        new BigDecimal("1155.00"), PaymentDirection.IN, "Schulz, Jonas", "DE89370400440532013000",
                        "Miete; November M-000001", null),
                new StatementTransaction(LocalDate.of(2026, 11, 4), LocalDate.of(2026, 11, 4),
                        new BigDecimal("89.90"), PaymentDirection.OUT, "Hausmeisterservice Schmidt GmbH",
                        "DE75512108001245126199", "Rechnung \"4711\"", null),
                new StatementTransaction(LocalDate.of(2026, 11, 5), null, new BigDecimal("500"),
                        PaymentDirection.IN, "Müller", null, "Kaution\nzweite Zeile", null));
    }

    @Test
    void readsCommaCsvWithEnglishNumbersAndReferences() {
        String csv = "Date,Amount,Name,Reference\n2026-11-03,\"1,155.00\",Jonas Schulz,TX-1\n";
        CsvMapping mapping = new CsvMapping(",", "UTF-8", "yyyy-MM-dd", ".", "Date", null, "Amount", "Name", null,
                null, "Reference");

        assertThat(CsvStatementParser.parse(csv.getBytes(StandardCharsets.UTF_8), mapping)).singleElement()
                .satisfies(t -> {
                    assertThat(t.amount()).isEqualByComparingTo("1155.00");
                    assertThat(t.bankReference()).isEqualTo("TX-1");
                });
        CsvMapping wrong = new CsvMapping(",", "UTF-8", "yyyy-MM-dd", ".", "Booking date", null, "Amount", null,
                null, null, null);
        assertThatThrownBy(() -> CsvStatementParser.parse(csv.getBytes(StandardCharsets.UTF_8), wrong))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void previewReadsTheFirstFiveRowsOfASavingsBankExportWithUmlauts() {
        // Requirement 214, L19: seven transactions, the preview shows the first five; ISO-8859-1 umlauts.
        StringBuilder csv = new StringBuilder(
                "\"Buchungstag\";\"Valutadatum\";\"Beguenstigter/Zahlungspflichtiger\";"
                + "\"Kontonummer/IBAN\";\"Verwendungszweck\";\"Betrag\"\n");
        for (int day = 1; day <= 7; day++) {
            csv.append("\"0%d.11.26\";\"0%d.11.26\";\"Jürgen Weiß\";\"\";\"Miete %d\";\"-1.000,0%d\"\n"
                    .formatted(day, day, day, day));
        }

        CsvStatementParser.CsvPreview preview = CsvStatementParser.preview(
                csv.toString().getBytes(StandardCharsets.ISO_8859_1), savingsBank(), 5);

        assertThat(preview.error()).isNull();
        assertThat(preview.missingColumns()).isEmpty();
        assertThat(preview.columns()).containsExactly("Buchungstag", "Valutadatum",
                "Beguenstigter/Zahlungspflichtiger", "Kontonummer/IBAN", "Verwendungszweck", "Betrag");
        assertThat(preview.rows()).hasSize(5).first().satisfies(row -> {
            assertThat(row.line()).isEqualTo(2);
            assertThat(row.bookingDate()).isEqualTo(LocalDate.of(2026, 11, 1));
            assertThat(row.amount()).isEqualByComparingTo("1000.01");
            assertThat(row.direction()).isEqualTo(PaymentDirection.OUT);
            assertThat(row.counterpartyName()).isEqualTo("Jürgen Weiß");
            assertThat(row.error()).isNull();
        });
        assertThat(preview.rows().getLast().purpose()).isEqualTo("Miete 5");
    }

    @Test
    void previewNamesColumnsNotFoundAndInvalidValuesPerRow() {
        String csv = """
                Buchungstag;Betrag;Name
                03.11.26;950,00;Jonas Schulz
                2026-11-04;12,00;Falsches Datum
                05.11.26;zwölf;Falscher Betrag
                """;
        CsvMapping mapping = new CsvMapping(";", "UTF-8", "dd.MM.yy", ",", "Buchungstag", null, "Betrag",
                "Name", "IBAN", null, null);

        CsvStatementParser.CsvPreview preview = CsvStatementParser.preview(csv.getBytes(StandardCharsets.UTF_8),
                mapping, 5);

        assertThat(preview.missingColumns()).containsExactly("IBAN");
        assertThat(preview.rows()).extracting(CsvStatementParser.PreviewRow::line,
                CsvStatementParser.PreviewRow::counterpartyName, CsvStatementParser.PreviewRow::error)
                .containsExactly(tuple(2, "Jonas Schulz", null), tuple(3, "Falsches Datum", "InvalidDate"),
                        tuple(4, "Falscher Betrag", "InvalidAmount"));

        // A required column not found: no rows, but the names found to copy the right one.
        CsvMapping wrong = new CsvMapping(";", "UTF-8", "dd.MM.yy", ",", "Buchungsdatum", null, "Betrag", null,
                null, null, null);
        CsvStatementParser.CsvPreview missing = CsvStatementParser.preview(csv.getBytes(StandardCharsets.UTF_8),
                wrong, 5);
        assertThat(missing.missingColumns()).containsExactly("Buchungsdatum");
        assertThat(missing.columns()).containsExactly("Buchungstag", "Betrag", "Name");
        assertThat(missing.rows()).isEmpty();
    }

    @Test
    void previewReportsAWrongEncodingAndAnEmptyFile() {
        byte[] latin1 = "Buchungstag;Betrag;Name\n03.11.26;1,00;Müller\n".getBytes(StandardCharsets.ISO_8859_1);
        CsvMapping utf8 = new CsvMapping(";", "UTF-8", "dd.MM.yy", ",", "Buchungstag", null, "Betrag", "Name",
                null, null, null);

        assertThat(CsvStatementParser.preview(latin1, utf8, 5).error()).isEqualTo("Encoding");
        assertThat(CsvStatementParser.preview(new byte[0], utf8, 5).error()).isEqualTo("Empty");
    }

    private static CsvMapping savingsBank() {
        return new CsvMapping(";", "ISO-8859-1", "dd.MM.yy", ",", "Buchungstag", "Valutadatum", "Betrag",
                "Beguenstigter/Zahlungspflichtiger", "Kontonummer/IBAN", "Verwendungszweck", null);
    }

    private static byte[] resource(String name) throws IOException {
        try (InputStream in = StatementParserTest.class.getResourceAsStream("/statements/" + name)) {
            return in.readAllBytes();
        }
    }
}
