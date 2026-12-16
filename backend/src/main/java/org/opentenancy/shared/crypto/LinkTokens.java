package org.opentenancy.shared.crypto;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Optional;

import org.springframework.stereotype.Component;

/**
 * Secret links of single records (ADR-054, ADR-058): 32 random bytes, stored as SHA-256 hash for the lookup and –
 * so staff can copy or send a link again – encrypted with the secret key of the installation.
 */
@Component
public class LinkTokens {

    private static final SecureRandom RANDOM = new SecureRandom();

    private final SecretBox secrets;

    LinkTokens(SecretBox secrets) {
        this.secrets = secrets;
    }

    public record Token(String value, String hash, String encrypted) {

        @Override
        public String toString() {
            return "Token[redacted]";
        }
    }

    public Token create() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        String value = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        return new Token(value, hash(value), secrets.available() ? secrets.encrypt(value) : null);
    }

    /** Empty when the key is missing or changed: the link still works for whoever has it, but is not shown again. */
    public Optional<String> decrypt(String encrypted) {
        return Optional.ofNullable(encrypted).filter(secrets::readable).map(secrets::decrypt);
    }

    /** Only well-formed tokens are looked up. */
    public static boolean wellFormed(String token) {
        return token != null && token.matches("[A-Za-z0-9_-]{40,60}");
    }

    public static String hash(String token) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
