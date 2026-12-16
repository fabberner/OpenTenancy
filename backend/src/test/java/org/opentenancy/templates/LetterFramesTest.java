package org.opentenancy.templates;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

import org.opentenancy.shared.api.ConflictException;
import org.opentenancy.shared.pdf.PageFrame;
import org.opentenancy.shared.pdf.PdfRenderer;
import org.opentenancy.shared.template.ExampleData;
import org.opentenancy.shared.template.SafeTemplateEngine;
import org.opentenancy.templates.LetterFrames.Content;
import org.opentenancy.templates.LetterFrames.InfoRow;
import org.opentenancy.templates.LetterLayout.LogoPosition;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.pdfbox.text.TextPosition;
import org.junit.jupiter.api.Test;

/**
 * The frame of the letter layout (requirement 055): DIN 5008 positions, letterhead on the first page only, footer and
 * page numbers on every page, escaping, and a broken own template stopping the document (decision 159).
 */
class LetterFramesTest {

    private static final double MM = 72 / 25.4;

    private LetterLayout stored = LetterLayout.shipped();

    private final LetterLayoutRepository layouts = new LetterLayoutRepository(null, null) {
        @Override
        Optional<Stored> find() {
            return Optional.of(new Stored(stored, 0));
        }

        @Override
        Names names() {
            return new Names("Demo Property Management A", "Demo Hausverwaltung A");
        }
    };

    private final TemplateImageRepository images = new TemplateImageRepository(null) {
        @Override
        Map<String, Image> byNames(Collection<String> names) {
            return names.contains("signature")
                    ? Map.of("signature", new Image("signature", "image/png", png()))
                    : Map.of();
        }

        @Override
        Optional<Image> byId(long id) {
            return Optional.of(new Image("logo", "image/png", png()));
        }
    };

    private final LetterFrames frames = new LetterFrames(layouts, images, new SafeTemplateEngine());
    private final PdfRenderer pdf = new PdfRenderer();

    private static byte[] png() {
        return java.util.Base64.getDecoder().decode(ExampleData.EXAMPLE_IMAGE.substring(
                ExampleData.EXAMPLE_IMAGE.indexOf(',') + 1));
    }

    private byte[] letter(PageFrame frame, int paragraphs) {
        List<String> text = new ArrayList<>();
        for (int i = 0; i < paragraphs; i++) {
            text.add("Absatz " + i + " mit einem längeren Beispieltext, der die Seite füllt und zeigt, wie der Brief"
                    + " umbricht und auf der nächsten Seite weitergeht, mit Kopfzeile und Fußzeile.");
        }
        return pdf.render("layout-sample", Map.of("subject", "Betreff des Briefs", "paragraphs", text),
                Locale.GERMANY, frame);
    }

    @Test
    void placesAddressAndInformationAtTheDinPositionsAndRepeatsTheFooter() throws IOException {
        stored = new LetterLayout(1L, LogoPosition.RIGHT, "Demo Hausverwaltung A · Lindenstraße 12 · 10115 Berlin",
                List.of(List.of("Demo Hausverwaltung A GmbH", "Lindenstraße 12"), List.of("IBAN DE02 1203 0000")),
                "#1f4e79", true, true, null, null, null, null);
        PageFrame frame = frames.letter(List.of("Frau Mia <Beispiel>", "Musterweg 3", "10115 Berlin"),
                List.of(new InfoRow("Datum", "01.03.2027"), new InfoRow("Mietvertrag", "M-000001")), Locale.GERMANY);

        byte[] file = letter(frame, 30);
        Files.write(Path.of("build", "letter-frame-sample.pdf"), file);

        try (PDDocument document = Loader.loadPDF(file)) {
            assertThat(document.getNumberOfPages()).isGreaterThanOrEqualTo(2);
            Positions page1 = Positions.of(document, 1);
            Positions page2 = Positions.of(document, 2);

            // Address field: 45 mm from the top, 20 mm from the left; recipient text from 25 mm (with padding).
            TextPosition recipient = page1.first("Frau Mia <Beispiel>");
            assertThat(recipient.getXDirAdj() / MM).isBetween(24.5, 25.5);
            assertThat(recipient.getYDirAdj() / MM).isBetween(62.0, 72.0);
            TextPosition sender = page1.first("Demo Hausverwaltung A · Lindenstraße 12");
            assertThat(sender.getYDirAdj() / MM).isBetween(50.0, 62.0);
            // Information block at 125 mm.
            assertThat(page1.first("Datum").getXDirAdj() / MM).isBetween(124.5, 125.5);
            // The text starts below the address field.
            assertThat(page1.first("Betreff des Briefs").getYDirAdj() / MM).isBetween(95.0, 110.0);
            // Footer with page number on every page; the header of following pages only from page 2.
            assertThat(page1.text()).contains("IBAN DE02 1203 0000").contains("Seite 1 von");
            assertThat(page1.first("IBAN DE02 1203 0000").getYDirAdj() / MM).isGreaterThan(265.0);
            assertThat(page2.text()).contains("IBAN DE02 1203 0000").contains("Seite 2 von")
                    .contains("Demo Hausverwaltung A").doesNotContain("Musterweg 3");
            assertThat(page2.first("Demo Hausverwaltung A").getYDirAdj() / MM).isLessThan(20.0);
        }
    }

