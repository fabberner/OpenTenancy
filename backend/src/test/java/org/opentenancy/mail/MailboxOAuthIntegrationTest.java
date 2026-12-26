package org.opentenancy.mail;

import static org.opentenancy.jooq.Tables.AUDIT_ENTRY;
import static org.opentenancy.jooq.Tables.MAILBOX;
import static org.opentenancy.jooq.Tables.OUTGOING_EMAIL;
import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.InputStream;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

import com.icegreen.greenmail.util.GreenMail;
import com.icegreen.greenmail.util.ServerSetup;
import com.icegreen.greenmail.util.ServerSetupTest;
import com.jayway.jsonpath.JsonPath;
import com.sun.net.httpserver.HttpServer;
import org.opentenancy.IntegrationTest;
import org.opentenancy.TestDatabase;
import org.opentenancy.TestDatabase.TestUser;
import org.opentenancy.TestJwtConfiguration.TestTokens;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * Mailboxes signed in through OAuth (requirement 161): the authorization code flow with PKCE against a mock
 * authorization server, and XOAUTH2 with the refreshed access token against GreenMail.
 */
@IntegrationTest
class MailboxOAuthIntegrationTest {

    private static final String URI = "/api/v1/mailboxes";
    private static final String ADDRESS = "verwaltung@gmail.example";
    private static final String ACCESS_TOKEN = "access-token-1";
    private static final List<String> TOKEN_REQUESTS = new CopyOnWriteArrayList<>();
    private static final HttpServer AUTHORIZATION = authorizationServer();

    @DynamicPropertySource
    static void oauth(DynamicPropertyRegistry registry) {
        String base = "http://127.0.0.1:" + AUTHORIZATION.getAddress().getPort();
        registry.add("app.mail.oauth.google.client-id", () -> "client-1");
        registry.add("app.mail.oauth.google.client-secret", () -> "secret-1");
        registry.add("app.mail.oauth.google.authorize-uri", () -> base + "/authorize");
        registry.add("app.mail.oauth.google.token-uri", () -> base + "/token");
        registry.add("app.public-url", () -> "https://ot.example");
    }

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private TestDatabase database;

    @Autowired
    private TestTokens tokens;

    /** The address the provider names for the next sign-in. */
    private static volatile String signedIn = ADDRESS;

    private GreenMail server;
    private TestUser clerk;

    @BeforeEach
    void serverAndOrganization() {
        server = new GreenMail(ServerSetup.dynamicPort(ServerSetupTest.SMTP_IMAP));
        server.start();
        // GreenMail takes the XOAUTH2 token as the user's password.
        server.setUser(ADDRESS, ADDRESS, ACCESS_TOKEN);
        long tenant = database.createOrganization("OAuth " + UUID.randomUUID());
        clerk = database.createUser(tenant, "CLERK");
        TOKEN_REQUESTS.clear();
    }

    @AfterEach
    void stop() {
        signedIn = ADDRESS;
        server.stop();
    }

    @AfterAll
    static void stopAuthorization() {
        AUTHORIZATION.stop(0);
    }

