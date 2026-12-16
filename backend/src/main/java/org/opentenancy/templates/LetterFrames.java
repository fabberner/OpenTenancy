package org.opentenancy.templates;

import java.util.ArrayList;
import java.util.Base64;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import org.opentenancy.shared.api.ConflictException;
import org.opentenancy.shared.api.ProblemCodes;
import org.opentenancy.shared.pdf.PageFrame;
import org.opentenancy.shared.template.SafeTemplateEngine;
import org.opentenancy.shared.template.TemplateChecker;
import org.opentenancy.shared.template.TemplateFinding;
import org.opentenancy.templates.LayoutTemplates.Part;
import org.opentenancy.templates.LetterLayout.LogoPosition;
import org.opentenancy.templates.LetterLayoutRepository.Names;
import org.opentenancy.templates.TemplateImageRepository.Image;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.util.HtmlUtils;

/**
 * The frame of every generated PDF in the letter layout of the organization (requirement 055): letters get the
 * letterhead, the address field with sender line and the information block on the first page; documents without
 * recipient (statements of a community, minutes, protocols) the letterhead and the information block. Every page gets
 * the footer, following pages the small header.
 */
@Service
@Transactional(readOnly = true)
public class LetterFrames {

    /** A line of the information block, e.g. "Datum" – "01.03.2027"; an empty label shows the value alone. */
    public record InfoRow(String label, String value) {

        /** The date of the letter, labelled in the language of the document. */
        public static InfoRow date(String formatted, Locale locale) {
            return new InfoRow(Locale.GERMAN.getLanguage().equals(locale.getLanguage()) ? "Datum" : "Date",
                    formatted);
        }
    }

    /** What the frame shows besides the layout: the recipient (null for documents) and the information block. */
    record Content(List<String> recipient, List<InfoRow> info) {

        @Override
        public String toString() {
            return "Content[redacted]";
        }
    }

    /**
     * The unsaved layout of a preview with a real record (requirement 217, L54): while bound, documents are framed in
     * it instead of the stored one.
     */
    static final ScopedValue<LetterLayout> PREVIEW_LAYOUT = ScopedValue.newInstance();

    private final LetterLayoutRepository layouts;
    private final TemplateImageRepository images;
    private final SafeTemplateEngine engine;

    LetterFrames(LetterLayoutRepository layouts, TemplateImageRepository images, SafeTemplateEngine engine) {
        this.layouts = layouts;
        this.images = images;
        this.engine = engine;
    }

    /** The frame of a letter to the recipient (address lines) with the information block. */
    public PageFrame letter(List<String> recipient, List<InfoRow> info, Locale locale) {
        return build(current(), new Content(List.copyOf(recipient), List.copyOf(info)), locale);
    }

    /** The frame of a document without recipient (letterhead, information block, footer). */
    public PageFrame document(List<InfoRow> info, Locale locale) {
        return build(current(), new Content(null, List.copyOf(info)), locale);
    }

    /**
     * Checks the stored layout (letterhead, following header, footer, CSS), so a run stops before its first document
     * (requirement 217, L41): {@code TEMPLATE_BROKEN} with the property {@code template = LAYOUT}.
     */
    // A refusal must not mark the caller's transaction rollback-only (the dunning approval answers 409).
    @Transactional(readOnly = true, noRollbackFor = ConflictException.class)
    public void requireUsable() {
        build(current(), new Content(null, List.of()), Locale.GERMANY);
    }

    private LetterLayout current() {
        if (PREVIEW_LAYOUT.isBound()) {
            return PREVIEW_LAYOUT.get();
        }
        return layouts.find().map(LetterLayoutRepository.Stored::layout).orElseGet(LetterLayout::shipped);
    }

    /** The frame with a given layout, also an unsaved one for the preview. */
    PageFrame build(LetterLayout layout, Content content, Locale locale) {
        Names names = layouts.names();
        Set<String> wanted = new LinkedHashSet<>(LayoutTemplates.referencedImages(layout));
        Map<String, Image> library = new LinkedHashMap<>(images.byNames(wanted));
        String logo = layout.logoImageId() == null ? null
                : images.byId(layout.logoImageId()).map(LetterFrames::dataUri).orElse(null);

        Map<Part, String> rendered = new EnumMap<>(Part.class);
        var variables = LayoutTemplates.variables(library.keySet());
        Map<String, Object> data = data(layout, names, logo, library);
        for (Part part : List.of(Part.LETTERHEAD, Part.FOLLOW_HEADER, Part.FOOTER)) {
            TemplateChecker.Result checked = TemplateChecker.check(LayoutTemplates.source(layout, part), variables);
            if (!checked.ok()) {
                throw broken(part, checked.findings());
            }
            rendered.put(part, engine.render(checked.template().orElseThrow(), data, locale));
        }
        String css = LayoutTemplates.source(layout, Part.CSS);
        List<TemplateFinding> cssFindings = TemplateChecker.checkStyleSheet(css);
        if (cssFindings.stream().anyMatch(TemplateFinding::isError)) {
            throw broken(Part.CSS, cssFindings);
        }
        return new PageFrame(LayoutTemplates.FRAME_CSS + generatedCss(layout, locale) + css,
                html(layout, names, content, rendered));
    }

