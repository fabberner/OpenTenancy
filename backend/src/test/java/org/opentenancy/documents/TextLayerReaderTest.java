package org.opentenancy.documents;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;

import org.opentenancy.shared.pdf.PdfRenderer;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.junit.jupiter.api.Test;

/** Reading the text layer of PDFs (requirement 167, decision 441). */
class TextLayerReaderTest {

    @Test
    void readsTheTextOfAGeneratedPdf() throws Exception {
        byte[] pdf = new PdfRenderer().pdf("""
                <html><body style="font-family: 'Liberation Sans'"><p>Wasserschaden im Keller der Wohnanlage Lindenhof festgestellt.</p>
                <p>Rechnung HS-2026-117 über 357,00 EUR</p></body></html>""");

        TextLayerReader.Result result = TextLayerReader.read(pdf);

        assertThat(result.text()).contains("Wasserschaden im Keller").contains("HS-2026-117");
        assertThat(result.pages()).isEqualTo(1);
        assertThat(result.enough()).isTrue();
    }

    @Test
    void aPageWithoutTextIsAScan() throws Exception {
        try (PDDocument document = new PDDocument()) {
            document.addPage(new PDPage());
            document.addPage(new PDPage());
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            document.save(out);

            TextLayerReader.Result result = TextLayerReader.read(out.toByteArray());

            assertThat(result.text()).isEmpty();
            assertThat(result.pages()).isEqualTo(2);
            assertThat(result.enough()).isFalse();
        }
    }

    @Test
    void brokenFilesAreUnreadable() {
        assertThatThrownBy(() -> TextLayerReader.read("%PDF-1.7\nnothing\n%%EOF".getBytes(StandardCharsets.US_ASCII)))
                .isInstanceOfSatisfying(TextLayerReader.Unreadable.class, e -> assertThat(e.code())
                        .isEqualTo("UNREADABLE"));
    }

    @Test
    void buildsQueriesOfWordsOnly() {
        assertThat(DocumentFullText.tsQuery("Wasserschaden Kell")).hasValue("wasserschaden & kell:*");
        assertThat(DocumentFullText.tsQuery("HS-2026-117")).hasValue("hs & 2026 & 117:*");
        assertThat(DocumentFullText.tsQuery("a' | !b & (c)")).hasValue("a & b & c:*");
        assertThat(DocumentFullText.tsQuery(" -- ")).isEmpty();
    }
}
