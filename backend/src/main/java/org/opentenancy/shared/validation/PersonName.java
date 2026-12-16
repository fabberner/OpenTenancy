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
 * A first or last name of a person: letters (any script), separated by spaces, hyphens, apostrophes or dots, e.g.
 * "Jean-Luc", "O'Brien", "von der Heide", "Hans J."; no digits or other characters. {@code null} is valid.
 */
@Documented
@Constraint(validatedBy = PersonName.Validator.class)
@Target({ElementType.FIELD, ElementType.PARAMETER, ElementType.RECORD_COMPONENT, ElementType.TYPE_USE})
@Retention(RetentionPolicy.RUNTIME)
public @interface PersonName {

    /** Same pattern as the frontend's {@code personName} validator. */
    String REGEXP = "[\\p{L}\\p{M}]++(?:[ '’.\\-]++[\\p{L}\\p{M}]++)*+\\.?";

    String message() default "Names consist of letters";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<PersonName, String> {

        private static final Pattern PATTERN = Pattern.compile(REGEXP);

        @Override
        public boolean isValid(String value, ConstraintValidatorContext context) {
            return value == null || PATTERN.matcher(value).matches();
        }
    }
}
