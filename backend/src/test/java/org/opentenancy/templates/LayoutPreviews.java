package org.opentenancy.templates;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;

import org.opentenancy.shared.tenant.TenantContext;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.context.ApplicationContext;

/**
 * The text of the layout preview with a real record (requirement 217, L54), for the integration tests of the modules
 * that contribute the records: the endpoint returns page images, this returns the text of the same PDF.
 */
public final class LayoutPreviews {

    private LayoutPreviews() {
    }

    /** An unsaved layout with the given footer, otherwise shipped. */
    public static LetterLayout withFooter(String footerLine) {
        return new LetterLayout(null, LetterLayout.LogoPosition.RIGHT, null, List.of(List.of(footerLine)), "#000000",
                false, true, null, null, null, null);
    }

    /** The text of the record's letter in the layout, rendered as the preview renders it. */
    public static String text(ApplicationContext context, long tenant, LetterLayout layout,
            LayoutSampleSource.Kind kind, long recordId) {
        LetterLayoutService service = context.getBean(LetterLayoutService.class);
        byte[] pdf = TenantContext.callWithTenant(tenant, () -> service.previewPdf(layout, kind, recordId));
        try (PDDocument document = Loader.loadPDF(pdf)) {
            return new PDFTextStripper().getText(document).replaceAll("[\\s\\u00A0\\u202F]+", " ");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
