package org.opentenancy.communication;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.SequencedSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.opentenancy.shared.template.TemplateFinding;
import org.opentenancy.shared.template.TemplateFinding.Code;
import org.springframework.web.util.HtmlUtils;

/**
 * Renders letter templates (ADR-015): plain text with placeholders {@code {{object.field}}} from a whitelist,
 * paragraphs separated by blank lines and {@code **bold**} as the only formatting. Values are inserted as text; they
 * are never parsed for formatting or evaluated, so user data cannot change the letter. Pure, no I/O.
 */
final class TemplateRenderer {

    private static final Pattern PLACEHOLDER = Pattern.compile("\\{\\{\\s*([A-Za-z]+\\.[A-Za-z]+)\\s*}}");
    /** Anything in double braces; what is no {@link #PLACEHOLDER} is printed as it is. */
    private static final Pattern BRACES = Pattern.compile("\\{\\{(.*?)}}");
    private static final Pattern PARAGRAPH_BREAK = Pattern.compile("\\n\\s*\\n");
    private static final String BOLD = "**";
    /** "Label: {{a.b}}" or "Label: {{a.b}} {{c.d}}" – a label up to a colon, then placeholders only. */
    private static final Pattern FIELD_LINE =
            Pattern.compile("\\s*[^{}:\\n]+:\\s*(\\{\\{\\s*[A-Za-z]+\\.[A-Za-z]+\\s*}}[\\s,]*)+");

    private TemplateRenderer() {
    }

    /** A run of text, bold or not; the text can contain line breaks. */
    record Span(String text, boolean bold) {
    }

    record Paragraph(List<Span> spans) {

        String plain() {
            return spans.stream().map(Span::text).collect(Collectors.joining());
        }
    }

    /** The letter text; {@code missing} lists placeholders without value (rendered as empty text). */
    record Rendered(String subject, List<Paragraph> paragraphs, SequencedSet<String> missing) {

        /** Plain text, e.g. for the email body. */
        String plainText() {
            return paragraphs.stream().map(Paragraph::plain).collect(Collectors.joining("\n\n"));
        }

        /** Simple HTML for the email body, escaped. */
        String html() {
            StringBuilder html = new StringBuilder();
            for (Paragraph paragraph : paragraphs) {
                html.append("<p>");
                for (Span span : paragraph.spans()) {
                    String text = HtmlUtils.htmlEscape(span.text()).replace("\n", "<br>");
                    html.append(span.bold() ? "<strong>" + text + "</strong>" : text);
                }
                html.append("</p>\n");
            }
            return html.toString();
        }

        @Override
        public String toString() {
            return "Rendered[paragraphs=" + paragraphs.size() + ", redacted]";
        }
    }

    /** The placeholders used in the text, in order of appearance. */
    static SequencedSet<String> placeholders(String text) {
        SequencedSet<String> keys = new LinkedHashSet<>();
        Matcher matcher = PLACEHOLDER.matcher(text);
        while (matcher.find()) {
            keys.add(matcher.group(1));
        }
        return keys;
    }

    /** Placeholders that the category does not offer (rejected when a template is saved). */
    static List<String> unknown(String text, TemplateCategory category) {
        List<String> allowed = Placeholders.of(category);
        return placeholders(text).stream().filter(key -> !allowed.contains(key)).toList();
    }

