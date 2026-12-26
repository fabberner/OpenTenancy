package org.opentenancy.portal;

import static org.opentenancy.jooq.Tables.DOCUMENT;
import static org.opentenancy.jooq.Tables.HOUSE_RULES;
import static org.opentenancy.portal.PortalFixture.body;
import static org.opentenancy.portal.PortalFixture.id;
import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import com.jayway.jsonpath.JsonPath;
import org.opentenancy.IntegrationTest;
import org.opentenancy.TestDatabase;
import org.opentenancy.TestDatabase.TestUser;
import org.opentenancy.TestJwtConfiguration.TestTokens;
import org.opentenancy.shared.time.BusinessDays;
import org.opentenancy.templates.DocumentType;
import org.opentenancy.templates.GoldenText;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * House rules of a property (requirement 079): a version is a PDF in the category HOUSE_RULES shared with the
 * tenants of the property; a new version replaces it in the portal; only the newest can be deleted; the lease
 * contract offers the current version as attachment.
 */
@IntegrationTest
class HouseRulesIntegrationTest {

    private static final String FORM_DATA = """
            {"quietNightFrom": "22:00", "quietNightTo": "06:00", "middayRest": %s, "middayFrom": "13:00",
              "middayTo": "15:00", "cleaning": "SERVICE", "winterService": "ROTA", "wasteLocation": "im Hof links",
              "wasteSeparation": true, "balconyDrying": true, "grilling": "ELECTRIC_ONLY",
              "frontDoorLockedAtNight": true, "caretaker": "Herr Krause, 0170 1234567",
              "additions": "Bitte keine Werbung in die Briefkästen."}""";

    private static final String FORM = "{\"form\": " + FORM_DATA + ", \"validFrom\": \"%s\"}";

    /** Requirement 173: the text as edited by the user – an own heading, a paragraph over two lines and a list. */
    private static final String EDITED = """
            {"form": %s, "validFrom": "%s", "sections": [
              {"title": "Ruhezeiten im Lindenhof", "text": "Nachtruhe von 22 bis 7 Uhr.\\nBitte Rücksicht nehmen."},
              {"title": "Fahrräder", "text": "Abstellen nur hier:\\n- im Fahrradkeller\\n- im Hof rechts\\n\\n%s"}
            ]}
            """;

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private TestDatabase database;

    @Autowired
    private TestTokens tokens;

    private PortalFixture a;
    private PortalFixture b;
    private String uri;

    @BeforeEach
    void setUp() {
        a = new PortalFixture(mvc, database, tokens);
        b = new PortalFixture(mvc, database, tokens);
        uri = "/api/v1/properties/" + a.propertyId + "/house-rules";
    }

