package org.opentenancy.shared.api;

/**
 * One failed validation in a 400 response: the JSON path of the field (null for errors of the whole
 * object) and the constraint name, e.g. "NotBlank" or "Unique".
 */
public record FieldViolation(String field, String code) {
}
