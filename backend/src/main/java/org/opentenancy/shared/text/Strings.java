package org.opentenancy.shared.text;

/** Small string operations without regular expressions (linear time for any input, SonarQube S8786). */
public final class Strings {

    private Strings() {
    }

    /** The text without the given character at its end, e.g. the trailing slashes of an address. */
    public static String stripTrailing(String text, char character) {
        int end = text.length();
        while (end > 0 && text.charAt(end - 1) == character) {
            end--;
        }
        return text.substring(0, end);
    }

    /** The text without the given character at its start and end. */
    public static String strip(String text, char character) {
        int start = 0;
        while (start < text.length() && text.charAt(start) == character) {
            start++;
        }
        return stripTrailing(text.substring(start), character);
    }

    /**
     * The text on one line (runs of white space become one space), at most {@code maxLength} characters long; a
     * longer text is cut at the last space before the limit (or at the limit if there is none in its second half)
     * and ends with "…". Null stays null.
     */
    public static String shorten(String text, int maxLength) {
        if (text == null) {
            return null;
        }
        StringBuilder line = new StringBuilder(Math.min(text.length(), maxLength + 1));
        boolean space = false;
        for (int i = 0; i < text.length() && line.length() <= maxLength; i++) {
            char c = text.charAt(i);
            if (Character.isWhitespace(c)) {
                space = !line.isEmpty();
            } else {
                if (space) {
                    line.append(' ');
                    space = false;
                }
                line.append(c);
            }
        }
        if (line.length() <= maxLength) {
            return line.toString();
        }
        int end = line.lastIndexOf(" ", maxLength - 1);
        if (end < maxLength / 2) {
            end = maxLength - 1;
        }
        return Strings.stripTrailing(line.substring(0, end), ' ') + "…";
    }
}
