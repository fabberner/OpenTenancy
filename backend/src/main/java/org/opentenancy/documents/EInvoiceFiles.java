package org.opentenancy.documents;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDDocumentNameDictionary;
import org.apache.pdfbox.pdmodel.PDEmbeddedFilesNameTreeNode;
import org.apache.pdfbox.pdmodel.common.PDNameTreeNode;
import org.apache.pdfbox.pdmodel.common.filespecification.PDComplexFileSpecification;
import org.apache.pdfbox.pdmodel.common.filespecification.PDEmbeddedFile;

/**
 * Detection of e-invoices (requirement 182, decision 517): an XML in UBL (Invoice, CreditNote) or UN/CEFACT CII
 * syntax, or a PDF with an embedded {@code factur-x.xml}, {@code zugferd-invoice.xml} or {@code xrechnung.xml}.
 * XML with a document type declaration is never accepted (no entity expansion, no external references).
 */
public final class EInvoiceFiles {

    /** Larger embedded files are not invoices. */
    static final int MAX_XML_BYTES = 10 * 1024 * 1024;

    private static final Set<String> EMBEDDED_NAMES = Set.of("factur-x.xml", "zugferd-invoice.xml",
            "xrechnung.xml", "zugferd_invoice.xml");
    private static final String UBL_INVOICE = "urn:oasis:names:specification:ubl:schema:xsd:Invoice-2";
    private static final String UBL_CREDIT_NOTE = "urn:oasis:names:specification:ubl:schema:xsd:CreditNote-2";
    private static final String CII = "urn:un:unece:uncefact:data:standard:CrossIndustryInvoice:100";
    private static final Map<String, String> ROOTS = Map.of(UBL_INVOICE, "Invoice", UBL_CREDIT_NOTE, "CreditNote",
            CII, "CrossIndustryInvoice");

    private EInvoiceFiles() {
    }

    /** Whether the file is an e-invoice. */
    public static boolean detect(byte[] content) {
        return invoiceXml(content).isPresent();
    }

    /**
     * The invoice XML of the file: the XML itself, or the XML embedded in a PDF; empty if the file is no e-invoice or
     * cannot be read.
     */
    public static Optional<byte[]> invoiceXml(byte[] content) {
        if (content == null || content.length == 0) {
            return Optional.empty();
        }
        byte[] xml = isPdf(content) ? embedded(content) : content;
        return xml != null && isInvoiceXml(xml) ? Optional.of(xml) : Optional.empty();
    }

    /** Whether the XML is an invoice: a known root element, no document type declaration. */
    static boolean isInvoiceXml(byte[] xml) {
        XMLInputFactory factory = XMLInputFactory.newFactory();
        factory.setProperty(XMLInputFactory.SUPPORT_DTD, false);
        factory.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
        factory.setProperty(XMLInputFactory.IS_NAMESPACE_AWARE, true);
        XMLStreamReader reader = null;
        try (InputStream in = new ByteArrayInputStream(xml)) {
            reader = factory.createXMLStreamReader(in);
            while (reader.hasNext()) {
                int event = reader.next();
                if (event == XMLStreamConstants.DTD) {
                    return false;
                }
                if (event == XMLStreamConstants.START_ELEMENT) {
                    String expected = ROOTS.get(reader.getNamespaceURI());
                    return reader.getLocalName().equals(expected);
                }
            }
            return false;
        } catch (XMLStreamException | IOException | RuntimeException _) {
            return false;
        } finally {
            close(reader);
        }
    }

    private static boolean isPdf(byte[] content) {
        return content.length > 5 && content[0] == '%' && content[1] == 'P' && content[2] == 'D' && content[3] == 'F';
    }

    /** The embedded invoice XML of a PDF/A-3, or null. */
    private static byte[] embedded(byte[] pdf) {
        try (PDDocument document = Loader.loadPDF(pdf)) {
            PDDocumentNameDictionary names = document.getDocumentCatalog().getNames();
            PDEmbeddedFilesNameTreeNode tree = names == null ? null : names.getEmbeddedFiles();
            if (tree == null) {
                return null;
            }
            return find(tree, 0);
        } catch (IOException | RuntimeException _) {
            return null;
        }
    }

    private static byte[] find(PDNameTreeNode<PDComplexFileSpecification> node, int depth) throws IOException {
        if (depth > 8) {
            return null;
        }
        Map<String, PDComplexFileSpecification> files = node.getNames();
        if (files != null) {
            for (Map.Entry<String, PDComplexFileSpecification> entry : files.entrySet()) {
                PDComplexFileSpecification spec = entry.getValue();
                String name = spec.getFilename() != null ? spec.getFilename() : entry.getKey();
                PDEmbeddedFile file = spec.getEmbeddedFile();
                if (name != null && file != null && EMBEDDED_NAMES.contains(name.toLowerCase(Locale.ROOT))) {
                    try (InputStream in = file.createInputStream()) {
                        byte[] xml = in.readNBytes(MAX_XML_BYTES + 1);
                        return xml.length > MAX_XML_BYTES ? null : xml;
                    }
                }
            }
        }
        if (node.getKids() != null) {
            for (PDNameTreeNode<PDComplexFileSpecification> kid : node.getKids()) {
                byte[] found = find(kid, depth + 1);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    private static void close(XMLStreamReader reader) {
        if (reader != null) {
            try {
                reader.close();
            } catch (XMLStreamException _) {
                // Nothing to release.
            }
        }
    }
}
