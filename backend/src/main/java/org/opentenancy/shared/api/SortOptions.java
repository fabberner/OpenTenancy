package org.opentenancy.shared.api;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.jooq.Field;
import org.jooq.SortField;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;

/**
 * Whitelist of sortable fields of a list endpoint. Translates the {@code sort} parameter
 * ({@code name} or {@code name,desc}) into jOOQ sort fields; unknown values are rejected with 400
 * instead of being passed to SQL. A unique tie-breaker (usually the ID) keeps paging stable.
 */
public final class SortOptions {

    private final Map<String, Field<?>> fields;
    private final String defaultSort;
    private final Field<?> tieBreaker;

    private SortOptions(Map<String, Field<?>> fields, String defaultSort, Field<?> tieBreaker) {
        if (!fields.containsKey(defaultSort)) {
            throw new IllegalArgumentException("Default sort field is not sortable: " + defaultSort);
        }
        this.fields = Map.copyOf(fields);
        this.defaultSort = defaultSort;
        this.tieBreaker = tieBreaker;
    }

    public static SortOptions of(Map<String, Field<?>> fields, String defaultSort, Field<?> tieBreaker) {
        return new SortOptions(fields, defaultSort, tieBreaker);
    }

    public List<SortField<?>> orderBy(String sort) {
        String value = sort == null || sort.isBlank() ? defaultSort : sort.strip();
        String[] parts = value.split(",", -1);
        if (parts.length > 2) {
            throw invalid(value);
        }
        Field<?> field = fields.get(parts[0].strip());
        if (field == null) {
            throw invalid(value);
        }
        boolean descending = parts.length == 2 && isDescending(parts[1].strip(), value);

        List<SortField<?>> order = new ArrayList<>();
        order.add(descending ? field.desc() : field.asc());
        if (!field.equals(tieBreaker)) {
            order.add(tieBreaker.asc());
        }
        return order;
    }

    private static boolean isDescending(String direction, String value) {
        return switch (direction.toLowerCase(Locale.ROOT)) {
            case "asc" -> false;
            case "desc" -> true;
            default -> throw invalid(value);
        };
    }

    private static ErrorResponseException invalid(String value) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST,
                "Unsupported sort: " + value);
        problem.setProperty("code", ProblemCodes.INVALID_SORT);
        return new ErrorResponseException(HttpStatus.BAD_REQUEST, problem, null);
    }
}
