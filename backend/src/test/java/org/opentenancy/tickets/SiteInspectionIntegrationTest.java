package org.opentenancy.tickets;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.io.UnsupportedEncodingException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import javax.imageio.ImageIO;

import com.jayway.jsonpath.JsonPath;
import org.opentenancy.IntegrationTest;
import org.opentenancy.TestDatabase;
import org.opentenancy.TestDatabase.TestUser;
import org.opentenancy.TestJwtConfiguration.TestTokens;
import org.opentenancy.shared.time.BusinessDays;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** Site inspections via the REST API (requirement 179, decisions 494–499, ADR-053). */
@IntegrationTest
class SiteInspectionIntegrationTest {

    private static final byte[] JPEG = jpeg();
    private static final String PHONE = "device-phone";
    private static final String TABLET = "device-tablet";

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private TestDatabase database;

    @Autowired
    private TestTokens tokens;

    private TestUser admin;
    private TestUser manager;
    private TestUser clerk;
    private TestUser accountant;
    private TestUser reader;
    private long propertyId;
    private long building;

    @BeforeEach
    void createProperty() {
        long tenant = database.createOrganization("Site inspections " + UUID.randomUUID());
        admin = database.createUser(tenant, "ADMIN");
        manager = database.createUser(tenant, "MANAGER");
        clerk = database.createUser(tenant, "CLERK");
        accountant = database.createUser(tenant, "ACCOUNTANT");
        reader = database.createUser(tenant, "READONLY");
        propertyId = id(post(manager, "/api/v1/properties", """
                {"name": "Lindenhof", "address": {"street": "Lindenstraße", "houseNumber": "12",
                 "zipCode": "10969", "city": "Berlin"}}
                """));
        building = ((Number) JsonPath.read(body(get(manager, "/api/v1/properties/" + propertyId)),
                "$.buildings[0].id")).longValue();
    }

