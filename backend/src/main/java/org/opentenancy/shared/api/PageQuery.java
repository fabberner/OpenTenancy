package org.opentenancy.shared.api;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

/**
 * Query parameters of list endpoints: {@code page} (0-based), {@code size}, {@code sort}
 * ({@code field} or {@code field,desc}) and the search text {@code q}. Bind with
 * {@code @Valid @ParameterObject PageQuery query}.
 */
public record PageQuery(
        @Min(0) Integer page,
        @Min(1) @Max(MAX_SIZE) Integer size,
        @Size(max = 100) String sort,
        @Size(max = 100) String q) {

    public static final int DEFAULT_SIZE = 20;
    public static final int MAX_SIZE = 100;

    public PageQuery {
        page = page == null ? 0 : page;
        size = size == null ? DEFAULT_SIZE : size;
        q = q == null || q.isBlank() ? null : q.strip();
    }

    /** Number of rows to skip. */
    public long offset() {
        return (long) page * size;
    }

    /** The search text as a case-insensitive LIKE pattern ("contains"), or null without search. */
    public String containsPattern() {
        if (q == null) {
            return null;
        }
        String escaped = q.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
        return "%" + escaped + "%";
    }
}
