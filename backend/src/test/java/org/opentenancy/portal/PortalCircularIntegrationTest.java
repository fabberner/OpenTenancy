package org.opentenancy.portal;

import static org.opentenancy.jooq.Tables.NOTIFICATION;
import static org.opentenancy.jooq.Tables.OUTGOING_EMAIL;
import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.UnsupportedEncodingException;
import java.util.List;
import java.util.Map;

import com.jayway.jsonpath.JsonPath;
import org.opentenancy.IntegrationTest;
import org.opentenancy.TestDatabase;
import org.opentenancy.TestJwtConfiguration.TestTokens;
import org.opentenancy.shared.time.BusinessDays;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * Circulars to the tenants of a property (requirement 178): recipients on the reference date, the channels per
 * household, the stairwell notice without names, the portal notice with read status, withdrawing and isolation.
 */
@IntegrationTest
class PortalCircularIntegrationTest {

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private TestDatabase database;

    @Autowired
    private TestTokens tokens;

    private PortalFixture a;
    private PortalFixture b;
    private String jonas;
    private String mia;
    private String other;
    private long leaseLena;

    @BeforeEach
    void setUp() {
        a = new PortalFixture(mvc, database, tokens);
        b = new PortalFixture(mvc, database, tokens);
        // Jonas: email and portal. Mia: portal only. Paul: neither. Lena: email only, English.
        jonas = a.portalLogin(a.jonas);
        mia = a.portalLogin(a.mia);
        other = b.portalLogin(b.jonas);
        long paul = PortalFixture.id(a.post(a.manager, "/api/v1/contacts",
                "{\"kind\": \"PERSON\", \"salutation\": \"MR\", \"firstName\": \"Paul\", \"lastName\": \"Klein\"}"));
        long lena = PortalFixture.id(a.post(a.manager, "/api/v1/contacts", """
                {"kind": "PERSON", "salutation": "MS", "firstName": "Lena", "lastName": "Brandt",
                 "email": "lena@example.com", "correspondenceLanguage": "en"}
                """));
        long ended = PortalFixture.id(a.post(a.manager, "/api/v1/contacts",
                "{\"kind\": \"PERSON\", \"salutation\": \"MR\", \"firstName\": \"Otto\", \"lastName\": \"Alt\"}"));
        a.lease(paul, a.flat3, a.start, null);
        leaseLena = a.lease(lena, a.unit("WE 04"), a.start, null);
        a.lease(ended, a.unit("WE 05"), a.start.minusYears(2), BusinessDays.today().minusDays(1));
    }

