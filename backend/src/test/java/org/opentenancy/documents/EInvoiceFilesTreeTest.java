package org.opentenancy.documents;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.cos.COSArray;
import org.apache.pdfbox.cos.COSDictionary;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDDocumentNameDictionary;
import org.apache.pdfbox.pdmodel.PDEmbeddedFilesNameTreeNode;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.common.filespecification.PDComplexFileSpecification;
import org.apache.pdfbox.pdmodel.common.filespecification.PDEmbeddedFile;
import org.junit.jupiter.api.Test;

/** The tree of embedded files is read once per node, whatever the file says. */
class EInvoiceFilesTreeTest {

    private static final String INVOICE = "<rsm:CrossIndustryInvoice "
            + "xmlns:rsm=\"urn:un:unece:uncefact:data:standard:CrossIndustryInvoice:100\"/>";

    @Test
    void findsTheInvoiceInAChildNode() throws IOException {
        try (PDDocument document = new PDDocument()) {
            PDEmbeddedFile file = new PDEmbeddedFile(document,
                    new ByteArrayInputStream(INVOICE.getBytes(StandardCharsets.UTF_8)), COSName.FLATE_DECODE);
            PDComplexFileSpecification spec = new PDComplexFileSpecification();
            spec.setFile("factur-x.xml");
            spec.setEmbeddedFile(file);
            PDEmbeddedFilesNameTreeNode leaf = new PDEmbeddedFilesNameTreeNode();
            leaf.setNames(Map.of("factur-x.xml", spec));

            assertThat(EInvoiceFiles.detect(save(document, parent(leaf.getCOSObject())))).isTrue();
        }
    }

    /** Written by hand: every node names the next one fifty times, so walking all paths would never end. */
    @Test
    void readsARepeatedNodeOnlyOnce() throws IOException {
        StringBuilder pdf = new StringBuilder("%PDF-1.7\n1 0 obj\n<< /Type /Catalog /Pages 2 0 R"
                + " /Names << /EmbeddedFiles 3 0 R >> >>\nendobj\n2 0 obj\n<< /Type /Pages /Kids [] /Count 0 >>"
                + "\nendobj\n");
        for (int id = 3; id < 13; id++) {
            pdf.append(id).append(" 0 obj\n<< /Kids [")
                    .append(((id + 1) + " 0 R ").repeat(50)).append("] >>\nendobj\n");
        }
        pdf.append("13 0 obj\n<< /Names [] >>\nendobj\ntrailer\n<< /Root 1 0 R /Size 14 >>\n%%EOF\n");
        byte[] content = pdf.toString().getBytes(StandardCharsets.US_ASCII);
        try (PDDocument document = Loader.loadPDF(content)) {
            assertThat(document.getDocumentCatalog().getNames().getEmbeddedFiles().getKids()).hasSize(50);
        }

        assertThat(assertTimeoutPreemptively(Duration.ofSeconds(20), () -> EInvoiceFiles.detect(content))).isFalse();
    }

    private static COSDictionary parent(COSDictionary kid) {
        COSArray kids = new COSArray();
        kids.add(kid);
        COSDictionary node = new COSDictionary();
        node.setItem(COSName.KIDS, kids);
        return node;
    }

    private static byte[] save(PDDocument document, COSDictionary root) throws IOException {
        document.addPage(new PDPage());
        PDDocumentNameDictionary names = new PDDocumentNameDictionary(document.getDocumentCatalog());
        names.setEmbeddedFiles(new PDEmbeddedFilesNameTreeNode(root));
        document.getDocumentCatalog().setNames(names);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        document.save(out);
        return out.toByteArray();
    }
}
