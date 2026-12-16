package org.opentenancy.accounting;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import javax.xml.XMLConstants;
import javax.xml.transform.stream.StreamSource;
import javax.xml.validation.SchemaFactory;

import org.opentenancy.accounting.Pain008Writer.Collection;
import org.opentenancy.accounting.Pain008Writer.Creditor;
import org.junit.jupiter.api.Test;

/** The direct debit file (requirement 181, ADR-055), validated against the EPC schema. */
class Pain008WriterTest {

    private static final Creditor CREDITOR = new Creditor("Hausverwaltung Müller & Söhne", "DE02120300000000202051",
            null, "DE98ZZZ09999999999");

    @Test
    void writesAValidFileWithOneBlockPerSequenceTypeAndTheHandCalculatedSums() throws Exception {
        // Hand-calculated: Schulz 820.00 + 95.00 + 60.00 + 180.00 = 1,155.00 (recurrent);
        // Klein 690.00 + 140.00 = 830.00 (first collection after a new mandate); total 1,985.00.
        List<Collection> collections = List.of(
                new Collection("DD-1-1", new BigDecimal("1155.00"), "M-000001-01", LocalDate.of(2026, 3, 2),
                        "Jonas Schulz", "DE02100100100006820101", null, "RCUR", "Miete 01/2027 M-000001"),
                new Collection("DD-1-2", new BigDecimal("830.00"), "M-000002-01", LocalDate.of(2026, 12, 1),
                        "Jürgen Klein", "DE02500105170137075030", "INGDDEFFXXX", "FRST", "Miete 01/2027 M-000002"));
        byte[] file = Pain008Writer.write("OT-20261228-1", LocalDateTime.of(2026, 12, 28, 10, 15, 30), CREDITOR,
                LocalDate.of(2027, 1, 4), collections);

        var schema = SchemaFactory.newInstance(XMLConstants.W3C_XML_SCHEMA_NS_URI)
                .newSchema(new StreamSource(new java.io.StringReader(isoSchema())));
        assertThatCode(() -> schema.newValidator().validate(new StreamSource(new ByteArrayInputStream(file))))
                .doesNotThrowAnyException();
        String xml = new String(file, StandardCharsets.UTF_8);
        assertThat(xml).contains("<NbOfTxs>2</NbOfTxs><CtrlSum>1985.00</CtrlSum>")
                .contains("<SvcLvl><Cd>SEPA</Cd></SvcLvl><LclInstrm><Cd>CORE</Cd></LclInstrm>")
                .contains("<SeqTp>RCUR</SeqTp>").contains("<SeqTp>FRST</SeqTp>")
                .contains("<CtrlSum>1155.00</CtrlSum>").contains("<CtrlSum>830.00</CtrlSum>")
                .contains("<Nm>Hausverwaltung Mueller + Soehne</Nm>").contains("<Nm>Juergen Klein</Nm>")
                .contains("<ReqdColltnDt>2027-01-04</ReqdColltnDt>")
                .contains("<Othr><Id>NOTPROVIDED</Id></Othr>").contains("<BICFI>INGDDEFFXXX</BICFI>");
    }

    /**
     * The EPC schema with the service level restored to the ISO 20022 definition: this copy turned the ISO choice of
     * code or proprietary text into a sequence with a mandatory proprietary text (a bank variant).
     */
    private static String isoSchema() throws java.io.IOException {
        try (var in = Pain008WriterTest.class.getResourceAsStream("/sepa/pain.008.001.08.xsd")) {
            String xsd = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            return java.util.regex.Pattern.compile(
                    "(<xs:complexType name=\"ServiceLevel8Choice[^\"]*\">.*?)<xs:sequence>(.*?)</xs:sequence>",
                    java.util.regex.Pattern.DOTALL).matcher(xsd).replaceAll("$1<xs:choice>$2</xs:choice>");
        }
    }

    @Test
    void checksTheCreditorIdentifierAndTheBankWorkingDays() {
        assertThat(CreditorId.normalize("de98 zzz0 9999 9999 99")).isEqualTo("DE98ZZZ09999999999");
        assertThat(CreditorId.normalize("DE97ZZZ09999999999")).isNull();
        assertThat(TargetCalendar.easter(2027)).isEqualTo(LocalDate.of(2027, 3, 28));
        assertThat(TargetCalendar.workingDay(LocalDate.of(2027, 3, 26))).isFalse();
        assertThat(TargetCalendar.workingDay(LocalDate.of(2027, 1, 1))).isFalse();
        // Two working days after Thursday 24 Dec 2026: 25/26 Dec and the weekend are skipped.
        assertThat(TargetCalendar.addWorkingDays(LocalDate.of(2026, 12, 24), 2)).isEqualTo(LocalDate.of(2026, 12, 29));
        assertThat(Pain008Writer.sepa("Straße 5 – 3. OG € @", 140)).isEqualTo("Strasse 5 3. OG");
    }
}
