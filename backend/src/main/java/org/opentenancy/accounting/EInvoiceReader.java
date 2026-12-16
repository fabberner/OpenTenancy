package org.opentenancy.accounting;

import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.xpath.XPath;
import javax.xml.xpath.XPathFactory;

import org.opentenancy.documents.EInvoiceFiles;
import org.mustangproject.BankDetails;
import org.mustangproject.CalculatedInvoice;
import org.mustangproject.Item;
import org.mustangproject.TradeParty;
import org.mustangproject.ZUGFeRD.IZUGFeRDExportableItem;
import org.mustangproject.ZUGFeRD.TransactionCalculator;
import org.mustangproject.ZUGFeRD.VATAmount;
import org.mustangproject.ZUGFeRD.ZUGFeRDImporter;
import org.w3c.dom.Document;

/**
 * Reads XRechnung (UBL, CII) and ZUGFeRD/Factur-X invoices with Mustang (requirement 182, decision 516, ADR-056).
 * Mustang only sees XML that {@link EInvoiceFiles} accepted (no document type declaration).
 */
final class EInvoiceReader {

    /** The file is no e-invoice, or its XML cannot be read. */
    static final class NotReadableException extends RuntimeException {

        NotReadableException(Throwable cause) {
            super("Not a readable e-invoice", cause);
        }
    }

    /**
     * Lines that state labour clearly (decision 520): hours as unit (UN/ECE rec. 20 "HUR") or a name such as
     * "Arbeitslohn", "Monteurstunde", "labour".
     */
    private static final Pattern LABOUR = Pattern.compile(
            "(?iu)(arbeitslohn|lohnkosten|lohnanteil|arbeitszeit|arbeitsstunde|arbeitskosten|monteur|stundenlohn"
                    + "|facharbeiter|helferstunde|gesellenstunde|meisterstunde|labou?r)");
    private static final String HOURS = "HUR";

    private EInvoiceReader() {
    }

    static EInvoice read(byte[] file) {
        byte[] xml = EInvoiceFiles.invoiceXml(file).orElseThrow(() -> new NotReadableException(null));
        CalculatedInvoice invoice;
        String importerIban;
        try {
            ZUGFeRDImporter importer = new ZUGFeRDImporter();
            importer.doIgnoreCalculationErrors();
            importer.setRawXML(xml, true);
            invoice = (CalculatedInvoice) importer.extractInto(new CalculatedInvoice());
            importerIban = importer.getIBAN();
        } catch (Exception e) {
            // Mustang reports broken files with many exception types; none of them is a programming error here.
            throw new NotReadableException(e);
        }
        if (invoice.getNumber() == null && invoice.getSender() == null) {
            throw new NotReadableException(null);
        }
        try {
            EInvoice read = map(invoice, importerIban);
            return read.buyerName() != null ? read : withBuyer(read, ublBuyerName(xml));
        } catch (RuntimeException e) {
            throw new NotReadableException(e);
        }
    }

    private static EInvoice map(CalculatedInvoice invoice, String importerIban) {
        List<EInvoice.Line> lines = new ArrayList<>();
        BigDecimal lineSum = BigDecimal.ZERO;
        IZUGFeRDExportableItem[] items = invoice.getZFItems();
        for (IZUGFeRDExportableItem item : items == null ? new IZUGFeRDExportableItem[0] : items) {
            EInvoice.Line line = line(item);
            lines.add(line);
            lineSum = lineSum.add(line.netAmount());
        }
        BigDecimal calculatedVat = null;
        if (!lines.isEmpty()) {
            calculatedVat = BigDecimal.ZERO;
            TransactionCalculator calculator = new TransactionCalculator(invoice);
            for (VATAmount amount : calculator.getTaxDetails()) {
                calculatedVat = calculatedVat.add(amount.getCalculated().setScale(2, RoundingMode.HALF_UP));
            }
        }
        EInvoice.Totals totals = new EInvoice.Totals(money(invoice.getLineTotalAmount()),
                money(invoice.getTaxBasis()), money(invoice.getVATtotal()), money(invoice.getGrandTotal()),
                money(invoice.getDuePayable()), money(lineSum), calculatedVat);
        TradeParty delivery = invoice.getDeliveryAddress();
        EInvoice.Address address = delivery == null || blank(delivery.getStreet()) ? null
                : new EInvoice.Address(text(delivery.getStreet()), text(delivery.getZIP()),
                        text(delivery.getLocation()));
        return new EInvoice(text(invoice.getDocumentCode()), text(invoice.getNumber()), date(invoice.getIssueDate()),
                date(invoice.getDueDate()), date(invoice.getDetailedDeliveryPeriodFrom()),
                date(invoice.getDetailedDeliveryPeriodTo()), date(invoice.getDeliveryDate()),
                party(invoice.getSender(), importerIban),
                invoice.getRecipient() == null ? null : text(invoice.getRecipient().getName()),
                text(invoice.getReferenceNumber()), text(invoice.getBuyerOrderReferencedDocumentID()), address,
                lines, totals, text(invoice.getPaymentTermDescription()), text(invoice.getCurrency()));
    }

