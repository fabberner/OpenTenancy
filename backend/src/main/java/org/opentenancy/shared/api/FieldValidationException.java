package org.opentenancy.shared.api;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;

/**
 * A validation that needs the database (e.g. a unique name) failed. Produces the same 400 response
 * as Bean Validation, so the frontend shows it at the field.
 */
public class FieldValidationException extends ErrorResponseException {

    private final String field;
    private final String code;

    public FieldValidationException(String field, String code) {
        super(HttpStatus.BAD_REQUEST, problem(field, code), null);
        this.field = field;
        this.code = code;
    }

    public String field() {
        return field;
    }

    /** The validation code, e.g. {@code MonotonicReading}. */
    public String code() {
        return code;
    }

    private static ProblemDetail problem(String field, String code) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Invalid request content.");
        problem.setProperty("code", ProblemCodes.VALIDATION_FAILED);
        problem.setProperty("errors", List.of(new FieldViolation(field, code)));
        return problem;
    }
}
