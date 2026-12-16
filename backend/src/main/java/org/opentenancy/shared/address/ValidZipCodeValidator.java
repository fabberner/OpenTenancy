package org.opentenancy.shared.address;

import java.util.regex.Pattern;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

class ValidZipCodeValidator implements ConstraintValidator<ValidZipCode, Address> {

    private static final Pattern GERMAN_ZIP_CODE = Pattern.compile("\\d{5}");

    @Override
    public boolean isValid(Address address, ConstraintValidatorContext context) {
        if (address == null || address.zipCode() == null || !Address.GERMANY.equals(address.countryCode())) {
            return true;
        }
        if (GERMAN_ZIP_CODE.matcher(address.zipCode()).matches()) {
            return true;
        }
        context.disableDefaultConstraintViolation();
        context.buildConstraintViolationWithTemplate(context.getDefaultConstraintMessageTemplate())
                .addPropertyNode("zipCode")
                .addConstraintViolation();
        return false;
    }
}
