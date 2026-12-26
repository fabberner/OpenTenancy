package org.opentenancy.paperless;

import static org.opentenancy.jooq.Tables.PAPERLESS_CONNECTION;
import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import org.opentenancy.IntegrationTest;
import org.opentenancy.TestDatabase;
import org.opentenancy.TestDatabase.TestUser;
import org.opentenancy.TestJwtConfiguration.TestTokens;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** The Paperless-ngx connection against a stand-in (requirement 163). */
@IntegrationTest
class PaperlessConnectionIntegrationTest {

    private static final String URI = "/api/v1/paperless";

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private TestDatabase database;

    @Autowired
    private TestTokens tokens;

    private FakePaperless paperless;
    private TestUser admin;
    private TestUser manager;
    private TestUser other;

    @BeforeEach
    void organization() {
        paperless = new FakePaperless();
        long inbox = paperless.tag("opentenancy");
        paperless.document("Rechnung", "2026-11-28", null, null, List.of(inbox), Map.of(), FakePaperless.pdf("a"));
        paperless.document("Brief", "2026-11-29", null, null, List.of(inbox), Map.of(), FakePaperless.pdf("b"));
        paperless.document("Privat", "2026-11-30", null, null, List.of(), Map.of(), FakePaperless.pdf("c"));
        long tenant = database.createOrganization("Paperless " + UUID.randomUUID());
        admin = database.createUser(tenant, "ADMIN");
        manager = database.createUser(tenant, "MANAGER");
        other = database.createUser(database.createOrganization("Ohne " + UUID.randomUUID()), "ADMIN");
    }

    @AfterEach
    void stop() {
        paperless.close();
    }

    @Test
    void anAdministratorConnectsPaperlessAndTheTokenNeverLeaves() {
        assertThat(JsonPath.<Boolean>read(body(get(manager, URI + "/status")), "$.connected")).isFalse();
        String none = body(get(admin, URI + "/connection"));
        assertThat(JsonPath.<Boolean>read(none, "$.connected")).isFalse();
        assertThat(JsonPath.<String>read(none, "$.inboxTag")).isEqualTo("opentenancy");

        String check = body(post(admin, URI + "/connection/test", request(paperless.url() + "/", FakePaperless.TOKEN,
                null)));
        assertThat(JsonPath.<Integer>read(check, "$.apiVersion")).isEqualTo(10);
        assertThat(JsonPath.<String>read(check, "$.serverVersion")).isEqualTo("3.5.1");
        assertThat(JsonPath.<Integer>read(check, "$.inboxDocuments")).isEqualTo(2);
        assertThat(JsonPath.<List<String>>read(check, "$.missingTags"))
                .containsExactly("opentenancy-übernommen", "opentenancy-ignoriert");

        String saved = body(put(admin, URI + "/connection", request(paperless.url() + "/", FakePaperless.TOKEN,
                null)));
        assertThat(saved).doesNotContain(FakePaperless.TOKEN);
        assertThat(JsonPath.<String>read(saved, "$.baseUrl")).isEqualTo(paperless.url());
        assertThat(database.asOwner().select(PAPERLESS_CONNECTION.TOKEN_SECRET).from(PAPERLESS_CONNECTION)
                .where(PAPERLESS_CONNECTION.BASE_URL.eq(paperless.url())).fetchOne(PAPERLESS_CONNECTION.TOKEN_SECRET))
                .startsWith("v1:").doesNotContain(FakePaperless.TOKEN);
        assertThat(JsonPath.<Boolean>read(body(get(manager, URI + "/status")), "$.connected")).isTrue();
        assertThat(JsonPath.<Boolean>read(body(get(other, URI + "/status")), "$.connected")).isFalse();

        // Changing without a token keeps the stored one; the check records version and time.
        int version = JsonPath.read(saved, "$.version");
        String changed = body(put(admin, URI + "/connection", request(paperless.url(), "", version)));
        assertThat(JsonPath.<String>read(changed, "$.inboxTag")).isEqualTo("opentenancy");
        // The stored token goes only to the address it was entered for.
        String elsewhere = "http://127.0.0.1:1";
        int unchanged = JsonPath.read(changed, "$.version");
        assertThat(post(admin, URI + "/connection/test", request(elsewhere, "", null)))
                .hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(put(admin, URI + "/connection", request(elsewhere, "", unchanged)))
                .hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(post(admin, URI + "/connection/check", null)).hasStatusOk();
        String checked = body(get(admin, URI + "/connection"));
        assertThat(JsonPath.<Integer>read(checked, "$.apiVersion")).isEqualTo(10);
        assertThat(JsonPath.<String>read(checked, "$.lastCheckedAt")).isNotNull();
        assertThat(paperless.requests).allMatch(r -> !r.contains(FakePaperless.TOKEN));

        // Managers see whether a connection exists, but do not change it.
        assertThat(get(manager, URI + "/connection")).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(put(manager, URI + "/connection", request(paperless.url(), FakePaperless.TOKEN, null)))
                .hasStatus(HttpStatus.FORBIDDEN);

        int current = JsonPath.read(checked, "$.version");
        assertThat(mvc.delete().uri(URI + "/connection?version=" + current)
                .header(HttpHeaders.AUTHORIZATION, bearer(admin)).exchange()).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(JsonPath.<Boolean>read(body(get(manager, URI + "/status")), "$.connected")).isFalse();
    }

