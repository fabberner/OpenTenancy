package org.opentenancy.contacts;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import org.opentenancy.contacts.ContactApi.ContactRequest;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;

/** Persons need a last name, companies a company name; reported at the missing field. */
@Documented
@Constraint(validatedBy = RequiredNameForKind.Validator.class)
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@interface RequiredNameForKind {

    String message() default "Name is required";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<RequiredNameForKind, ContactRequest> {

        @Override
        public boolean isValid(ContactRequest contact, ConstraintValidatorContext context) {
            if (contact == null || contact.kind() == null) {
                return true;
            }
            String field = contact.kind() == ContactKind.PERSON ? "lastName" : "companyName";
            String value = contact.kind() == ContactKind.PERSON ? contact.lastName() : contact.companyName();
            if (value != null) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            context.buildConstraintViolationWithTemplate(context.getDefaultConstraintMessageTemplate())
                    .addPropertyNode(field)
                    .addConstraintViolation();
            return false;
        }
    }
}
