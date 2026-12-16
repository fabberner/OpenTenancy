package org.opentenancy.tenancy;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import javax.imageio.ImageIO;

import com.jayway.jsonpath.JsonPath;
import org.opentenancy.IntegrationTest;
import org.opentenancy.TestDatabase;
import org.opentenancy.TestDatabase.TestUser;
import org.opentenancy.TestJwtConfiguration.TestTokens;
import org.opentenancy.templates.DocumentType;
import org.opentenancy.templates.GoldenText;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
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
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/** Handover protocols at move-in and move-out via the REST API (requirement 020). */
@IntegrationTest
class HandoverIntegrationTest {

    private static final ObjectMapper JSON = JsonMapper.builder().build();

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private TestDatabase database;

    @Autowired
    private TestTokens tokens;

    private long tenant;
    private String organization;
    private TestUser manager;
    private long propertyId;
    private long meter;
    private long contact;
    private long lease;

    @BeforeEach
    void createLease() {
        organization = "Handover " + UUID.randomUUID();
        tenant = database.createOrganization(organization);
        manager = database.createUser(tenant, "MANAGER");
        propertyId = id(post(manager, "/api/v1/properties", """
                {"name": "Lindenhof", "address": {"street": "Lindenstraße", "houseNumber": "12",
                 "zipCode": "10969", "city": "Berlin"}}
                """));
        long building = ((Number) JsonPath.read(body(get(manager, "/api/v1/properties/" + propertyId)),
                "$.buildings[0].id")).longValue();
        long unit = id(post(manager, "/api/v1/properties/" + propertyId + "/units", """
                {"type": "APARTMENT", "name": "WE 01", "buildingId": %d, "areaSqm": 60}
                """.formatted(building)));
        meter = id(post(manager, "/api/v1/properties/" + propertyId + "/meters", """
                {"unitId": %d, "officialId": "KW-1", "type": "COLD_WATER", "measurementUnit": "M3"}
                """.formatted(unit)));
        assertThat(post(manager, "/api/v1/meters/" + meter + "/readings",
                "{\"readingDate\": \"2024-12-31\", \"value\": 10, \"reason\": \"REGULAR\"}"))
                .hasStatus(HttpStatus.CREATED);
        contact = id(post(manager, "/api/v1/contacts",
                "{\"kind\": \"PERSON\", \"salutation\": \"MS\", \"firstName\": \"Mia\", \"lastName\": \"Schulz\"}"));
        lease = id(post(manager, "/api/v1/leases", """
                {"propertyId": %d, "unitIds": [%d], "usage": "RESIDENTIAL", "startDate": "2025-01-01",
                 "endDate": "2026-06-30", "rentType": "STANDARD",
                 "parties": [{"contactId": %d, "role": "TENANT"}],
                 "rentComponents": [{"type": "BASE_RENT", "amount": 500.00}], "activate": true}
                """.formatted(propertyId, unit, contact)));
    }

