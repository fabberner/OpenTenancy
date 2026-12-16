package org.opentenancy.desktop;

import org.opentenancy.shared.text.Strings;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateCrtKey;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.RSAPublicKeySpec;
import java.util.Base64;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import com.nimbusds.jose.jwk.source.JWKSource;
import com.nimbusds.jose.proc.SecurityContext;
import org.opentenancy.organization.LocalLogins;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.AuthenticationProvider;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.FactorGrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.ClientAuthenticationMethod;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.oidc.OidcScopes;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.server.authorization.OAuth2TokenType;
import org.springframework.security.oauth2.server.authorization.client.InMemoryRegisteredClientRepository;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClient;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClientRepository;
import org.springframework.security.oauth2.server.authorization.settings.AuthorizationServerSettings;
import org.springframework.security.oauth2.server.authorization.settings.ClientSettings;
import org.springframework.security.oauth2.server.authorization.settings.TokenSettings;
import org.springframework.security.oauth2.server.authorization.token.JwtEncodingContext;
import org.springframework.security.oauth2.server.authorization.token.OAuth2TokenCustomizer;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.LoginUrlAuthenticationEntryPoint;
import org.springframework.security.web.authentication.rememberme.TokenBasedRememberMeServices;
import org.springframework.security.web.util.matcher.MediaTypeRequestMatcher;

/**
 * The backend as its own OpenID provider in the desktop app (requirement 100, ADR-041). The frontend keeps its OIDC
 * login (authorization code with PKCE, client {@code ot-frontend}) and the API keeps checking tokens as a resource
 * server; only the issuer is the backend itself instead of Keycloak. Logins are checked by {@link LocalLogins}.
 *
 * <ul>
 *   <li>The signing key comes from the desktop app's secrets, so a login survives a restart of the backend; the
 *   access token lasts 12 hours without refresh token (decision 292).</li>
 *   <li>"Stay logged in on this computer" is a remember-me cookie for 30 days, off by default (decision 292).</li>
 * </ul>
 */
@Configuration(proxyBeanMethods = false)
@Profile("desktop")
class LocalAuthorizationServerConfig {

    static final String CLIENT_ID = "ot-frontend";
    static final String AUDIENCE = "ot-api";
    static final Duration ACCESS_TOKEN = Duration.ofHours(12);
    static final Duration REMEMBER_ME = Duration.ofDays(30);

    /** Authorization, token, JWK, discovery, user info and logout endpoints. */
    @Bean
    @Order(1)
    SecurityFilterChain authorizationServerChain(HttpSecurity http) throws Exception {
        http.oauth2AuthorizationServer(server -> {
            http.securityMatcher(server.getEndpointsMatcher());
            server.oidc(Customizer.withDefaults());
        });
        http
                .authorizeHttpRequests(auth -> auth.anyRequest().authenticated())
                // The public client sends no cookie for the token request; CSRF is not needed for these endpoints.
                .csrf(csrf -> csrf.disable()) // NOSONAR S4502: no cookies
                .exceptionHandling(exceptions -> exceptions.defaultAuthenticationEntryPointFor(
                        new LoginUrlAuthenticationEntryPoint("/login"), new MediaTypeRequestMatcher(MediaType.TEXT_HTML)))
                .oauth2ResourceServer(resource -> resource.jwt(Customizer.withDefaults()));
        return http.build();
    }

    /**
     * The login page and form, with "stay logged in": an unauthenticated authorization request is sent here, and a
     * valid cookie logs in on this page and goes straight back (the authorization endpoint checks its request before
     * a remember-me filter could run).
     */
    @Bean
    @Order(2)
    SecurityFilterChain loginChain(HttpSecurity http, LocalLogins logins, TokenBasedRememberMeServices rememberMe)
            throws Exception {
        http.securityMatcher("/login", "/login/**", "/logout")
                .authorizeHttpRequests(auth -> auth.anyRequest().permitAll())
                // Only in this chain: as a global bean, a failed login would be checked (and counted) twice.
                .authenticationProvider(localLogin(logins))
                .headers(headers -> headers.contentSecurityPolicy(
                        csp -> csp.policyDirectives(DesktopWebConfig.CONTENT_SECURITY_POLICY)))
                .formLogin(form -> form.loginPage("/login").failureHandler(new LoginFailureHandler()))
                .rememberMe(remember -> remember.rememberMeServices(rememberMe))
                .logout(logout -> logout.logoutUrl("/logout").logoutSuccessUrl("/login?logout"));
        return http.build();
    }

    @Bean
    TokenBasedRememberMeServices rememberMeServices(@Value("${app.desktop.remember-me-key:}") String key,
            LocalRememberMeUsers users) {
        // The desktop app keeps the key between starts; without one, the cookie lasts until the app is closed.
        String secret = key.isBlank() ? UUID.randomUUID().toString() : key;
        TokenBasedRememberMeServices services = new TokenBasedRememberMeServices(secret, users);
        services.setParameter("remember");
        services.setCookieName("ot-remember");
        services.setTokenValiditySeconds((int) REMEMBER_ME.toSeconds());
        services.setUseSecureCookie(false);
        return services;
    }

