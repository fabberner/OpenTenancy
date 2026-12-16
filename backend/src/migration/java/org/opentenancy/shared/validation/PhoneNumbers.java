package org.opentenancy.shared.validation;

import com.google.i18n.phonenumbers.NumberParseException;
import com.google.i18n.phonenumbers.PhoneNumberUtil;
import com.google.i18n.phonenumbers.PhoneNumberUtil.PhoneNumberFormat;
import com.google.i18n.phonenumbers.Phonenumber;

/**
 * Checks and normalizes phone numbers with Google's libphonenumber (ADR-023): numbers without country code are German;
 * valid numbers are stored in the international format, e.g. "+49 30 1234567".
 */
public final class PhoneNumbers {

    /** Region of numbers entered without country code. */
    public static final String DEFAULT_REGION = "DE";

    private static final PhoneNumberUtil UTIL = PhoneNumberUtil.getInstance();

    private PhoneNumbers() {
    }

    /** Whether the number is a valid phone number; {@code null} and blank count as valid (optional fields). */
    public static boolean isValid(String number) {
        if (number == null || number.isBlank()) {
            return true;
        }
        Phonenumber.PhoneNumber parsed = parse(number);
        return parsed != null && UTIL.isValidNumber(parsed);
    }

    /**
     * The number in the international format if it is valid, otherwise unchanged (so that validation reports it and
     * nothing is lost).
     */
    public static String normalize(String number) {
        if (number == null || number.isBlank()) {
            return number;
        }
        Phonenumber.PhoneNumber parsed = parse(number);
        return parsed != null && UTIL.isValidNumber(parsed)
                ? UTIL.format(parsed, PhoneNumberFormat.INTERNATIONAL)
                : number;
    }

    private static Phonenumber.PhoneNumber parse(String number) {
        // Only digits, spaces and + - / ( ) . are allowed; libphonenumber itself would accept letters (vanity numbers).
        if (!number.strip().matches("\\+?[0-9 ()/.\\-]{3,40}")) {
            return null;
        }
        try {
            return UTIL.parse(number, DEFAULT_REGION);
        } catch (NumberParseException _) {
            return null;
        }
    }
}
