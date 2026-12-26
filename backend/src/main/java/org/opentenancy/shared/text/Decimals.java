package org.opentenancy.shared.text;

import java.math.BigDecimal;

/**
 * Numbers from files and requests, within a range that amounts, readings and areas never leave. A short text such as
 * {@code 1E600000000} is a valid {@link BigDecimal}, but adding or printing it needs all its digits in memory.
 */
public final class Decimals {

    private static final int MAX_TEXT = 60;
    private static final int MAX_DIGITS = 30;

    private Decimals() {
    }

    /** The number of the text; {@link NumberFormatException} if it is none or out of range. */
    public static BigDecimal parse(String text) {
        if (text.length() > MAX_TEXT) {
            throw new NumberFormatException("Number too long");
        }
        return bounded(new BigDecimal(text));
    }

    /** The number itself; {@link NumberFormatException} if it has too many digits before or after the point. */
    public static BigDecimal bounded(BigDecimal value) {
        if (!inRange(value)) {
            throw new NumberFormatException("Number out of range");
        }
        return value;
    }

    public static boolean inRange(BigDecimal value) {
        return Math.abs((long) value.scale()) <= MAX_DIGITS
                && Math.abs((long) value.precision() - value.scale()) <= MAX_DIGITS;
    }
}