    @Test
    void moveInRecordsReadingsLeaseDatesAndASignedPdf() throws IOException {
        JsonNode draft = json(created(post(manager, protocols(), "{\"kind\": \"MOVE_IN\"}")));
        long id = draft.get("id").asLong();
        assertThat(draft.get("date").asString()).isEqualTo("2025-01-01");
        assertThat(draft.get("participants").findValuesAsString("role")).containsExactly("TENANT", "LANDLORD");
        assertThat(draft.get("participants").get(0).get("name").asString()).isEqualTo("Mia Schulz");
        assertThat(draft.get("rooms").findValuesAsString("name")).contains("Flur", "Küche", "Bad", "Wände", "Boden");
        assertThat(draft.get("meters").get(0).get("officialId").asString()).isEqualTo("KW-1");
        assertThat(draft.get("meters").get(0).get("lastReadingValue").asDouble()).isEqualTo(10.0);
        assertThat(problemCodes(id)).containsExactly("MeterMissing", "NotSigned", "NotSigned");

        long photo = ((Number) JsonPath.read(body(mvc.post().uri("/api/v1/handover-protocols/" + id + "/photos")
                .header(HttpHeaders.AUTHORIZATION, bearer(manager))
                .multipart().file(new MockMultipartFile("file", "kueche.jpg", "image/jpeg", image("jpg", 40)))
                .exchange()), "$.documentId")).longValue();
        ObjectNode change = (ObjectNode) draft.deepCopy();
        ObjectNode floor = (ObjectNode) change.get("rooms").get(1).get("items").get(1);
        floor.put("condition", "DEFECT").put("note", "Kratzer am Boden");
        ((ArrayNode) floor.get("photoIds")).add(photo);
        ((ObjectNode) change.get("meters").get(0)).put("value", 12.5);
        int width = 40;
        for (JsonNode participant : change.get("participants")) {
            ((ObjectNode) participant).put("signature", "data:image/png;base64,"
                    + Base64.getEncoder().encodeToString(image("png", width++)));
        }
        ((ArrayNode) change.get("keys")).addObject().put("type", "APARTMENT").put("count", 2);
        JsonNode saved = json(put(manager, "/api/v1/handover-protocols/" + id, change.toString()));
        assertThat(saved.get("version").asInt()).isEqualTo(1);
        assertThat(problemCodes(id)).isEmpty();

        JsonNode completed = json(post(manager, "/api/v1/handover-protocols/" + id + "/completion",
                "{\"version\": 1}"));
        assertThat(completed.get("status").asString()).isEqualTo("COMPLETED");
        assertThat(completed.get("participants").get(0).get("signature").isNull()).isTrue();
        assertThat(completed.get("meters").get(0).get("meterReadingId").isNull()).isFalse();
        assertThat(get(manager, "/api/v1/leases/" + lease)).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.moveInDate").isEqualTo("2025-01-01");
            json.assertThat().extractingPath("$.handoverOfKeysDate").isEqualTo("2025-01-01");
        });
        assertThat(get(manager, "/api/v1/meters/" + meter + "/readings")).bodyJson()
                .extractingPath("$[?(@.reason == 'MOVE_IN')].value").asArray().containsExactly(12.5);

        // The PDF: a contract document of the lease with the defect, the reading, keys, photo and signatures.
        long document = completed.get("documentId").asLong();
        byte[] pdf = get(manager, "/api/v1/documents/" + document + "/content").getResponse()
                .getContentAsByteArray();
        try (PDDocument file = Loader.loadPDF(pdf)) {
            String text = new PDFTextStripper().getText(file).replaceAll("[\\s\\u00A0\\u202F]+", " ");
            assertThat(text).contains("Übergabeprotokoll – Einzug", "Mia Schulz", "Mangel", "Kratzer am Boden",
                    "12,5 m³", "Wohnung 2");
            assertThat(images(file)).isEqualTo(3);
        }
        // Requirement 217, L38: the text of the protocol stays as it is.
        String reference = json(get(manager, "/api/v1/leases/" + lease)).get("reference").asString();
        GoldenText.assertMatches(DocumentType.HANDOVER_PROTOCOL, "de", pdf, GoldenText.values(
                Map.of("organization", organization, "reference", reference),
                GoldenText.dates("today", java.time.LocalDate.now(java.time.ZoneId.of("Europe/Berlin")))));
        assertThat(get(manager, "/api/v1/leases/" + lease + "/documents?category=PROTOCOL")).bodyJson()
                .extractingPath("$.totalItems").isEqualTo(1);

        // Read-only afterwards; one completed protocol per kind; no tenant email address.
        assertThat(put(manager, "/api/v1/handover-protocols/" + id, change.put("version", 2).toString()))
                .hasStatus(HttpStatus.CONFLICT).bodyJson().extractingPath("$.code").isEqualTo("HANDOVER_NOT_DRAFT");
        assertThat(post(manager, protocols(), "{\"kind\": \"MOVE_IN\"}")).hasStatus(HttpStatus.CONFLICT)
                .bodyJson().extractingPath("$.code").isEqualTo("HANDOVER_EXISTS");
        assertThat(post(manager, "/api/v1/handover-protocols/" + id + "/email", "{}"))
                .hasStatus(HttpStatus.CONFLICT).bodyJson().extractingPath("$.code").isEqualTo("NO_EMAIL_ADDRESS");
        assertThat(get(manager, protocols())).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$[0].status").isEqualTo("COMPLETED");
            json.assertThat().extractingPath("$[0].defects").isEqualTo(1);
        });
    }

    @Test
    void moveOutChecksReadingsAddsTheForwardingAddressAndTurnsDefectsIntoTickets() {
        JsonNode draft = json(created(post(manager, protocols(), "{\"kind\": \"MOVE_OUT\"}")));
        long id = draft.get("id").asLong();
        assertThat(draft.get("date").asString()).isEqualTo("2026-06-30");

        // Lower than the last reading: rejected by the reading rules (requirement 013).
        ObjectNode change = (ObjectNode) draft.deepCopy();
        ((ObjectNode) change.get("meters").get(0)).put("value", 5);
        ObjectNode walls = (ObjectNode) change.get("rooms").get(0).get("items").get(0);
        walls.put("condition", "DEFECT").put("note", "Dübellöcher");
        change.putObject("forwardingAddress").put("street", "Gartenstraße").put("houseNumber", "5")
                .put("zipCode", "04107").put("city", "Leipzig");
        put(manager, "/api/v1/handover-protocols/" + id, change.toString());
        assertThat(problemCodes(id)).contains("MonotonicReading");
        assertThat(post(manager, "/api/v1/handover-protocols/" + id + "/completion",
                "{\"version\": 1, \"withoutSignatures\": true}")).hasStatus(HttpStatus.CONFLICT).bodyJson()
                .extractingPath("$.code").isEqualTo("HANDOVER_INCOMPLETE");

        // A meter that cannot be read is fine with a note; signed on paper.
        ObjectNode fixed = (ObjectNode) json(get(manager, "/api/v1/handover-protocols/" + id)).deepCopy();
        ((ObjectNode) fixed.get("meters").get(0)).putNull("value").put("notReadableNote", "Zähler nicht zugänglich");
        put(manager, "/api/v1/handover-protocols/" + id, fixed.toString());
        assertThat(problemCodes(id)).containsExactly("NotSigned", "NotSigned");
        JsonNode completed = json(post(manager, "/api/v1/handover-protocols/" + id + "/completion",
                "{\"version\": 2, \"withoutSignatures\": true}"));
        assertThat(completed.get("signedOnPaper").asBoolean()).isTrue();

        assertThat(get(manager, "/api/v1/leases/" + lease)).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.moveOutDate").isEqualTo("2026-06-30");
            json.assertThat().extractingPath("$.keyReturnDate").isEqualTo("2026-06-30");
        });
        assertThat(get(manager, "/api/v1/contacts/" + contact)).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.addresses[?(@.type == 'FORWARDING')].address.city").asArray()
                    .containsExactly("Leipzig");
            json.assertThat().extractingPath("$.addresses[?(@.type == 'FORWARDING')].validFrom").asArray()
                    .containsExactly("2026-07-01");
        });

        MvcTestResult tickets = post(manager, "/api/v1/handover-protocols/" + id + "/tickets", "{}");
        assertThat(tickets).hasStatusOk().bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.length()").isEqualTo(1);
            json.assertThat().extractingPath("$[0].title").isEqualTo("Mangel bei Auszug: Flur – Wände");
            json.assertThat().extractingPath("$[0].description").isEqualTo("Dübellöcher");
            json.assertThat().extractingPath("$[0].unitName").isEqualTo("WE 01");
        });
        assertThat(post(manager, "/api/v1/handover-protocols/" + id + "/tickets", "{}")).bodyJson()
                .extractingPath("$.length()").isEqualTo(0);
        assertThat(get(manager, "/api/v1/handover-protocols/" + id)).bodyJson()
                .extractingPath("$.rooms[0].items[0].ticketId").isNotNull();
    }

    @Test
    void draftsRolesAndIsolation() {
        TestUser accountant = database.createUser(tenant, "ACCOUNTANT");
        TestUser stranger = database.createUser(database.createOrganization("Other " + UUID.randomUUID()), "ADMIN");
        assertThat(post(accountant, protocols(), "{\"kind\": \"MOVE_IN\"}")).hasStatus(HttpStatus.FORBIDDEN);
        long id = json(created(post(manager, protocols(), "{\"kind\": \"MOVE_IN\", \"date\": \"2025-01-02\"}")))
                .get("id").asLong();
        assertThat(get(accountant, "/api/v1/handover-protocols/" + id)).hasStatusOk();
        assertThat(get(stranger, "/api/v1/handover-protocols/" + id)).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(post(manager, "/api/v1/handover-protocols/" + id + "/tickets", "{}"))
                .hasStatus(HttpStatus.CONFLICT);
        assertThat(mvc.delete().uri("/api/v1/handover-protocols/" + id + "?version=0")
                .header(HttpHeaders.AUTHORIZATION, bearer(manager)).exchange()).hasStatus(HttpStatus.NO_CONTENT);

        // Signatures must be PNG images.
        JsonNode draft = json(created(post(manager, protocols(), "{\"kind\": \"MOVE_IN\"}")));
        ObjectNode change = (ObjectNode) draft.deepCopy();
        ((ObjectNode) change.get("participants").get(0)).put("signature", "data:text/html;base64,PGI+");
        assertThat(put(manager, "/api/v1/handover-protocols/" + draft.get("id").asLong(), change.toString()))
                .hasStatus(HttpStatus.BAD_REQUEST);
    }

    // Helpers

    private String protocols() {
        return "/api/v1/leases/" + lease + "/handover-protocols";
    }

    private List<String> problemCodes(long id) {
        return JsonPath.read(body(get(manager, "/api/v1/handover-protocols/" + id + "/problems")), "$[*].code");
    }

    private static int images(PDDocument file) throws IOException {
        int count = 0;
        for (PDPage page : file.getPages()) {
            for (var name : page.getResources().getXObjectNames()) {
                if (page.getResources().getXObject(name) instanceof PDImageXObject) {
                    count++;
                }
            }
        }
        return count;
    }

    private static byte[] image(String format, int width) {
        BufferedImage image = new BufferedImage(width, 20, BufferedImage.TYPE_INT_RGB);
        var g = image.createGraphics();
        g.setColor(Color.BLUE);
        g.fillRect(5, 5, 30, 10);
        g.dispose();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try {
            ImageIO.write(image, format, out);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        return out.toByteArray();
    }

    private static MvcTestResult created(MvcTestResult result) {
        assertThat(result).hasStatus(HttpStatus.CREATED);
        return result;
    }

    private static JsonNode json(MvcTestResult result) {
        return JSON.readTree(body(result));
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

    private String bearer(TestUser user) {
        return "Bearer " + tokens.forSubject(user.subject());
    }

    private static long id(MvcTestResult result) {
        assertThat(result).hasStatus(HttpStatus.CREATED);
        return ((Number) JsonPath.read(body(result), "$.id")).longValue();
    }

    private static String body(MvcTestResult result) {
        return new String(result.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8);
    }
}
