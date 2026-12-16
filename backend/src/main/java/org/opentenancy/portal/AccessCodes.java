package org.opentenancy.portal;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Locale;

/**
 * Tokens of portal invitations and access codes (requirement 027). Codes like {@code PM-7K4Q-9XWD} have eight random
 * characters without ambiguous ones (no 0, O, 1, I, L); the user may type them in any case, with or without dashes
 * and prefix. Only the SHA-256 hash is stored.
 */
final class AccessCodes {

    private static final String ALPHABET = "23456789ABCDEFGHJKMNPQRSTUVWXYZ";
    private static final int CODE_LENGTH = 8;
    private static final String PREFIX = "PM";
    private static final int TOKEN_BYTES = 32;
    private static final SecureRandom RANDOM = new SecureRandom();

    private AccessCodes() {
    }

    /** A new code for a letter, formatted for reading: {@code PM-XXXX-XXXX}. */
    static String newCode() {
        StringBuilder code = new StringBuilder(CODE_LENGTH);
        for (int i = 0; i < CODE_LENGTH; i++) {
            code.append(ALPHABET.charAt(RANDOM.nextInt(ALPHABET.length())));
        }
        return PREFIX + "-" + code.substring(0, 4) + "-" + code.substring(4);
    }

    /** A new token for an invitation link. */
    static String newToken() {
        byte[] bytes = new byte[TOKEN_BYTES];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    /**
     * What is hashed: a code without prefix, dashes and spaces in upper case; a token as it is. A value that looks
     * like a code (eight characters after normalizing) is treated as code.
     */
    static String normalize(String value) {
        String compact = value.strip().replaceAll("[\\s-]", "").toUpperCase(Locale.ROOT);
        if (compact.startsWith(PREFIX) && compact.length() == PREFIX.length() + CODE_LENGTH) {
            compact = compact.substring(PREFIX.length());
        }
        return compact.length() == CODE_LENGTH ? compact : value.strip();
    }

    static String hash(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(normalize(value).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
