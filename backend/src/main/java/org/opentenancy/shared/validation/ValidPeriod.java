package org.opentenancy.shared.validation;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;

/** {@code validFrom} is not after {@code validTo}; reported at the field {@code validTo}. */
@Documented
@Constraint(validatedBy = ValidPeriod.Validator.class)
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
public @interface ValidPeriod {

    String message() default "The start must not be after the end";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<ValidPeriod, Period> {

        @Override
        public boolean isValid(Period period, ConstraintValidatorContext context) {
            if (period == null || period.validFrom() == null || period.validTo() == null
                    || !period.validFrom().isAfter(period.validTo())) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            context.buildConstraintViolationWithTemplate(context.getDefaultConstraintMessageTemplate())
                    .addPropertyNode("validTo")
                    .addConstraintViolation();
            return false;
        }
    }
}