    @Test
    void theShippedChecklistIsChangedByAdministratorsAndCanBeReset() {
        String list = body(get(reader, "/api/v1/checklist-templates"));
        List<Integer> ids = JsonPath.read(list, "$[?(@.language == 'de' && @.shipped == true)].id");
        long german = ids.getFirst();
        assertThat(get(reader, "/api/v1/checklist-templates/" + german)).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.name").isEqualTo("Allgemeine Objektbegehung");
            json.assertThat().extractingPath("$.sections[*].title").asArray().hasSize(9)
                    .contains("Treppenhaus", "Spielplatz", "Brandschutz und Fluchtwege");
            json.assertThat().extractingPath("$.points").isEqualTo(37);
        });
        String change = """
                {"name": "Kurze Begehung", "sections": [{"title": "Keller", "points": [{"text": "Licht"}]}],
                 "version": 0}
                """;
        assertThat(put(manager, "/api/v1/checklist-templates/" + german, change)).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(put(admin, "/api/v1/checklist-templates/" + german, change)).hasStatusOk().bodyJson()
                .extractingPath("$.points").isEqualTo(1);
        assertThat(post(admin, "/api/v1/checklist-templates/" + german + "/reset", "{\"version\": 1}"))
                .hasStatusOk().bodyJson().extractingPath("$.points").isEqualTo(37);
        assertThat(mvc.delete().uri("/api/v1/checklist-templates/" + german + "?version=2")
                .header(HttpHeaders.AUTHORIZATION, bearer(admin)).exchange()).hasStatus(HttpStatus.BAD_REQUEST);

        long own = id(post(admin, "/api/v1/checklist-templates", """
                {"name": "Tiefgarage", "language": "de",
                 "sections": [{"title": "Tiefgarage", "points": [{"text": "Tor", "hint": "öffnet und schließt"}]}]}
                """));
        assertThat(mvc.delete().uri("/api/v1/checklist-templates/" + own + "?version=0")
                .header(HttpHeaders.AUTHORIZATION, bearer(admin)).exchange()).hasStatus(HttpStatus.NO_CONTENT);
    }

    @Test
    void upsertsAreIdempotentAndASecondDeviceIsRefusedUntilItTakesOver() {
        String started = body(start(clerk, PHONE));
        long id = ((Number) JsonPath.read(started, "$.id")).longValue();
        assertThat(start(manager, TABLET)).hasStatus(HttpStatus.CONFLICT).bodyJson().extractingPath("$.code")
                .isEqualTo("SITE_INSPECTION_RUNNING");
        assertThat(start(accountant, TABLET)).hasStatus(HttpStatus.FORBIDDEN);
        String first = JsonPath.read(started, "$.items[0].clientId");
        String item = """
                {"result": "DEFECT", "note": "Handlauf lose", "buildingId": %d, "priority": "HIGH"}
                """.formatted(building);

        // The same change twice (a repeated upload after a lost answer) is harmless.
        assertThat(saveItem(clerk, id, first, PHONE, item)).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(saveItem(clerk, id, first, PHONE, item)).hasStatus(HttpStatus.NO_CONTENT);
        String photo = UUID.randomUUID().toString();
        assertThat(uploadPhoto(clerk, id, first, photo, PHONE)).hasStatusOk();
        assertThat(uploadPhoto(clerk, id, first, photo, PHONE)).hasStatusOk();
        // An extra defect with a client ID of the device, sent twice.
        String extra = UUID.randomUUID().toString();
        String extraItem = """
                {"position": 500, "section": "", "text": "Graffiti an der Garage", "result": "DEFECT"}
                """;
        assertThat(saveItem(clerk, id, extra, PHONE, extraItem)).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(saveItem(clerk, id, extra, PHONE, extraItem)).hasStatus(HttpStatus.NO_CONTENT);

        assertThat(get(reader, "/api/v1/site-inspections/" + id)).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.itemCount").isEqualTo(38);
            json.assertThat().extractingPath("$.defects").isEqualTo(2);
            json.assertThat().extractingPath("$.items[0].photos").asArray().hasSize(1);
            json.assertThat().extractingPath("$.items[0].note").isEqualTo("Handlauf lose");
            json.assertThat().extractingPath("$.items[37].text").isEqualTo("Graffiti an der Garage");
            json.assertThat().extractingPath("$.deviceName").isEqualTo("iPhone");
        });

        // Another device is refused until it takes over; then the first one is refused.
        assertThat(saveItem(manager, id, first, TABLET, item)).hasStatus(HttpStatus.CONFLICT).bodyJson()
                .extractingPath("$.code").isEqualTo("SITE_INSPECTION_OTHER_DEVICE");
        assertThat(post(manager, "/api/v1/site-inspections/" + id + "/take-over", """
                {"deviceId": "%s", "deviceName": "iPad"}
                """.formatted(TABLET))).hasStatusOk().bodyJson().satisfies(json -> {
                    json.assertThat().extractingPath("$.deviceId").isEqualTo(TABLET);
                    json.assertThat().extractingPath("$.deviceName").isEqualTo("iPad");
                });
        assertThat(saveItem(clerk, id, first, PHONE, item)).hasStatus(HttpStatus.CONFLICT);
        assertThat(saveItem(manager, id, first, TABLET, item)).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(saveItem(reader, id, first, TABLET, item)).hasStatus(HttpStatus.FORBIDDEN);
    }

    @Test
    void completingCreatesTicketsWithPhotosTheProtocolAndCompletesThePlannedInspection() {
        long planned = id(post(manager, "/api/v1/inspections", """
                {"propertyId": %d, "kind": "SITE_INSPECTION", "name": "Objektbegehung", "intervalMonths": 6}
                """.formatted(propertyId)));
        long existing = id(post(manager, "/api/v1/tickets", """
                {"propertyId": %d, "title": "Fassade reinigen", "priority": "NORMAL", "reportedAt": "%s"}
                """.formatted(propertyId, BusinessDays.today())));
        String started = body(start(clerk, PHONE));
        long id = ((Number) JsonPath.read(started, "$.id")).longValue();
        String stairs = JsonPath.read(started, "$.items[0].clientId");
        String floor = JsonPath.read(started, "$.items[1].clientId");
        String walls = JsonPath.read(started, "$.items[2].clientId");
        String windows = JsonPath.read(started, "$.items[3].clientId");
        saveItem(clerk, id, stairs, PHONE, """
                {"result": "DEFECT", "note": "Handlauf lose", "buildingId": %d, "priority": "HIGH"}
                """.formatted(building));
        saveItem(clerk, id, floor, PHONE, "{\"result\": \"OK\"}");
        saveItem(clerk, id, walls, PHONE, "{\"result\": \"DEFECT\", \"note\": \"Schmiererei\"}");
        saveItem(clerk, id, windows, PHONE, "{\"result\": \"DEFECT\", \"note\": \"Kratzer\"}");
        uploadPhoto(clerk, id, stairs, UUID.randomUUID().toString(), PHONE);
        assertThat(get(reader, "/api/v1/properties/" + propertyId + "/documents?category=PICTURE")).bodyJson()
                .extractingPath("$.totalItems").isEqualTo(1);

        // Completing needs the owning device.
        String completion = """
                {"deviceId": "%s", "participants": "Frau Kurz (Hausmeisterin)", "weather": "Regen",
                 "defects": [{"clientId": "%s", "action": "ADD", "ticketId": %d},
                             {"clientId": "%s", "action": "NONE"}]}
                """;
        assertThat(post(clerk, "/api/v1/site-inspections/" + id + "/complete",
                completion.formatted(TABLET, walls, existing, windows))).hasStatus(HttpStatus.CONFLICT);
        String completed = body(post(clerk, "/api/v1/site-inspections/" + id + "/complete",
                completion.formatted(PHONE, walls, existing, windows)));
        assertThat((String) JsonPath.read(completed, "$.status")).isEqualTo("COMPLETED");
        assertThat((Integer) JsonPath.read(completed, "$.inspectionId")).isEqualTo((int) planned);
        List<Integer> ticketIds = JsonPath.read(completed, "$.ticketIds");
        assertThat(ticketIds).hasSize(2).contains((int) existing);
        long created = ticketIds.stream().filter(t -> t != existing).findFirst().orElseThrow();
        assertThat(get(reader, "/api/v1/tickets/" + created)).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.title").isEqualTo("Treppen und Handläufe");
            json.assertThat().extractingPath("$.description").isEqualTo("Handlauf lose");
            json.assertThat().extractingPath("$.priority").isEqualTo("HIGH");
            json.assertThat().extractingPath("$.buildingId").isEqualTo((int) building);
        });
        // The photo moved to the new ticket; the property keeps the protocol only.
        assertThat(get(reader, "/api/v1/tickets/" + created + "/documents")).bodyJson()
                .extractingPath("$.totalItems").isEqualTo(1);
        assertThat(get(reader, "/api/v1/properties/" + propertyId + "/documents?category=PICTURE")).bodyJson()
                .extractingPath("$.totalItems").isEqualTo(0);
        assertThat(get(reader, "/api/v1/properties/" + propertyId + "/documents?category=PROTOCOL")).bodyJson()
                .extractingPath("$.items[0].id").isEqualTo(JsonPath.read(completed, "$.documentId"));
        assertThat(get(reader, "/api/v1/tickets/" + existing + "/events")).bodyJson()
                .extractingPath("$[*].text").asArray().anySatisfy(text -> assertThat((String) text)
                        .contains("Wände und Decken – Schmiererei"));
        assertThat(get(reader, "/api/v1/inspections/" + planned)).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.lastResult").isEqualTo("DEFECTS");
            json.assertThat().extractingPath("$.lastDoneDate")
                    .isEqualTo(LocalDate.now(ZoneId.of("Europe/Berlin")).toString());
            json.assertThat().extractingPath("$.lastProofDocumentId")
                    .isEqualTo(JsonPath.read(completed, "$.documentId"));
        });
        // A completed walk-through cannot be changed.
        assertThat(saveItem(clerk, id, floor, PHONE, "{\"result\": \"DEFECT\"}")).hasStatus(HttpStatus.CONFLICT)
                .bodyJson().extractingPath("$.code").isEqualTo("SITE_INSPECTION_CLOSED");
        assertThat(get(reader, "/api/v1/properties/" + propertyId + "/site-inspections")).bodyJson()
                .extractingPath("$.items[0].status").isEqualTo("COMPLETED");
    }

    @Test
    void cancellingDeletesThePhotos() {
        String started = body(start(clerk, PHONE));
        long id = ((Number) JsonPath.read(started, "$.id")).longValue();
        String first = JsonPath.read(started, "$.items[0].clientId");
        uploadPhoto(clerk, id, first, UUID.randomUUID().toString(), PHONE);
        assertThat(post(manager, "/api/v1/site-inspections/" + id + "/cancel", "{}")).hasStatusOk().bodyJson()
                .extractingPath("$.status").isEqualTo("CANCELLED");
        assertThat(get(reader, "/api/v1/properties/" + propertyId + "/documents?category=PICTURE")).bodyJson()
                .extractingPath("$.totalItems").isEqualTo(0);
        // A new walk-through can start again.
        assertThat(start(clerk, PHONE)).hasStatus(HttpStatus.CREATED);
    }

    private MvcTestResult start(TestUser user, String device) {
        long template = ((Number) JsonPath.<List<Integer>>read(body(get(user, "/api/v1/checklist-templates")),
                "$[?(@.language == 'de' && @.shipped == true)].id").getFirst()).longValue();
        return post(user, "/api/v1/properties/" + propertyId + "/site-inspections", """
                {"templateId": %d, "buildingIds": [%d], "deviceId": "%s", "deviceName": "iPhone"}
                """.formatted(template, building, device));
    }

    private MvcTestResult saveItem(TestUser user, long id, String clientId, String device, String json) {
        return put(user, "/api/v1/site-inspections/" + id + "/items/" + clientId + "?deviceId=" + device, json);
    }

    private MvcTestResult uploadPhoto(TestUser user, long id, String item, String photo, String device) {
        return mvc.put().uri("/api/v1/site-inspections/" + id + "/items/" + item + "/photos/" + photo
                        + "?deviceId=" + device)
                .header(HttpHeaders.AUTHORIZATION, bearer(user))
                .multipart().file(new MockMultipartFile("file", "foto.jpg", "image/jpeg", JPEG)).exchange();
    }

    private MvcTestResult get(TestUser user, String uri) {
        return mvc.get().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer(user)).exchange();
    }

    private MvcTestResult post(TestUser user, String uri, String json) {
        return mvc.post().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer(user))
                .contentType(MediaType.APPLICATION_JSON).content(json).exchange();
    }

    private MvcTestResult put(TestUser user, String uri, String json) {
        return mvc.put().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer(user))
                .contentType(MediaType.APPLICATION_JSON).content(json).exchange();
    }

    private String bearer(TestUser user) {
        return "Bearer " + tokens.forSubject(user.subject());
    }

    private static long id(MvcTestResult result) {
        assertThat(result).hasStatus(HttpStatus.CREATED);
        return ((Number) JsonPath.read(body(result), "$.id")).longValue();
    }

    private static String body(MvcTestResult result) {
        try {
            return result.getResponse().getContentAsString();
        } catch (UnsupportedEncodingException e) {
            throw new IllegalStateException(e);
        }
    }

    private static byte[] jpeg() {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try {
            ImageIO.write(new BufferedImage(8, 8, BufferedImage.TYPE_INT_RGB), "jpeg", out);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return out.toByteArray();
    }
}