    /**
     * Findings with line and column for the editor (requirement 054): unknown placeholders are errors (they are
     * refused on save), braces that are no placeholder and unpaired {@code **} are warnings (printed as they are).
     */
    static List<TemplateFinding> findings(String text, TemplateCategory category) {
        List<String> allowed = Placeholders.of(category);
        String normalized = text.replace("\r\n", "\n").replace('\r', '\n');
        List<TemplateFinding> findings = new ArrayList<>();
        Matcher braces = BRACES.matcher(normalized);
        while (braces.find()) {
            int[] at = position(normalized, braces.start());
            Matcher placeholder = PLACEHOLDER.matcher(braces.group());
            if (!placeholder.matches()) {
                findings.add(TemplateFinding.warning(at[0], at[1], Code.MALFORMED_PLACEHOLDER,
                        Map.of("name", braces.group())));
            } else if (!allowed.contains(placeholder.group(1))) {
                findings.add(TemplateFinding.error(at[0], at[1], Code.UNKNOWN_PLACEHOLDER,
                        Map.of("name", placeholder.group(1))));
            }
        }
        Matcher paragraphs = Pattern.compile("(?s)(.+?)(?:\\n\\s*\\n|$)").matcher(normalized);
        while (paragraphs.find()) {
            String block = paragraphs.group(1);
            int last = block.lastIndexOf(BOLD);
            if (last >= 0 && block.split(Pattern.quote(BOLD), -1).length % 2 == 0) {
                int[] at = position(normalized, paragraphs.start(1) + last);
                findings.add(TemplateFinding.warning(at[0], at[1], Code.UNPAIRED_BOLD, Map.of()));
            }
        }
        findings.sort(java.util.Comparator.comparingInt(TemplateFinding::line)
                .thenComparingInt(TemplateFinding::column));
        return List.copyOf(findings);
    }

    private static int[] position(String text, int offset) {
        int line = 1;
        int column = 1;
        for (int i = 0; i < offset; i++) {
            if (text.charAt(i) == '\n') {
                line++;
                column = 1;
            } else {
                column++;
            }
        }
        return new int[] {line, column};
    }

    static Rendered render(String subject, String body, Map<String, String> values) {
        SequencedSet<String> missing = new LinkedHashSet<>();
        String renderedSubject = fill(subject, values, missing).strip();
        List<Paragraph> paragraphs = new ArrayList<>();
        String normalized = body.replace("\r\n", "\n").replace('\r', '\n').strip();
        for (String paragraph : PARAGRAPH_BREAK.split(normalized)) {
            String block = withoutEmptyLines(paragraph, values);
            if (block.isBlank()) {
                continue;
            }
            List<Span> spans = new ArrayList<>();
            String[] parts = block.strip().split(Pattern.quote(BOLD), -1);
            // An unpaired "**" at the end stays as text.
            int pairs = parts.length % 2 == 1 ? parts.length : parts.length - 1;
            for (int i = 0; i < parts.length; i++) {
                String text = i < pairs ? parts[i] : BOLD + parts[i];
                String filled = fill(text, values, missing);
                if (!filled.isEmpty()) {
                    spans.add(new Span(filled, i < pairs && i % 2 == 1));
                }
            }
            if (!spans.isEmpty()) {
                paragraphs.add(new Paragraph(List.copyOf(spans)));
            }
        }
        return new Rendered(renderedSubject, List.copyOf(paragraphs), missing);
    }

    /**
     * Leaves out a field line – "Label: {{placeholder}}", optionally bold, e.g. "**Cost limit:** {{ticket.costLimit}}"
     * – when all its placeholders are without value (requirement 121); such placeholders are not reported as missing.
     * Every other line stays, so a sentence never loses a part silently and a missing value is still reported.
     */
    private static String withoutEmptyLines(String block, Map<String, String> values) {
        List<String> kept = new ArrayList<>();
        for (String line : block.split("\n", -1)) {
            if (!emptyFieldLine(line, values)) {
                kept.add(line);
            }
        }
        return String.join("\n", kept);
    }

    private static boolean emptyFieldLine(String line, Map<String, String> values) {
        if (!FIELD_LINE.matcher(line.replace(BOLD, "")).matches()) {
            return false;
        }
        Matcher matcher = PLACEHOLDER.matcher(line);
        while (matcher.find()) {
            String value = values.get(matcher.group(1));
            if (value != null && !value.isBlank()) {
                return false;
            }
        }
        return true;
    }

    private static String fill(String text, Map<String, String> values, SequencedSet<String> missing) {
        Matcher matcher = PLACEHOLDER.matcher(text);
        StringBuilder out = new StringBuilder();
        while (matcher.find()) {
            String value = values.get(matcher.group(1));
            if (value == null || value.isBlank()) {
                missing.add(matcher.group(1));
                value = "";
            }
            matcher.appendReplacement(out, Matcher.quoteReplacement(value));
        }
        matcher.appendTail(out);
        return out.toString();
    }
}
