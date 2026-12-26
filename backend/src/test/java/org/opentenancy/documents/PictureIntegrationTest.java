package org.opentenancy.documents;

import static org.opentenancy.jooq.Tables.DOCUMENT;
import static org.assertj.core.api.Assertions.assertThat;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UnsupportedEncodingException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import javax.imageio.ImageIO;

import com.jayway.jsonpath.JsonPath;
import org.opentenancy.IntegrationTest;
import org.opentenancy.TestDatabase.TestUser;
import org.opentenancy.TestDatabase;
import org.opentenancy.TestJwtConfiguration.TestTokens;
import org.opentenancy.shared.time.BusinessDays;
import org.jooq.impl.DSL;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** Pictures of properties and units via the REST API (requirement 049). */
@IntegrationTest
class PictureIntegrationTest {

    private static final String SECRET = "GPS 52.5200N 13.4050E";

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private TestDatabase database;

    @Autowired
    private TestTokens tokens;

    @Autowired
    private DocumentStorage storage;

    private long tenant;
    private TestUser manager;
    private TestUser accountant;
    private long propertyId;
    private long unitId;
    private long otherUnit;

    @BeforeEach
    void createPropertyWithUnits() {
        tenant = database.createOrganization("Pictures " + UUID.randomUUID());
        manager = database.createUser(tenant, "MANAGER");
        accountant = database.createUser(tenant, "ACCOUNTANT");
        propertyId = id(post(manager, "/api/v1/properties", """
                {"name": "Lindenhof", "address": {"street": "Lindenstraße", "houseNumber": "12",
                 "zipCode": "10969", "city": "Berlin"}}
                """));
        long building = ((Number) JsonPath.read(body(get(manager, "/api/v1/properties/" + propertyId)),
                "$.buildings[0].id")).longValue();
        unitId = unit("WE 01", building);
        otherUnit = unit("WE 02", building);
    }

