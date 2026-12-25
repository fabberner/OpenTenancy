package org.opentenancy.mail;

import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The text of an HTML email (requirement 158): the application never shows the HTML of a received email (scripts,
 * tracking pixels, external images); it shows its text with line breaks. Pure.
 */
final class HtmlText {

    private static final Pattern INVISIBLE = Pattern.compile("(?is)<(script|style|head)[^>]*>.*?</\\1>");
    private static final Pattern BREAKS = Pattern.compile("(?i)<\\s*(br|/p|/div|/li|/tr|/h[1-6])\\s*/?>");
    private static final Pattern TAGS = Pattern.compile("(?s)<[^>]*>");
    private static final Pattern NUMERIC = Pattern.compile("&#(x?[0-9a-fA-F]+);");
    /** Spaces at the end of a line; the look-behind lets a long run of spaces be tried only once. */
    private static final Pattern TRAILING_SPACES = Pattern.compile("(?<![ \\t])[ \\t]+\\n");
    private static final Map<String, String> ENTITIES = Map.of("&nbsp;", " ", "&amp;", "&", "&lt;", "<", "&gt;", ">",
            "&quot;", "\"", "&#39;", "'", "&apos;", "'");

    private HtmlText() {
    }

    static String toText(String html) {
        String text = INVISIBLE.matcher(html).replaceAll("");
        text = BREAKS.matcher(text).replaceAll("\n");
        text = TAGS.matcher(text).replaceAll("");
        for (Map.Entry<String, String> entity : ENTITIES.entrySet()) {
            text = text.replace(entity.getKey(), entity.getValue());
        }
        Matcher numeric = NUMERIC.matcher(text);
        StringBuilder decoded = new StringBuilder();
        while (numeric.find()) {
            String value = numeric.group(1);
            int code = value.startsWith("x") || value.startsWith("X") ? Integer.parseInt(value.substring(1), 16)
                    : Integer.parseInt(value);
            numeric.appendReplacement(decoded, Matcher.quoteReplacement(new String(Character.toChars(code))));
        }
        numeric.appendTail(decoded);
        return TRAILING_SPACES.matcher(decoded).replaceAll("\n").replaceAll("\\n{3,}", "\n\n").strip();
    }
}
