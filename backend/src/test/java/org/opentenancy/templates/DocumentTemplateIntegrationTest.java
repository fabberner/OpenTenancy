package org.opentenancy.templates;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import org.opentenancy.IntegrationTest;
import org.opentenancy.TestDatabase;
import org.opentenancy.TestDatabase.TestUser;
import org.opentenancy.TestJwtConfiguration.TestTokens;
import org.opentenancy.shared.api.ConflictException;
import org.opentenancy.shared.pdf.PageFrame;
import org.opentenancy.shared.template.ExampleData;
import org.opentenancy.shared.tenant.TenantContext;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * Document templates (requirement 056): list and status, own copies with check and required content, reset, the own
 * copy in generated documents, a broken copy stopping documents, and the isolation between organizations.
 */
@IntegrationTest
class DocumentTemplateIntegrationTest {

    private static final String DUNNING = "/api/v1/document-templates/DUNNING_LETTER/de";

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private TestDatabase database;

    @Autowired
    private TestTokens tokens;

    @Autowired
    private DocumentTemplates templates;

    @Autowired
    private EmailTemplates emails;

    private long tenant;
    private TestUser admin;
    private TestUser manager;

    @BeforeEach
    void createOrganization() {
        tenant = database.createOrganization("Templates " + UUID.randomUUID());
        admin = database.createUser(tenant, "ADMIN");
        manager = database.createUser(tenant, "MANAGER");
    }

    @Test
    void administratorsChangeATemplateThatGeneratedDocumentsThenUse() throws IOException {
        assertThat(get(manager, "/api/v1/document-templates")).hasStatusOk().bodyJson().satisfies(json -> {
            assertThat(json).extractingPath("$.length()").isEqualTo(DocumentType.values().length);
            assertThat(json).extractingPath("$[?(@.type == 'DUNNING_LETTER')].languages[0].status").asArray()
                    .containsExactly("SHIPPED");
            assertThat(json).extractingPath("$[?(@.type == 'UTILITY_STATEMENT')].required[*]").asArray()
                    .contains("rows", "totalCosts", "prepayments", "balance");
        });
        String shipped = JsonPath.read(body(get(manager, DUNNING)), "$.body");
        assertThat(get(manager, "/api/v1/document-templates/DUNNING_LETTER/variables")).hasStatusOk().bodyJson()
                .extractingPath("$[?(@.name == 'rows')].fields[*].name").asArray()
                .contains("item", "period", "due", "amount");

        String changed = shipped.replace("</body>", "<p>Bei Fragen erreichen Sie uns montags bis freitags.</p></body>");
        assertThat(put(manager, DUNNING, request(changed, null))).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(put(admin, DUNNING, request(changed, null))).hasStatusOk().bodyJson().satisfies(json -> {
            assertThat(json).extractingPath("$.own").isEqualTo(true);
            assertThat(json).extractingPath("$.status").isEqualTo("CHANGED");
            assertThat(json).extractingPath("$.version").isEqualTo(0);
        });
        assertThat(text(TenantContext.callWithTenant(tenant, () -> templates.render(DocumentType.DUNNING_LETTER,
                ExampleData.of(templates.variables(DocumentType.DUNNING_LETTER)), Locale.GERMANY, PageFrame.NONE))))
                .contains("Bei Fragen erreichen Sie uns montags bis freitags.");

        assertThat(post(admin, "/api/v1/document-templates/DUNNING_LETTER/preview?language=de",
                "{\"body\": %s}".formatted(json(changed)))).hasStatusOk().bodyJson()
                .extractingPath("$.pages[0]").asString().startsWith("data:image/png;base64,");

        assertThat(delete(admin, DUNNING + "?version=0")).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(get(manager, DUNNING)).bodyJson().extractingPath("$.own").isEqualTo(false);
    }

    @Test
    void templatesWithoutRequiredContentOrWithForbiddenConstructsAreRefused() {
        String shipped = JsonPath.read(body(get(admin, DUNNING)), "$.body");
        String withoutDeadline = shipped.replace("${deadline}", "${date}");

        assertThat(put(admin, DUNNING, request(withoutDeadline, null))).hasStatus(HttpStatus.BAD_REQUEST).bodyJson()
                .satisfies(json -> {
                    assertThat(json).extractingPath("$.code").isEqualTo("TEMPLATE_INVALID");
                    assertThat(json).extractingPath("$.findings.body[*].code").asArray()
                            .containsExactly("UNKNOWN_VARIABLE", "MISSING_REQUIRED");
                });
        assertThat(post(admin, "/api/v1/document-templates/DUNNING_LETTER/check",
                "{\"body\": %s}".formatted(json(shipped.replace("th:text=\"${title}\"", "th:utext=\"${title}\"")))))
                .hasStatusOk().bodyJson().extractingPath("$[0].code").isEqualTo("FORBIDDEN_ATTRIBUTE");
        assertThat(post(manager, "/api/v1/document-templates/DUNNING_LETTER/check",
                "{\"body\": %s}".formatted(json(shipped)))).hasStatus(HttpStatus.FORBIDDEN);
    }