    @Test
    void documentsWithoutRecipientShowTheLetterheadNameAndInformation() throws IOException {
        PageFrame frame = frames.document(List.of(new InfoRow("", "01.04.2027")), Locale.UK);

        byte[] file = letter(frame, 2);
        Files.write(Path.of("build", "document-frame-sample.pdf"), file);
        Files.writeString(Path.of("build", "document-frame-sample.html"), frame.html());
        try (PDDocument document = Loader.loadPDF(file)) {
            String text = new PDFTextStripper().getText(document);
            assertThat(text).contains("Demo Hausverwaltung A").contains("01.04.2027").contains("Page 1 of 1");
        }
    }

    @Test
    void ownHtmlCanUseLibraryImagesAndOwnCss() {
        stored = new LetterLayout(null, LogoPosition.LEFT, null, List.of(), "#000000", false, false,
                "<div class=\"head\"><img th:src=\"${images.signature}\" alt=\"\" /> [[${layout.name}]]</div>", null,
                null, ".head { color: #336699; }");

        PageFrame frame = frames.letter(List.of("Herr Max Muster"), List.of(), Locale.GERMANY);

        assertThat(frame.html()).contains("<img src=\"data:image/png;base64,").contains("Demo Hausverwaltung A");
        assertThat(frame.css()).endsWith(".head { color: #336699; }").doesNotContain("Seite \" counter(page)"
                + " \"von\"");
        assertThat(letter(frame, 1)).isNotEmpty();
    }

    @Test
    void escapesRecipientAndInformation() {
        PageFrame frame = frames.letter(List.of("<b>Frau</b> & Co"), List.of(new InfoRow("<i>", "\"x\"")),
                Locale.GERMANY);

        assertThat(frame.html()).contains("&lt;b&gt;Frau&lt;/b&gt; &amp; Co").contains("&lt;i&gt;")
                .doesNotContain("<b>Frau");
    }

    @Test
    void aBrokenOwnTemplateStopsTheDocument() {
        stored = new LetterLayout(null, LogoPosition.RIGHT, null, List.of(), "#000000", false, true,
                "<p th:text=\"${layout.unknown}\">x</p>", null, null, null);

        assertThatThrownBy(() -> frames.letter(List.of("Herr Max Muster"), List.of(), Locale.GERMANY))
                .isInstanceOf(ConflictException.class).hasMessageContaining("TEMPLATE_BROKEN");
    }

    @Test
    void contentHidesPersonalData() {
        assertThat(new Content(List.of("Frau Mia Beispiel"), List.of()).toString()).doesNotContain("Mia");
    }

    /** The text positions of one page. */
    private record Positions(List<List<TextPosition>> lines, String text) {

        static Positions of(PDDocument document, int page) throws IOException {
            List<List<TextPosition>> lines = new ArrayList<>();
            PDFTextStripper stripper = new PDFTextStripper() {
                @Override
                protected void writeString(String text, List<TextPosition> positions) throws IOException {
                    lines.add(positions);
                    super.writeString(text, positions);
                }
            };
            stripper.setStartPage(page);
            stripper.setEndPage(page);
            String text = stripper.getText(document);
            return new Positions(lines, text);
        }

        TextPosition first(String start) {
            return lines.stream().filter(l -> join(l).startsWith(start)).findFirst()
                    .orElseThrow(() -> new AssertionError("Not found: " + start + " in " + text)).getFirst();
        }

        private static String join(List<TextPosition> positions) {
            StringBuilder s = new StringBuilder();
            positions.forEach(p -> s.append(p.getUnicode()));
            return s.toString();
        }
    }
}
