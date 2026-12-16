package org.opentenancy.shared.template;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.BiFunction;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.opentenancy.shared.template.TemplateVariable.Kind;
import org.attoparser.AbstractMarkupHandler;
import org.attoparser.MarkupParser;
import org.attoparser.ParseException;
import org.attoparser.config.ParseConfiguration;

/**
 * The variables of a template type, read from its shipped template (requirement 056): every path the template uses,
 * lists from {@code th:each}, images from {@code th:src}, flags from conditions; the text of the element (natural
 * template) is the example. So the declarations cannot fall behind the shipped template; only the descriptions come
 * from elsewhere. Pure.
 */
public final class TemplateInference {

    private static final Pattern VALUE = Pattern.compile("\\s*(?:not\\s+)?\\$\\{\\s*([A-Za-z][\\w.]*)\\s*}\\s*");
    private static final Pattern EACH = Pattern.compile(
            "\\s*([A-Za-z]\\w*)\\s*:\\s*\\$\\{\\s*([A-Za-z][\\w.]*)\\s*}\\s*");
    private static final Pattern INLINE = Pattern.compile("\\[\\[\\s*\\$\\{\\s*([A-Za-z][\\w.]*)\\s*}\\s*]]");

    private TemplateInference() {
    }

    /** A variable found in the template; the tree is turned into {@link TemplateVariable}s by {@link #infer}. */
    private static final class Node {
        Kind kind;
        String example;
        final Map<String, Node> fields = new LinkedHashMap<>();

        Node child(String name) {
            return fields.computeIfAbsent(name, n -> new Node());
        }

        /** Stronger kinds win: a list stays a list even if a condition tests it. */
        void use(Kind used) {
            if (kind == null || rank(used) > rank(kind)) {
                kind = used;
            }
        }

        private static int rank(Kind kind) {
            return switch (kind) {
                case FLAG -> 0;
                case TEXT -> 1;
                case IMAGE, MAP -> 2;
                case LIST -> 3;
            };
        }
    }

    /**
     * The variables of a (valid) template; {@code describe} gives the German and English description of a path
     * (e.g. {@code rows.amount} for a field of list items).
     */
    public static List<TemplateVariable> infer(String source, BiFunction<String, Locale, String> describe) {
        Handler handler = new Handler();
        ParseConfiguration config = ParseConfiguration.htmlConfiguration();
        config.setElementBalancing(ParseConfiguration.ElementBalancing.NO_BALANCING);
        try {
            new MarkupParser(config).parse(source, handler);
        } catch (ParseException e) {
            throw new IllegalArgumentException("Template cannot be parsed", e);
        }
        List<TemplateVariable> variables = new ArrayList<>();
        handler.roots.forEach((name, node) -> variables.add(variable(name, name, node, describe)));
        return List.copyOf(variables);
    }

    private static TemplateVariable variable(String name, String path, Node node,
            BiFunction<String, Locale, String> describe) {
        Kind kind = node.kind == null ? Kind.TEXT : node.kind;
        if (!node.fields.isEmpty() && kind != Kind.LIST) {
            kind = Kind.MAP;
        }
        // The fields of a list are those of its items; a list of texts has an example item instead.
        Node source = kind == Kind.LIST ? node.fields.getOrDefault(ITEM, new Node()) : node;
        List<TemplateVariable> fields = new ArrayList<>();
        source.fields.forEach((n, child) -> fields.add(variable(n, path + "." + n, child, describe)));
        String example = kind == Kind.LIST ? (fields.isEmpty() ? source.example : null)
                : kind == Kind.TEXT ? node.example : null;
        return new TemplateVariable(name, kind, describe.apply(path, Locale.GERMAN),
                describe.apply(path, Locale.ENGLISH), example, fields);
    }

    private static final class Handler extends AbstractMarkupHandler {

        final Map<String, Node> roots = new LinkedHashMap<>();
        private final Deque<Map<String, Node>> scopes = new ArrayDeque<>();
        private final Deque<String> elements = new ArrayDeque<>();
        private final List<String[]> attributes = new ArrayList<>();
        private String elementName;
        /** The node whose example is the text of the current element (th:text). */
        private Node pendingExample;
        private final Deque<Node> exampleStack = new ArrayDeque<>();

        @Override
        public void handleOpenElementStart(char[] buffer, int nameOffset, int nameLen, int line, int col) {
            elementName = new String(buffer, nameOffset, nameLen).toLowerCase(Locale.ROOT);
            attributes.clear();
        }

