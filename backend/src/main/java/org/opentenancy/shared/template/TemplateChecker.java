package org.opentenancy.shared.template;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.opentenancy.shared.template.TemplateFinding.Code;
import org.opentenancy.shared.template.TemplateVariable.Kind;
import org.attoparser.AbstractMarkupHandler;
import org.attoparser.MarkupParser;
import org.attoparser.ParseException;
import org.attoparser.config.ParseConfiguration;

/**
 * Checks a template against the restricted template language (ADR-027) and the declared variables of its type. Pure,
 * no I/O; every finding has a line and column. Only a template without errors becomes a {@link CheckedTemplate}.
 *
 * <p>Allowed: {@code th:text}, {@code th:if}, {@code th:unless}, {@code th:each}, {@code th:src} (images),
 * {@code th:class} (also as {@code data-th-*}), {@code <th:block>} and inline {@code [[${…}]]} in text; every
 * expression is a plain variable path, in conditions optionally preceded by {@code not}. Everything else that
 * Thymeleaf would evaluate is refused, as are active elements, event attributes, external URLs and CSS imports.
 */
public final class TemplateChecker {

    /** Longest accepted template source. */
    public static final int MAX_LENGTH = 200_000;

    /** Loops inside each other; the shipped templates need three. */
    static final int MAX_NESTED_LOOPS = 4;

