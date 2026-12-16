package org.opentenancy.property;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.time.Year;

import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;

/** A year between {@link #earliest()} and the current year plus {@link #yearsAhead()}. */
@Documented
@Constraint(validatedBy = PlausibleYear.Validator.class)
@Target({ElementType.FIELD, ElementType.PARAMETER, ElementType.RECORD_COMPONENT, ElementType.TYPE_USE})
@Retention(RetentionPolicy.RUNTIME)
@interface PlausibleYear {

    int earliest();

    /** Years after the current year that are still accepted, e.g. 5 for buildings under construction. */
    int yearsAhead() default 0;

    String message() default "Implausible year";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<PlausibleYear, Integer> {

        private int earliest;
        private int yearsAhead;

        @Override
        public void initialize(PlausibleYear annotation) {
            earliest = annotation.earliest();
            yearsAhead = annotation.yearsAhead();
        }

        @Override
        public boolean isValid(Integer year, ConstraintValidatorContext context) {
            return year == null || (year >= earliest && year <= Year.now().getValue() + yearsAhead);
        }
    }
}
