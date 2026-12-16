package org.opentenancy.shared.pdf;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** The frame of the letter layout around documents, also own templates without head or body (requirement 056). */
class PdfRendererFrameTest {

    private static final PageFrame FRAME = new PageFrame(".x{}", "<div>frame</div>");

    @Test
    void putsCssIntoTheHeadAndWrapsTheContent() {
        assertThat(PdfRenderer.framed("<html><head><title>t</title></head><body class=\"a\"><p>x</p></body></html>",
                FRAME)).isEqualTo("<html><head><title>t</title><style>.x{}</style></head><body class=\"a\">"
                        + "<div>frame</div><div class=\"ot-frame-content\"><p>x</p></div></body></html>");
    }

    @Test
    void completesDocumentsWithoutHeadOrBody() {
        assertThat(PdfRenderer.framed("<html><body><p>x</p></body></html>", FRAME)).isEqualTo(
                "<html><head><style>.x{}</style></head><body><div>frame</div><div class=\"ot-frame-content\">"
                        + "<p>x</p></div></body></html>");
        assertThat(PdfRenderer.framed("<p>x</p>", FRAME)).isEqualTo("<html><head><style>.x{}</style></head><body>"
                + "<div>frame</div><div class=\"ot-frame-content\"><p>x</p></div></body></html>");
        assertThat(PdfRenderer.framed("<p>x</p>", PageFrame.NONE)).isEqualTo("<p>x</p>");
    }
}