    private static EInvoice withBuyer(EInvoice i, String buyerName) {
        return new EInvoice(i.typeCode(), i.number(), i.issueDate(), i.dueDate(), i.periodFrom(), i.periodTo(),
                i.deliveryDate(), i.seller(), buyerName, i.buyerReference(), i.orderReference(), i.delivery(),
                i.lines(), i.totals(), i.paymentTerms(), i.currency());
    }

    /**
     * The registered name of the buyer of a UBL invoice, which Mustang does not take over. The XML was checked by
     * {@link EInvoiceFiles}: it has no document type declaration.
     */
    static String ublBuyerName(byte[] xml) {
        try {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setNamespaceAware(true);
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            factory.setXIncludeAware(false);
            factory.setExpandEntityReferences(false);
            Document document = factory.newDocumentBuilder().parse(new ByteArrayInputStream(xml));
            XPath xpath = XPathFactory.newInstance().newXPath();
            String name = xpath.evaluate("/*[local-name()='Invoice' or local-name()='CreditNote']"
                    + "/*[local-name()='AccountingCustomerParty']/*[local-name()='Party']"
                    + "/*[local-name()='PartyLegalEntity']/*[local-name()='RegistrationName']", document);
            return text(name);
        } catch (Exception _) {
            // Parser configuration, I/O and XPath problems: the name stays empty and the check reports it.
            return null;
        }
    }

    private static EInvoice.Line line(IZUGFeRDExportableItem item) {
        String name = item.getProduct() == null ? null : text(item.getProduct().getName());
        String description = item.getProduct() == null ? null : text(item.getProduct().getDescription());
        String unit = item.getProduct() == null ? null : text(item.getProduct().getUnit());
        BigDecimal quantity = item.getQuantity();
        BigDecimal net = item instanceof Item i && i.getLineTotalAmount() != null ? i.getLineTotalAmount() : null;
        if (net == null && item.getPrice() != null && quantity != null) {
            BigDecimal basis = item.getBasisQuantity() == null || item.getBasisQuantity().signum() == 0
                    ? BigDecimal.ONE : item.getBasisQuantity();
            net = item.getPrice().multiply(quantity).divide(basis, 2, RoundingMode.HALF_UP);
        }
        BigDecimal vat = item.getProduct() == null ? null : item.getProduct().getVATPercent();
        boolean labour = HOURS.equalsIgnoreCase(unit) || matches(name) || matches(description);
        return new EInvoice.Line(name, quantity == null ? null : quantity.stripTrailingZeros(), unit,
                money(net == null ? BigDecimal.ZERO : net), vat == null ? null : vat.stripTrailingZeros(), labour);
    }

    private static EInvoice.Party party(TradeParty seller, String importerIban) {
        if (seller == null) {
            return new EInvoice.Party(null, null, null, null, null, null, null, List.of(), null);
        }
        Set<String> ibans = new LinkedHashSet<>();
        if (seller.getBankDetails() != null) {
            for (BankDetails bank : seller.getBankDetails()) {
                addIban(ibans, bank.getIBAN());
            }
        }
        addIban(ibans, importerIban);
        String email = seller.getContact() != null && !blank(seller.getContact().getEMail())
                ? seller.getContact().getEMail().strip()
                : emailOrNull(seller.getUriUniversalCommunicationID());
        return new EInvoice.Party(text(seller.getName()), text(seller.getVATID()), text(seller.getTaxID()),
                text(seller.getStreet()), text(seller.getZIP()), text(seller.getLocation()), text(seller.getCountry()),
                List.copyOf(ibans), email);
    }

    private static void addIban(Set<String> ibans, String iban) {
        if (!blank(iban)) {
            ibans.add(iban.replaceAll("\\s", "").toUpperCase(Locale.ROOT));
        }
    }

    private static String emailOrNull(String value) {
        return value != null && value.contains("@") ? value.strip() : null;
    }

    private static boolean matches(String text) {
        return text != null && LABOUR.matcher(text).find();
    }

    private static BigDecimal money(BigDecimal value) {
        return value == null ? null : value.setScale(2, RoundingMode.HALF_UP);
    }

    private static LocalDate date(Date date) {
        return date == null ? null : date.toInstant().atZone(ZoneId.systemDefault()).toLocalDate();
    }

    private static String text(String value) {
        return blank(value) ? null : value.strip();
    }

    private static boolean blank(String value) {
        return value == null || value.isBlank();
    }
}