        @Override
        public void handleStandaloneElementStart(char[] buffer, int nameOffset, int nameLen, boolean minimized,
                int line, int col) {
            elementName = new String(buffer, nameOffset, nameLen).toLowerCase(Locale.ROOT);
            attributes.clear();
        }

        @Override
        public void handleAttribute(char[] buffer, int nameOffset, int nameLen, int nameLine, int nameCol,
                int operatorOffset, int operatorLen, int operatorLine, int operatorCol, int valueContentOffset,
                int valueContentLen, int valueOuterOffset, int valueOuterLen, int valueLine, int valueCol) {
            attributes.add(new String[] {new String(buffer, nameOffset, nameLen).toLowerCase(Locale.ROOT),
                    new String(buffer, valueContentOffset, valueContentLen)});
        }

        @Override
        public void handleOpenElementEnd(char[] buffer, int nameOffset, int nameLen, int line, int col) {
            Map<String, Node> scope = element();
            if (!Set.VOID.contains(elementName)) {
                scopes.push(scope);
                elements.push(elementName);
                exampleStack.push(pendingExample == null ? NONE : pendingExample);
            }
        }

        @Override
        public void handleStandaloneElementEnd(char[] buffer, int nameOffset, int nameLen, boolean minimized,
                int line, int col) {
            element();
        }

        @Override
        public void handleCloseElementStart(char[] buffer, int nameOffset, int nameLen, int line, int col) {
            if (!elements.isEmpty()) {
                elements.pop();
                scopes.pop();
                exampleStack.pop();
            }
        }

        @Override
        public void handleText(char[] buffer, int offset, int len, int line, int col) {
            String text = new String(buffer, offset, len);
            Node example = exampleStack.isEmpty() ? NONE : exampleStack.peek();
            if (example != NONE && example.example == null && !text.isBlank()) {
                example.example = text.strip().replaceAll("\\s+", " ");
            }
            Matcher inline = INLINE.matcher(text);
            while (inline.find()) {
                resolve(inline.group(1), current()).use(Kind.TEXT);
            }
        }

        private Map<String, Node> current() {
            return scopes.isEmpty() ? Map.of() : scopes.peek();
        }

        private Map<String, Node> element() {
            Map<String, Node> scope = new HashMap<>(current());
            pendingExample = null;
            for (String[] a : attributes) {
                if ("each".equals(th(a[0]))) {
                    Matcher m = EACH.matcher(a[1]);
                    if (m.matches()) {
                        Node list = resolve(m.group(2), scope);
                        list.use(Kind.LIST);
                        scope.put(m.group(1), list.child(ITEM));
                    }
                }
            }
            for (String[] a : attributes) {
                String th = th(a[0]);
                if (th == null || "each".equals(th)) {
                    continue;
                }
                Matcher m = VALUE.matcher(a[1]);
                if (!m.matches()) {
                    continue;
                }
                Node node = resolve(m.group(1), scope);
                switch (th) {
                    case "text" -> {
                        node.use(Kind.TEXT);
                        pendingExample = node;
                    }
                    case "class" -> node.use(Kind.TEXT);
                    case "src" -> node.use(Kind.IMAGE);
                    default -> node.use(Kind.FLAG);
                }
            }
            return scope;
        }

        /** The node of a path; a loop variable stands for the items of its list. */
        private Node resolve(String path, Map<String, Node> scope) {
            String[] parts = path.split("\\.");
            Node node = scope.containsKey(parts[0]) ? scope.get(parts[0])
                    : roots.computeIfAbsent(parts[0], n -> new Node());
            for (int i = 1; i < parts.length; i++) {
                node = node.child(parts[i]);
            }
            return node;
        }

        private static String th(String name) {
            if (name.startsWith("th:")) {
                return name.substring(3);
            }
            return name.startsWith("data-th-") ? name.substring(8) : null;
        }
    }

    /** The item of a list: its fields are the fields of the list's items. */
    private static final String ITEM = "\u0000item";
    private static final Node NONE = new Node();

    private static final class Set {
        static final java.util.Set<String> VOID = java.util.Set.of("area", "br", "col", "hr", "img", "meta",
                "param", "source", "track", "wbr", "link", "input", "base", "embed");

        private Set() {
        }
    }
}
