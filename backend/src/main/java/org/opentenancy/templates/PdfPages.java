package org.opentenancy.templates;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

import javax.imageio.ImageIO;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.opentenancy.shared.pdf.PdfLimits;

/** The first pages of a PDF as PNG data URIs, for previews in the browser (requirements 055, 056). */
final class PdfPages {

    private static final int DPI = 80;
    private static final int MAX_PAGES = 3;

    private PdfPages() {
    }

    static List<String> images(byte[] file) {
        List<String> pages = new ArrayList<>();
        try {
            PdfLimits.check(file);
        } catch (PdfLimits.TooLargeException e) {
            throw new UncheckedIOException(e);
        }
        try (PDDocument document = Loader.loadPDF(file)) {
            PDFRenderer renderer = new PDFRenderer(document);
            for (int i = 0; i < Math.min(document.getNumberOfPages(), MAX_PAGES); i++) {
                BufferedImage image = renderer.renderImageWithDPI(i, DPI);
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                ImageIO.write(image, "png", out);
                pages.add("data:image/png;base64," + Base64.getEncoder().encodeToString(out.toByteArray()));
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return pages;
    }
}
