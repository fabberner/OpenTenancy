package org.opentenancy.tenancy;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Optional;

import org.opentenancy.shared.crypto.SecretBox;
import org.springframework.stereotype.Component;

/**
 * The secret links of listings and applications (ADR-054): 32 random bytes, stored as SHA-256 hash for the lookup
 * and – so staff can copy or send a link again – encrypted with the secret key of the installation.
 */
@Component
class ListingTokens {

    private static final SecureRandom RANDOM = new SecureRandom();

    private final SecretBox secrets;

    ListingTokens(SecretBox secrets) {
        this.secrets = secrets;
    }

    record Token(String value, String hash, String encrypted) {

        @Override
        public String toString() {
            return "Token[redacted]";
        }
    }

    Token create() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        String value = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        return new Token(value, hash(value), secrets.available() ? secrets.encrypt(value) : null);
    }

    Optional<String> decrypt(String encrypted) {
        return Optional.ofNullable(encrypted).filter(secrets::readable).map(secrets::decrypt);
    }

    /** Only well-formed tokens are looked up. */
    static boolean wellFormed(String token) {
        return token != null && token.matches("[A-Za-z0-9_-]{40,60}");
    }

    static String hash(String token) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
