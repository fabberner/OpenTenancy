package org.opentenancy.property;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.math.BigDecimal;

import org.opentenancy.property.UnitApi.UnitRequest;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;

/**
 * Validation rules of units that span several fields (requirement 002). Each rule is its own
 * annotation, because the annotation name becomes the error code the frontend translates.
 */
final class UnitValidation {

    private UnitValidation() {
    }

    /** {@code areaSqm} is required for apartments and commercial units. */
    @Documented
    @Constraint(validatedBy = AreaRequiredForTypeValidator.class)
    @Target(ElementType.TYPE)
    @Retention(RetentionPolicy.RUNTIME)
    @interface AreaRequiredForType {

        String message() default "Area is required for apartments and commercial units";

        Class<?>[] groups() default {};

        Class<? extends Payload>[] payload() default {};
    }

    /** {@code subsidyBindingUntil} is required for subsidized apartments and empty otherwise. */
    @Documented
    @Constraint(validatedBy = SubsidyBindingDateValidator.class)
    @Target(ElementType.TYPE)
    @Retention(RetentionPolicy.RUNTIME)
    @interface SubsidyBindingDate {

        String message() default "End of the subsidy binding is required for subsidized housing only";

        Class<?>[] groups() default {};

        Class<? extends Payload>[] payload() default {};
    }

    /** A number in half steps, e.g. 2.5 rooms. */
    @Documented
    @Constraint(validatedBy = HalfStepsValidator.class)
    @Target({ElementType.FIELD, ElementType.PARAMETER, ElementType.RECORD_COMPONENT, ElementType.TYPE_USE})
    @Retention(RetentionPolicy.RUNTIME)
    @interface HalfSteps {

        String message() default "Must be a multiple of 0.5";

        Class<?>[] groups() default {};

        Class<? extends Payload>[] payload() default {};
    }

    static class AreaRequiredForTypeValidator implements ConstraintValidator<AreaRequiredForType, UnitRequest> {

        @Override
        public boolean isValid(UnitRequest unit, ConstraintValidatorContext context) {
            if (unit == null || unit.type() == null || !unit.type().requiresArea() || unit.areaSqm() != null) {
                return true;
            }
            return violationAt("areaSqm", context);
        }
    }

    static class SubsidyBindingDateValidator implements ConstraintValidator<SubsidyBindingDate, UnitRequest> {

        @Override
        public boolean isValid(UnitRequest unit, ConstraintValidatorContext context) {
            if (unit == null || unit.type() == null || !unit.type().canBeSubsidized()) {
                return true;
            }
            boolean subsidized = Boolean.TRUE.equals(unit.subsidizedHousing());
            if (subsidized == (unit.subsidyBindingUntil() != null)) {
                return true;
            }
            return violationAt("subsidyBindingUntil", context);
        }
    }

    static class HalfStepsValidator implements ConstraintValidator<HalfSteps, BigDecimal> {

        private static final BigDecimal TWO = BigDecimal.valueOf(2);

        @Override
        public boolean isValid(BigDecimal value, ConstraintValidatorContext context) {
            if (value == null) {
                return true;
            }
            BigDecimal doubled = value.multiply(TWO);
            return doubled.signum() == 0 || doubled.stripTrailingZeros().scale() <= 0;
        }
    }

    private static boolean violationAt(String field, ConstraintValidatorContext context) {
        context.disableDefaultConstraintViolation();
        context.buildConstraintViolationWithTemplate(context.getDefaultConstraintMessageTemplate())
                .addPropertyNode(field)
                .addConstraintViolation();
        return false;
    }
}
