package org.opentenancy.shared.api;

import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.validation.BindingResult;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

import org.opentenancy.shared.logging.LogContext;

/**
 * Problem details (RFC 9457) for all API errors. Replaces Spring Boot's default handler and adds the
 * fields of failed validations, so the frontend can show the message at the affected input.
 *
 * <p>Rejected values are deliberately not returned: they may contain personal data.
 *
 * <p>Logging (requirement 128, ADR-045): every problem carries the {@code requestId} of the request; unexpected
 * exceptions are logged here once with their stack trace, refused access and concurrent changes as warnings. Only the
 * exception type and the context ids are logged, never the message of a refused request.
 */
@RestControllerAdvice
class ApiExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger LOG = LoggerFactory.getLogger(ApiExceptionHandler.class);

    /** Refused by a permission check of the endpoint: 403 as before, now as problem details with the request id. */
    @ExceptionHandler(AccessDeniedException.class)
    ResponseEntity<Object> handleAccessDenied(AccessDeniedException ex, WebRequest request) {
        LOG.warn("Access refused");
        ProblemDetail problem = ProblemDetail.forStatus(HttpStatus.FORBIDDEN);
        return handleExceptionInternal(ex, problem, new HttpHeaders(), HttpStatus.FORBIDDEN, request);
    }

    /** Everything else is a fault of the application: 500, logged once with its stack trace. */
    @ExceptionHandler(Exception.class)
    ResponseEntity<Object> handleUnexpected(Exception ex, WebRequest request) {
        LOG.error("Unexpected {}", ex.getClass().getSimpleName(), ex);
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.INTERNAL_SERVER_ERROR,
                "An unexpected error occurred.");
        return super.handleExceptionInternal(ex, withRequestId(problem), new HttpHeaders(),
                HttpStatus.INTERNAL_SERVER_ERROR, request);
    }

    @Override
    protected ResponseEntity<Object> handleExceptionInternal(Exception ex, Object body, HttpHeaders headers,
            HttpStatusCode statusCode, WebRequest request) {
        if (ex instanceof ConcurrentModificationException) {
            LOG.warn("Concurrent modification refused");
        } else if (statusCode.is5xxServerError()) {
            LOG.error("Request failed with {}", ex.getClass().getSimpleName(), ex);
        }
        ResponseEntity<Object> response = super.handleExceptionInternal(ex, body, headers, statusCode, request);
        if (response != null && response.getBody() instanceof ProblemDetail problem) {
            withRequestId(problem);
        }
        return response;
    }

    private static ProblemDetail withRequestId(ProblemDetail problem) {
        String requestId = LogContext.requestId();
        if (requestId != null) {
            problem.setProperty("requestId", requestId);
        }
        return problem;
    }

    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(MethodArgumentNotValidException ex,
            HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        ProblemDetail problem = ex.getBody();
        problem.setProperty("code", ProblemCodes.VALIDATION_FAILED);
        problem.setProperty("errors", violations(ex.getBindingResult()));
        return handleExceptionInternal(ex, problem, headers, status, request);
    }

    @Override
    protected ResponseEntity<Object> handleMaxUploadSizeExceededException(MaxUploadSizeExceededException ex,
            HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        ProblemDetail problem = ex.getBody();
        problem.setProperty("code", ProblemCodes.FILE_TOO_LARGE);
        return handleExceptionInternal(ex, problem, headers, status, request);
    }

    private static List<FieldViolation> violations(BindingResult result) {
        return result.getAllErrors().stream()
                .map(error -> new FieldViolation(
                        error instanceof FieldError fieldError ? fieldError.getField() : null,
                        error.getCode()))
                .toList();
    }
}
