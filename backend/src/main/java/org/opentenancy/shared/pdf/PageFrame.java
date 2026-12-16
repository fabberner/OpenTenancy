package org.opentenancy.shared.pdf;

/**
 * The letter layout around a document (requirement 055): CSS added after the document's own styles (page margins,
 * letterhead, footer) and HTML placed at the start of the body (running header and footer, first-page block with
 * letterhead, address field and information block); the document's own content is wrapped in
 * {@code <div class="ot-frame-content">}, so the frame CSS can indent it. Built by the templates module from checked templates.
 */
public record PageFrame(String css, String html) {

    /** No frame: the document as it is. */
    public static final PageFrame NONE = new PageFrame("", "");

    @Override
    public String toString() {
        return "PageFrame[redacted]";
    }
}
