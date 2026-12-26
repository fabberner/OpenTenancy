package org.opentenancy.shared.text;

import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The text of an HTML email (requirement 158): the application never shows the HTML of a received email (scripts,
 * tracking pixels, external images); it shows its text with line breaks. Anyone can send such an email, so every step
 * reads the text only once, whatever it contains. Pure.
 */
public final class HtmlText {

    private static final Pattern INVISIBLE = Pattern.compile("(?i)<(script|style|head)");
    private static final Map<String, Pattern> INVISIBLE_END = Map.of("script", Pattern.compile("(?i)</script>"),
            "style", Pattern.compile("(?i)</style>"), "head", Pattern.compile("(?i)</head>"));
    private static final Pattern BREAKS = Pattern.compile("(?i)<\\s*(br|/p|/div|/li|/tr|/h[1-6])\\s*/?>");
    private static final Pattern NUMERIC = Pattern.compile("&#([xX]?[0-9a-fA-F]+);");
    /** Spaces at the end of a line; the look-behind lets a long run of spaces be tried only once. */
    private static final Pattern TRAILING_SPACES = Pattern.compile("(?<![ \\t])[ \\t]+\\n");
    /** The usual named entities; {@code &amp;} follows last, so that "&amp;lt;" stays the text "&lt;". */
    private static final Map<String, String> ENTITIES = Map.ofEntries(Map.entry("&nbsp;", " "), Map.entry("&lt;", "<"),
            Map.entry("&gt;", ">"), Map.entry("&quot;", "\""), Map.entry("&apos;", "'"), Map.entry("&auml;", "ä"),
            Map.entry("&ouml;", "ö"), Map.entry("&uuml;", "ü"), Map.entry("&Auml;", "Ä"), Map.entry("&Ouml;", "Ö"),
            Map.entry("&Uuml;", "Ü"), Map.entry("&szlig;", "ß"), Map.entry("&euro;", "€"));

    private HtmlText() {
    }

    public static String toText(String html) {
        String text = withoutInvisible(html);
        text = BREAKS.matcher(text).replaceAll("\n");
        text = withoutTags(text);
        for (Map.Entry<String, String> entity : ENTITIES.entrySet()) {
            text = text.replace(entity.getKey(), entity.getValue());
        }
        Matcher numeric = NUMERIC.matcher(text);
        StringBuilder decoded = new StringBuilder();
        while (numeric.find()) {
            numeric.appendReplacement(decoded, Matcher.quoteReplacement(character(numeric.group(1), numeric.group())));
        }
        numeric.appendTail(decoded);
        return TRAILING_SPACES.matcher(decoded.toString().replace("&amp;", "&")).replaceAll("\n").replaceAll("\\n{3,}", "\n\n").strip();
    }

    /** Without scripts, styles and the head; an element that is never closed stays. */
    private static String withoutInvisible(String html) {
        StringBuilder text = new StringBuilder();
        Set<String> unclosed = new HashSet<>();
        Matcher start = INVISIBLE.matcher(html);
        int copied = 0;
        int from = 0;
        while (start.find(from)) {
            String name = start.group(1).toLowerCase(Locale.ROOT);
            int end = unclosed.contains(name) ? -1 : endOfElement(html, name, start.end());
            if (end < 0) {
                // Without an end from here on, a later element of this name has none either.
                unclosed.add(name);
                from = start.end();
            } else {
                text.append(html, copied, start.start());
                copied = end;
                from = end;
            }
        }
        return text.append(html, copied, html.length()).toString();
    }

    private static int endOfElement(String html, String name, int from) {
        int tagEnd = html.indexOf('>', from);
        if (tagEnd < 0) {
            return -1;
        }
        Matcher end = INVISIBLE_END.get(name).matcher(html);
        return end.find(tagEnd + 1) ? end.end() : -1;
    }

    /** Without everything from a "<" to the next ">"; a "<" without a ">" after it stays. */
    private static String withoutTags(String html) {
        StringBuilder text = new StringBuilder();
        int copied = 0;
        int start = html.indexOf('<');
        int end = html.indexOf('>', Math.max(start, 0));
        while (start >= 0 && end >= 0) {
            text.append(html, copied, start);
            copied = end + 1;
            start = html.indexOf('<', copied);
            end = html.indexOf('>', Math.max(start, copied));
        }
        return text.append(html, copied, html.length()).toString();
    }

    /** The character of a numeric entity such as "8364" or "x20AC"; {@code entity} itself if there is none. */
    private static String character(String number, String entity) {
        boolean hex = number.startsWith("x") || number.startsWith("X");
        int code;
        try {
            code = hex ? Integer.parseInt(number.substring(1), 16) : Integer.parseInt(number);
        } catch (NumberFormatException _) {
            return entity;
        }
        // PostgreSQL stores no NUL, and half a surrogate pair is no character.
        boolean valid = code != 0 && Character.isValidCodePoint(code)
                && Character.getType(code) != Character.SURROGATE;
        return valid ? Character.toString(code) : entity;
    }
}
