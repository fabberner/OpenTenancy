package org.opentenancy.desktop;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.CookieManager;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import org.opentenancy.TestcontainersConfiguration;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.util.TestSocketUtils;

/**
 * The backend in the profile "desktop" (requirement 100, ADR-041), through real HTTP: the first start creates the
 * organization and its administrator, the frontend's login (authorization code with PKCE) gets a token from the
 * backend itself, the API accepts it, the portal and invitations are closed, and the frontend is served.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.DEFINED_PORT,
        properties = {"app.bulk.delay=PT24H", "app.mail.dispatch-delay=PT24H"})
@ActiveProfiles("desktop")
@Import(TestcontainersConfiguration.class)
@Tag("integration")
class DesktopLoginIntegrationTest {

    private static final int PORT = TestSocketUtils.findAvailableTcpPort();
    private static final String ORIGIN = "http://127.0.0.1:" + PORT;
    private static final String ADMIN = "anna.admin@example.com";
    private static final String PASSWORD = "first-password-1";
    private static final Path DATA = createData();
    private static final ObjectMapper JSON = JsonMapper.builder().build();
    /** The key the desktop app keeps in its secrets (PKCS#8, base64). */
    private static final String SIGNING_KEY = signingKey();

    @DynamicPropertySource
    static void desktop(DynamicPropertyRegistry registry) {
        registry.add("server.port", () -> PORT);
        registry.add("app.public-url", () -> ORIGIN);
        registry.add("app.desktop.frontend-dir", () -> DATA.resolve("frontend").toString());
        registry.add("app.documents.storage.directory", () -> DATA.resolve("documents").toString());
        registry.add("app.setup.organization-name", () -> "Anna's houses");
        registry.add("app.setup.admin-name", () -> "Anna Admin");
        registry.add("app.setup.admin-email", () -> ADMIN);
        registry.add("app.setup.admin-password-file", () -> DATA.resolve("first-password").toString());
        registry.add("app.desktop.signing-key", () -> SIGNING_KEY);
    }

    private static String signingKey() {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);
            return Base64.getEncoder().encodeToString(generator.generateKeyPair().getPrivate().getEncoded());
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static Path createData() {
        try {
            Path data = Files.createTempDirectory("ot-desktop-test-");
            Files.createDirectories(data.resolve("frontend"));
            Files.writeString(data.resolve("frontend/index.html"), "<!doctype html><ot-root></ot-root>");
            Files.writeString(data.resolve("frontend/main.js"), "console.log('app');");
            Files.writeString(data.resolve("first-password"), PASSWORD + "\n");
            return data;
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    @Test
    void theFirstAdministratorLogsInWithTheFrontendsFlowAndUsesTheApi() throws Exception {
        assertThat(DATA.resolve("first-password")).doesNotExist();

        String token = logIn(ADMIN, PASSWORD, false).token();

        String[] parts = token.split("\\.");
        JsonNode claims = JSON.readTree(Base64.getUrlDecoder().decode(parts[1]));
        // Signed with the key of the app (the key ID is its thumbprint, the same after every start).
        JsonNode jwks = json(get("/oauth2/jwks", null));
        assertThat(jwks.path("keys")).hasSize(1);
        assertThat(JSON.readTree(Base64.getUrlDecoder().decode(parts[0])).path("kid").asText())
                .isEqualTo(jwks.path("keys").get(0).path("kid").asText());
        assertThat(claims.path("name").asText()).isEqualTo("Anna Admin");
        assertThat(claims.path("email").asText()).isEqualTo(ADMIN);

        JsonNode me = json(get("/api/v1/me", token));
        assertThat(me.path("roles").toString()).contains("ADMIN");
        assertThat(me.path("permissions").toString()).contains("USER_ADMIN").doesNotContain("PORTAL_INVITE",
                "PORTAL_ADMIN", "INSTALLATION_STATUS_READ");
        assertThat(get("/api/v1/invitations", token).statusCode()).isEqualTo(403);
        assertThat(get("/api/v1/portal/leases", token).statusCode()).isEqualTo(403);
        assertThat(get("/api/v1/properties", token).statusCode()).isEqualTo(200);
    }

    @Test
    void administratorsCreateUsersWhoChangeTheirOwnPassword() throws Exception {
        String admin = logIn(ADMIN, PASSWORD, false).token();
        String email = "clara." + UUID.randomUUID() + "@example.com";
        HttpResponse<String> created = send(json("POST", "/api/v1/local-users", admin, Map.of("email", email,
                "displayName", "Clara Clerk", "roles", new String[] {"CLERK"}, "password", "clara-password-1")));
        assertThat(created.statusCode()).isEqualTo(201);
        assertThat(send(json("POST", "/api/v1/local-users", admin, Map.of("email", email.toUpperCase(),
                "displayName", "Clara Clerk", "roles", new String[] {"CLERK"}, "password", "clara-password-1")))
                .statusCode()).isEqualTo(409);

        String clara = logIn(email, "clara-password-1", false).token();
        assertThat(json(get("/api/v1/me", clara)).path("roles").toString()).contains("CLERK");
        assertThat(send(json("PUT", "/api/v1/me/password", clara,
                Map.of("currentPassword", "wrong-password", "newPassword", "clara-password-2"))).statusCode())
                .isEqualTo(409);
        assertThat(send(json("PUT", "/api/v1/me/password", clara,
                Map.of("currentPassword", "clara-password-1", "newPassword", "clara-password-2"))).statusCode())
                .isEqualTo(204);
        assertThat(logIn(email, "clara-password-2", false).token()).isNotBlank();
        assertThat(send(json("POST", "/api/v1/local-users", clara, Map.of("email", "x@example.com",
                "displayName", "X Y", "roles", new String[] {"CLERK"}, "password", "some-password-1")))
                .statusCode()).isEqualTo(403);
    }

    @Test
    void wrongPasswordsLockTheLoginUntilAnAdministratorSetsANewOne() throws Exception {
        String admin = logIn(ADMIN, PASSWORD, false).token();
        String email = "rita." + UUID.randomUUID() + "@example.com";
        JsonNode rita = json(send(json("POST", "/api/v1/local-users", admin, Map.of("email", email,
                "displayName", "Rita Reader", "roles", new String[] {"READONLY"}, "password", "rita-password-1"))));

        for (int attempt = 1; attempt < 5; attempt++) {
            assertThat(failedLogin(email, "wrong")).endsWith("/login?error");
        }
        assertThat(failedLogin(email, "wrong")).endsWith("/login?locked");
        assertThat(failedLogin(email, "rita-password-1")).endsWith("/login?locked");
        assertThat(failedLogin("nobody@example.com", "whatever")).endsWith("/login?error");

        assertThat(send(json("PUT", "/api/v1/local-users/" + rita.path("id").asLong() + "/password", admin,
                Map.of("password", "rita-password-2"))).statusCode()).isEqualTo(204);
        assertThat(logIn(email, "rita-password-2", false).token()).isNotBlank();
    }

    @Test
    void stayLoggedInLogsInAgainWithTheCookieAlone() throws Exception {
        Login first = logIn(ADMIN, PASSWORD, true);
        HttpClient fresh = client(new CookieManager());
        // Only the remember-me cookie survives the app (session cookies end with it).
        first.cookies().getCookieStore().getCookies().stream().filter(c -> c.getName().equals("ot-remember"))
                .forEach(c -> ((CookieManager) fresh.cookieHandler().orElseThrow()).getCookieStore()
                        .add(URI.create(ORIGIN), c));
        Pkce pkce = new Pkce();
        HttpResponse<String> authorize = fresh.send(page(pkce.authorizeUrl()), HttpResponse.BodyHandlers.ofString());
        assertThat(authorize.headers().firstValue("Location").orElseThrow()).endsWith("/login");
        HttpResponse<String> login = fresh.send(page("/login"), HttpResponse.BodyHandlers.ofString());
        String back = login.headers().firstValue("Location").orElseThrow();
        assertThat(back).contains("/oauth2/authorize");
        authorize = fresh.send(page(back.replace(ORIGIN, "")), HttpResponse.BodyHandlers.ofString());
        String redirect = authorize.headers().firstValue("Location").orElseThrow();
        assertThat(redirect).startsWith(ORIGIN + "?code=");
        assertThat(json(get("/api/v1/me", token(fresh, pkce, redirect))).path("roles").toString()).contains("ADMIN");
    }

    @Test
    void servesTheFrontendWithItsConfiguration() throws Exception {
        HttpResponse<String> config = get("/config.json", null);
        assertThat(json(config).path("oidcAuthority").asText()).isEqualTo(ORIGIN);
        assertThat(json(config).path("mode").asText()).isEqualTo("desktop");
        assertThat(get("/", null).body()).contains("<ot-root>");
        assertThat(get("/properties/12", null).body()).contains("<ot-root>");
        assertThat(get("/main.js", null).body()).contains("console.log");
        HttpResponse<String> login = get("/login", null);
        assertThat(login.body()).contains("name=\"username\"", "name=\"remember\"", "<span>OpenTenancy</span>");
        assertThat(login.headers().firstValue("Content-Security-Policy")).isPresent();
        assertThat(get("/login/assets/login.css", null).statusCode()).isEqualTo(200);
        // Requirement 212: day or night and the street, all from the app itself.
        assertThat(login.body()).contains("<script src=\"login/assets/daytime.js\"></script>");
        assertThat(get("/login/assets/daytime.js", null).headers().firstValue("Content-Type").orElseThrow())
                .contains("javascript");
        for (String picture : new String[] {"street-day", "street-night", "sky-day", "sky-night"}) {
            HttpResponse<String> image = get("/login/assets/" + picture + ".svg", null);
            assertThat(image.statusCode()).isEqualTo(200);
            assertThat(image.headers().firstValue("Content-Type").orElseThrow()).startsWith("image/svg+xml");
        }
    }

    // --- The login of the frontend: authorization code with PKCE, as angular-auth-oidc-client does it. ---

    private record Login(String token, CookieManager cookies) {
    }

    private static final class Pkce {
        final String verifier = UUID.randomUUID() + "-" + UUID.randomUUID();
        final String challenge;

        Pkce() throws Exception {
            challenge = Base64.getUrlEncoder().withoutPadding().encodeToString(
                    MessageDigest.getInstance("SHA-256").digest(verifier.getBytes(StandardCharsets.US_ASCII)));
        }

        String authorizeUrl() {
            return "/oauth2/authorize?" + form(Map.of("response_type", "code", "client_id", "ot-frontend",
                    "redirect_uri", ORIGIN, "scope", "openid profile", "state", "s1", "code_challenge", challenge,
                    "code_challenge_method", "S256", "ui_locales", "de"));
        }
    }

    private Login logIn(String login, String password, boolean remember) throws Exception {
        CookieManager cookies = new CookieManager();
        HttpClient client = client(cookies);
        Pkce pkce = new Pkce();
        HttpResponse<String> authorize = client.send(page(pkce.authorizeUrl()), HttpResponse.BodyHandlers.ofString());
        assertThat(authorize.headers().firstValue("Location").orElseThrow()).endsWith("/login");
        HttpResponse<String> page = client.send(page("/login"), HttpResponse.BodyHandlers.ofString());
        assertThat(page.body()).contains("Anmelden");
        Map<String, String> fields = new LinkedHashMap<>(Map.of("username", login, "password", password,
                "_csrf", csrf(page.body())));
        if (remember) {
            fields.put("remember", "true");
        }
        HttpResponse<String> submitted = client.send(HttpRequest.newBuilder(URI.create(ORIGIN + "/login"))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(form(fields))).build(), HttpResponse.BodyHandlers.ofString());
        String back = submitted.headers().firstValue("Location").orElseThrow();
        assertThat(back).contains("/oauth2/authorize");
        HttpResponse<String> code = client.send(page(back.replace(ORIGIN, "")), HttpResponse.BodyHandlers.ofString());
        String redirect = code.headers().firstValue("Location").orElseThrow();
        assertThat(redirect).startsWith(ORIGIN + "?code=").contains("state=s1");
        return new Login(token(client, pkce, redirect), cookies);
    }

    /** The token request of the frontend with the code from the redirect. */
    private static String token(HttpClient client, Pkce pkce, String redirect) throws Exception {
        String code = java.net.URLDecoder.decode(org.springframework.web.util.UriComponentsBuilder
                .fromUriString(redirect).build().getQueryParams().getFirst("code"), StandardCharsets.UTF_8);
        HttpResponse<String> token = client.send(HttpRequest.newBuilder(URI.create(ORIGIN + "/oauth2/token"))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(form(Map.of("grant_type", "authorization_code",
                        "code", code, "redirect_uri", ORIGIN, "client_id", "ot-frontend",
                        "code_verifier", pkce.verifier))))
                .build(), HttpResponse.BodyHandlers.ofString());
        assertThat(token.statusCode()).as(token.body()).isEqualTo(200);
        return JSON.readTree(token.body()).path("access_token").asText();
    }

    private String failedLogin(String login, String password) throws Exception {
        HttpClient client = client(new CookieManager());
        HttpResponse<String> page = client.send(page("/login"), HttpResponse.BodyHandlers.ofString());
        HttpResponse<String> submitted = client.send(HttpRequest.newBuilder(URI.create(ORIGIN + "/login"))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(form(Map.of("username", login, "password", password,
                        "_csrf", csrf(page.body())))))
                .build(), HttpResponse.BodyHandlers.ofString());
        return submitted.headers().firstValue("Location").orElseThrow();
    }

    private static HttpClient client(CookieManager cookies) {
        return HttpClient.newBuilder().cookieHandler(cookies).followRedirects(HttpClient.Redirect.NEVER).build();
    }

    private static HttpRequest page(String path) {
        return HttpRequest.newBuilder(URI.create(ORIGIN + path)).header("Accept", "text/html").build();
    }

    private static String csrf(String html) {
        Matcher matcher = Pattern.compile("name=\"_csrf\" value=\"([^\"]+)\"").matcher(html);
        assertThat(matcher.find()).as("CSRF field on the login page").isTrue();
        return matcher.group(1);
    }

    private static String form(Map<String, String> fields) {
        return fields.entrySet().stream()
                .map(e -> URLEncoder.encode(e.getKey(), StandardCharsets.UTF_8) + "="
                        + URLEncoder.encode(e.getValue(), StandardCharsets.UTF_8))
                .collect(Collectors.joining("&"));
    }

    private static HttpResponse<String> get(String path, String token) throws Exception {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(ORIGIN + path));
        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }
        return send(request.build());
    }

    private static HttpRequest json(String method, String path, String token, Object body) {
        return HttpRequest.newBuilder(URI.create(ORIGIN + path)).header("Authorization", "Bearer " + token)
                .header("Content-Type", "application/json")
                .method(method, HttpRequest.BodyPublishers.ofString(JSON.writeValueAsString(body))).build();
    }

    private static HttpResponse<String> send(HttpRequest request) throws Exception {
        return client(new CookieManager()).send(request, HttpResponse.BodyHandlers.ofString());
    }

    private static JsonNode json(HttpResponse<String> response) {
        assertThat(response.statusCode()).as(response.body()).isLessThan(300);
        return JSON.readTree(response.body());
    }
}