    @Test
    void aVersionIsStoredAsDocumentAndSharedWithTheTenantsOfTheProperty() throws IOException {
        assertThat(a.get(a.manager, uri)).hasStatusOk().bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.versions").asArray().isEmpty();
            json.assertThat().extractingPath("$.form.quietNightFrom").isEqualTo("22:00");
        });
        String today = BusinessDays.today().toString();
        // The preview: the sample text with the property's details; "Sample" only in the editor (decision 463).
        MvcTestResult preview = a.post(a.manager, uri + "/preview", FORM.formatted("true", today));
        String pdf = text(preview);
        // Requirement 217, L38: the text of the house rules stays as they are.
        GoldenText.assertMatches(DocumentType.HOUSE_RULES, "de", preview.getResponse().getContentAsByteArray(),
                GoldenText.values(Map.of("organization", a.organization),
                        GoldenText.dates("today", BusinessDays.today()),
                        GoldenText.dates("todayBerlin", LocalDate.now(java.time.ZoneId.of("Europe/Berlin")))));
        assertThat(pdf).doesNotContain("Muster – keine Rechtsberatung")
                .contains("Hausordnung", "Nachtruhe ist von 22:00 bis 06:00 Uhr",
                        "Mittagsruhe ist von 13:00 bis 15:00 Uhr", "Die Mülltonnen stehen im Hof links.",
                        "Den Winterdienst übernehmen die Mieter abwechselnd", "Hausmeister: Herr Krause, 0170 1234567",
                        "Bitte keine Werbung in die Briefkästen.");

        long first = id(a.post(a.manager, uri, FORM.formatted("false", today)));
        long firstDocument = JsonPath.<Number>read(body(a.get(a.manager, uri)), "$.versions[0].documentId")
                .longValue();
        assertThat(database.asOwner().select(DOCUMENT.CATEGORY, DOCUMENT.PORTAL_AUDIENCE, DOCUMENT.FILE_NAME)
                .from(DOCUMENT).where(DOCUMENT.ID.eq(firstDocument)).fetchOne().intoArray())
                .containsExactly("HOUSE_RULES", "BOTH", "Hausordnung-" + today + ".pdf");
        String jonas = a.portalLogin(a.jonas);
        assertThat(documentIds(a.get(jonas, "/api/v1/portal/documents"))).contains(firstDocument);
        // The lease contract offers the house rules as attachment.
        assertThat(documentIds(a.get(a.manager, "/api/v1/leases/" + a.leaseJonas + "/contract-draft"),
                "$.attachments[*].documentId")).contains(firstDocument);

        // A new version: the portal shows only it; the earlier one stays as document of the property.
        long second = id(a.post(a.manager, uri, FORM.formatted("true", today)));
        long secondDocument = JsonPath.<Number>read(body(a.get(a.manager, uri)), "$.versions[0].documentId")
                .longValue();
        assertThat(a.get(a.manager, uri)).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.versions[*].current").asArray().containsExactly(true, false);
            json.assertThat().extractingPath("$.form.middayRest").isEqualTo(true);
        });
        assertThat(documentIds(a.get(jonas, "/api/v1/portal/documents"))).contains(secondDocument)
                .doesNotContain(firstDocument);

        // A tenant of another organization sees nothing; an accountant may not create house rules.
        String other = b.portalLogin(b.jonas);
        assertThat(documentIds(b.get(other, "/api/v1/portal/documents"))).doesNotContain(firstDocument,
                secondDocument);
        TestUser accountant = database.createUser(a.tenant, "ACCOUNTANT");
        assertThat(a.post(accountant, uri, FORM.formatted("false", today))).hasStatus(HttpStatus.FORBIDDEN);

        // Only the newest can be deleted; the previous version is shared again.
        assertThat(delete(uri + "/" + first)).hasStatus(HttpStatus.CONFLICT);
        assertThat(delete(uri + "/" + second)).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(documentIds(a.get(jonas, "/api/v1/portal/documents"))).contains(firstDocument)
                .doesNotContain(secondDocument);
        // Not before the current version.
        assertThat(a.post(a.manager, uri, FORM.formatted("false", BusinessDays.today().minusDays(1))))
                .hasStatus(HttpStatus.BAD_REQUEST);
    }

    @Test
    void theSampleIsEditedAndAVersionIsRevisedAsANewOne() throws IOException {
        String today = BusinessDays.today().toString();
        String form = FORM_DATA.formatted("false");
        String proposal = body(a.post(a.manager, uri + "/proposal", "{\"form\": " + form + "}"));
        // The sample by section; the note "Sample" for the editor only (decision 463).
        assertThat(JsonPath.<List<String>>read(proposal, "$.sections[*].title")).contains("Ruhezeiten", "Müll",
                "Ansprechpartner");
        assertThat(JsonPath.<List<String>>read(proposal, "$.sections[*].text")).anySatisfy(text -> assertThat(text)
                .startsWith("Nachtruhe ist von 22:00 bis 06:00 Uhr.").contains("\n\n"));
        assertThat(JsonPath.<List<String>>read(proposal, "$.notes")).singleElement().asString()
                .contains("Muster – keine Rechtsberatung");

        // The edited text: lines of a paragraph joined, "-" lines as list items, nothing of the sample.
        String edited = EDITED.formatted(form, today, "Danke!");
        String pdf = text(a.post(a.manager, uri + "/preview", edited));
        assertThat(pdf).contains("Ruhezeiten im Lindenhof", "Nachtruhe von 22 bis 7 Uhr. Bitte Rücksicht nehmen.",
                "im Fahrradkeller", "im Hof rechts", "Danke!").doesNotContain("Mülltonnen", "- im Fahrradkeller");
        long first = id(a.post(a.manager, uri, edited));

        // Revising: the version's text as it was saved, stored again as a new version.
        String draft = body(a.get(a.manager, uri + "/" + first));
        assertThat(JsonPath.<List<String>>read(draft, "$.sections[*].title")).containsExactly(
                "Ruhezeiten im Lindenhof", "Fahrräder");
        assertThat(JsonPath.<String>read(draft, "$.form.wasteLocation")).isEqualTo("im Hof links");
        long second = id(a.post(a.manager, uri, EDITED.formatted(form, today, "Vielen Dank!")));
        assertThat(second).isNotEqualTo(first);
        assertThat(a.get(a.manager, uri)).bodyJson().extractingPath("$.versions[*].current").asArray()
                .containsExactly(true, false);
        assertThat(JsonPath.<String>read(body(a.get(a.manager, uri + "/" + second)), "$.sections[1].text"))
                .endsWith("Vielen Dank!");

        // A version saved before requirement 173 has no text: it is generated from its form.
        database.asOwner().update(HOUSE_RULES).setNull(HOUSE_RULES.CONTENT).where(HOUSE_RULES.ID.eq(first))
                .execute();
        assertThat(JsonPath.<List<String>>read(body(a.get(a.manager, uri + "/" + first)), "$.sections[*].title"))
                .contains("Ruhezeiten", "Müll");
        // Readers may not open the editor; unknown versions are not found; an empty heading is refused.
        TestUser reader = database.createUser(a.tenant, "READONLY");
        assertThat(a.get(reader, uri + "/" + first)).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(a.get(a.manager, uri + "/999999999")).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(a.post(a.manager, uri, EDITED.formatted(form, today, "x").replace("\"Fahrräder\"", "\" \"")))
                .hasStatus(HttpStatus.BAD_REQUEST);
    }

    /**
     * With {@code -DhouseRulesImages=<folder>} the first page of the house rules is written as help picture in German
     * and English ({@code properties-house-rules-pdf.png}).
     */
    @Test
    void helpPictures() throws IOException {
        String folder = System.getProperty("houseRulesImages");
        org.junit.jupiter.api.Assumptions.assumeTrue(folder != null);
        String form = FORM.formatted("true", BusinessDays.today());
        for (String language : List.of("de", "en")) {
            database.asOwner().update(org.opentenancy.jooq.Tables.ORGANIZATION)
                    .set(org.opentenancy.jooq.Tables.ORGANIZATION.LANGUAGE, language)
                    .set(org.opentenancy.jooq.Tables.ORGANIZATION.NAME, "Hausverwaltung Beispiel GmbH")
                    .where(org.opentenancy.jooq.Tables.ORGANIZATION.ID.eq(a.tenant)).execute();
            MvcTestResult pdf = a.post(a.manager, uri + "/preview", form);
            assertThat(pdf).hasStatusOk();
            try (PDDocument document = Loader.loadPDF(pdf.getResponse().getContentAsByteArray())) {
                java.awt.image.BufferedImage image = new org.apache.pdfbox.rendering.PDFRenderer(document)
                        .renderImageWithDPI(0, 110);
                java.io.File file = new java.io.File(folder + "/" + language, "properties-house-rules-pdf.png");
                file.getParentFile().mkdirs();
                javax.imageio.ImageIO.write(image, "png", file);
            }
        }
    }

    private MvcTestResult delete(String path) {
        return mvc.delete().uri(path).header(HttpHeaders.AUTHORIZATION,
                "Bearer " + tokens.forSubject(a.manager.subject())).exchange();
    }

    private static List<Long> documentIds(MvcTestResult result) {
        return documentIds(result, "$.items[*].id");
    }

    private static List<Long> documentIds(MvcTestResult result, String path) {
        assertThat(result).hasStatusOk();
        List<Number> ids = JsonPath.read(body(result), path);
        return ids.stream().map(Number::longValue).toList();
    }

    private static String text(MvcTestResult pdf) throws IOException {
        assertThat(pdf).hasStatusOk();
        try (PDDocument document = Loader.loadPDF(pdf.getResponse().getContentAsByteArray())) {
            return new PDFTextStripper().getText(document).replaceAll("[\\s\\u00A0\\u202F]+", " ");
        }
    }
}
