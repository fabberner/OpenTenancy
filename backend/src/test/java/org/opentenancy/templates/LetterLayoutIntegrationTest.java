package org.opentenancy.templates;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import javax.imageio.ImageIO;

import com.jayway.jsonpath.JsonPath;
import org.opentenancy.IntegrationTest;
import org.opentenancy.TestDatabase;
import org.opentenancy.TestDatabase.TestUser;
import org.opentenancy.TestJwtConfiguration.TestTokens;
import org.opentenancy.shared.pdf.PdfRenderer;
import org.opentenancy.shared.tenant.TenantContext;
import org.opentenancy.templates.LetterFrames.InfoRow;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * Letter layout and image library (requirement 055): permissions, the check of own HTML, images with their limits and
 * usages, the preview, the frame of generated documents and the isolation between organizations.
 */
@IntegrationTest
class LetterLayoutIntegrationTest {

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private TestDatabase database;

    @Autowired
    private TestTokens tokens;

    @Autowired
    private LetterFrames frames;

    @Autowired
    private PdfRenderer pdf;

    private long tenant;
    private TestUser admin;
    private TestUser manager;

    @BeforeEach
    void createOrganization() {
        tenant = database.createOrganization("Layout " + UUID.randomUUID());
        admin = database.createUser(tenant, "ADMIN");
        manager = database.createUser(tenant, "MANAGER");
    }

    @Test
    void administratorsDesignTheLayoutAndDocumentsUseIt() throws IOException {
        assertThat(get(manager, "/api/v1/letter-layout")).hasStatusOk().bodyJson()
                .extractingPath("$.version").isNull();
        assertThat(get(manager, "/api/v1/letter-layout/shipped")).hasStatusOk().bodyJson()
                .extractingPath("$.letterheadHtml").asString().contains("layout.logo");
        assertThat(put(manager, "/api/v1/letter-layout", layout(null, "null", null)))
                .hasStatus(HttpStatus.FORBIDDEN);

        long logo = upload(admin, "logo", png(300, 100));
        assertThat(get(manager, "/api/v1/template-images")).hasStatusOk().bodyJson()
                .extractingPath("$[0]").isEqualTo(Map.of("id", (int) logo, "name", "logo", "mediaType", "image/png",
                        "width", 300, "height", 100, "size", JsonPath.read(body(get(manager,
                                "/api/v1/template-images")), "$[0].size"), "version", 0));
        assertThat(get(manager, "/api/v1/template-images/" + logo + "/content")).hasStatusOk()
                .hasHeader(HttpHeaders.CONTENT_TYPE, "image/png");
        assertThat(get(manager, "/api/v1/letter-layout/variables")).hasStatusOk().bodyJson()
                .extractingPath("$[1].fields[0].name").isEqualTo("logo");

        assertThat(put(admin, "/api/v1/letter-layout", layout(logo, "null", null))).hasStatusOk().bodyJson()
                .extractingPath("$.version").isEqualTo(0);
        assertThat(put(admin, "/api/v1/letter-layout", layout(logo, "null", null)))
                .hasStatus(HttpStatus.CONFLICT);

        String pdfText = TenantContext.callWithTenant(tenant, () -> text(pdf.render("layout-sample",
                Map.of("subject", "Betreff", "paragraphs", List.of("Text")), Locale.GERMANY,
                frames.letter(List.of("Frau Mia Schulz", "Lindenstraße 12", "10969 Berlin"),
                        List.of(InfoRow.date("01.03.2027", Locale.GERMANY)), Locale.GERMANY))));
        assertThat(pdfText).contains("Muster GmbH · Lindenstraße 1").contains("Frau Mia Schulz")
                .contains("IBAN DE02 1203 0000 0000 2020 51").contains("Seite 1 von 1").contains("01.03.2027");

        assertThat(post(admin, "/api/v1/letter-layout/preview?language=de", layout(logo, "null", null)))
                .hasStatusOk().bodyJson().extractingPath("$.pages[0]").asString()
                .startsWith("data:image/png;base64,");

        assertThat(delete(admin, "/api/v1/letter-layout?version=0")).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(get(manager, "/api/v1/letter-layout")).bodyJson().extractingPath("$.version").isNull();
    }

