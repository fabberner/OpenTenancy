package org.opentenancy.documents;

import java.io.IOException;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.io.RandomAccessReadBuffer;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException;
import org.apache.pdfbox.text.PDFTextStripper;
import org.opentenancy.shared.pdf.PdfLimits;

/**
 * Reads the text layer of a PDF (requirement 167, decision 441): at most {@link #MAX_PAGES} pages. A PDF has enough
 * text when its pages have on average {@link #MIN_LETTERS_PER_PAGE} letters or digits; otherwise it is a scan and goes
 * to text recognition (requirement 168).
 */
final class TextLayerReader {

    /** Pages read and recognized per document (decision 440). */
    static final int MAX_PAGES = 100;
    static final int MIN_LETTERS_PER_PAGE = 20;

    /** The text read, the number of pages of the PDF, and whether the text is enough to skip text recognition. */
    record Result(String text, int pages, boolean enough) {

        @Override
        public String toString() {
            return "Result[pages=" + pages + ", enough=" + enough + ", redacted]";
        }
    }

    /** Thrown for files that cannot be read; the code is stored as problem. */
    static final class Unreadable extends Exception {

        private final String code;

        Unreadable(String code, Throwable cause) {
            super(code, cause);
            this.code = code;
        }

        String code() {
            return code;
        }
    }

    private TextLayerReader() {
    }

    static Result read(byte[] pdf) throws Unreadable {
        try {
            PdfLimits.check(pdf);
        } catch (PdfLimits.TooLargeException e) {
            throw new Unreadable("UNREADABLE", e);
        }
        try (PDDocument document = Loader.loadPDF(new RandomAccessReadBuffer(pdf))) {
            int pages = document.getNumberOfPages();
            PDFTextStripper stripper = new PDFTextStripper();
            stripper.setSortByPosition(true);
            stripper.setStartPage(1);
            stripper.setEndPage(Math.min(pages, MAX_PAGES));
            String text = stripper.getText(document).strip();
            long letters = text.codePoints().filter(Character::isLetterOrDigit).count();
            int read = Math.clamp(pages, 1, MAX_PAGES);
            return new Result(text, pages, letters >= (long) MIN_LETTERS_PER_PAGE * read);
        } catch (InvalidPasswordException e) {
            throw new Unreadable("ENCRYPTED", e);
        } catch (IOException | RuntimeException e) {
            throw new Unreadable("UNREADABLE", e);
        }
    }
}
