package org.opentenancy.shared.importing;

import java.util.Comparator;
import java.util.Set;

import org.opentenancy.shared.api.FieldValidationException;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;

/**
 * Bean Validation for records built from imported rows (requirement 156): the same rules as the forms; the first
 * violation becomes a {@link FieldValidationException} with its field and constraint.
 */
public final class Validated {

    private Validated() {
    }

    public static <T> T check(Validator validator, T request) {
        Set<ConstraintViolation<T>> violations = validator.validate(request);
        violations.stream().min(Comparator.comparing(v -> v.getPropertyPath().toString())).ifPresent(v -> {
            String code = v.getConstraintDescriptor().getAnnotation().annotationType().getSimpleName();
            throw new FieldValidationException(v.getPropertyPath().toString(), code);
        });
        return request;
    }
}