    @Test
    void ownHtmlAndCssAreCheckedBeforeTheyAreSaved() {
        String broken = "\"<div th:utext=\\\"${layout.name}\\\">x</div>\\n<p>[[${images.signature}]]</p>\"";
        String css = "\"@import url('https://evil.example/x.css');\"";

        assertThat(post(admin, "/api/v1/letter-layout/check", layout(null, broken, css))).hasStatusOk().bodyJson()
                .satisfies(json -> {
                    assertThat(json).extractingPath("$.letterhead[*].code").asArray()
                            .containsExactly("FORBIDDEN_ATTRIBUTE", "UNKNOWN_VARIABLE");
                    assertThat(json).extractingPath("$.letterhead[1].line").isEqualTo(2);
                    assertThat(json).extractingPath("$.css[*].code").asArray()
                            .containsExactly("FORBIDDEN_CSS", "FORBIDDEN_URL");
                    assertThat(json).extractingPath("$.footer").asArray().isEmpty();
                });
        assertThat(put(admin, "/api/v1/letter-layout", layout(null, broken, null)))
                .hasStatus(HttpStatus.BAD_REQUEST).bodyJson().satisfies(json -> {
                    assertThat(json).extractingPath("$.code").isEqualTo("TEMPLATE_INVALID");
                    assertThat(json).extractingPath("$.findings.letterhead[0].code").isEqualTo("FORBIDDEN_ATTRIBUTE");
                });

        // With the image in the library the reference is valid.
        upload(admin, "signature", png(200, 60));
        String withImage = "\"<div><img th:src=\\\"${images.signature}\\\" alt=\\\"\\\" /> [[${layout.name}]]</div>\"";
        assertThat(put(admin, "/api/v1/letter-layout", layout(null, withImage, "\".head { color: #333333; }\"")))
                .hasStatusOk();
    }

    @Test
    void imagesInUseCannotBeDeletedOrRenamedAndTheLibraryHasLimits() {
        long logo = upload(admin, "logo", png(300, 100));
        long signature = upload(admin, "signature", png(200, 60));
        String withImage = "\"<div><img th:src=\\\"${images.signature}\\\" alt=\\\"\\\" /></div>\"";
        assertThat(put(admin, "/api/v1/letter-layout", layout(logo, withImage, null))).hasStatusOk();

        assertThat(delete(admin, "/api/v1/template-images/" + logo + "?version=0"))
                .hasStatus(HttpStatus.CONFLICT).bodyJson().extractingPath("$.code").isEqualTo("TEMPLATE_IMAGE_IN_USE");
        // The logo is referenced by id: renaming it is fine; the signature is referenced by name.
        assertThat(put(admin, "/api/v1/template-images/" + logo, "{\"name\": \"brand\", \"version\": 0}"))
                .hasStatusOk();
        assertThat(put(admin, "/api/v1/template-images/" + signature, "{\"name\": \"sign\", \"version\": 0}"))
                .hasStatus(HttpStatus.CONFLICT);
        assertThat(put(admin, "/api/v1/template-images/" + signature, "{\"name\": \"brand\", \"version\": 0}"))
                .hasStatus(HttpStatus.CONFLICT).bodyJson().extractingPath("$.code")
                .isEqualTo("TEMPLATE_IMAGE_NAME_TAKEN");
        assertThat(put(admin, "/api/v1/template-images/" + signature, "{\"name\": \"Bad-Name\", \"version\": 0}"))
                .hasStatus(HttpStatus.BAD_REQUEST);

        assertThat(uploadResult(admin, "notes", "plain text".getBytes(StandardCharsets.UTF_8)))
                .hasStatus(HttpStatus.BAD_REQUEST).bodyJson().extractingPath("$.code")
                .isEqualTo("TEMPLATE_IMAGE_UNSUPPORTED");
        for (int i = 0; i < 18; i++) {
            upload(admin, "image" + i, png(10, 10));
        }
        assertThat(uploadResult(admin, "toomany", png(10, 10))).hasStatus(HttpStatus.CONFLICT).bodyJson()
                .extractingPath("$.code").isEqualTo("TEMPLATE_IMAGE_LIMIT");
        assertThat(uploadResult(manager, "other", png(10, 10))).hasStatus(HttpStatus.FORBIDDEN);
    }