    private static Map<String, Object> data(LetterLayout layout, Names names, String logo,
            Map<String, Image> library) {
        Map<String, Object> l = new LinkedHashMap<>();
        l.put("name", names.sender());
        l.put("senderLine", senderLine(layout, names));
        l.put("logo", logo);
        l.put("letterheadClass", "ot-letterhead-inner "
                + (layout.logoPosition() == LogoPosition.LEFT ? "ot-logo-left" : "ot-logo-right"));
        l.put("hasFooterColumns", !layout.footerColumns().isEmpty());
        l.put("footerColumns", layout.footerColumns().stream()
                .map(lines -> Map.<String, Object>of("lines", lines)).toList());
        l.put("pageNumbers", layout.pageNumbers());
        Map<String, Object> imageData = new LinkedHashMap<>();
        library.forEach((name, image) -> imageData.put(name, dataUri(image)));
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("layout", l);
        data.put("images", imageData);
        return data;
    }

    private static String senderLine(LetterLayout layout, Names names) {
        return layout.senderLine() == null || layout.senderLine().isBlank() ? names.sender() : layout.senderLine();
    }

    private static String generatedCss(LetterLayout layout, Locale locale) {
        boolean german = Locale.GERMAN.getLanguage().equals(locale.getLanguage());
        String accent = layout.accentColor();
        return """
                .ot-letterhead-name { color: %1$s; }
                .ot-frame-follow { border-bottom-color: %1$s; }
                .ot-frame-footer { border-top-color: %1$s; }
                .ot-page-number::after { content: "%2$s " counter(page) " %3$s " counter(pages); }
                """.formatted(accent, german ? "Seite" : "Page", german ? "von" : "of");
    }

    private static String html(LetterLayout layout, Names names, Content content, Map<Part, String> rendered) {
        StringBuilder html = new StringBuilder();
        html.append("<div class=\"ot-frame-footer\">").append(rendered.get(Part.FOOTER)).append("</div>");
        html.append("<div class=\"ot-frame-follow\">").append(rendered.get(Part.FOLLOW_HEADER)).append("</div>");
        boolean letter = content.recipient() != null;
        html.append("<div class=\"ot-frame-first ").append(letter ? "ot-frame-letter" : "ot-frame-document")
                .append("\">");
        html.append("<div class=\"ot-letterhead\">").append(rendered.get(Part.LETTERHEAD)).append("</div>");
        if (letter) {
            html.append("<div class=\"ot-address\"><div class=\"ot-sender-line\">")
                    .append(escape(senderLine(layout, names))).append("</div><div class=\"ot-recipient\">");
            content.recipient().forEach(line -> html.append("<div>").append(escape(line)).append("</div>"));
            html.append("</div></div>");
        }
        if (!content.info().isEmpty()) {
            html.append("<div class=\"ot-info\"><table>");
            for (InfoRow row : content.info()) {
                html.append("<tr>");
                if (row.label() == null || row.label().isBlank()) {
                    html.append("<td colspan=\"2\">").append(escape(row.value())).append("</td>");
                } else {
                    html.append("<td class=\"ot-info-label\">").append(escape(row.label())).append("</td><td>")
                            .append(escape(row.value())).append("</td>");
                }
                html.append("</tr>");
            }
            html.append("</table></div>");
        }
        if (letter && layout.foldMarks()) {
            html.append("<div class=\"ot-mark ot-fold-1\"></div><div class=\"ot-mark ot-punch\"></div>"
                    + "<div class=\"ot-mark ot-fold-2\"></div>");
        }
        html.append("</div>");
        return html.toString();
    }

    private static String escape(String text) {
        return text == null ? "" : HtmlUtils.htmlEscape(text, "UTF-8");
    }

    static String dataUri(Image image) {
        return "data:" + image.mediaType() + ";base64," + Base64.getEncoder().encodeToString(image.content());
    }

    /** A stored layout that no longer passes the check (decision 159): the document is not created. */
    private static ConflictException broken(Part part, List<TemplateFinding> findings) {
        List<String> lines = new ArrayList<>();
        findings.stream().filter(TemplateFinding::isError).limit(3)
                .forEach(f -> lines.add("line " + f.line() + ": " + f.code()));
        return new ConflictException(ProblemCodes.TEMPLATE_BROKEN, "The letter layout (" + part.name().toLowerCase(
                Locale.ROOT) + ") has errors and must be fixed in the settings: " + String.join(", ", lines))
                .with("template", "LAYOUT");
    }
}