    @Test
    void outdatedAndBrokenCopiesAreShownAndBrokenCopiesStopDocuments() {
        String shipped = JsonPath.read(body(get(admin, DUNNING)), "$.body");
        assertThat(put(admin, DUNNING, request(shipped, null))).hasStatusOk();

        // A newer shipped version (decision 158): the copy stays in use and is marked.
        database.asOwner().execute("UPDATE document_template SET shipped_hash = 'older' WHERE tenant_id = ?", tenant);
        assertThat(get(admin, "/api/v1/document-templates")).bodyJson()
                .extractingPath("$[?(@.type == 'DUNNING_LETTER')].languages[0].status").asArray()
                .containsExactly("OUTDATED");

        // An update renamed a variable (decision 159): documents of the type are not created.
        database.asOwner().execute("UPDATE document_template SET body = replace(body, '${deadline}', '${frist}') "
                + "WHERE tenant_id = ?", tenant);
        assertThat(get(admin, DUNNING)).bodyJson().extractingPath("$.status").isEqualTo("BROKEN");
        assertThatThrownBy(() -> TenantContext.callWithTenant(tenant, () -> templates.render(
                DocumentType.DUNNING_LETTER, ExampleData.of(templates.variables(DocumentType.DUNNING_LETTER)),
                Locale.GERMANY, PageFrame.NONE)))
                .isInstanceOf(ConflictException.class).hasMessageContaining("TEMPLATE_BROKEN");
    }

    @Test
    void organizationsSeeOnlyTheirOwnCopies() {
        String shipped = JsonPath.read(body(get(admin, DUNNING)), "$.body");
        assertThat(put(admin, DUNNING, request(shipped.replace("</body>", "<p>Nur für A.</p></body>"), null)))
                .hasStatusOk();

        long other = database.createOrganization("Other " + UUID.randomUUID());
        TestUser otherAdmin = database.createUser(other, "ADMIN");

        assertThat(get(otherAdmin, DUNNING)).bodyJson().satisfies(json -> {
            assertThat(json).extractingPath("$.own").isEqualTo(false);
            assertThat(json).extractingPath("$.body").asString().doesNotContain("Nur für A.");
        });
        assertThat(get(otherAdmin, "/api/v1/document-templates/DUNNING_LETTER/fr"))
                .hasStatus(HttpStatus.BAD_REQUEST);
    }

    @Test
    void emailTemplatesGiveSubjectAndTextAndKeepTheUnsubscribeHint() {
        String shipped = JsonPath.read(body(get(admin, "/api/v1/document-templates/EMAIL_PORTAL_NOTIFICATION/de")),
                "$.body");
        assertThat(post(admin, "/api/v1/document-templates/EMAIL_PORTAL_NOTIFICATION/preview?language=de",
                "{\"body\": %s}".formatted(json(shipped)))).hasStatusOk().bodyJson().satisfies(json -> {
                    assertThat(json).extractingPath("$.pages").asArray().isEmpty();
                    assertThat(json).extractingPath("$.subject").asString().endsWith(": Hausverwaltung");
                    assertThat(json).extractingPath("$.text").asString().startsWith("Guten Tag,\n\n");
                });

        // An own copy without greeting: the unsubscribe hint stays (added by the application).
        String own = shipped.replace("<p th:text=\"${text.greeting}\">Guten Tag,</p>", "<p>Hallo,</p>");
        assertThat(put(admin, "/api/v1/document-templates/EMAIL_PORTAL_NOTIFICATION/de", request(own, null)))
                .hasStatusOk();
        DocumentTemplates.RenderedEmail email = TenantContext.callWithTenant(tenant, () -> emails.portalNotification(
                EmailTemplates.Notification.TICKET, "Demo GmbH", "https://example.com/portal/tickets/1",
                Locale.GERMANY));
        assertThat(email.subject()).isEqualTo("Neuigkeiten zu Ihrer Schadensmeldung: Demo GmbH");
        assertThat(email.text()).isEqualTo("""
                Hallo,

                der Bearbeitungsstand Ihrer Schadensmeldung hat sich geändert.

                https://example.com/portal/tickets/1

                Mit freundlichen Grüßen

                Demo GmbH

                Diese Benachrichtigung können Sie im Portal unter "Profil" abschalten.""");

        String withoutLink = shipped.replace("${link}", "${organization}");
        assertThat(put(admin, "/api/v1/document-templates/EMAIL_PORTAL_NOTIFICATION/de",
                request(withoutLink, 0))).hasStatus(HttpStatus.BAD_REQUEST).bodyJson()
                .extractingPath("$.findings.body[0].code").isEqualTo("MISSING_REQUIRED");
    }

    private static String request(String body, Integer version) {
        return "{\"body\": %s, \"version\": %s}".formatted(json(body), version);
    }

    private static String json(String text) {
        return "\"" + text.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n").replace("\r", "")
                .replace("\t", "\\t") + "\"";
    }

    private static String text(byte[] file) throws IOException {
        try (PDDocument document = Loader.loadPDF(file)) {
            return new PDFTextStripper().getText(document).replace('\n', ' ');
        }
    }

    private MvcTestResult get(TestUser user, String uri) {
        return mvc.get().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer(user)).exchange();
    }

    private MvcTestResult post(TestUser user, String uri, String json) {
        return mvc.post().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer(user))
                .contentType(MediaType.APPLICATION_JSON).content(json.getBytes(StandardCharsets.UTF_8)).exchange();
    }

    private MvcTestResult put(TestUser user, String uri, String json) {
        return mvc.put().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer(user))
                .contentType(MediaType.APPLICATION_JSON).content(json.getBytes(StandardCharsets.UTF_8)).exchange();
    }

    private MvcTestResult delete(TestUser user, String uri) {
        return mvc.delete().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer(user)).exchange();
    }

    private String bearer(TestUser user) {
        return "Bearer " + tokens.forSubject(user.subject());
    }

    private static String body(MvcTestResult result) {
        return new String(result.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8);
    }
}
