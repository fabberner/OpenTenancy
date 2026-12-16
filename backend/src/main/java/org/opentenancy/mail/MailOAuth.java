package org.opentenancy.mail;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.opentenancy.mail.MailConnector.MailProblem;
import org.opentenancy.mail.MailboxRepository.AuthKind;
import org.opentenancy.mail.MailboxRepository.Mailbox;
import org.opentenancy.mail.MailboxRepository.Security;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.util.UriComponentsBuilder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Mailboxes signed in through Microsoft 365 or Google (requirement 161, decision 414): the authorization code flow with
 * PKCE, the state bound to the user who started it, and fresh access tokens from the stored refresh token for XOAUTH2.
 * Tokens are never logged; the refresh token is stored encrypted by the caller (decision 419).
 */
@Component
class MailOAuth {

    /** How long a started sign-in waits for the provider's answer. */
    static final Duration STATE_LIFETIME = Duration.ofMinutes(10);
    /** Below the controller's path /api/v1/mailboxes. */
    static final String CALLBACK_PATH_IN_API = "/oauth/callback";
    static final String CALLBACK_PATH = "/api/v1/mailboxes" + CALLBACK_PATH_IN_API;

    enum Provider {
        MICROSOFT(AuthKind.OAUTH_MICROSOFT, "outlook.office365.com", 993, Security.SSL, "smtp.office365.com", 587,
                Security.STARTTLS,
                "openid email offline_access https://outlook.office.com/IMAP.AccessAsUser.All "
                        + "https://outlook.office.com/SMTP.Send"),
        GOOGLE(AuthKind.OAUTH_GOOGLE, "imap.gmail.com", 993, Security.SSL, "smtp.gmail.com", 465, Security.SSL,
                "openid email https://mail.google.com/");

        final AuthKind authKind;
        final String imapHost;
        final int imapPort;
        final Security imapSecurity;
        final String smtpHost;
        final int smtpPort;
        final Security smtpSecurity;
        final String scope;

        Provider(AuthKind authKind, String imapHost, int imapPort, Security imapSecurity, String smtpHost,
                int smtpPort, Security smtpSecurity, String scope) {
            this.authKind = authKind;
            this.imapHost = imapHost;
            this.imapPort = imapPort;
            this.imapSecurity = imapSecurity;
            this.smtpHost = smtpHost;
            this.smtpPort = smtpPort;
            this.smtpSecurity = smtpSecurity;
            this.scope = scope;
        }

        static Provider of(AuthKind kind) {
            for (Provider provider : values()) {
                if (provider.authKind == kind) {
                    return provider;
                }
            }
            throw new IllegalArgumentException("No OAuth provider for " + kind);
        }
    }

    /** The registration of one provider by the operator (.env); unconfigured without client id. */
    record Registration(String clientId, String clientSecret, String authorizeUri, String tokenUri) {

        boolean configured() {
            return clientId != null && !clientId.isBlank() && clientSecret != null && !clientSecret.isBlank();
        }

        @Override
        public String toString() {
            return "Registration[redacted]";
        }
    }

    /** A started sign-in: who started it, for which mailbox kind, and the PKCE verifier. */
    record Pending(long tenantId, long userId, boolean shared, String displayName, Long mailboxId,
            Provider provider, String verifier, Instant expiresAt) {

        @Override
        public String toString() {
            return "Pending[provider=" + provider + ", redacted]";
        }
    }

    /** The answer of the token endpoint; the address is read from the ID token. */
    record Tokens(String accessToken, String refreshToken, Instant expiresAt, String address) {

        @Override
        public String toString() {
            return "Tokens[redacted]";
        }
    }

    /** A fresh access token and, when the provider rotated it, the new refresh token. */
    record Access(String token, String newRefreshToken) {

        @Override
        public String toString() {
            return "Access[redacted]";
        }
    }

