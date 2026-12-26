package org.opentenancy.shared.banking;

import java.math.BigInteger;
import java.util.Locale;
import java.util.regex.Pattern;

/** IBAN normalization and checksum (ISO 13616, mod 97). Shared by contacts and later payments. */
public final class Iban {

    private static final Pattern FORMAT = Pattern.compile("[A-Z]{2}\\d{2}[A-Z0-9]{11,30}");
    private static final BigInteger NINETY_SEVEN = BigInteger.valueOf(97);

    private Iban() {
    }

    /** Removes spaces and converts to upper case; null stays null. */
    public static String normalize(String iban) {
        return iban == null ? null : iban.replaceAll("\\s", "").toUpperCase(Locale.ROOT);
    }

    /** The IBAN for display: complete, or only its last four characters ("…3000"). */
    public static String shown(String iban, boolean complete) {
        return iban == null || complete ? iban : "…" + iban.substring(Math.max(0, iban.length() - 4));
    }

    /** True if the (normalized) IBAN has the right format and a valid checksum. */
    public static boolean isValid(String iban) {
        String value = normalize(iban);
        if (value == null || !FORMAT.matcher(value).matches()) {
            return false;
        }
        String rearranged = value.substring(4) + value.substring(0, 4);
        StringBuilder digits = new StringBuilder();
        for (char c : rearranged.toCharArray()) {
            digits.append(Character.isLetter(c) ? Integer.toString(c - 'A' + 10) : Character.toString(c));
        }
        return new BigInteger(digits.toString()).mod(NINETY_SEVEN).intValue() == 1;
    }
}
