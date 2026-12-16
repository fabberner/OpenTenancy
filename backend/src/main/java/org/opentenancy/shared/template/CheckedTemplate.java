package org.opentenancy.shared.template;

/**
 * A template source that passed {@link TemplateChecker}; only such sources reach the renderer (ADR-027). Created by
 * the checker only.
 */
public final class CheckedTemplate {

    private final String source;

    CheckedTemplate(String source) {
        this.source = source;
    }

    String source() {
        return source;
    }

    @Override
    public String toString() {
        return "CheckedTemplate[length=" + source.length() + "]";
    }
}
