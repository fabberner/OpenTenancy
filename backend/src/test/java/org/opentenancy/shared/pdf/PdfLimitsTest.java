package org.opentenancy.shared.pdf;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.zip.DeflaterOutputStream;

import org.junit.jupiter.api.Test;

/** PDFs whose streams unpack to far too much are refused before PDFBox reads them. */
class PdfLimitsTest {

    private static final int LIMIT = 100_000;

    @Test
    void acceptsAGeneratedPdf() {
        byte[] pdf = new PdfRenderer().pdf("<html><body><p>Rechnung</p></body></html>");

        assertThatCode(() -> PdfLimits.check(pdf)).doesNotThrowAnyException();
    }

    @Test
    void refusesAStreamAboveTheLimit() throws IOException {
        byte[] pdf = pdf(packed(new byte[LIMIT + 1]));

        assertThatThrownBy(() -> PdfLimits.check(pdf, LIMIT, 10L * LIMIT))
                .isInstanceOf(PdfLimits.TooLargeException.class);
        assertThatCode(() -> PdfLimits.check(pdf, 2L * LIMIT, 10L * LIMIT)).doesNotThrowAnyException();
    }

    @Test
    void refusesAStreamPackedTwice() throws IOException {
        byte[] pdf = pdf(packed(packed(new byte[LIMIT + 1])));

        assertThatThrownBy(() -> PdfLimits.check(pdf, LIMIT, 10L * LIMIT))
                .isInstanceOf(PdfLimits.TooLargeException.class);
    }

    @Test
    void refusesManyStreamsAboveTheTotal() throws IOException {
        byte[] stream = packed(new byte[LIMIT]);
        byte[] pdf = pdf(stream, stream, stream);

        assertThatThrownBy(() -> PdfLimits.check(pdf, LIMIT, 2L * LIMIT))
                .isInstanceOf(PdfLimits.TooLargeException.class);
    }

    private static byte[] packed(byte[] content) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (DeflaterOutputStream deflater = new DeflaterOutputStream(out)) {
            deflater.write(content);
        }
        return out.toByteArray();
    }

    private static byte[] pdf(byte[]... streams) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write("%PDF-1.7\n".getBytes(StandardCharsets.US_ASCII));
        for (byte[] stream : streams) {
            out.write("<< /Filter /FlateDecode >>\nstream\r\n".getBytes(StandardCharsets.US_ASCII));
            out.write(stream);
            out.write("\nendstream\n".getBytes(StandardCharsets.US_ASCII));
        }
        return out.toByteArray();
    }
}
