package org.opentenancy.shared.api;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;

/** The request contradicts the current state of the data: 409 with a code from {@link ProblemCodes}. */
public class ConflictException extends ErrorResponseException {

    public ConflictException(String code, String detail) {
        super(HttpStatus.CONFLICT, problem(code, detail), null);
    }

    /** Adds a property to the problem, e.g. the name of a broken template; never personal data. */
    public ConflictException with(String property, Object value) {
        getBody().setProperty(property, value);
        return this;
    }

    private static ProblemDetail problem(String code, String detail) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, detail);
        problem.setProperty("code", code);
        return problem;
    }
}
