package org.opentenancy.templates;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.web.util.HtmlUtils;

/**
 * Subject and plain text of a rendered email template (requirement 056): the subject is the text of
 * {@code <title>}, the body the text of {@code <body>} with paragraphs separated by blank lines. Pure.
 */
final class EmailText {

    private static final Pattern TITLE = Pattern.compile("(?is)<title[^>]*>(.*?)</title>");
    private static final Pattern BODY = Pattern.compile("(?is)<body[^>]*>(.*)</body>");
    private static final Pattern BLOCK_END = Pattern.compile("(?i)</(p|div|h[1-6]|li|tr|table|ul|ol|blockquote)>");
    private static final Pattern BREAK = Pattern.compile("(?i)<br\\s*/?>");
    private static final Pattern TAG = Pattern.compile("(?s)<[^>]+>");
    private static final Pattern COMMENT = Pattern.compile("(?s)<!--.*?-->");

    record Email(String subject, String text) {

        @Override
        public String toString() {
            return "Email[redacted]";
        }
    }

    private EmailText() {
    }

    static Email of(String html) {
        Matcher title = TITLE.matcher(html);
        String subject = title.find() ? inline(title.group(1)) : "";
        Matcher body = BODY.matcher(html);
        String content = body.find() ? body.group(1) : html;
        content = COMMENT.matcher(content).replaceAll("");
        content = BREAK.matcher(content).replaceAll("\n");
        content = BLOCK_END.matcher(content).replaceAll("\n\n");
        content = HtmlUtils.htmlUnescape(TAG.matcher(content).replaceAll(""));
        StringBuilder text = new StringBuilder();
        int blank = 0;
        for (String line : content.split("\n", -1)) {
            String stripped = line.strip();
            if (stripped.isEmpty()) {
                blank++;
                continue;
            }
            if (!text.isEmpty()) {
                text.append(blank > 0 ? "\n\n" : "\n");
            }
            text.append(stripped);
            blank = 0;
        }
        return new Email(subject.length() > 200 ? subject.substring(0, 200) : subject, text.toString());
    }

    private static String inline(String html) {
        return HtmlUtils.htmlUnescape(TAG.matcher(html).replaceAll("")).replaceAll("\\s+", " ").strip();
    }
}