    @Test
    void picturesAreStoredWithoutMetadataWithAThumbnailTypeAndCaption() throws IOException {
        byte[] photo = PictureProcessorTest.withExif(jpeg(1600, 1200), 6, SECRET);
        MvcTestResult uploaded = upload(manager, photo, "IMG_0042.jpeg", "EXTERIOR", "Straßenseite", null);
        assertThat(uploaded).hasStatus(HttpStatus.CREATED).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.fileName").isEqualTo("IMG_0042.jpg");
            json.assertThat().extractingPath("$.mimeType").isEqualTo("image/jpeg");
            json.assertThat().extractingPath("$.pictureType").isEqualTo("EXTERIOR");
            json.assertThat().extractingPath("$.caption").isEqualTo("Straßenseite");
        });
        long id = id(uploaded);

        byte[] stored = mvc.get().uri("/api/v1/documents/" + id + "/content").header(HttpHeaders.AUTHORIZATION,
                bearer(manager)).exchange().getResponse().getContentAsByteArray();
        assertThat(new String(stored, StandardCharsets.ISO_8859_1)).doesNotContain(SECRET);
        BufferedImage upright = ImageIO.read(new ByteArrayInputStream(stored));
        assertThat(upright.getWidth()).isEqualTo(1200);
        assertThat(upright.getHeight()).isEqualTo(1600);

        MvcTestResult thumbnail = get(manager, "/api/v1/documents/" + id + "/thumbnail");
        assertThat(thumbnail).hasStatusOk().hasContentType(MediaType.IMAGE_JPEG);
        assertThat(thumbnail.getResponse().getHeader(HttpHeaders.CACHE_CONTROL)).contains("private");
        BufferedImage small = ImageIO.read(new ByteArrayInputStream(thumbnail.getResponse().getContentAsByteArray()));
        assertThat(small.getHeight()).isEqualTo(480);
        assertThat(small.getWidth()).isEqualTo(360);

        // Without a type a picture is "other"; a PDF is no picture, nor is HEIC (it cannot be decoded here).
        assertThat(upload(manager, jpeg(10, 10), "a.jpg", null, null, unitId)).bodyJson()
                .extractingPath("$.pictureType").isEqualTo("OTHER");
        assertThat(upload(manager, "%PDF-1.4\n%%EOF".getBytes(StandardCharsets.US_ASCII), "plan.pdf", "FLOOR_PLAN",
                null, null)).hasStatus(HttpStatus.BAD_REQUEST).bodyJson().extractingPath("$.errors[0].code")
                .isEqualTo("PictureFormat");
        byte[] heic = {0, 0, 0, 24, 'f', 't', 'y', 'p', 'h', 'e', 'i', 'c', 0, 0, 0, 0};
        assertThat(upload(manager, heic, "IMG.heic", null, null, null)).hasStatus(HttpStatus.BAD_REQUEST);
        // A PDF of another category has no thumbnail.
        long pdf = id(mvc.post().uri("/api/v1/properties/" + propertyId + "/documents")
                .header(HttpHeaders.AUTHORIZATION, bearer(manager))
                .multipart().file(new MockMultipartFile("file", "plan.pdf", "application/pdf",
                        "%PDF-1.4\n%%EOF".getBytes(StandardCharsets.US_ASCII)))
                .param("category", "PLAN").exchange());
        assertThat(get(manager, "/api/v1/documents/" + pdf + "/thumbnail")).hasStatus(HttpStatus.NOT_FOUND);

        // Deleting removes the thumbnail too.
        String key = database.asOwner().select(DOCUMENT.STORAGE_KEY).from(DOCUMENT).where(DOCUMENT.ID.eq(id))
                .fetchSingle(DOCUMENT.STORAGE_KEY);
        assertThat(storage.find(key + ".thumb")).isPresent().get().satisfies(InputStream::close);
        assertThat(mvc.delete().uri("/api/v1/documents/" + id + "?version=0")
                .header(HttpHeaders.AUTHORIZATION, bearer(manager)).exchange()).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(storage.find(key + ".thumb")).isEmpty();
    }

    @Test
    void theGalleryListsOwnHandoverAndTicketPicturesAndFiltersByUnitAndType() throws IOException {
        long facade = id(upload(manager, jpeg(40, 30), "fassade.jpg", "EXTERIOR", null, null));
        long kitchen = id(upload(manager, jpeg(40, 30), "kueche.jpg", "Einbauküche", null, unitId));
        id(upload(manager, jpeg(40, 30), "bad.jpg", "INTERIOR", null, otherUnit));

        // A handover protocol of the lease of WE 01 with a photo of an item.
        long contact = id(post(manager, "/api/v1/contacts",
                "{\"kind\": \"PERSON\", \"firstName\": \"Jonas\", \"lastName\": \"Schulz\"}"));
        long lease = id(post(manager, "/api/v1/leases", """
                {"propertyId": %d, "unitIds": [%d], "usage": "RESIDENTIAL", "startDate": "%s",
                 "noticePeriodMonths": 3, "rentType": "STANDARD", "parties": [{"contactId": %d, "role": "TENANT"}],
                 "rentComponents": [{"type": "BASE_RENT", "amount": 700.00}], "numberOfPersons": 1,
                 "activate": true}
                """.formatted(propertyId, unitId, BusinessDays.today().withDayOfMonth(1), contact)));
        long protocol = id(post(manager, "/api/v1/leases/" + lease + "/handover-protocols",
                "{\"kind\": \"MOVE_IN\"}"));
        long handoverPhoto = ((Number) JsonPath.read(body(mvc.post()
                .uri("/api/v1/handover-protocols/" + protocol + "/photos")
                .header(HttpHeaders.AUTHORIZATION, bearer(manager))
                .multipart().file(new MockMultipartFile("file", "boden.jpg", "image/jpeg", jpeg(40, 30)))
                .exchange()), "$.documentId")).longValue();
        database.asOwner().execute("""
                UPDATE handover_item SET photo_ids = ARRAY[?]::bigint[]
                WHERE id = (SELECT min(i.id) FROM handover_item i JOIN handover_room r ON r.id = i.room_id
                            WHERE r.protocol_id = ?)""", handoverPhoto, protocol);

        // A ticket of WE 01 with a photo.
        long ticket = id(post(manager, "/api/v1/tickets", """
                {"propertyId": %d, "unitId": %d, "title": "Wasserhahn tropft", "priority": "NORMAL",
                 "reportedAt": "%s"}
                """.formatted(propertyId, unitId, BusinessDays.today())));
        long ticketPhoto = id(mvc.post().uri("/api/v1/tickets/" + ticket + "/documents")
                .header(HttpHeaders.AUTHORIZATION, bearer(manager))
                .multipart().file(new MockMultipartFile("file", "hahn.jpg", "image/jpeg", jpeg(40, 30)))
                .param("category", "PICTURE").exchange());

        String all = body(get(manager, pictures("")));
        assertThat(JsonPath.<List<Integer>>read(all, "$[*].id")).hasSize(5);
        String ofUnit = body(get(manager, pictures("?unitId=" + unitId)));
        assertThat(JsonPath.<List<Integer>>read(ofUnit, "$[*].id"))
                .containsExactlyInAnyOrder((int) kitchen, (int) handoverPhoto, (int) ticketPhoto);
        assertThat(JsonPath.<List<String>>read(ofUnit, "$[?(@.source == 'HANDOVER')].pictureType"))
                .containsExactly("CONDITION");
        assertThat(JsonPath.<List<Integer>>read(ofUnit, "$[?(@.source == 'HANDOVER')].protocolId"))
                .containsExactly((int) protocol);
        assertThat(JsonPath.<List<String>>read(ofUnit, "$[?(@.source == 'TICKET')].pictureType"))
                .containsExactly("DAMAGE");
        assertThat(JsonPath.<List<String>>read(ofUnit, "$[?(@.source == 'TICKET')].ticketTitle"))
                .containsExactly("Wasserhahn tropft");
        assertThat(JsonPath.<List<Integer>>read(body(get(manager, pictures("?type=EXTERIOR"))), "$[*].id"))
                .containsExactly((int) facade);
        // Own types of the organization are kept as entered.
        assertThat(JsonPath.<List<Integer>>read(body(get(manager, pictures("?type=Einbauküche"))), "$[*].id"))
                .containsExactly((int) kitchen);
        // Every staff role sees the gallery.
        assertThat(get(accountant, pictures(""))).hasStatusOk();
        assertThat(get(manager, "/api/v1/properties/999999999/pictures")).hasStatus(HttpStatus.NOT_FOUND);
    }

    @Test
    void coverPicturesOfThePropertyAndItsUnits() throws IOException {
        long facade = id(upload(manager, jpeg(40, 30), "fassade.jpg", "EXTERIOR", null, null));
        long kitchen = id(upload(manager, jpeg(40, 30), "kueche.jpg", "INTERIOR", null, unitId));

        assertThat(put(accountant, cover(), "{\"documentId\": %d}".formatted(facade)))
                .hasStatus(HttpStatus.FORBIDDEN);
        assertThat(put(manager, cover(), "{\"documentId\": %d}".formatted(facade))).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(put(manager, cover(), "{\"documentId\": %d, \"unitId\": %d}".formatted(kitchen, unitId)))
                .hasStatus(HttpStatus.NO_CONTENT);

        assertThat(get(manager, "/api/v1/properties/" + propertyId)).bodyJson()
                .extractingPath("$.coverDocumentId").isEqualTo((int) facade);
        assertThat(get(manager, "/api/v1/properties?q=Lindenhof")).bodyJson()
                .extractingPath("$.items[0].coverDocumentId").isEqualTo((int) facade);
        assertThat(JsonPath.<List<Integer>>read(body(get(manager, "/api/v1/properties/" + propertyId + "/units")),
                "$[?(@.id == " + unitId + ")].coverDocumentId")).containsExactly((int) kitchen);
        assertThat(JsonPath.<List<Integer>>read(body(get(manager, pictures(""))), "$[?(@.cover == true)].id"))
                .containsExactlyInAnyOrder((int) facade, (int) kitchen);

        // Only own pictures of the property; units of other properties are not found.
        long otherProperty = id(post(manager, "/api/v1/properties", """
                {"name": "Birkenweg", "address": {"street": "Birkenweg", "houseNumber": "1",
                 "zipCode": "10115", "city": "Berlin"}}
                """));
        assertThat(put(manager, "/api/v1/properties/" + otherProperty + "/cover-picture",
                "{\"documentId\": %d}".formatted(facade))).hasStatus(HttpStatus.BAD_REQUEST).bodyJson()
                .extractingPath("$.errors[0].code").isEqualTo("PictureOfProperty");
        assertThat(put(manager, "/api/v1/properties/" + otherProperty + "/cover-picture",
                "{\"unitId\": %d}".formatted(unitId))).hasStatus(HttpStatus.NOT_FOUND);

        // Deleting the cover picture removes the cover; an empty request removes it too.
        assertThat(mvc.delete().uri("/api/v1/documents/" + facade + "?version=0")
                .header(HttpHeaders.AUTHORIZATION, bearer(manager)).exchange()).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(get(manager, "/api/v1/properties/" + propertyId)).bodyJson()
                .extractingPath("$.coverDocumentId").isNull();
        assertThat(put(manager, cover(), "{\"unitId\": %d}".formatted(unitId))).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(database.asOwner().fetchValue(DSL.field("(SELECT cover_document_id FROM unit WHERE id = {0})",
                Long.class, unitId))).isNull();
    }

    private String pictures(String query) {
        return "/api/v1/properties/" + propertyId + "/pictures" + query;
    }

    private String cover() {
        return "/api/v1/properties/" + propertyId + "/cover-picture";
    }

    private long unit(String name, long building) {
        return id(post(manager, "/api/v1/properties/" + propertyId + "/units", """
                {"type": "APARTMENT", "name": "%s", "buildingId": %d, "areaSqm": 60}
                """.formatted(name, building)));
    }

    private MvcTestResult upload(TestUser user, byte[] content, String fileName, String type, String caption,
            Long unit) {
        var request = mvc.post().uri("/api/v1/properties/" + propertyId + "/documents")
                .header(HttpHeaders.AUTHORIZATION, bearer(user))
                .multipart().file(new MockMultipartFile("file", fileName, "application/octet-stream", content))
                .param("category", "PICTURE");
        if (type != null) {
            request = request.param("pictureType", type);
        }
        if (caption != null) {
            request = request.param("caption", caption);
        }
        if (unit != null) {
            request = request.param("unitId", unit.toString());
        }
        return request.exchange();
    }

    private static byte[] jpeg(int width, int height) throws IOException {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(image, "jpeg", out);
        return out.toByteArray();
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
        return ((Number) JsonPath.read(body(result), "$.id")).longValue();
    }

    private static String body(MvcTestResult result) {
        try {
            return result.getResponse().getContentAsString(StandardCharsets.UTF_8);
        } catch (UnsupportedEncodingException e) {
            throw new IllegalStateException(e);
        }
    }
}