    @Test
    void aGoogleMailboxIsSignedInAndReadWithXoauth2() {
        assertThat(body(get(URI + "/oauth/providers"))).isEqualTo("[\"GOOGLE\"]");

        String url = JsonPath.read(body(post(URI + "/oauth/start", """
                {"provider": "GOOGLE", "displayName": "Verwaltung"}
                """)), "$.url");
        assertThat(url).contains("code_challenge_method=S256").contains("client_id=client-1")
                .contains("redirect_uri=https://ot.example/api/v1/mailboxes/oauth/callback");
        String state = parameter(url, "state");

        // The provider sends the browser back without a token; the state names the user.
        MvcTestResult callback = mvc.get().uri(URI + "/oauth/callback?code=code-1&state=" + state).exchange();
        assertThat(callback).hasStatus(HttpStatus.FOUND);
        String location = callback.getResponse().getHeader(HttpHeaders.LOCATION);
        assertThat(location).startsWith("https://ot.example/inbox?oauth=connected&mailbox=");
        long id = Long.parseLong(location.substring(location.lastIndexOf('=') + 1));
        assertThat(TOKEN_REQUESTS.getFirst()).contains("grant_type=authorization_code").contains("code_verifier=");

        String mailboxes = body(get(URI));
        assertThat(JsonPath.<String>read(mailboxes, "$[0].address")).isEqualTo(ADDRESS);
        assertThat(JsonPath.<String>read(mailboxes, "$[0].authKind")).isEqualTo("OAUTH_GOOGLE");
        assertThat(mailboxes).doesNotContain("refresh-token-1");
        assertThat(database.asOwner().select(MAILBOX.SECRET).from(MAILBOX).where(MAILBOX.ID.eq(id))
                .fetchOne(MAILBOX.SECRET)).startsWith("v1:").doesNotContain("refresh-token-1");
        // Requirement 188 (decision 549): the mailbox itself learns who connected it; the sign-in is in the audit log.
        var notice = database.asOwner().select(OUTGOING_EMAIL.RECIPIENTS, OUTGOING_EMAIL.TEXT).from(OUTGOING_EMAIL)
                .where(OUTGOING_EMAIL.SOURCE.eq("MAILBOX"), OUTGOING_EMAIL.SOURCE_ID.eq(id)).fetchOne();
        assertThat(notice).isNotNull();
        assertThat(String.valueOf(notice.value1())).contains(ADDRESS);
        assertThat(notice.value2()).contains(ADDRESS).contains("Google");
        assertThat(database.asOwner().fetchCount(AUDIT_ENTRY, AUDIT_ENTRY.TABLE_NAME.eq("mailbox"),
                AUDIT_ENTRY.RECORD_ID.eq(id))).isPositive();

        // Against GreenMail instead of Gmail: the refreshed access token signs in with XOAUTH2.
        database.asOwner().update(MAILBOX).set(MAILBOX.IMAP_HOST, "127.0.0.1")
                .set(MAILBOX.IMAP_PORT, server.getImap().getPort()).set(MAILBOX.IMAP_SECURITY, "NONE")
                .where(MAILBOX.ID.eq(id)).execute();
        assertThat(body(get(URI + "/" + id + "/folders"))).contains("INBOX");
        assertThat(TOKEN_REQUESTS.getLast()).contains("grant_type=refresh_token")
                .contains("refresh_token=refresh-token-1");

        // Signing in again with another mailbox leaves this one as it is.
        signedIn = "other@example.com";
        String again = parameter(JsonPath.read(body(post(URI + "/oauth/start", """
                {"provider": "GOOGLE", "displayName": "Verwaltung", "mailboxId": %d}
                """.formatted(id))), "$.url"), "state");
        String stored = database.asOwner().select(MAILBOX.SECRET).from(MAILBOX).where(MAILBOX.ID.eq(id))
                .fetchOne(MAILBOX.SECRET);
        assertThat(mvc.get().uri(URI + "/oauth/callback?code=code-2&state=" + again).exchange().getResponse()
                .getHeader(HttpHeaders.LOCATION)).startsWith("https://ot.example/inbox?oauth=").contains("failed");
        assertThat(database.asOwner().select(MAILBOX.SECRET).from(MAILBOX).where(MAILBOX.ID.eq(id))
                .fetchOne(MAILBOX.SECRET)).isEqualTo(stored);

        // A state is used once.
        assertThat(mvc.get().uri(URI + "/oauth/callback?code=code-1&state=" + state).exchange().getResponse()
                .getHeader(HttpHeaders.LOCATION)).isEqualTo("https://ot.example/inbox?oauth=failed");
    }

    private static HttpServer authorizationServer() {
        try {
            HttpServer http = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            http.createContext("/token", exchange -> {
                String form;
                try (InputStream in = exchange.getRequestBody()) {
                    form = URLDecoder.decode(new String(in.readAllBytes(), StandardCharsets.UTF_8),
                            StandardCharsets.UTF_8);
                }
                TOKEN_REQUESTS.add(form);
                String claims = Base64.getUrlEncoder().withoutPadding().encodeToString(
                        ("{\"email\": \"" + signedIn + "\"}").getBytes(StandardCharsets.UTF_8));
                byte[] answer = ("""
                        {"access_token": "%s", "refresh_token": "refresh-token-1", "expires_in": 3600,
                         "id_token": "e30.%s.sig", "token_type": "Bearer"}
                        """.formatted(ACCESS_TOKEN, claims)).getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, answer.length);
                exchange.getResponseBody().write(answer);
                exchange.close();
            });
            http.start();
            return http;
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String parameter(String url, String name) {
        for (String part : url.substring(url.indexOf('?') + 1).split("&")) {
            if (part.startsWith(name + "=")) {
                return URLDecoder.decode(part.substring(name.length() + 1), StandardCharsets.UTF_8);
            }
        }
        throw new IllegalArgumentException(name);
    }

    private MvcTestResult get(String uri) {
        return mvc.get().uri(uri).header(HttpHeaders.AUTHORIZATION, "Bearer " + tokens.forSubject(clerk.subject()))
                .exchange();
    }

    private MvcTestResult post(String uri, String json) {
        return mvc.post().uri(uri).header(HttpHeaders.AUTHORIZATION, "Bearer " + tokens.forSubject(clerk.subject()))
                .contentType(MediaType.APPLICATION_JSON).content(json).exchange();
    }

    private static String body(MvcTestResult result) {
        try {
            return result.getResponse().getContentAsString(StandardCharsets.UTF_8);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
