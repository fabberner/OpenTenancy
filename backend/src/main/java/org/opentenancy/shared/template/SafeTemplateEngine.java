package org.opentenancy.shared.template;

import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.springframework.stereotype.Component;
import org.thymeleaf.TemplateEngine;
import org.thymeleaf.context.Context;
import org.thymeleaf.standard.StandardDialect;
import org.thymeleaf.templatemode.TemplateMode;
import org.thymeleaf.templateresolver.StringTemplateResolver;

/**
 * Renders checked templates to HTML (ADR-027). The data may only hold texts, flags, lists and maps – never Java
 * objects with methods – so a template can only show prepared values. External resources are never loaded here or
 * in the PDF renderer (ADR-005).
 */
@Component
public class SafeTemplateEngine {

    private final TemplateEngine engine;

    public SafeTemplateEngine() {
        StringTemplateResolver resolver = new StringTemplateResolver();
        resolver.setTemplateMode(TemplateMode.HTML);
        resolver.setCacheable(false);
        // Expressions are plain paths, evaluated without OGNL: a second barrier behind TemplateChecker.
        StandardDialect dialect = new StandardDialect();
        dialect.setVariableExpressionEvaluator(PlainPathEvaluator.INSTANCE);
        engine = new TemplateEngine();
        engine.setDialect(dialect);
        engine.setTemplateResolver(resolver);
    }

    /** The HTML of a checked template with the given data; values are escaped by Thymeleaf. */
    public String render(CheckedTemplate template, Map<String, ?> data, Locale locale) {
        requireSafe(data, "data");
        @SuppressWarnings("unchecked")
        Map<String, Object> variables = (Map<String, Object>) withoutEmptyLists(data);
        return engine.process(template.source(), new Context(locale, variables));
    }

    /**
     * Empty lists become null, so {@code th:if="${rows}"} means "has rows" (Thymeleaf counts an empty list as true);
     * {@code th:each} over null shows nothing, as over an empty list.
     */
    static Object withoutEmptyLists(Object value) {
        return switch (value) {
            case List<?> list -> list.isEmpty() ? null : list.stream().map(SafeTemplateEngine::withoutEmptyLists)
                    .toList();
            case Map<?, ?> map -> {
                Map<Object, Object> copy = new java.util.LinkedHashMap<>();
                map.forEach((k, v) -> copy.put(k, withoutEmptyLists(v)));
                yield copy;
            }
            case null, default -> value;
        };
    }

    /** Only strings, booleans, lists and maps with string keys (recursively); anything else is a programming error. */
    static void requireSafe(Object value, String path) {
        switch (value) {
            case null -> {
                // nothing to show
            }
            case String _ -> {
                // text
            }
            case Boolean _ -> {
                // flag
            }
            case List<?> list -> {
                for (int i = 0; i < list.size(); i++) {
                    requireSafe(list.get(i), path + "[" + i + "]");
                }
            }
            case Map<?, ?> map -> map.forEach((key, v) -> {
                if (!(key instanceof String name)) {
                    throw new IllegalArgumentException("Template data keys must be strings: " + path);
                }
                requireSafe(v, path + "." + name);
            });
            default -> throw new IllegalArgumentException(
                    "Template data must be texts, flags, lists or maps: " + path + " is " + value.getClass());
        }
    }
}
