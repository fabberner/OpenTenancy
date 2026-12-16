package org.opentenancy.accounting;

import java.math.BigInteger;
import java.util.Locale;

/**
 * The SEPA creditor identifier (Gläubiger-Identifikationsnummer, requirement 181), e.g. {@code DE98ZZZ09999999999}:
 * country code, two check digits (ISO 7064 MOD 97-10 over the national identifier and the country code, like an
 * IBAN), a business code that is not part of the check, and the national identifier.
 */
final class CreditorId {

    private CreditorId() {
    }

    /** The identifier without spaces in upper case, or null if it is not valid. */
    static String normalize(String value) {
        if (value == null) {
            return null;
        }
        String id = value.replace(" ", "").toUpperCase(Locale.ROOT);
        if (!id.matches("[A-Z]{2}\\d{2}[A-Z0-9]{3}[A-Z0-9]{1,28}")) {
            return null;
        }
        String national = id.substring(7);
        String rearranged = national + id.substring(0, 2) + "00";
        StringBuilder digits = new StringBuilder();
        for (char c : rearranged.toCharArray()) {
            digits.append(Character.isDigit(c) ? String.valueOf(c) : String.valueOf(c - 'A' + 10));
        }
        int check = 98 - new BigInteger(digits.toString()).mod(BigInteger.valueOf(97)).intValue();
        return String.format("%02d", check).equals(id.substring(2, 4)) ? id : null;
    }
}
