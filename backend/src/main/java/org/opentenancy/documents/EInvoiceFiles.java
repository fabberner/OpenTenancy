package org.opentenancy.documents;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayDeque;
import java.util.Collections;
import java.util.Deque;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;

import org.opentenancy.shared.pdf.PdfLimits;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.cos.COSArray;
import org.apache.pdfbox.cos.COSBase;
import org.apache.pdfbox.cos.COSName;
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

    /** Nodes of the tree of embedded files that are read; an invoice has one or two. */
    private static final int MAX_NODES = 1000;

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
        try {
            PdfLimits.check(pdf);
        } catch (PdfLimits.TooLargeException _) {
            return null;
        }
        try (PDDocument document = Loader.loadPDF(pdf)) {
            PDDocumentNameDictionary names = document.getDocumentCatalog().getNames();
            PDEmbeddedFilesNameTreeNode tree = names == null ? null : names.getEmbeddedFiles();
            if (tree == null) {
                return null;
            }
            return find(tree);
        } catch (IOException | RuntimeException _) {
            return null;
        }
    }

    /** Walks the tree of the embedded files; a damaged or made-up tree may contain the same node again and again. */
    private static byte[] find(PDEmbeddedFilesNameTreeNode root) throws IOException {
        Deque<PDNameTreeNode<PDComplexFileSpecification>> open = new ArrayDeque<>(List.of(root));
        Set<COSBase> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        while (!open.isEmpty() && seen.size() < MAX_NODES) {
            PDNameTreeNode<PDComplexFileSpecification> node = open.pop();
            if (!seen.add(node.getCOSObject())) {
                continue;
            }
            byte[] found = invoiceOf(node);
            if (found != null) {
                return found;
            }
            // Only as many children as are still read: each one is an object of its own.
            COSArray kids = node.getCOSObject().getCOSArray(COSName.KIDS);
            if (kids != null && kids.size() <= MAX_NODES) {
                node.getKids().forEach(open::add);
            }
        }
        return null;
    }

    /** The invoice of one node; only unpacked or packed as usual, the size of other filters is not limited. */
    private static byte[] invoiceOf(PDNameTreeNode<PDComplexFileSpecification> node) throws IOException {
        Map<String, PDComplexFileSpecification> files = node.getNames();
        if (files == null) {
            return null;
        }
        for (Map.Entry<String, PDComplexFileSpecification> entry : files.entrySet()) {
            PDComplexFileSpecification spec = entry.getValue();
            String name = spec.getFilename() != null ? spec.getFilename() : entry.getKey();
            PDEmbeddedFile file = spec.getEmbeddedFile();
            if (name != null && file != null && EMBEDDED_NAMES.contains(name.toLowerCase(Locale.ROOT))
                    && file.getFilters().stream().allMatch(COSName.FLATE_DECODE::equals)) {
                try (InputStream in = file.createInputStream()) {
                    byte[] xml = in.readNBytes(MAX_XML_BYTES + 1);
                    return xml.length > MAX_XML_BYTES ? null : xml;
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