    @Test
    void problemsAreNamedByTheirKind() {
        assertCode(post(admin, URI + "/connection/test", request(paperless.url(), "wrong", null)),
                "PAPERLESS_AUTHENTICATION");
        assertCode(post(admin, URI + "/connection/test", request("http://127.0.0.1:1", FakePaperless.TOKEN, null)),
                "PAPERLESS_CONNECTION");
        paperless.apiVersion = 8;
        assertCode(post(admin, URI + "/connection/test", request(paperless.url(), FakePaperless.TOKEN, null)),
                "PAPERLESS_VERSION");
        assertThat(post(admin, URI + "/connection/test", request("ftp://paperless.example", FakePaperless.TOKEN,
                null))).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(put(admin, URI + "/connection", request(paperless.url(), "", null)))
                .hasStatus(HttpStatus.BAD_REQUEST);
        assertCode(post(admin, URI + "/connection/check", null), "PAPERLESS_NOT_CONNECTED");
    }

    private void assertCode(MvcTestResult result, String code) {
        assertThat(result).hasStatus(HttpStatus.CONFLICT);
        assertThat(JsonPath.<String>read(body(result), "$.code")).isEqualTo(code);
        assertThat(body(result)).doesNotContain("Invalid token");
    }

    private static String request(String url, String token, Integer version) {
        return """
                {"baseUrl": "%s", "token": "%s", "inboxTag": "opentenancy", "filedTag": "opentenancy-übernommen",
                 "ignoredTag": "opentenancy-ignoriert", "invoiceNumberField": "Rechnungsnummer",
                 "amountField": "Betrag", "version": %s}
                """.formatted(url, token, version);
    }

    private MvcTestResult get(TestUser user, String uri) {
        return mvc.get().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer(user)).exchange();
    }

    private MvcTestResult put(TestUser user, String uri, String json) {
        return mvc.put().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer(user))
                .contentType(MediaType.APPLICATION_JSON).content(json).exchange();
    }

    private MvcTestResult post(TestUser user, String uri, String json) {
        var request = mvc.post().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer(user));
        if (json != null) {
            request = request.contentType(MediaType.APPLICATION_JSON).content(json);
        }
        return request.exchange();
    }

    private String bearer(TestUser user) {
        return "Bearer " + tokens.forSubject(user.subject());
    }

    private static String body(MvcTestResult result) {
        try {
            return result.getResponse().getContentAsString(StandardCharsets.UTF_8);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
