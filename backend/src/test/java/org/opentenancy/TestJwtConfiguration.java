package org.opentenancy;

import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.NoSuchAlgorithmException;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

/**
 * Replaces Keycloak in integration tests: tokens are signed with a key generated per test run and
 * validated by a decoder that trusts only this key. The full security filter chain still runs.
 */
@TestConfiguration(proxyBeanMethods = false)
public class TestJwtConfiguration {

    /** Issues signed access tokens for a subject. */
    public static final class TestTokens {

        private final NimbusJwtEncoder encoder;

        private TestTokens(NimbusJwtEncoder encoder) {
            this.encoder = encoder;
        }

        public String forSubject(String subject) {
            return forSubject(subject, null);
        }

        /** A token with the user's name, as Keycloak sends it. */
        public String forSubject(String subject, String name) {
            return forSubject(subject, name, null);
        }

        /** A token with the user's name and email, as Keycloak sends it. */
        public String forSubject(String subject, String name, String email) {
            Instant now = Instant.now();
            JwtClaimsSet.Builder builder = JwtClaimsSet.builder()
                    .issuer("https://test-issuer")
                    .subject(subject)
                    .issuedAt(now)
                    .expiresAt(now.plus(5, ChronoUnit.MINUTES));
            if (name != null) {
                builder.claim("name", name);
            }
            if (email != null) {
                builder.claim("email", email).claim("email_verified", true);
            }
            JwtClaimsSet claims = builder.build();
            JwsHeader header = JwsHeader.with(SignatureAlgorithm.RS256).build();
            return encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
        }
    }

    private final KeyPair keyPair = generateKeyPair();

    @Bean
    JwtDecoder testJwtDecoder() {
        return NimbusJwtDecoder.withPublicKey((RSAPublicKey) keyPair.getPublic()).build();
    }

    @Bean
    TestTokens testTokens() {
        RSAKey key = new RSAKey.Builder((RSAPublicKey) keyPair.getPublic())
                .privateKey((RSAPrivateKey) keyPair.getPrivate())
                .build();
        return new TestTokens(new NimbusJwtEncoder(new ImmutableJWKSet<>(new JWKSet(key))));
    }

    private static KeyPair generateKeyPair() {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);
            return generator.generateKeyPair();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
