package org.opentenancy.shared.address;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;

/** German postal codes have exactly five digits; reported at the field {@code zipCode}. */
@Documented
@Constraint(validatedBy = ValidZipCodeValidator.class)
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
public @interface ValidZipCode {

    String message() default "German postal codes have five digits";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
