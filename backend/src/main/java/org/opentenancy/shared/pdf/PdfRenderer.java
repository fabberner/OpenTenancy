package org.opentenancy.shared.pdf;

import java.awt.color.ColorSpace;
import java.awt.color.ICC_Profile;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.openhtmltopdf.pdfboxout.PdfRendererBuilder;
import com.openhtmltopdf.outputdevice.helper.BaseRendererBuilder.FontStyle;
import org.apache.pdfbox.io.RandomAccessReadBuffer;
import org.apache.pdfbox.multipdf.PDFMergerUtility;
import org.springframework.stereotype.Component;
import org.thymeleaf.TemplateEngine;
import org.thymeleaf.context.Context;
import org.thymeleaf.templatemode.TemplateMode;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;

/**
 * Renders Thymeleaf templates from {@code templates/pdf/} to PDF/A-2b with OpenHTMLtoPDF (ADR-005). The Liberation
 * Sans font is embedded; templates must not reference external resources (none are loaded), images are embedded as
 * data URIs.
 */
@Component
public class PdfRenderer {

    /** Font family name to use in the templates' CSS. */
    public static final String FONT_FAMILY = "Liberation Sans";

    private static final String FONT_PATH = "liberation/LiberationSans-";
    private static final Pattern BODY = Pattern.compile("<body\\b[^>]*>");
    private static final Pattern HTML_OPEN = Pattern.compile("<html\\b[^>]*>", Pattern.CASE_INSENSITIVE);

    private final TemplateEngine engine;
    private final byte[] colorProfile;

    public PdfRenderer() {
        ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/pdf/");
        resolver.setSuffix(".html");
        resolver.setTemplateMode(TemplateMode.HTML);
        resolver.setCharacterEncoding("UTF-8");
        resolver.setCacheable(true);
        engine = new TemplateEngine();
        engine.setTemplateResolver(resolver);
        colorProfile = ICC_Profile.getInstance(ColorSpace.CS_sRGB).getData();
    }

    /** The HTML of a template, e.g. for tests. Variables are escaped by Thymeleaf. */
    public String html(String template, Map<String, Object> variables, Locale locale) {
        return engine.process(template, new Context(locale, variables));
    }

    public byte[] render(String template, Map<String, Object> variables, Locale locale) {
        return pdf(html(template, variables, locale));
    }

    /** A document in the letter layout of the organization (requirement 055). */
    public byte[] render(String template, Map<String, Object> variables, Locale locale, PageFrame frame) {
        return pdf(framed(html(template, variables, locale), frame));
    }

    /** The HTML of a document in a frame, e.g. for tests. */
    public String html(String template, Map<String, Object> variables, Locale locale, PageFrame frame) {
        return framed(html(template, variables, locale), frame);
    }

    /**
     * Adds the frame's CSS at the end of the head and its HTML at the start of the body. Own templates without
     * {@code <head>} or {@code <body>} (requirement 056) get them.
     */
    public static String framed(String html, PageFrame frame) {
        if (frame.css().isEmpty() && frame.html().isEmpty()) {
            return html;
        }
        String document = complete(html);
        Matcher body = BODY.matcher(document);
        int head = document.indexOf("</head>");
        body.find();
        int end = document.lastIndexOf("</body>");
        // The document's content is wrapped, so the frame can indent it (the page margins hold the fold marks).
        return document.substring(0, head) + "<style>" + frame.css() + "</style>"
                + document.substring(head, body.end()) + frame.html() + "<div class=\"ot-frame-content\">"
                + document.substring(body.end(), end) + "</div>" + document.substring(end);
    }

    /** The document with head and body, in this order. */
    private static String complete(String html) {
        Matcher body = BODY.matcher(html);
        boolean hasBody = body.find() && html.lastIndexOf("</body>") > body.end();
        int head = html.indexOf("</head>");
        if (hasBody && head >= 0 && head < body.start()) {
            return html;
        }
        Matcher open = HTML_OPEN.matcher(html);
        String start = open.find() ? html.substring(0, open.end()) : "<html>";
        String rest = open.find(0) ? html.substring(open.end()) : html;
        rest = rest.replaceFirst("(?is)</html>\\s*$", "");
        String headPart = "<head></head>";
        int headStart = rest.indexOf("<head");
        int headEnd = rest.indexOf("</head>");
        if (headStart >= 0 && headEnd > headStart) {
            headPart = rest.substring(headStart, headEnd + "</head>".length());
            rest = rest.substring(0, headStart) + rest.substring(headEnd + "</head>".length());
        }
        if (!hasBody) {
            rest = "<body>" + rest + "</body>";
        }
        return start + headPart + rest + "</html>";
    }

    /** A PDF/A-2b of finished HTML, e.g. of a checked template (ADR-027). */
    public byte[] pdf(String html) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try {
            PdfRendererBuilder builder = new PdfRendererBuilder();
            builder.useFastMode();
            builder.usePdfAConformance(PdfRendererBuilder.PdfAConformance.PDFA_2_B);
            builder.useColorProfile(colorProfile);
            builder.useFont(() -> font("Regular"), FONT_FAMILY, 400, FontStyle.NORMAL, true);
            builder.useFont(() -> font("Bold"), FONT_FAMILY, 700, FontStyle.NORMAL, true);
            builder.useFont(() -> font("Italic"), FONT_FAMILY, 400, FontStyle.ITALIC, true);
            // No resources are loaded from anywhere: templates are self-contained; only embedded images
            // (data URIs, e.g. photos and signatures of handover protocols) are allowed.
            builder.useUriResolver((baseUri, uri) -> uri != null && uri.startsWith("data:image/") ? uri : null);
            builder.withHtmlContent(html, null);
            builder.toStream(out);
            builder.run();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return out.toByteArray();
    }

    /** Several PDFs as one file, e.g. letters for printing. */
    public static byte[] merge(List<byte[]> pdfs) {
        PDFMergerUtility merger = new PDFMergerUtility();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try {
            for (byte[] file : pdfs) {
                merger.addSource(new RandomAccessReadBuffer(file));
            }
            merger.setDestinationStream(out);
            merger.mergeDocuments(null);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return out.toByteArray();
    }

    private static InputStream font(String style) {
        InputStream in = PdfRenderer.class.getClassLoader().getResourceAsStream(FONT_PATH + style + ".ttf");
        if (in == null) {
            throw new IllegalStateException("Font not found: " + style);
        }
        return in;
    }
}
