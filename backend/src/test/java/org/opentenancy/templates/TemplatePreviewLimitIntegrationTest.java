package org.opentenancy.templates;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import org.opentenancy.IntegrationTest;
import org.opentenancy.TestDatabase;
import org.opentenancy.TestDatabase.TestUser;
import org.opentenancy.TestJwtConfiguration.TestTokens;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * The time limit of template previews (requirement 217, L6, decision 618), with a limit no render can keep: previews
 * are stopped with {@code PREVIEW_TIMEOUT}, the check reports a warning, and saving stays possible.
 */
@IntegrationTest
@TestPropertySource(properties = "app.templates.preview-limit=PT0.001S")
class TemplatePreviewLimitIntegrationTest {

    private static final String DUNNING = "/api/v1/document-templates/DUNNING_LETTER";

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private TestDatabase database;

    @Autowired
    private TestTokens tokens;

    private TestUser admin;

    @BeforeEach
    void createOrganization() {
        long tenant = database.createOrganization("Limit " + UUID.randomUUID());
        admin = database.createUser(tenant, "ADMIN");
    }

    @Test
    void documentTemplatePreviewStopsAndTheCheckWarns() {
        String shipped = JsonPath.read(body(get(DUNNING + "/de")), "$.body");
        String request = "{\"body\": %s}".formatted(json(shipped));

        assertThat(post(DUNNING + "/preview?language=de", request)).hasStatus(HttpStatus.CONFLICT).bodyJson()
                .extractingPath("$.code").isEqualTo("PREVIEW_TIMEOUT");
        assertThat(post(DUNNING + "/check", request)).hasStatusOk().bodyJson().satisfies(json -> {
            assertThat(json).extractingPath("$[*].code").asArray().containsExactly("RENDER_TIMEOUT");
            assertThat(json).extractingPath("$[0].severity").isEqualTo("WARNING");
        });
        // Only a warning: the template can be saved.
        assertThat(put(DUNNING + "/de", "{\"body\": %s, \"version\": null}".formatted(json(shipped))))
                .hasStatusOk();
    }

    @Test
    void letterLayoutPreviewStopsAndTheCheckWarns() {
        String layout = """
                {"logoImageId": null, "logoPosition": "RIGHT", "senderLine": "Muster GmbH · Lindenstraße 1",
                 "footerColumns": [["Muster GmbH"]], "accentColor": "#1f4e79", "foldMarks": true,
                 "pageNumbers": true, "letterheadHtml": null, "css": null, "version": null}
                """;

        assertThat(post("/api/v1/letter-layout/preview?language=de", layout)).hasStatus(HttpStatus.CONFLICT)
                .bodyJson().extractingPath("$.code").isEqualTo("PREVIEW_TIMEOUT");
        assertThat(post("/api/v1/letter-layout/check", layout)).hasStatusOk().bodyJson().satisfies(json -> {
            assertThat(json).extractingPath("$.letterhead[*].code").asArray().containsExactly("RENDER_TIMEOUT");
            assertThat(json).extractingPath("$.letterhead[0].severity").isEqualTo("WARNING");
        });
        assertThat(put("/api/v1/letter-layout", layout)).hasStatusOk();
    }

    private static String json(String text) {
        return "\"" + text.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n").replace("\r", "")
                .replace("\t", "\\t") + "\"";
    }

    private MvcTestResult get(String uri) {
        return mvc.get().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer()).exchange();
    }

    private MvcTestResult post(String uri, String json) {
        return mvc.post().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer())
                .contentType(MediaType.APPLICATION_JSON).content(json.getBytes(StandardCharsets.UTF_8)).exchange();
    }

    private MvcTestResult put(String uri, String json) {
        return mvc.put().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer())
                .contentType(MediaType.APPLICATION_JSON).content(json.getBytes(StandardCharsets.UTF_8)).exchange();
    }

    private String bearer() {
        return "Bearer " + tokens.forSubject(admin.subject());
    }

    private static String body(MvcTestResult result) {
        return new String(result.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8);
    }
}