    private final Map<Provider, Registration> registrations;
    private final String redirectUri;
    private final Clock clock;
    private final RestClient http;
    private final ObjectMapper json;
    private final SecureRandom random = new SecureRandom();
    private final Map<String, Pending> pending = new ConcurrentHashMap<>();
    private final Map<Long, CachedToken> cache = new ConcurrentHashMap<>();

    private record CachedToken(String refreshToken, String accessToken, Instant expiresAt) {
    }

    MailOAuth(@Value("${app.public-url}") String publicUrl,
            @Value("${app.mail.oauth.microsoft.client-id:}") String microsoftId,
            @Value("${app.mail.oauth.microsoft.client-secret:}") String microsoftSecret,
            @Value("${app.mail.oauth.microsoft.tenant:common}") String microsoftTenant,
            @Value("${app.mail.oauth.microsoft.authorize-uri:}") String microsoftAuthorize,
            @Value("${app.mail.oauth.microsoft.token-uri:}") String microsoftToken,
            @Value("${app.mail.oauth.google.client-id:}") String googleId,
            @Value("${app.mail.oauth.google.client-secret:}") String googleSecret,
            @Value("${app.mail.oauth.google.authorize-uri:https://accounts.google.com/o/oauth2/v2/auth}")
            String googleAuthorize,
            @Value("${app.mail.oauth.google.token-uri:https://oauth2.googleapis.com/token}") String googleToken,
            Clock clock, ObjectMapper json) {
        String microsoftBase = "https://login.microsoftonline.com/" + microsoftTenant + "/oauth2/v2.0/";
        this.registrations = Map.of(
                Provider.MICROSOFT, new Registration(microsoftId, microsoftSecret,
                        microsoftAuthorize.isBlank() ? microsoftBase + "authorize" : microsoftAuthorize,
                        microsoftToken.isBlank() ? microsoftBase + "token" : microsoftToken),
                Provider.GOOGLE, new Registration(googleId, googleSecret, googleAuthorize, googleToken));
        this.redirectUri = stripSlash(publicUrl) + CALLBACK_PATH;
        this.clock = clock;
        this.http = RestClient.create();
        this.json = json;
    }

    /** The providers the operator registered; the dialog offers only these. */
    List<Provider> configured() {
        List<Provider> result = new ArrayList<>();
        for (Provider provider : Provider.values()) {
            if (registrations.get(provider).configured()) {
                result.add(provider);
            }
        }
        return result;
    }

    /** Starts a sign-in: the address of the provider's login page with state and PKCE challenge. */
    String start(Provider provider, long tenantId, long userId, boolean shared, String displayName, Long mailboxId) {
        Registration registration = registration(provider);
        removeExpired();
        String state = token(32);
        String verifier = token(48);
        pending.put(state, new Pending(tenantId, userId, shared, displayName, mailboxId, provider, verifier,
                clock.instant().plus(STATE_LIFETIME)));
        UriComponentsBuilder uri = UriComponentsBuilder.fromUriString(registration.authorizeUri())
                .queryParam("client_id", registration.clientId())
                .queryParam("response_type", "code")
                .queryParam("redirect_uri", redirectUri)
                .queryParam("scope", provider.scope)
                .queryParam("state", state)
                .queryParam("code_challenge", challenge(verifier))
                .queryParam("code_challenge_method", "S256")
                .queryParam("prompt", provider == Provider.GOOGLE ? "consent" : "select_account");
        if (provider == Provider.GOOGLE) {
            uri.queryParam("access_type", "offline");
        }
        return uri.encode().build().toUriString();
    }

    /** The sign-in started with this state, once; null when unknown or expired. */
    Pending take(String state) {
        Pending started = state == null ? null : pending.remove(state);
        return started == null || started.expiresAt().isBefore(clock.instant()) ? null : started;
    }