    @Test
    void organizationsSeeOnlyTheirOwnLayoutAndImages() {
        long logo = upload(admin, "logo", png(300, 100));
        assertThat(put(admin, "/api/v1/letter-layout", layout(logo, "null", null))).hasStatusOk();

        long other = database.createOrganization("Other " + UUID.randomUUID());
        TestUser otherAdmin = database.createUser(other, "ADMIN");

        assertThat(get(otherAdmin, "/api/v1/template-images")).hasStatusOk().bodyJson().isEqualTo("[]");
        assertThat(get(otherAdmin, "/api/v1/template-images/" + logo + "/content")).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(get(otherAdmin, "/api/v1/letter-layout")).bodyJson().extractingPath("$.version").isNull();
        assertThat(put(otherAdmin, "/api/v1/letter-layout", layout(logo, "null", null)))
                .hasStatus(HttpStatus.BAD_REQUEST);
    }

    /**
     * Requirement 217, L54: without approved dunning notices or statements the lists are empty and a record id gives
     * 404; a manager may not use the preview. The previews with records are tested in {@code DunningIntegrationTest}
     * and {@code StatementSendingIntegrationTest}, which create the records.
     */
    @Test
    void thePreviewWithARecordNeedsOne() {
        for (String kind : List.of("DUNNING_LETTER", "UTILITY_STATEMENT")) {
            assertThat(get(admin, "/api/v1/letter-layout/sample-records?kind=" + kind)).hasStatusOk().bodyJson()
                    .extractingPath("$").asArray().isEmpty();
            assertThat(post(admin, "/api/v1/letter-layout/preview?sample=" + kind + "&recordId=1",
                    layout(null, "null", null))).hasStatus(HttpStatus.NOT_FOUND);
            assertThat(post(manager, "/api/v1/letter-layout/preview?sample=" + kind + "&recordId=1",
                    layout(null, "null", null))).hasStatus(HttpStatus.FORBIDDEN);
        }
    }

    private static String layout(Long logo, String letterheadHtml, String css) {
        return """
                {"logoImageId": %s, "logoPosition": "RIGHT", "senderLine": "Muster GmbH · Lindenstraße 1 · 10115 Berlin",
                 "footerColumns": [["Muster GmbH", "Lindenstraße 1"], ["IBAN DE02 1203 0000 0000 2020 51"]],
                 "accentColor": "#1f4e79", "foldMarks": true, "pageNumbers": true,
                 "letterheadHtml": %s, "css": %s, "version": %s}
                """.formatted(logo, letterheadHtml, css == null ? "null" : css, "VERSION").replace("\"version\": VERSION",
                "\"version\": null");
    }

    private long upload(TestUser user, String name, byte[] file) {
        MvcTestResult result = uploadResult(user, name, file);
        assertThat(result).hasStatus(HttpStatus.CREATED);
        return ((Number) JsonPath.read(body(result), "$.id")).longValue();
    }

    private MvcTestResult uploadResult(TestUser user, String name, byte[] file) {
        return mvc.post().uri("/api/v1/template-images?name=" + name)
                .header(HttpHeaders.AUTHORIZATION, bearer(user)).multipart()
                .file(new MockMultipartFile("file", name + ".png", "image/png", file)).exchange();
    }

    private static byte[] png(int width, int height) {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        g.setColor(new Color(0x1f, 0x4e, 0x79));
        g.fillRect(0, 0, width / 2, height);
        g.dispose();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try {
            ImageIO.write(image, "png", out);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        return out.toByteArray();
    }

    private static String text(byte[] file) throws IOException {
        try (PDDocument document = Loader.loadPDF(file)) {
            return new PDFTextStripper().getText(document);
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