    private static final String PATH = "[A-Za-z]\\w*+(?:\\.[A-Za-z]\\w*+)*+";
    private static final Pattern VALUE = Pattern.compile("\\s*\\$\\{\\s*(" + PATH + ")\\s*}\\s*");
    private static final Pattern CONDITION = Pattern.compile("\\s*(?:not\\s+)?\\$\\{\\s*(" + PATH + ")\\s*}\\s*");
    private static final Pattern EACH = Pattern.compile(
            "\\s*([A-Za-z]\\w*)\\s*:\\s*\\$\\{\\s*(" + PATH + ")\\s*}\\s*");
    private static final Pattern INLINE = Pattern.compile("\\[\\[(.*?)]]", Pattern.DOTALL);
    // Quoted or unquoted, without backtracking: the address is the first group that matched (requirement 107).
    private static final Pattern CSS_URL = Pattern.compile(
            "url\\s*+\\(\\s*+(?:\"([^\"]*+)\"|'([^']*+)'|([^)]*+))\\s*+\\)",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    private static final Pattern CSS_FORBIDDEN = Pattern.compile("@import|@font-face|expression\\s*\\(|behavior\\s*:",
            Pattern.CASE_INSENSITIVE);

    private static final Set<String> FORBIDDEN_ELEMENTS = Set.of("script", "link", "iframe", "frame", "frameset",
            "object", "embed", "applet", "form", "base", "input", "button", "textarea", "select", "option",
            "noscript", "template", "portal");
    private static final Set<String> VOID_ELEMENTS = Set.of("area", "br", "col", "hr", "img", "meta", "param",
            "source", "track", "wbr");
    /** Attributes that load a resource; only embedded images are allowed. */
    private static final Set<String> RESOURCE_ATTRIBUTES = Set.of("src", "srcset", "background", "poster", "data",
            "action", "formaction", "xlink:href", "lowsrc", "dynsrc", "longdesc", "cite", "manifest", "codebase");
    private static final String TH_BLOCK = "th:block";
    /** The start of Thymeleaf's parser-level and prototype-only comments, see {@link #refuseThymeleafComments}. */
    private static final String THYMELEAF_COMMENT = "<!--/*";

    private TemplateChecker() {
    }

    /** The findings, and the checked template if there are no errors. */
    public record Result(List<TemplateFinding> findings, Optional<CheckedTemplate> template) {

        public boolean ok() {
            return template.isPresent();
        }
    }

    public static Result check(String source, List<TemplateVariable> variables) {
        if (source.length() > MAX_LENGTH) {
            return new Result(List.of(TemplateFinding.error(1, 1, Code.TOO_LARGE,
                    Map.of("max", String.valueOf(MAX_LENGTH)))), Optional.empty());
        }
        Handler handler = new Handler(variables);
        refuseThymeleafComments(source, handler.findings);
        ParseConfiguration config = ParseConfiguration.htmlConfiguration();
        config.setElementBalancing(ParseConfiguration.ElementBalancing.NO_BALANCING);
        config.setNoUnmatchedCloseElementsRequired(false);
        try {
            new MarkupParser(config).parse(source, handler);
            handler.finish();
        } catch (ParseException e) {
            handler.findings.add(TemplateFinding.error(e.getLine() == null ? 1 : e.getLine(),
                    e.getCol() == null ? 1 : e.getCol(), Code.SYNTAX, Map.of()));
        }
        List<TemplateFinding> findings = List.copyOf(handler.findings);
        boolean errors = findings.stream().anyMatch(TemplateFinding::isError);
        return new Result(findings, errors ? Optional.empty() : Optional.of(new CheckedTemplate(source)));
    }

    /**
     * Thymeleaf removes parser-level comments {@code <!--/* … *}{@code /-->} and unwraps prototype-only comments
     * {@code <!--/*}{@code / … /*}{@code /-->} character by character before it parses a template, wherever they
     * stand (text, attribute values, style). The check would then see a different document than the renderer – text
     * on both sides of such a comment joins into one expression – so both are refused wherever they occur.
     */
    private static void refuseThymeleafComments(String source, List<TemplateFinding> findings) {
        for (int at = source.indexOf(THYMELEAF_COMMENT); at >= 0;
                at = source.indexOf(THYMELEAF_COMMENT, at + THYMELEAF_COMMENT.length())) {
            int[] position = position(source, at, 1, 1);
            findings.add(TemplateFinding.error(position[0], position[1], Code.FORBIDDEN_COMMENT, Map.of()));
        }
    }

    /**
     * Checks a separate style sheet (e.g. the CSS of the letter layout): the rules of {@code style} elements, and no
     * {@code <}, which could end the style element it is placed in.
     */
    public static List<TemplateFinding> checkStyleSheet(String css) {
        List<TemplateFinding> findings = new ArrayList<>();
        if (css.length() > MAX_LENGTH) {
            return List.of(TemplateFinding.error(1, 1, Code.TOO_LARGE, Map.of("max", String.valueOf(MAX_LENGTH))));
        }
        int markup = css.indexOf('<');
        if (markup >= 0) {
            int[] at = position(css, markup, 1, 1);
            findings.add(TemplateFinding.error(at[0], at[1], Code.FORBIDDEN_CSS, Map.of("name", "<")));
        }
        checkCss(css, 1, 1, findings);
        return List.copyOf(findings);
    }

    /** Checks CSS (a {@code style} element or attribute): no imports, fonts or external URLs. */
    static void checkCss(String css, int line, int column, List<TemplateFinding> findings) {
        Matcher forbidden = CSS_FORBIDDEN.matcher(css);
        while (forbidden.find()) {
            int[] at = position(css, forbidden.start(), line, column);
            findings.add(TemplateFinding.error(at[0], at[1], Code.FORBIDDEN_CSS,
                    Map.of("name", forbidden.group().strip())));
        }
        Matcher url = CSS_URL.matcher(css);
        while (url.find()) {
            if (!embeddedImage(cssAddress(url))) {
                int[] at = position(css, url.start(), line, column);
                findings.add(TemplateFinding.error(at[0], at[1], Code.FORBIDDEN_URL, Map.of()));
            }
        }
        if (css.contains("[[") || css.contains("[(")) {
            int[] at = position(css, Math.max(css.indexOf("[["), css.indexOf("[(")), line, column);
            findings.add(TemplateFinding.error(at[0], at[1], Code.FORBIDDEN_INLINE, Map.of()));
        }
    }

    /** The address of a {@code url(…)}: double-quoted, single-quoted or unquoted. */
    private static String cssAddress(Matcher url) {
        for (int group = 1; group <= 3; group++) {
            if (url.group(group) != null) {
                return url.group(group).strip();
            }
        }
        return "";
    }

    private static boolean embeddedImage(String value) {
        return value.strip().toLowerCase(Locale.ROOT).startsWith("data:image/");
    }

    /** Line and column of an offset inside a text that starts at the given line and column. */
    static int[] position(String text, int offset, int line, int column) {
        int l = line;
        int c = column;
        for (int i = 0; i < offset && i < text.length(); i++) {
            if (text.charAt(i) == '\n') {
                l++;
                c = 1;
            } else {
                c++;
            }
        }
        return new int[] {l, c};
    }

    private record Attribute(String name, String value, int line, int column) {
    }

    /** An open element with the variables its content sees and the number of loops around its content. */
    private record Open(String name, int line, int column, Map<String, TemplateVariable> scope, int loops) {
    }

    private record Element(Map<String, TemplateVariable> scope, int loops) {
    }

    private static final class Handler extends AbstractMarkupHandler {

        private final Map<String, TemplateVariable> roots = new HashMap<>();
        private final List<TemplateFinding> findings = new ArrayList<>();
        private final Deque<Open> open = new ArrayDeque<>();
        private String elementName;
        private int elementLine;
        private int elementColumn;
        private final List<Attribute> attributes = new ArrayList<>();

        Handler(List<TemplateVariable> variables) {
            variables.forEach(v -> roots.put(v.name(), v));
        }

        void finish() {
            for (Open element : open) {
                findings.add(TemplateFinding.error(element.line(), element.column(), Code.UNCLOSED_ELEMENT,
                        Map.of("name", element.name())));
            }
        }

        @Override
        public void handleOpenElementStart(char[] buffer, int nameOffset, int nameLen, int line, int col) {
            startElement(buffer, nameOffset, nameLen, line, col);
        }

        @Override
        public void handleStandaloneElementStart(char[] buffer, int nameOffset, int nameLen, boolean minimized,
                int line, int col) {
            startElement(buffer, nameOffset, nameLen, line, col);
        }

        @Override
        public void handleAttribute(char[] buffer, int nameOffset, int nameLen, int nameLine, int nameCol,
                int operatorOffset, int operatorLen, int operatorLine, int operatorCol, int valueContentOffset,
                int valueContentLen, int valueOuterOffset, int valueOuterLen, int valueLine, int valueCol) {
            String name = new String(buffer, nameOffset, nameLen).toLowerCase(Locale.ROOT);
            String value = new String(buffer, valueContentOffset, valueContentLen);
            attributes.add(new Attribute(name, value, nameLine, nameCol));
        }

        @Override
        public void handleOpenElementEnd(char[] buffer, int nameOffset, int nameLen, int line, int col) {
            Element element = endElement();
            if (VOID_ELEMENTS.contains(elementName)) {
                return;
            }
            open.push(new Open(elementName, elementLine, elementColumn, element.scope(), element.loops()));
        }

        @Override
        public void handleStandaloneElementEnd(char[] buffer, int nameOffset, int nameLen, boolean minimized,
                int line, int col) {
            endElement();
        }

        @Override
        public void handleCloseElementStart(char[] buffer, int nameOffset, int nameLen, int line, int col) {
            close(new String(buffer, nameOffset, nameLen).toLowerCase(Locale.ROOT), line, col);
        }

        @Override
        public void handleUnmatchedCloseElementStart(char[] buffer, int nameOffset, int nameLen, int line,
                int col) {
            close(new String(buffer, nameOffset, nameLen).toLowerCase(Locale.ROOT), line, col);
        }

        @Override
        public void handleText(char[] buffer, int offset, int len, int line, int col) {
            String text = new String(buffer, offset, len);
            if (!open.isEmpty() && "style".equals(open.peek().name())) {
                checkCss(text, line, col, findings);
                return;
            }
            checkInline(text, line, col);
        }

        @Override
        public void handleComment(char[] buffer, int contentOffset, int contentLen, int outerOffset, int outerLen,
                int line, int col) {
            String content = new String(buffer, contentOffset, contentLen);
            if (content.startsWith("/*")) {
                // A Thymeleaf comment, refused before parsing (refuseThymeleafComments).
                return;
            }
            // <!--/*/ … /*/--> is markup to Thymeleaf (prototype-only comment block), so it would escape the check.
            if (content.contains("/*/")) {
                findings.add(TemplateFinding.error(line, col, Code.FORBIDDEN_COMMENT, Map.of()));
                return;
            }
            checkInline(content, line, col);
        }

        @Override
        public void handleCDATASection(char[] buffer, int contentOffset, int contentLen, int outerOffset,
                int outerLen, int line, int col) {
            checkInline(new String(buffer, contentOffset, contentLen), line, col);
        }

        @Override
        public void handleProcessingInstruction(char[] buffer, int targetOffset, int targetLen, int targetLine,
                int targetCol, int contentOffset, int contentLen, int contentLine, int contentCol, int outerOffset,
                int outerLen, int line, int col) {
            findings.add(TemplateFinding.error(line, col, Code.FORBIDDEN_ELEMENT, Map.of("name", "<?…?>")));
        }

        private void startElement(char[] buffer, int nameOffset, int nameLen, int line, int col) {
            elementName = new String(buffer, nameOffset, nameLen).toLowerCase(Locale.ROOT);
            elementLine = line;
            elementColumn = col;
            attributes.clear();
        }

        /** Checks the element and its attributes; returns what its content sees. */
        private Element endElement() {
            if (FORBIDDEN_ELEMENTS.contains(elementName) || (isThymeleaf(elementName)
                    && !TH_BLOCK.equals(elementName))) {
                findings.add(TemplateFinding.error(elementLine, elementColumn, Code.FORBIDDEN_ELEMENT,
                        Map.of("name", elementName)));
            }
            Map<String, TemplateVariable> scope = new HashMap<>(open.isEmpty() ? Map.of() : open.peek().scope());
            // th:each runs before the other attributes of its element (Thymeleaf precedence).
            int loops = open.isEmpty() ? 0 : open.peek().loops();
            for (Attribute attribute : attributes) {
                if ("each".equals(thName(attribute.name()))) {
                    loops++;
                    if (loops > MAX_NESTED_LOOPS) {
                        findings.add(TemplateFinding.error(attribute.line(), attribute.column(),
                                Code.TOO_MANY_NESTED_LOOPS, Map.of("max", String.valueOf(MAX_NESTED_LOOPS))));
                    }
                    each(attribute, scope);
                }
            }
            for (Attribute attribute : attributes) {
                attribute(attribute, scope);
            }
            return new Element(scope, loops);
        }

        private void close(String name, int line, int col) {
            if (VOID_ELEMENTS.contains(name)) {
                return;
            }
            if (open.isEmpty() || !open.peek().name().equals(name)) {
                findings.add(TemplateFinding.error(line, col, Code.UNEXPECTED_CLOSE, Map.of("name", name,
                        "expected", open.isEmpty() ? "" : open.peek().name())));
                // Recover: close up to a matching element if there is one.
                if (open.stream().anyMatch(o -> o.name().equals(name))) {
                    while (!open.peek().name().equals(name)) {
                        open.pop();
                    }
                    open.pop();
                }
                return;
            }
            open.pop();
        }

        private void attribute(Attribute attribute, Map<String, TemplateVariable> scope) {
            String name = attribute.name();
            String th = thName(name);
            if (th != null) {
                thAttribute(th, attribute, scope);
                return;
            }
            if (name.startsWith("xmlns")) {
                return;
            }
            if (name.startsWith("on")) {
                forbiddenAttribute(attribute);
            } else if ("style".equals(name)) {
                checkCss(attribute.value(), attribute.line(), attribute.column(), findings);
            } else if (RESOURCE_ATTRIBUTES.contains(name)) {
                if (!embeddedImage(attribute.value())) {
                    findings.add(TemplateFinding.error(attribute.line(), attribute.column(), Code.FORBIDDEN_URL,
                            Map.of("name", name)));
                }
            } else if ("href".equals(name) && !safeLink(attribute.value())) {
                findings.add(TemplateFinding.error(attribute.line(), attribute.column(), Code.FORBIDDEN_URL,
                        Map.of("name", name)));
            }
        }

        private void thAttribute(String th, Attribute attribute, Map<String, TemplateVariable> scope) {
            switch (th) {
                case "each" -> {
                    // checked before, see endElement()
                }
                case "text", "class" -> value(attribute, scope, VALUE, Kind.TEXT);
                case "src" -> {
                    if (!"img".equals(elementName)) {
                        forbiddenAttribute(attribute);
                    } else {
                        // Library images, or texts holding embedded photos (handover protocol); the PDF renderer
                        // loads nothing but data:image URIs anyway (ADR-005).
                        value(attribute, scope, VALUE, null);
                    }
                }
                case "if", "unless" -> value(attribute, scope, CONDITION, null);
                default -> forbiddenAttribute(attribute);
            }
        }

        private void each(Attribute attribute, Map<String, TemplateVariable> scope) {
            Matcher matcher = EACH.matcher(attribute.value());
            if (!matcher.matches()) {
                forbiddenExpression(attribute);
                return;
            }
            resolve(matcher.group(2), scope, attribute.line(), attribute.column(), Kind.LIST)
                    .ifPresent(list -> scope.put(matcher.group(1), list.item(matcher.group(1))));
        }

        private void value(Attribute attribute, Map<String, TemplateVariable> scope, Pattern pattern, Kind kind) {
            Matcher matcher = pattern.matcher(attribute.value());
            if (!matcher.matches()) {
                forbiddenExpression(attribute);
                return;
            }
            resolve(matcher.group(1), scope, attribute.line(), attribute.column(), kind);
        }

        private void checkInline(String text, int line, int col) {
            int unescaped = text.indexOf("[(");
            if (unescaped >= 0) {
                int[] at = position(text, unescaped, line, col);
                findings.add(TemplateFinding.error(at[0], at[1], Code.FORBIDDEN_INLINE, Map.of()));
            }
            Matcher inline = INLINE.matcher(text);
            Map<String, TemplateVariable> scope = open.isEmpty() ? Map.of() : open.peek().scope();
            while (inline.find()) {
                int[] at = position(text, inline.start(), line, col);
                Matcher value = VALUE.matcher(inline.group(1));
                if (!value.matches()) {
                    findings.add(TemplateFinding.error(at[0], at[1], Code.FORBIDDEN_EXPRESSION, Map.of()));
                } else {
                    resolve(value.group(1), scope, at[0], at[1], Kind.TEXT);
                }
            }
        }

        /** Resolves a path; reports unknown variables and a wrong kind (null: any kind). */
        private Optional<TemplateVariable> resolve(String path, Map<String, TemplateVariable> scope, int line,
                int col, Kind expected) {
            String[] parts = path.split("\\.");
            TemplateVariable current = scope.containsKey(parts[0]) ? scope.get(parts[0]) : roots.get(parts[0]);
            for (int i = 1; current != null && i < parts.length; i++) {
                if (current.kind() != Kind.MAP) {
                    findings.add(TemplateFinding.error(line, col, Code.WRONG_KIND, Map.of("name", path,
                            "kind", current.kind().name())));
                    return Optional.empty();
                }
                current = current.field(parts[i]).orElse(null);
            }
            if (current == null) {
                findings.add(TemplateFinding.error(line, col, Code.UNKNOWN_VARIABLE, Map.of("name", path)));
                return Optional.empty();
            }
            if (expected != null && current.kind() != expected) {
                findings.add(TemplateFinding.error(line, col, Code.WRONG_KIND, Map.of("name", path,
                        "kind", current.kind().name())));
                return Optional.empty();
            }
            return Optional.of(current);
        }

        private void forbiddenAttribute(Attribute attribute) {
            findings.add(TemplateFinding.error(attribute.line(), attribute.column(), Code.FORBIDDEN_ATTRIBUTE,
                    Map.of("name", attribute.name())));
        }

        private void forbiddenExpression(Attribute attribute) {
            findings.add(TemplateFinding.error(attribute.line(), attribute.column(), Code.FORBIDDEN_EXPRESSION,
                    Map.of("name", attribute.name())));
        }
    }

    /** The Thymeleaf attribute name without prefix ({@code th:text}, {@code data-th-text}), or null. */
    private static String thName(String name) {
        if (name.startsWith("th:")) {
            return name.substring(3);
        }
        if (name.startsWith("data-th-")) {
            return name.substring(8);
        }
        return null;
    }

    private static boolean isThymeleaf(String elementName) {
        return elementName.startsWith("th:") || elementName.startsWith("th-") || elementName.startsWith("data-th");
    }

    private static boolean safeLink(String value) {
        String v = value.strip().toLowerCase(Locale.ROOT);
        return v.startsWith("#") || v.startsWith("https://") || v.startsWith("http://") || v.startsWith("mailto:")
                || v.startsWith("tel:");
    }
}