    /** Exchanges the code of the callback for tokens. */
    Tokens exchange(Pending started, String code) {
        Registration registration = registration(started.provider());
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("grant_type", "authorization_code");
        form.add("code", code);
        form.add("redirect_uri", redirectUri);
        form.add("client_id", registration.clientId());
        form.add("client_secret", registration.clientSecret());
        form.add("code_verifier", started.verifier());
        JsonNode answer = post(registration.tokenUri(), form);
        String refresh = text(answer, "refresh_token");
        if (refresh == null) {
            throw new MailProblem(MailProblem.Kind.AUTHENTICATION, null);
        }
        return new Tokens(text(answer, "access_token"), refresh, expiry(answer), address(text(answer, "id_token")));
    }

    /** A fresh access token for the mailbox, from the cache while it is valid for another minute. */
    Access accessToken(Mailbox mailbox, String refreshToken) {
        CachedToken cached = cache.get(mailbox.id());
        if (cached != null && cached.refreshToken().equals(refreshToken)
                && cached.expiresAt().isAfter(clock.instant().plusSeconds(60))) {
            return new Access(cached.accessToken(), null);
        }
        Provider provider = Provider.of(mailbox.authKind());
        Registration registration = registration(provider);
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("grant_type", "refresh_token");
        form.add("refresh_token", refreshToken);
        form.add("client_id", registration.clientId());
        form.add("client_secret", registration.clientSecret());
        JsonNode answer = post(registration.tokenUri(), form);
        String access = text(answer, "access_token");
        String rotated = text(answer, "refresh_token");
        String current = rotated == null ? refreshToken : rotated;
        cache.put(mailbox.id(), new CachedToken(current, access, expiry(answer)));
        return new Access(access, rotated == null || rotated.equals(refreshToken) ? null : rotated);
    }

    /** Forgets the cached token, e.g. when the mailbox is removed or signed in again. */
    void forget(long mailboxId) {
        cache.remove(mailboxId);
    }

    private Registration registration(Provider provider) {
        Registration registration = registrations.get(provider);
        if (!registration.configured()) {
            throw new MailProblem(MailProblem.Kind.AUTHENTICATION, null);
        }
        return registration;
    }

    private JsonNode post(String uri, MultiValueMap<String, String> form) {
        try {
            String body = http.post().uri(URI.create(uri)).contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .accept(MediaType.APPLICATION_JSON).body(form).retrieve().body(String.class);
            return json.readTree(body == null ? "{}" : body);
        } catch (RestClientResponseException e) {
            // invalid_grant: consent revoked or the refresh token expired – the mailbox needs a new sign-in.
            throw new MailProblem(e.getStatusCode().is4xxClientError() ? MailProblem.Kind.AUTHENTICATION
                    : MailProblem.Kind.CONNECTION, null);
        } catch (Exception _) {
            throw new MailProblem(MailProblem.Kind.CONNECTION, null);
        }
    }

    private Instant expiry(JsonNode answer) {
        JsonNode seconds = answer.get("expires_in");
        return clock.instant().plusSeconds(seconds == null ? 3000 : seconds.asLong());
    }

    /** The email address in the ID token (received directly from the token endpoint, so not verified again). */
    private String address(String idToken) {
        if (idToken == null) {
            return null;
        }
        String[] parts = idToken.split("\\.");
        if (parts.length < 2) {
            return null;
        }
        try {
            JsonNode claims = json.readTree(Base64.getUrlDecoder().decode(parts[1]));
            String email = text(claims, "email");
            return email != null ? email : text(claims, "preferred_username");
        } catch (Exception _) {
            return null;
        }
    }

    private static String text(JsonNode node, String field) {
        JsonNode value = node.get(field);
        return value == null || value.isNull() || value.asString().isBlank() ? null : value.asString();
    }

    private String token(int bytes) {
        byte[] value = new byte[bytes];
        random.nextBytes(value);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(value);
    }

    private static String challenge(String verifier) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(verifier.getBytes(StandardCharsets.US_ASCII));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private void removeExpired() {
        Instant now = clock.instant();
        pending.values().removeIf(p -> p.expiresAt().isBefore(now));
    }

    private static String stripSlash(String url) {
        return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
    }
}
