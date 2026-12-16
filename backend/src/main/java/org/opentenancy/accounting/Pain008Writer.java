package org.opentenancy.accounting;

import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import javax.xml.stream.XMLOutputFactory;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamWriter;

/**
 * Writes a SEPA core direct debit initiation, pain.008.001.08 (requirement 181, ADR-055): one group header and one
 * payment information block per sequence type (first and recurrent collection). Texts are reduced to the SEPA
 * character set. Tests validate the result against the EPC schema.
 */
final class Pain008Writer {

    static final String NAMESPACE = "urn:iso:std:iso:20022:tech:xsd:pain.008.001.08";
    private static final String NOT_PROVIDED = "NOTPROVIDED";

    private Pain008Writer() {
    }

    /** The creditor: name, account, optional BIC and creditor identifier. */
    record Creditor(String name, String iban, String bic, String creditorId) {
    }

    /** One collection: mandate, debtor, amount and the end-to-end reference that comes back in the statement. */
    record Collection(String endToEndId, BigDecimal amount, String mandateReference, LocalDate signedOn,
            String debtorName, String debtorIban, String debtorBic, String sequenceType, String purpose) {

        @Override
        public String toString() {
            return "Collection[" + endToEndId + ", redacted]";
        }
    }

    static byte[] write(String messageId, LocalDateTime createdAt, Creditor creditor, LocalDate collectionDate,
            List<Collection> collections) {
        Map<String, List<Collection>> bySequence = new LinkedHashMap<>();
        for (Collection c : collections) {
            bySequence.computeIfAbsent(c.sequenceType(), k -> new ArrayList<>()).add(c);
        }
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            XMLStreamWriter w = XMLOutputFactory.newInstance().createXMLStreamWriter(out, "UTF-8");
            w.writeStartDocument("UTF-8", "1.0");
            w.writeStartElement("Document");
            w.writeDefaultNamespace(NAMESPACE);
            w.writeStartElement("CstmrDrctDbtInitn");
            w.writeStartElement("GrpHdr");
            text(w, "MsgId", messageId);
            text(w, "CreDtTm", createdAt.withNano(0).format(DateTimeFormatter.ISO_LOCAL_DATE_TIME));
            text(w, "NbOfTxs", String.valueOf(collections.size()));
            text(w, "CtrlSum", amount(sum(collections)));
            w.writeStartElement("InitgPty");
            text(w, "Nm", sepa(creditor.name(), 70));
            w.writeEndElement();
            w.writeEndElement();
            int block = 1;
            for (Map.Entry<String, List<Collection>> e : bySequence.entrySet()) {
                paymentInformation(w, messageId + "-" + block++, creditor, collectionDate, e.getKey(), e.getValue());
            }
            w.writeEndElement();
            w.writeEndElement();
            w.writeEndDocument();
            w.close();
            return out.toByteArray();
        } catch (XMLStreamException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void paymentInformation(XMLStreamWriter w, String id, Creditor creditor, LocalDate collectionDate,
            String sequenceType, List<Collection> collections) throws XMLStreamException {
        w.writeStartElement("PmtInf");
        text(w, "PmtInfId", id);
        text(w, "PmtMtd", "DD");
        text(w, "BtchBookg", "true");
        text(w, "NbOfTxs", String.valueOf(collections.size()));
        text(w, "CtrlSum", amount(sum(collections)));
        w.writeStartElement("PmtTpInf");
        w.writeStartElement("SvcLvl");
        text(w, "Cd", "SEPA");
        w.writeEndElement();
        w.writeStartElement("LclInstrm");
        text(w, "Cd", "CORE");
        w.writeEndElement();
        text(w, "SeqTp", sequenceType);
        w.writeEndElement();
        text(w, "ReqdColltnDt", collectionDate.toString());
        w.writeStartElement("Cdtr");
        text(w, "Nm", sepa(creditor.name(), 70));
        w.writeEndElement();
        account(w, "CdtrAcct", creditor.iban());
        agent(w, "CdtrAgt", creditor.bic());
        text(w, "ChrgBr", "SLEV");
        w.writeStartElement("CdtrSchmeId");
        w.writeStartElement("Id");
        w.writeStartElement("PrvtId");
        w.writeStartElement("Othr");
        text(w, "Id", creditor.creditorId());
        w.writeStartElement("SchmeNm");
        text(w, "Prtry", "SEPA");
        w.writeEndElement();
        w.writeEndElement();
        w.writeEndElement();
        w.writeEndElement();
        w.writeEndElement();
        for (Collection c : collections) {
            w.writeStartElement("DrctDbtTxInf");
            w.writeStartElement("PmtId");
            text(w, "EndToEndId", c.endToEndId());
            w.writeEndElement();
            w.writeStartElement("InstdAmt");
            w.writeAttribute("Ccy", "EUR");
            w.writeCharacters(amount(c.amount()));
            w.writeEndElement();
            w.writeStartElement("DrctDbtTx");
            w.writeStartElement("MndtRltdInf");
            text(w, "MndtId", c.mandateReference());
            text(w, "DtOfSgntr", c.signedOn().toString());
            w.writeEndElement();
            w.writeEndElement();
            agent(w, "DbtrAgt", c.debtorBic());
            w.writeStartElement("Dbtr");
            text(w, "Nm", sepa(c.debtorName(), 70));
            w.writeEndElement();
            account(w, "DbtrAcct", c.debtorIban());
            if (c.purpose() != null && !c.purpose().isBlank()) {
                w.writeStartElement("RmtInf");
                text(w, "Ustrd", sepa(c.purpose(), 140));
                w.writeEndElement();
            }
            w.writeEndElement();
        }
        w.writeEndElement();
    }

    private static void account(XMLStreamWriter w, String element, String iban) throws XMLStreamException {
        w.writeStartElement(element);
        w.writeStartElement("Id");
        text(w, "IBAN", iban);
        w.writeEndElement();
        w.writeEndElement();
    }

    /** The bank by BIC; without BIC "NOTPROVIDED" (IBAN-only within the SEPA area). */
    private static void agent(XMLStreamWriter w, String element, String bic) throws XMLStreamException {
        w.writeStartElement(element);
        w.writeStartElement("FinInstnId");
        if (bic == null || bic.isBlank()) {
            w.writeStartElement("Othr");
            text(w, "Id", NOT_PROVIDED);
            w.writeEndElement();
        } else {
            text(w, "BICFI", bic);
        }
        w.writeEndElement();
        w.writeEndElement();
    }

    private static void text(XMLStreamWriter w, String element, String value) throws XMLStreamException {
        w.writeStartElement(element);
        w.writeCharacters(value);
        w.writeEndElement();
    }

    private static BigDecimal sum(List<Collection> collections) {
        return collections.stream().map(Collection::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private static String amount(BigDecimal value) {
        return value.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    /**
     * A text in the SEPA character set (Latin letters, digits and {@code / - ? : ( ) . , ' +} and space): umlauts are
     * transcribed (ä → ae, ß → ss), other characters dropped, cut to the length.
     */
    static String sepa(String value, int length) {
        String text = value.replace("ä", "ae").replace("ö", "oe").replace("ü", "ue").replace("Ä", "Ae")
                .replace("Ö", "Oe").replace("Ü", "Ue").replace("ß", "ss").replace("&", "+");
        text = Normalizer.normalize(text, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        text = text.replaceAll("[^A-Za-z0-9/\\-?:().,'+ ]", " ").replaceAll(" {2,}", " ").strip();
        if (text.isEmpty()) {
            text = "-";
        }
        return new String(text.getBytes(StandardCharsets.US_ASCII), StandardCharsets.US_ASCII)
                .substring(0, Math.min(text.length(), length));
    }
}