    @Test
    void aCircularReachesEveryHouseholdOnceByTheBestChannels() throws IOException {
        Map<String, Object> template = template("CIRCULAR_WATER", "de");
        String request = request(a.propertyId, template, "[\"PORTAL\", \"EMAIL\", \"LETTER\", \"NOTICE\"]");

        // Preview: four running leases, the ended one is not there; the text is filled in.
        String preview = body(a.post(a.manager, "/api/v1/circulars/preview", request));
        assertThat(JsonPath.<String>read(preview, "$.subject")).isEqualTo("Wasserabsperrung am 12.01.2028");
        assertThat(JsonPath.<List<Object>>read(preview, "$.households")).hasSize(4);
        assertThat(JsonPath.<List<List<String>>>read(preview, "$.households[*].channels")).containsExactlyInAnyOrder(
                List.of("PORTAL", "EMAIL"), List.of("PORTAL"), List.of("LETTER"), List.of("EMAIL"));
        assertThat(JsonPath.<List<String>>read(preview, "$.buildings")).hasSize(1);
        assertThat(a.post(database.createUser(a.tenant, "READONLY"), "/api/v1/circulars/preview", request))
                .hasStatus(HttpStatus.FORBIDDEN);

        MvcTestResult sent = a.post(a.manager, "/api/v1/circulars", request);
        assertThat(sent).hasStatus(HttpStatus.CREATED);
        long id = PortalFixture.id(sent);
        assertThat(sent).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.recipients").isEqualTo(5);
            json.assertThat().extractingPath("$.read").isEqualTo(0);
            json.assertThat().extractingPath("$.hasLetters").isEqualTo(true);
            json.assertThat().extractingPath("$.hasNotice").isEqualTo(true);
        });

        // Emails to Jonas (German) and Lena (English text of the unchanged template).
        var emails = database.asOwner().select(OUTGOING_EMAIL.SUBJECT, OUTGOING_EMAIL.LEASE_ID).from(OUTGOING_EMAIL)
                .where(OUTGOING_EMAIL.TENANT_ID.eq(a.tenant), OUTGOING_EMAIL.SOURCE.eq("CIRCULAR"))
                .fetchMap(OUTGOING_EMAIL.LEASE_ID, OUTGOING_EMAIL.SUBJECT);
        assertThat(emails).containsOnlyKeys(a.leaseJonas, leaseLena)
                .containsEntry(a.leaseJonas, "Wasserabsperrung am 12.01.2028")
                .containsEntry(leaseLena, "Water shut-off on 12 January 2028");
        // Both portal users get the notification.
        assertThat(database.asOwner().fetchCount(NOTIFICATION, NOTIFICATION.TENANT_ID.eq(a.tenant),
                NOTIFICATION.KIND.eq("PORTAL_CIRCULAR"))).isEqualTo(2);

        // The letter only for Paul; the notice without names.
        String letters = text(a.get(a.manager, "/api/v1/circulars/" + id + "/letters.pdf"));
        assertThat(letters).contains("Paul Klein").doesNotContain("Schulz").doesNotContain("Wagner")
                .doesNotContain("Brandt");
        String notice = text(a.get(a.manager, "/api/v1/circulars/" + id + "/notice.pdf"));
        assertThat(notice).contains("Wasserabsperrung am 12.01.2028").contains("08:00 bis 12:00 Uhr")
                .doesNotContain("Schulz").doesNotContain("Wagner").doesNotContain("Klein").doesNotContain("Brandt");

        // The portal shows the current notice; reading it is seen by the management.
        assertThat(a.get(jonas, "/api/v1/portal/circulars")).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$[0].subject").isEqualTo("Wasserabsperrung am 12.01.2028");
            json.assertThat().extractingPath("$[0].current").isEqualTo(true);
            json.assertThat().extractingPath("$[0].readAt").isNull();
        });
        assertThat(a.post(jonas, "/api/v1/portal/circulars/" + id + "/read", "{}"))
                .hasStatus(HttpStatus.NO_CONTENT);
        assertThat(a.get(a.manager, "/api/v1/circulars/" + id)).bodyJson().extractingPath("$.read").isEqualTo(1);
        String recipients = body(a.get(a.manager, "/api/v1/circulars/" + id + "/recipients"));
        assertThat(JsonPath.<List<String>>read(recipients, "$[?(@.channel == 'PORTAL' && @.readAt != null)].name"))
                .singleElement().asString().contains("Schulz");
        assertThat(JsonPath.<List<String>>read(recipients, "$[?(@.channel == 'LETTER')].name"))
                .singleElement().asString().contains("Klein");

        // Isolation: the notice of another tenant or organization is neither listed nor marked.
        assertThat(b.get(other, "/api/v1/portal/circulars")).bodyJson().extractingPath("$").asArray().isEmpty();
        assertThat(b.post(other, "/api/v1/portal/circulars/" + id + "/read", "{}"))
                .hasStatus(HttpStatus.NOT_FOUND);
        assertThat(b.get(b.manager, "/api/v1/circulars/" + id)).hasStatus(HttpStatus.NOT_FOUND);

        // Withdrawn: gone from the portal, the record stays.
        int version = JsonPath.read(body(a.get(a.manager, "/api/v1/circulars/" + id)), "$.version");
        assertThat(a.post(a.manager, "/api/v1/circulars/" + id + "/withdraw", "{\"version\": " + version + "}"))
                .hasStatusOk()
                .bodyJson().extractingPath("$.status").isEqualTo("WITHDRAWN");
        assertThat(a.get(mia, "/api/v1/portal/circulars")).bodyJson().extractingPath("$").asArray().isEmpty();
        assertThat(a.get(a.manager, "/api/v1/circulars?propertyId=" + a.propertyId)).bodyJson()
                .extractingPath("$.totalItems").isEqualTo(1);
    }

    @Test
    void withoutEmailChannelTheLetterGoesToEverybodyNotInThePortal() {
        Map<String, Object> template = template("CIRCULAR_GENERAL", "de");
        String preview = body(a.post(a.manager, "/api/v1/circulars/preview",
                request(a.propertyId, template, "[\"PORTAL\", \"LETTER\"]")));
        assertThat(JsonPath.<List<List<String>>>read(preview, "$.households[*].channels")).containsExactlyInAnyOrder(
                List.of("PORTAL"), List.of("PORTAL"), List.of("LETTER"), List.of("LETTER"));
        // A scope by unit keeps only that household.
        String scoped = request(a.propertyId, template, "[\"EMAIL\"]")
                .replace("\"unitIds\": []", "\"unitIds\": [" + a.flat2 + "]");
        assertThat(JsonPath.<List<Object>>read(body(a.post(a.manager, "/api/v1/circulars/preview", scoped)),
                "$.households")).hasSize(1);
    }

    @Test
    void nobodyOnTheDateIsRefusedUnlessOnlyANoticeIsWanted() {
        long empty = PortalFixture.id(a.post(a.manager, "/api/v1/properties", """
                {"name": "Leerstand", "address": {"street": "Ahornweg", "houseNumber": "1",
                 "zipCode": "10969", "city": "Berlin"}}
                """));
        Map<String, Object> template = template("CIRCULAR_GENERAL", "de");
        assertThat(a.post(a.manager, "/api/v1/circulars", request(empty, template, "[\"EMAIL\", \"LETTER\"]")))
                .hasStatus(HttpStatus.CONFLICT).bodyJson().extractingPath("$.code").isEqualTo("NO_RECIPIENTS");
        assertThat(a.post(a.manager, "/api/v1/circulars", request(empty, template, "[\"NOTICE\"]")))
                .hasStatus(HttpStatus.CREATED).bodyJson().extractingPath("$.hasNotice").isEqualTo(true);
        // Placeholders of tenants are not allowed in circulars.
        assertThat(a.post(a.manager, "/api/v1/circulars/preview", request(empty, Map.of("id", template.get("id"),
                "subject", "Hallo {{tenant.names}}", "body", "Text"), "[\"NOTICE\"]")))
                .hasStatus(HttpStatus.BAD_REQUEST).bodyJson().extractingPath("$.errors[0].code")
                .isEqualTo("UnknownPlaceholder");
    }

    /**
     * With {@code -DcircularImages=<folder>} the first page of the stairwell notice is written as help picture in German
     * and English ({@code circulars-notice.png}, requirement 217).
     */
    @Test
    void helpPictures() throws IOException {
        String folder = System.getProperty("circularImages");
        org.junit.jupiter.api.Assumptions.assumeTrue(folder != null);
        database.asOwner().update(org.opentenancy.jooq.Tables.ORGANIZATION)
                .set(org.opentenancy.jooq.Tables.ORGANIZATION.NAME, "Hausverwaltung Beispiel GmbH")
                .where(org.opentenancy.jooq.Tables.ORGANIZATION.ID.eq(a.tenant)).execute();
        for (String language : List.of("de", "en")) {
            String request = request(a.propertyId, template("CIRCULAR_WATER", language), "[\"NOTICE\"]");
            MvcTestResult sent = a.post(a.manager, "/api/v1/circulars", request);
            assertThat(sent).hasStatus(HttpStatus.CREATED);
            MvcTestResult pdf = a.get(a.manager, "/api/v1/circulars/" + PortalFixture.id(sent) + "/notice.pdf");
            assertThat(pdf).hasStatusOk();
            try (PDDocument document = Loader.loadPDF(pdf.getResponse().getContentAsByteArray())) {
                java.awt.image.BufferedImage image = new org.apache.pdfbox.rendering.PDFRenderer(document)
                        .renderImageWithDPI(0, 110);
                java.io.File file = new java.io.File(folder + "/" + language, "circulars-notice.png");
                file.getParentFile().mkdirs();
                javax.imageio.ImageIO.write(image, "png", file);
            }
        }
    }

    private Map<String, Object> template(String code, String language) {
        List<Map<String, Object>> found = JsonPath.read(body(a.get(a.manager, "/api/v1/letter-templates")),
                "$[?(@.code == '" + code + "' && @.language == '" + language + "')]");
        assertThat(found).hasSize(1);
        return found.getFirst();
    }

    private static String request(long propertyId, Map<String, Object> template, String channels) {
        return """
                {"propertyId": %d, "templateId": %s, "subject": %s, "body": %s, "eventDate": "2028-01-12",
                 "fromTime": "08:00", "toTime": "12:00", "place": "Keller", "channels": %s,
                 "buildingIds": [], "unitIds": []}
                """.formatted(propertyId, template.get("id"), quote((String) template.get("subject")),
                quote((String) template.get("body")), channels);
    }

    private static String quote(String text) {
        return "\"" + text.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n") + "\"";
    }

    private static String text(MvcTestResult pdf) throws IOException {
        assertThat(pdf).hasStatusOk();
        try (PDDocument document = Loader.loadPDF(pdf.getResponse().getContentAsByteArray())) {
            return new PDFTextStripper().getText(document);
        }
    }

    private static String body(MvcTestResult result) {
        try {
            return result.getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        } catch (UnsupportedEncodingException e) {
            throw new IllegalStateException(e);
        }
    }
}
