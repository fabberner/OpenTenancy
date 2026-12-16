package org.opentenancy.accounting;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;

import org.opentenancy.accounting.EInvoiceChecks.Code;
import org.opentenancy.accounting.EInvoiceChecks.Warning;
import org.opentenancy.documents.EInvoiceFiles;
import org.junit.jupiter.api.Test;

/**
 * Reading and checking e-invoices (requirement 182). The files are the official test invoices of the KoSIT
 * XRechnung test suite (Apache-2.0) and of the Mustang project (Apache-2.0), see {@code einvoice/README.md}.
 */
class EInvoiceReaderTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 7);

    /**
     * XRechnung 01.01a, hand-calculated: lines 288.79 + 26.07 = 314.86 net, all at 7 %; VAT 314.86 × 0.07 = 22.0402
     * → 22.04; gross 314.86 + 22.04 = 336.90.
     */
    @Test
    void readsXRechnungInUblAndCiiWithTheSameTotals() {
        for (String file : List.of("xrechnung-01.01a-INVOICE_ubl.xml", "xrechnung-01.01a-INVOICE_uncefact.xml")) {
            EInvoice invoice = EInvoiceReader.read(resource(file));

            assertThat(invoice.typeCode()).isEqualTo("380");
            assertThat(invoice.creditNote()).isFalse();
            assertThat(invoice.number()).isEqualTo("123456XX");
            assertThat(invoice.issueDate()).isEqualTo(LocalDate.of(2016, 4, 4));
            assertThat(invoice.buyerReference()).isEqualTo("04011000-12345-03");
            assertThat(invoice.seller().vatId()).isEqualTo("DE 123456789");
            assertThat(invoice.seller().ibans()).containsExactly("DE79000000001234567890");
            assertThat(invoice.paymentTerms()).isEqualTo("Zahlbar sofort ohne Abzug.");
            assertThat(invoice.lines()).extracting(EInvoice.Line::netAmount)
                    .containsExactly(new BigDecimal("288.79"), new BigDecimal("26.07"));
            assertThat(invoice.lines()).extracting(EInvoice.Line::vatPercent)
                    .containsOnly(new BigDecimal("7"));
            EInvoice.Totals totals = invoice.totals();
            assertThat(totals.lineTotal()).isEqualByComparingTo("314.86");
            assertThat(totals.calculatedLineTotal()).isEqualByComparingTo("314.86");
            assertThat(totals.taxBasis()).isEqualByComparingTo("314.86");
            assertThat(totals.vatTotal()).isEqualByComparingTo("22.04");
            assertThat(totals.calculatedVat()).isEqualByComparingTo("22.04");
            assertThat(totals.grandTotal()).isEqualByComparingTo("336.90");
            assertThat(totals.duePayable()).isEqualByComparingTo("336.90");
            assertThat(EInvoiceChecks.check(invoice, TODAY)).isEmpty();
        }
    }

    /**
     * ZUGFeRD EN16931 "Einfach" (PDF/A-3 with factur-x.xml), hand-calculated: 20 × 9.90 = 198.00 at 19 % → 37.62;
     * 50 × 5.50 = 275.00 at 7 % → 19.25; net 473.00, VAT 56.87, gross 529.87.
     */
    @Test
    void readsTheInvoiceEmbeddedInAZugferdPdf() {
        EInvoice invoice = EInvoiceReader.read(resource("zugferd-EN16931_Einfach.pdf"));

        assertThat(invoice.number()).isEqualTo("471102");
        assertThat(invoice.issueDate()).isEqualTo(LocalDate.of(2024, 11, 15));
        assertThat(invoice.deliveryDate()).isEqualTo(LocalDate.of(2024, 11, 14));
        assertThat(invoice.seller().name()).isEqualTo("Lieferant GmbH");
        assertThat(invoice.seller().vatId()).isEqualTo("DE123456789");
        assertThat(invoice.seller().taxId()).isEqualTo("201/113/40209");
        assertThat(invoice.seller().city()).isEqualTo("München");
        assertThat(invoice.lines()).extracting(EInvoice.Line::netAmount)
                .containsExactly(new BigDecimal("198.00"), new BigDecimal("275.00"));
        assertThat(invoice.totals().taxBasis()).isEqualByComparingTo("473.00");
        assertThat(invoice.totals().vatTotal()).isEqualByComparingTo("56.87");
        assertThat(invoice.totals().calculatedVat()).isEqualByComparingTo("56.87");
        assertThat(invoice.totals().grandTotal()).isEqualByComparingTo("529.87");
        assertThat(EInvoiceChecks.check(invoice, TODAY)).isEmpty();
    }

    /**
     * The demo invoice of the help and E2E tests, hand-calculated: 180.00 + 2 × 45.00 = 270.00 net at 19 % → VAT
     * 51.30, gross 321.30; labour 2 hours × 45.00 = 90.00 × 1.19 = 107.10.
     */
    @Test
    void readsPlaceOfServicePeriodAndLabourOfTheDemoInvoice() {
        EInvoice invoice = EInvoiceReader.read(resource("demo-hausmeister.xml"));

        assertThat(invoice.delivery()).isEqualTo(new EInvoice.Address("Lindenstraße 12", "10969", "Berlin"));
        assertThat(invoice.periodFrom()).isEqualTo(LocalDate.of(2026, 11, 1));
        assertThat(invoice.periodTo()).isEqualTo(LocalDate.of(2026, 11, 30));
        assertThat(invoice.seller().ibans()).containsExactly("DE02120300000000202051");
        assertThat(invoice.seller().email()).isEqualTo("rechnung@hausmeister-schmidt.example");
        assertThat(invoice.lines()).extracting(EInvoice.Line::labour).containsExactly(false, true);
        assertThat(invoice.totals().grandTotal()).isEqualByComparingTo("321.30");
        assertThat(EInvoiceService.laborCost(invoice)).isEqualByComparingTo("107.10");
        assertThat(EInvoiceChecks.check(invoice, TODAY)).isEmpty();
        assertThat(EInvoiceRepository.street("Lindenstraße 12")).isEqualTo(EInvoiceRepository.street("Lindenstr. 12"));
    }

    @Test
    void aSelfBilledInvoiceIsNoCreditNote() {
        // Type code 389 ("Gutschrift" in the sense of § 14 (2) UStG) is an invoice issued by the buyer.
        EInvoice invoice = EInvoiceReader.read(resource("zugferd-E10_Gutschrift.pdf"));
        assertThat(invoice.typeCode()).isEqualTo("389");
        assertThat(invoice.creditNote()).isFalse();
        assertThat(invoice.dueDate()).isEqualTo(LocalDate.of(2026, 4, 5));
        assertThat(invoice.seller().ibans()).containsExactly("DE89370400440532013000");
        assertThat(EInvoiceChecks.check(invoice, TODAY)).extracting(Warning::code)
                .containsExactly(Code.DUE_IN_PAST);
    }

    @Test
    void wrongArithmeticGivesWarnings() {
        // Stated VAT 25.00 instead of 22.04; stated line total 300.00 instead of 314.86;
        // stated gross 336.90 ≠ 314.86 + 25.00 = 339.86.
        String xml = cii().replace("<ram:TaxTotalAmount currencyID=\"EUR\">22.04</ram:TaxTotalAmount>",
                        "<ram:TaxTotalAmount currencyID=\"EUR\">25.00</ram:TaxTotalAmount>")
                .replace("<ram:LineTotalAmount>314.86</ram:LineTotalAmount>",
                        "<ram:LineTotalAmount>300.00</ram:LineTotalAmount>");
        EInvoice invoice = EInvoiceReader.read(xml.getBytes(StandardCharsets.UTF_8));

        assertThat(invoice.totals().vatTotal()).isEqualByComparingTo("25.00");
        assertThat(invoice.totals().calculatedVat()).isEqualByComparingTo("22.04");
        assertThat(EInvoiceChecks.check(invoice, TODAY)).extracting(Warning::code)
                .containsExactly(Code.LINES_TOTAL, Code.TAX_AMOUNT, Code.GRAND_TOTAL);
    }

    @Test
    void missingMandatoryContentAndCreditNotesGiveWarnings() {
        String xml = cii().replace("<ram:TypeCode>380</ram:TypeCode>", "<ram:TypeCode>381</ram:TypeCode>")
                .replace("<ram:Name>[Buyer name]</ram:Name>", "")
                .replaceAll("<ram:SpecifiedTaxRegistration>\\s*<ram:ID schemeID=\"VA\">[^<]*</ram:ID>\\s*"
                        + "</ram:SpecifiedTaxRegistration>", "");
        EInvoice invoice = EInvoiceReader.read(xml.getBytes(StandardCharsets.UTF_8));

        assertThat(invoice.creditNote()).isTrue();
        List<Warning> warnings = EInvoiceChecks.check(invoice, TODAY);
        assertThat(warnings).extracting(Warning::code).containsExactly(Code.CREDIT_NOTE, Code.MISSING_FIELDS);
        assertThat(warnings.get(1).fields()).containsExactly("sellerTaxNumber", "buyerName");
    }

    @Test
    void labourIsTakenOnlyWhenTheInvoiceStatesIt() {
        // Line 1 becomes 2 hours of a fitter: 288.79 net at 7 % → 309.0053 → 309.01 labour cost incl. VAT.
        String xml = cii().replace("<ram:Name>Zeitschrift [...]</ram:Name>", "<ram:Name>Monteurstunde</ram:Name>");
        EInvoice invoice = EInvoiceReader.read(xml.getBytes(StandardCharsets.UTF_8));
        assertThat(invoice.lines()).extracting(EInvoice.Line::labour).containsExactly(true, false);
        assertThat(EInvoiceService.laborCost(invoice)).isEqualByComparingTo("309.01");

        assertThat(EInvoiceService.laborCost(EInvoiceReader.read(cii().getBytes(StandardCharsets.UTF_8)))).isNull();
    }

    @Test
    void theTicketIsFoundInTheBuyerOrOrderReference() {
        String xml = cii().replace("<ram:BuyerReference>04011000-12345-03</ram:BuyerReference>",
                "<ram:BuyerReference>Auftrag T-000123</ram:BuyerReference>");
        assertThat(EInvoiceService.ticketNumber(EInvoiceReader.read(xml.getBytes(StandardCharsets.UTF_8))))
                .contains(123);
        assertThat(EInvoiceService.ticketNumber(EInvoiceReader.read(cii().getBytes(StandardCharsets.UTF_8))))
                .isEmpty();
    }

    @Test
    void otherFilesAreNoEInvoices() {
        byte[] plainPdf = "%PDF-1.7\nbill\n%%EOF".getBytes(StandardCharsets.US_ASCII);
        assertThat(EInvoiceFiles.detect(plainPdf)).isFalse();
        assertThatThrownBy(() -> EInvoiceReader.read(plainPdf))
                .isInstanceOf(EInvoiceReader.NotReadableException.class);

        byte[] broken = cii().substring(0, 2000).getBytes(StandardCharsets.UTF_8);
        assertThat(EInvoiceFiles.detect(broken)).isTrue();
        assertThatThrownBy(() -> EInvoiceReader.read(broken)).isInstanceOf(EInvoiceReader.NotReadableException.class);

        byte[] other = "<?xml version=\"1.0\"?><order xmlns=\"urn:example\"/>".getBytes(StandardCharsets.UTF_8);
        assertThat(EInvoiceFiles.detect(other)).isFalse();
    }

    @Test
    void documentTypeDeclarationsAreRejected() {
        // No entity expansion and no external references (XXE): such XML is never handed to Mustang.
        String xml = cii().replaceFirst("<\\?xml[^>]*\\?>",
                "<?xml version=\"1.0\"?><!DOCTYPE rsm:CrossIndustryInvoice [<!ENTITY x SYSTEM \"file:///etc/passwd\">]>");
        assertThat(EInvoiceFiles.detect(xml.getBytes(StandardCharsets.UTF_8))).isFalse();
        assertThatThrownBy(() -> EInvoiceReader.read(xml.getBytes(StandardCharsets.UTF_8)))
                .isInstanceOf(EInvoiceReader.NotReadableException.class);
    }

    private static String cii() {
        return new String(resource("xrechnung-01.01a-INVOICE_uncefact.xml"), StandardCharsets.UTF_8);
    }

    static byte[] resource(String name) {
        try (InputStream in = EInvoiceReaderTest.class.getResourceAsStream("/einvoice/" + name)) {
            return in.readAllBytes();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
