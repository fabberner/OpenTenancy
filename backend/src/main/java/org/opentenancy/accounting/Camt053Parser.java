package org.opentenancy.accounting;

import org.opentenancy.shared.text.Decimals;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import javax.xml.XMLConstants;
import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;

/**
 * Reads booked entries of CAMT.053 bank statements (ISO 20022, versions .001.02 to .001.08), as XML or as ZIP of
 * XML files. Elements are matched by local name, so the namespace version does not matter. DTDs and external
 * entities are disabled (XXE).
 */
final class Camt053Parser {

    /** Limit for the uncompressed size of all XML files in a ZIP (protection against ZIP bombs). */
    private static final int MAX_UNCOMPRESSED_BYTES = 50 * 1024 * 1024;

    private Camt053Parser() {
    }

    /** The statement's account IBAN (if given) and its transactions. */
    record Statement(String accountIban, List<StatementTransaction> transactions) {
    }

    static boolean isZip(byte[] content) {
        return content.length > 3 && content[0] == 'P' && content[1] == 'K' && content[2] == 3 && content[3] == 4;
    }

    static Statement parse(byte[] content) {
        if (!isZip(content)) {
            return parseXml(new ByteArrayInputStream(content));
        }
        String iban = null;
        List<StatementTransaction> transactions = new ArrayList<>();
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(content))) {
            int total = 0;
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                if (entry.isDirectory() || !entry.getName().toLowerCase(Locale.ROOT).endsWith(".xml")) {
                    continue;
                }
                byte[] xml = zip.readNBytes(MAX_UNCOMPRESSED_BYTES - total + 1);
                total += xml.length;
                if (total > MAX_UNCOMPRESSED_BYTES) {
                    throw new IllegalArgumentException("ZIP content too large");
                }
                Statement statement = parseXml(new ByteArrayInputStream(xml));
                iban = iban == null ? statement.accountIban() : iban;
                transactions.addAll(statement.transactions());
            }
        } catch (IOException e) {
            throw new IllegalArgumentException("Unreadable ZIP file", e);
        }
        return new Statement(iban, transactions);
    }

    private static Statement parseXml(InputStream in) {
        // The JDK parser, not one found on the classpath (e.g. Aalto of the Excel reader), with its known behaviour.
        XMLInputFactory factory = XMLInputFactory.newDefaultFactory();
        factory.setProperty(XMLInputFactory.SUPPORT_DTD, false);
        factory.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
        factory.setProperty(XMLConstants.ACCESS_EXTERNAL_DTD, "");
        try {
            XMLStreamReader reader = factory.createXMLStreamReader(in);
            try {
                return read(reader);
            } finally {
                reader.close();
            }
        } catch (XMLStreamException | RuntimeException e) {
            throw new IllegalArgumentException("Not a readable CAMT.053 file", e);
        }
    }

    private static Statement read(XMLStreamReader reader) throws XMLStreamException {
        Deque<String> path = new ArrayDeque<>();
        String accountIban = null;
        List<StatementTransaction> transactions = new ArrayList<>();
        Entry entry = null;
        Detail detail = null;
        while (reader.hasNext()) {
            int event = reader.next();
            if (event == XMLStreamConstants.START_ELEMENT) {
                String name = reader.getLocalName();
                if ("Ntry".equals(name)) {
                    entry = new Entry();
                } else if ("TxDtls".equals(name) && entry != null) {
                    detail = new Detail();
                }
                if (isLeaf(name)) {
                    String text = allText(reader).strip();
                    String p = pathOf(path) + "/" + name;
                    if (entry == null) {
                        if (p.endsWith("Stmt/Acct/Id/IBAN")) {
                            accountIban = text;
                        }
                    } else if (detail != null) {
                        detail.accept(p, text);
                    } else {
                        entry.accept(p, text);
                    }
                } else {
                    path.push(name);
                }
            } else if (event == XMLStreamConstants.END_ELEMENT) {
                String name = path.pop();
                if ("TxDtls".equals(name) && entry != null && detail != null) {
                    entry.details.add(detail);
                    detail = null;
                } else if ("Ntry".equals(name) && entry != null) {
                    entry.addTo(transactions);
                    entry = null;
                }
            }
        }
        return new Statement(accountIban, transactions);
    }

    private static boolean isLeaf(String name) {
        return switch (name) {
            case "IBAN", "Amt", "CdtDbtInd", "Sts", "Dt", "DtTm", "AcctSvcrRef", "EndToEndId", "Nm", "Ustrd", "Cd",
                    "PmtInfId", "TtlChrgsAndTaxAmt" -> true;
            default -> false;
        };
    }

    /**
     * The text of the current element including that of its children (e.g. {@code <Sts>BOOK</Sts>} in older and
     * {@code <Sts><Cd>BOOK</Cd></Sts>} in newer versions); leaves the reader at the element's end.
     */
    private static String allText(XMLStreamReader reader) throws XMLStreamException {
        StringBuilder text = new StringBuilder();
        int depth = 0;
        while (reader.hasNext()) {
            int event = reader.next();
            if (event == XMLStreamConstants.CHARACTERS || event == XMLStreamConstants.CDATA) {
                text.append(reader.getText());
            } else if (event == XMLStreamConstants.START_ELEMENT) {
                depth++;
            } else if (event == XMLStreamConstants.END_ELEMENT) {
                if (depth == 0) {
                    break;
                }
                depth--;
            }
        }
        return text.toString();
    }

    private static String pathOf(Deque<String> path) {
        List<String> list = new ArrayList<>(path);
        Collections.reverse(list);
        return String.join("/", list);
    }

    private static LocalDate date(String text) {
        return LocalDate.parse(text.length() > 10 ? text.substring(0, 10) : text);
    }

    /** Fields of one booking entry (Ntry). */
    private static final class Entry {
        private BigDecimal amount;
        private PaymentDirection direction;
        private boolean booked = true;
        private LocalDate bookingDate;
        private LocalDate valueDate;
        private String reference;
        private String batchId;
        private BigDecimal charges;
        private final List<Detail> details = new ArrayList<>();

        void accept(String path, String text) {
            if (path.endsWith("Btch/PmtInfId")) {
                batchId = text;
            } else if (path.contains("Ntry/Chrgs/") && (path.endsWith("/TtlChrgsAndTaxAmt")
                    || path.endsWith("Rcrd/Amt"))) {
                charges = charges == null || path.endsWith("/TtlChrgsAndTaxAmt") ? Decimals.parse(text)
                        : charges.add(Decimals.parse(text));
            } else if (path.endsWith("Ntry/Amt")) {
                amount = Decimals.parse(text);
            } else if (path.endsWith("Ntry/CdtDbtInd")) {
                direction = "CRDT".equals(text) ? PaymentDirection.IN : PaymentDirection.OUT;
            } else if (path.endsWith("Ntry/Sts")) {
                booked = "BOOK".equals(text);
            } else if (path.contains("Ntry/BookgDt/")) {
                bookingDate = date(text);
            } else if (path.contains("Ntry/ValDt/")) {
                valueDate = date(text);
            } else if (path.endsWith("Ntry/AcctSvcrRef")) {
                reference = text;
            }
        }

        void addTo(List<StatementTransaction> transactions) {
            if (!booked || amount == null || direction == null || bookingDate == null) {
                return;
            }
            if (details.isEmpty()) {
                details.add(new Detail());
            }
            for (int i = 0; i < details.size(); i++) {
                Detail d = details.get(i);
                BigDecimal txAmount = details.size() == 1 || d.amount == null ? amount : d.amount;
                String ref;
                if (d.reference != null) {
                    ref = d.reference;
                } else if (reference == null) {
                    ref = null;
                } else {
                    ref = details.size() == 1 ? reference : reference + "/" + (i + 1);
                }
                boolean incoming = direction == PaymentDirection.IN;
                transactions.add(new StatementTransaction(bookingDate, valueDate, txAmount, direction,
                        incoming ? d.debtorName : d.creditorName, incoming ? d.debtorIban : d.creditorIban,
                        d.purpose.isEmpty() ? null : String.join(" ", d.purpose), ref,
                        "NOTPROVIDED".equals(d.endToEndId) ? null : d.endToEndId, d.returnReason,
                        d.charges != null ? d.charges : (details.size() == 1 ? charges : null),
                        d.batchId != null ? d.batchId : batchId));
            }
        }
    }

    /** Fields of one transaction within an entry (TxDtls). */
    private static final class Detail {
        private BigDecimal amount;
        private String reference;
        private String debtorName;
        private String debtorIban;
        private String creditorName;
        private String creditorIban;
        private String endToEndId;
        private String returnReason;
        private String batchId;
        private BigDecimal charges;
        private final List<String> purpose = new ArrayList<>();

        void accept(String path, String text) {
            if (path.endsWith("TxDtls/Refs/EndToEndId")) {
                endToEndId = text;
            } else if (path.endsWith("TxDtls/Refs/PmtInfId")) {
                batchId = text;
            } else if (path.endsWith("TxDtls/RtrInf/Rsn/Cd")) {
                returnReason = text;
            } else if (path.contains("TxDtls/Chrgs/") && (path.endsWith("/TtlChrgsAndTaxAmt")
                    || path.endsWith("Rcrd/Amt"))) {
                charges = charges == null || path.endsWith("/TtlChrgsAndTaxAmt") ? Decimals.parse(text)
                        : charges.add(Decimals.parse(text));
            } else if (path.endsWith("TxDtls/AmtDtls/TxAmt/Amt") || path.endsWith("TxDtls/Amt")) {
                amount = Decimals.parse(text);
            } else if (path.endsWith("TxDtls/Refs/AcctSvcrRef")) {
                reference = text;
            } else if (path.endsWith("RltdPties/Dbtr/Nm") || path.endsWith("RltdPties/Dbtr/Pty/Nm")) {
                debtorName = text;
            } else if (path.endsWith("RltdPties/DbtrAcct/Id/IBAN")) {
                debtorIban = text;
            } else if (path.endsWith("RltdPties/Cdtr/Nm") || path.endsWith("RltdPties/Cdtr/Pty/Nm")) {
                creditorName = text;
            } else if (path.endsWith("RltdPties/CdtrAcct/Id/IBAN")) {
                creditorIban = text;
            } else if (path.endsWith("RmtInf/Ustrd")) {
                purpose.add(text);
            }
        }
    }
}