    /** Checks login and password with the local users; the subject becomes the name of the authentication. */
    private static AuthenticationProvider localLogin(LocalLogins logins) {
        return new AuthenticationProvider() {
            @Override
            public Authentication authenticate(Authentication authentication) {
                String subject = logins.authenticate(authentication.getName(),
                        String.valueOf(authentication.getCredentials()));
                // The password factor with its time: the ID token's auth_time comes from it.
                return UsernamePasswordAuthenticationToken.authenticated(subject, null, List.of(
                        new SimpleGrantedAuthority("ROLE_LOCAL_LOGIN"),
                        FactorGrantedAuthority.withAuthority(FactorGrantedAuthority.PASSWORD_AUTHORITY)
                                .issuedAt(Instant.now()).build()));
            }

            @Override
            public boolean supports(Class<?> type) {
                return UsernamePasswordAuthenticationToken.class.isAssignableFrom(type);
            }
        };
    }

    @Bean
    RegisteredClientRepository registeredClients(@Value("${app.public-url}") String publicUrl) {
        String origin = Strings.stripTrailing(publicUrl, '/');
        RegisteredClient frontend = RegisteredClient.withId(UUID.randomUUID().toString())
                .clientId(CLIENT_ID)
                .clientAuthenticationMethod(ClientAuthenticationMethod.NONE)
                .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
                .redirectUri(origin)
                .postLogoutRedirectUri(origin)
                // The page "Logged out" of the frontend (requirement 113).
                .postLogoutRedirectUri(origin + "/signed-out")
                .scope(OidcScopes.OPENID)
                .scope(OidcScopes.PROFILE)
                .clientSettings(ClientSettings.builder().requireProofKey(true).requireAuthorizationConsent(false)
                        .build())
                .tokenSettings(TokenSettings.builder().accessTokenTimeToLive(ACCESS_TOKEN).build())
                .build();
        return new InMemoryRegisteredClientRepository(frontend);
    }

    @Bean
    AuthorizationServerSettings authorizationServerSettings(@Value("${app.public-url}") String publicUrl) {
        return AuthorizationServerSettings.builder().issuer(Strings.stripTrailing(publicUrl, '/')).build();
    }

    /**
     * The signing key the desktop app keeps in its secrets ({@code app.desktop.signing-key}), so logins survive a
     * restart of the backend; without it a new key per start. It never leaves this computer.
     */
    @Bean
    JWKSource<SecurityContext> jwkSource(@Value("${app.desktop.signing-key:}") String signingKey)
            throws GeneralSecurityException, JOSEException {
        KeyPair pair;
        if (signingKey.isBlank()) {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);
            pair = generator.generateKeyPair();
        } else {
            KeyFactory factory = KeyFactory.getInstance("RSA");
            RSAPrivateCrtKey privateKey = (RSAPrivateCrtKey) factory.generatePrivate(
                    new PKCS8EncodedKeySpec(Base64.getDecoder().decode(signingKey.strip())));
            pair = new KeyPair(factory.generatePublic(
                    new RSAPublicKeySpec(privateKey.getModulus(), privateKey.getPublicExponent())), privateKey);
        }
        RSAKey key = new RSAKey.Builder((RSAPublicKey) pair.getPublic()).privateKey((RSAPrivateKey) pair.getPrivate())
                .keyIDFromThumbprint().build();
        return new ImmutableJWKSet<>(new JWKSet(key));
    }

    /**
     * The access token is for the API ({@code aud = ot-api}), as the Keycloak client's audience mapper does; both
     * tokens carry name and email of the user as Keycloak's do (the frontend shows the name).
     */
    @Bean
    OAuth2TokenCustomizer<JwtEncodingContext> tokenClaims(LocalLogins logins) {
        return context -> {
            if (OAuth2TokenType.ACCESS_TOKEN.equals(context.getTokenType())) {
                context.getClaims().audience(List.of(AUDIENCE));
            }
            logins.profile(context.getPrincipal().getName()).ifPresent(profile -> {
                if (profile.name() != null) {
                    context.getClaims().claim("name", profile.name());
                }
                if (profile.email() != null) {
                    context.getClaims().claim("email", profile.email()).claim("preferred_username", profile.email());
                }
            });
        };
    }

    /** The API checks the tokens with the key of this process, without asking itself over HTTP. */
    @Bean
    JwtDecoder jwtDecoder(JWKSource<SecurityContext> keys, @Value("${app.public-url}") String publicUrl) {
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withJwkSource(keys).build();
        OAuth2TokenValidator<Jwt> audience = new JwtClaimValidator<List<String>>("aud",
                aud -> aud != null && aud.contains(AUDIENCE));
        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(
                JwtValidators.createDefaultWithIssuer(Strings.stripTrailing(publicUrl, '/')), audience));
        return decoder;
    }
}
