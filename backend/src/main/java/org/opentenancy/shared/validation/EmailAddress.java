package org.opentenancy.shared.validation;

/**
 * Stricter than Bean Validation's {@code @Email} alone, which accepts addresses like "a@b": use
 * {@code @Email(regexp = EmailAddress.REGEXP)}. The frontend checks the same pattern.
 */
public final class EmailAddress {

    /** Local part, "@", a domain with at least one dot and a top-level domain of two or more characters. */
    public static final String REGEXP = "[^@\\s]+@([^@\\s.]+\\.)+[^@\\s.]{2,}";

    private EmailAddress() {
    }
}
