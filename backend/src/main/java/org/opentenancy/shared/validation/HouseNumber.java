package org.opentenancy.shared.validation;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.util.regex.Pattern;

import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;

/**
 * A house number: starts with a digit, then digits, letters, spaces and . / - , e.g. "12", "12a", "12 b", "12-14",
 * "3/1". {@code null} is valid.
 */
@Documented
@Constraint(validatedBy = HouseNumber.Validator.class)
@Target({ElementType.FIELD, ElementType.PARAMETER, ElementType.RECORD_COMPONENT, ElementType.TYPE_USE})
@Retention(RetentionPolicy.RUNTIME)
public @interface HouseNumber {

    /** Same pattern as the frontend's {@code houseNumber} validator. */
    String REGEXP = "\\d[0-9\\p{L} ./\\-]*";

    String message() default "House numbers start with a digit";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<HouseNumber, String> {

        private static final Pattern PATTERN = Pattern.compile(REGEXP);

        @Override
        public boolean isValid(String value, ConstraintValidatorContext context) {
            return value == null || PATTERN.matcher(value).matches();
        }
    }
}
