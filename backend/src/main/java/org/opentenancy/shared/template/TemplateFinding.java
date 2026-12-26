package org.opentenancy.shared.template;

import java.util.Map;

import com.fasterxml.jackson.annotation.JsonIgnore;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;

/**
 * A result of checking a template, at a line and column (1-based). The frontend translates the code with its
 * parameters ({@code templates.findings.<code>}); messages never contain personal data.
 */
public record TemplateFinding(
        @Schema(requiredMode = RequiredMode.REQUIRED) int line,
        @Schema(requiredMode = RequiredMode.REQUIRED) int column,
        @Schema(requiredMode = RequiredMode.REQUIRED) Severity severity,
        @Schema(requiredMode = RequiredMode.REQUIRED) Code code,
        @Schema(requiredMode = RequiredMode.REQUIRED, description = "Values for the message, e.g. name")
        Map<String, String> params) {

    public enum Severity {
        /** The template cannot be saved. */
        ERROR,
        /** Saved, but probably not what was meant. */
        WARNING
    }

    public enum Code {
        TOO_LARGE,
        SYNTAX,
        UNCLOSED_ELEMENT,
        UNEXPECTED_CLOSE,
        FORBIDDEN_ELEMENT,
        FORBIDDEN_ATTRIBUTE,
        FORBIDDEN_EXPRESSION,
        FORBIDDEN_INLINE,
        FORBIDDEN_COMMENT,
        FORBIDDEN_CSS,
        FORBIDDEN_URL,
        UNKNOWN_VARIABLE,
        WRONG_KIND,
        /** Loops inside loops multiply the work of every rendering. */
        TOO_MANY_NESTED_LOOPS,
        RENDER_FAILED,
        /** The test render took longer than the preview limit; a warning, so saving stays possible (decision 618). */
        RENDER_TIMEOUT,
        MISSING_REQUIRED,
        /** Letter texts (ADR-015): a placeholder the category does not offer. */
        UNKNOWN_PLACEHOLDER,
        /** Letter texts: braces that are no placeholder; printed as they are. */
        MALFORMED_PLACEHOLDER,
        /** Letter texts: a {@code **} without partner in the paragraph; printed as it is. */
        UNPAIRED_BOLD
    }

    public TemplateFinding {
        params = Map.copyOf(params);
    }

    public static TemplateFinding error(int line, int column, Code code, Map<String, String> params) {
        return new TemplateFinding(line, column, Severity.ERROR, code, params);
    }

    public static TemplateFinding warning(int line, int column, Code code, Map<String, String> params) {
        return new TemplateFinding(line, column, Severity.WARNING, code, params);
    }

    @JsonIgnore
    public boolean isError() {
        return severity == Severity.ERROR;
    }
}
