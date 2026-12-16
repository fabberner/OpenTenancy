package org.opentenancy.portal;

import static org.opentenancy.jooq.Tables.AUDIT_ENTRY;
import static org.opentenancy.jooq.Tables.CONTACT;
import static org.opentenancy.jooq.Tables.OUTGOING_EMAIL;
import static org.opentenancy.jooq.Tables.PROPERTY;
import static org.opentenancy.jooq.Tables.TASK;
import static org.opentenancy.jooq.Tables.TICKET;
import static org.opentenancy.portal.PortalFixture.body;
import static org.opentenancy.portal.PortalFixture.bytes;
import static org.assertj.core.api.Assertions.assertThat;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

import javax.imageio.ImageIO;

import com.jayway.jsonpath.JsonPath;
import org.opentenancy.IntegrationTest;
import org.opentenancy.TestDatabase;
import org.opentenancy.TestJwtConfiguration.TestTokens;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** The tenant portal (requirement 027): leases, rent account, shared documents, damage reports and profile. */
@IntegrationTest
class TenantPortalIntegrationTest {

    private static final String SECRET = "GPS-48.1371-11.5754";

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private TestDatabase database;

    @Autowired
    private TestTokens tokens;

    private PortalFixture f;
    private String jonas;

    @BeforeEach
    void setUp() {
        f = new PortalFixture(mvc, database, tokens);
        jonas = f.portalLogin(f.jonas);
    }

    @Test
    void leaseAndRentAccountWithoutInternalFields() {
        assertThat(f.get(jonas, "/api/v1/portal/leases")).hasStatusOk().bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.length()").isEqualTo(1);
            json.assertThat().extractingPath("$[0].id").isEqualTo((int) f.leaseJonas);
            json.assertThat().extractingPath("$[0].status").isEqualTo("ACTIVE");
            json.assertThat().extractingPath("$[0].units[0].name").isEqualTo("WE 01");
            json.assertThat().extractingPath("$[0].rentTotal").isEqualTo(850.0);
            json.assertThat().extractingPath("$[0].deposit.amount").isEqualTo(2100.0);
            json.assertThat().extractingPath("$[0].buildings[0].buildingId").isEqualTo((int) f.building);
        });
        assertThat(f.post(f.manager, "/api/v1/leases/" + f.leaseJonas + "/charges", """
                {"amount": 35.00, "dueDate": "%s", "description": "Schlüsselersatz"}
                """.formatted(f.start))).hasStatus(HttpStatus.CREATED);

        String account = body(f.get(jonas, "/api/v1/portal/leases/" + f.leaseJonas + "/account"));
        List<Double> amounts = JsonPath.read(account, "$.entries[?(@.kind == 'CHARGE')].amount");
        assertThat(amounts).contains(35.0);
        assertThat(((Number) JsonPath.read(account, "$.balance")).doubleValue())
                .isEqualTo(((Number) JsonPath.read(account, "$.charged")).doubleValue());
        assertThat(((Number) JsonPath.read(account, "$.entries[0].balance")).doubleValue())
                .isEqualTo(((Number) JsonPath.read(account, "$.balance")).doubleValue());

        // Requirement 066: the key replacement is due since the start of the month; after the 3 days it is missing.
        String missing = body(f.get(jonas, "/api/v1/portal/leases/" + f.leaseJonas + "/missing-rent"));
        List<Double> otherAmounts = JsonPath.read(missing, "$.charges[?(@.chargeType == 'OTHER')].amount");
        // The application counts days in Europe/Berlin; the test JVM may run in UTC (one hour behind after midnight).
        if (f.start.plusDays(3).isBefore(java.time.LocalDate.now(java.time.ZoneId.of("Europe/Berlin")))) {
            assertThat(otherAmounts).containsExactly(35.0);
        } else {
            assertThat(otherAmounts).isEmpty();
        }
    }

    @Test
    void documentsAreSharedExplicitlyOrWhenGeneratedForTheTenant() {
        long contract = f.staffDocument("/api/v1/leases/" + f.leaseJonas + "/documents", "Mietvertrag.pdf");
        long houseRules = f.staffDocument("/api/v1/properties/" + f.propertyId + "/documents", "Hausordnung.pdf");
        assertThat(f.get(jonas, "/api/v1/portal/documents")).bodyJson().extractingPath("$.totalItems").isEqualTo(0);
        assertThat(f.get(jonas, "/api/v1/portal/documents/" + contract + "/content"))
                .hasStatus(HttpStatus.NOT_FOUND);

        f.share(contract);
        f.share(houseRules);

        assertThat(f.get(jonas, "/api/v1/portal/documents")).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.totalItems").isEqualTo(2);
            json.assertThat().extractingPath("$.items[*].fileName").asArray()
                    .containsExactlyInAnyOrder("Mietvertrag.pdf", "Hausordnung.pdf");
        });
        MvcTestResult download = f.get(jonas, "/api/v1/portal/documents/" + contract + "/content");
        assertThat(download).hasStatusOk();
        assertThat(new String(bytes(download), StandardCharsets.US_ASCII)).startsWith("%PDF");
        // Jonas wants document emails (the default) and gets one per shared document, with a link only.
        List<String> emails = database.asOwner().select(OUTGOING_EMAIL.TEXT).from(OUTGOING_EMAIL)
                .where(OUTGOING_EMAIL.TENANT_ID.eq(f.tenant), OUTGOING_EMAIL.SOURCE.eq("PORTAL"))
                .fetch(OUTGOING_EMAIL.TEXT);
        assertThat(emails).hasSize(2).allSatisfy(text -> assertThat(text).contains("/portal/documents")
                .doesNotContain("Mietvertrag").doesNotContain("Hausordnung"));
        // The staff list shows the flag; the audit log records the change.
        assertThat(f.get(f.manager, "/api/v1/documents/" + contract)).bodyJson().extractingPath("$.portalVisible")
                .isEqualTo(true);
        assertThat(database.asOwner().fetchExists(AUDIT_ENTRY, AUDIT_ENTRY.TABLE_NAME.eq("document"),
                AUDIT_ENTRY.RECORD_ID.eq(contract), AUDIT_ENTRY.ACTION.eq("UPDATE"))).isTrue();
    }

    @Test
    void damageReportWithPhotoBecomesATicketAndTheTenantSeesVisibleCommentsOnly() throws IOException {
        MvcTestResult created = f.post(jonas, "/api/v1/portal/tickets", """
                {"leaseId": %d, "unitId": %d, "title": "Heizung kalt", "description": "Seit gestern",
                 "urgent": true}
                """.formatted(f.leaseJonas, f.flat1));
        assertThat(created).hasStatus(HttpStatus.CREATED);
        long ticket = ((Number) JsonPath.read(body(created), "$.ticket.id")).longValue();

        assertThat(f.get(f.manager, "/api/v1/tickets/" + ticket)).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.source").isEqualTo("PORTAL");
            json.assertThat().extractingPath("$.status").isEqualTo("NEW");
            json.assertThat().extractingPath("$.priority").isEqualTo("URGENT");
            json.assertThat().extractingPath("$.reportedByContactId").isEqualTo((int) f.jonas);
            json.assertThat().extractingPath("$.unitId").isEqualTo((int) f.flat1);
        });

        byte[] photo = jpegWithExif();
        assertThat(new String(photo, StandardCharsets.ISO_8859_1)).contains(SECRET);
        MvcTestResult uploaded = f.upload(jonas, "/api/v1/portal/tickets/" + ticket + "/photos", "IMG_0001.jpeg",
                "image/jpeg", photo);
        assertThat(uploaded).hasStatus(HttpStatus.CREATED);
        long photoId = ((Number) JsonPath.read(body(uploaded), "$.id")).longValue();
        byte[] stored = bytes(f.get(jonas, "/api/v1/portal/documents/" + photoId + "/content"));
        assertThat(new String(stored, StandardCharsets.ISO_8859_1)).doesNotContain(SECRET).doesNotContain("Exif");
        assertThat(ImageIO.read(new ByteArrayInputStream(stored)).getWidth()).isEqualTo(64);
        assertThat(f.upload(jonas, "/api/v1/portal/tickets/" + ticket + "/photos", "notes.txt", "text/plain",
                "no image".getBytes(StandardCharsets.UTF_8))).hasStatus(HttpStatus.BAD_REQUEST);

        // Staff answer: an internal note and a comment for the reporter.
        assertThat(f.post(f.manager, "/api/v1/tickets/" + ticket + "/events",
                "{\"text\": \"Intern: Kosten prüfen\"}")).hasStatusOk();
        assertThat(f.post(f.manager, "/api/v1/tickets/" + ticket + "/events",
                "{\"text\": \"Der Techniker kommt morgen.\", \"visibleToReporter\": true}")).hasStatusOk();
        assertThat(f.post(f.manager, "/api/v1/tickets/" + ticket + "/status",
                "{\"status\": \"IN_PROGRESS\", \"note\": \"Intern: Firma Krüger\", \"version\": 0}"))
                .hasStatusOk();
        assertThat(f.post(jonas, "/api/v1/portal/tickets/" + ticket + "/comments",
                "{\"text\": \"Danke, ich bin ab 8 Uhr da.\"}")).hasStatusOk();

        String details = body(f.get(jonas, "/api/v1/portal/tickets/" + ticket));
        assertThat(details).doesNotContain("Intern");
        assertThat(JsonPath.<List<String>>read(details, "$.events[*].type"))
                .containsExactly("CREATED", "COMMENT", "STATUS", "COMMENT");
        assertThat(JsonPath.<List<String>>read(details, "$.events[*].text"))
                .contains("Der Techniker kommt morgen.", "Danke, ich bin ab 8 Uhr da.");
        assertThat(JsonPath.<String>read(details, "$.events[2].newStatus")).isEqualTo("IN_PROGRESS");
        assertThat(JsonPath.<Integer>read(details, "$.photos.length()")).isEqualTo(1);
        assertThat(JsonPath.<Boolean>read(details, "$.events[3].own")).isTrue();

        String staffEvents = body(f.get(f.manager, "/api/v1/tickets/" + ticket + "/events"));
        assertThat(JsonPath.<List<Boolean>>read(staffEvents, "$[?(@.type == 'COMMENT')].fromPortal"))
                .containsExactly(true, false, false);
        // The status change is announced to the reporter by email, without content.
        assertThat(database.asOwner().fetchExists(OUTGOING_EMAIL, OUTGOING_EMAIL.TENANT_ID.eq(f.tenant),
                OUTGOING_EMAIL.SOURCE.eq("PORTAL"), OUTGOING_EMAIL.SOURCE_ID.eq(ticket))).isTrue();
        // Portal actions are recorded with the portal account as actor.
        long account = f.accountId(jonas);
        assertThat(database.asOwner().fetchExists(AUDIT_ENTRY, AUDIT_ENTRY.TABLE_NAME.eq("ticket"),
                AUDIT_ENTRY.RECORD_ID.eq(ticket), AUDIT_ENTRY.ACTION.eq("INSERT"),
                AUDIT_ENTRY.PORTAL_ACCOUNT_ID.eq(account), AUDIT_ENTRY.USER_ID.isNull())).isTrue();

        assertThat(f.post(f.manager, "/api/v1/tickets/" + ticket + "/status",
                "{\"status\": \"DONE\", \"version\": 1}")).hasStatusOk();
        assertThat(f.post(jonas, "/api/v1/portal/tickets/" + ticket + "/comments", "{\"text\": \"Noch was\"}"))
                .hasStatus(HttpStatus.CONFLICT).bodyJson().extractingPath("$.code").isEqualTo("TICKET_CLOSED");
    }

    @Test
    void limitsForPhotosAndReports() throws IOException {
        long ticket = report(f.flat1, null);
        byte[] photo = jpegWithExif();
        for (int i = 0; i < 5; i++) {
            assertThat(f.upload(jonas, "/api/v1/portal/tickets/" + ticket + "/photos", "p.jpg", "image/jpeg",
                    photo)).hasStatus(HttpStatus.CREATED);
        }
        assertThat(f.upload(jonas, "/api/v1/portal/tickets/" + ticket + "/photos", "p.jpg", "image/jpeg", photo))
                .hasStatus(HttpStatus.CONFLICT).bodyJson().extractingPath("$.code").isEqualTo("PORTAL_LIMIT");
        assertThat(f.get(jonas, "/api/v1/portal/tickets/" + ticket)).bodyJson().extractingPath("$.photosLeft")
                .isEqualTo(false);

        for (int i = 1; i < 10; i++) {
            report(null, f.building);
        }
        assertThat(f.post(jonas, "/api/v1/portal/tickets", """
                {"leaseId": %d, "buildingId": %d, "title": "Noch einer", "urgent": false}
                """.formatted(f.leaseJonas, f.building))).hasStatus(HttpStatus.CONFLICT).bodyJson()
                .extractingPath("$.code").isEqualTo("PORTAL_LIMIT");
        assertThat(database.asOwner().fetchCount(TICKET, TICKET.TENANT_ID.eq(f.tenant), TICKET.SOURCE.eq("PORTAL")))
                .isEqualTo(10);
    }

    @Test
    void placeOfTheReportBelongsToTheLease() {
        assertThat(f.post(jonas, "/api/v1/portal/tickets", """
                {"leaseId": %d, "unitId": %d, "title": "Fremde Wohnung", "urgent": false}
                """.formatted(f.leaseJonas, f.flat3))).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(f.post(jonas, "/api/v1/portal/tickets", """
                {"leaseId": %d, "unitId": %d, "buildingId": %d, "title": "Zwei Orte", "urgent": false}
                """.formatted(f.leaseJonas, f.flat1, f.building))).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(f.post(jonas, "/api/v1/portal/tickets", """
                {"leaseId": %d, "title": "Kein Ort", "urgent": false}
                """.formatted(f.leaseJonas))).hasStatus(HttpStatus.BAD_REQUEST);
    }

    @Test
    void profileChangesChannelsDirectlyAndOtherDataByRequest() {
        String profile = body(f.get(jonas, "/api/v1/portal/profile"));
        assertThat(JsonPath.<String>read(profile, "$.lastName")).isEqualTo("Schulz");
        assertThat(JsonPath.<Boolean>read(profile, "$.notifyDocuments")).isTrue();
        int contactVersion = JsonPath.read(profile, "$.contactVersion");
        int accountVersion = JsonPath.read(profile, "$.accountVersion");

        assertThat(f.put(jonas, "/api/v1/portal/profile", """
                {"email": "neu@example.com", "phoneMobile": "0170 1234567", "notifyDocuments": false,
                 "notifyTickets": true, "contactVersion": %d, "accountVersion": %d}
                """.formatted(contactVersion, accountVersion))).hasStatusOk().bodyJson().satisfies(json -> {
                    json.assertThat().extractingPath("$.email").isEqualTo("neu@example.com");
                    json.assertThat().extractingPath("$.notifyDocuments").isEqualTo(false);
                });
        assertThat(database.asOwner().select(CONTACT.PHONE_MOBILE).from(CONTACT).where(CONTACT.ID.eq(f.jonas))
                .fetchSingle(CONTACT.PHONE_MOBILE)).isEqualTo("+49 170 1234567");
        assertThat(database.asOwner().fetchExists(AUDIT_ENTRY, AUDIT_ENTRY.TABLE_NAME.eq("contact"),
                AUDIT_ENTRY.RECORD_ID.eq(f.jonas), AUDIT_ENTRY.PORTAL_ACCOUNT_ID.eq(f.accountId(jonas)))).isTrue();
        assertThat(f.put(jonas, "/api/v1/portal/profile", """
                {"email": "alt@example.com", "notifyDocuments": false, "notifyTickets": true,
                 "contactVersion": %d, "accountVersion": %d}
                """.formatted(contactVersion, accountVersion + 1))).hasStatus(HttpStatus.CONFLICT);

        database.asOwner().update(PROPERTY).set(PROPERTY.RESPONSIBLE_USER_ID, f.manager.userId())
                .where(PROPERTY.ID.eq(f.propertyId)).execute();
        assertThat(f.post(jonas, "/api/v1/portal/profile/requests",
                "{\"text\": \"Neue Bankverbindung: DE02 1203 0000 0000 2020 51\"}"))
                .hasStatus(HttpStatus.ACCEPTED);
        var task = database.asOwner().selectFrom(TASK)
                .where(TASK.TENANT_ID.eq(f.tenant), TASK.KIND.eq("PORTAL_REQUEST")).fetchSingle();
        assertThat(task.getAssigneeId()).isEqualTo(f.manager.userId());
        assertThat(task.getContactId()).isEqualTo(f.jonas);
        assertThat(task.getLeaseId()).isEqualTo(f.leaseJonas);
        assertThat(task.getSubject()).isEqualTo("Schulz, Jonas");
        // The text is kept in the request the task refers to (requirement 059), not in the task.
        assertThat(task.getPortalRequestId()).isNotNull();
        assertThat(task.getDescription()).isNull();
    }

    private long report(Long unitId, Long buildingId) {
        MvcTestResult created = f.post(jonas, "/api/v1/portal/tickets", """
                {"leaseId": %d, "unitId": %s, "buildingId": %s, "title": "Schaden", "urgent": false}
                """.formatted(f.leaseJonas, unitId, buildingId));
        assertThat(created).hasStatus(HttpStatus.CREATED);
        return ((Number) JsonPath.read(body(created), "$.ticket.id")).longValue();
    }

    /** A JPEG with an EXIF segment carrying a fake location after the JFIF header. */
    private static byte[] jpegWithExif() throws IOException {
        BufferedImage image = new BufferedImage(64, 48, BufferedImage.TYPE_INT_RGB);
        ByteArrayOutputStream plain = new ByteArrayOutputStream();
        ImageIO.write(image, "jpeg", plain);
        byte[] jpeg = plain.toByteArray();
        int app0End = 4 + (((jpeg[4] & 0xFF) << 8) | (jpeg[5] & 0xFF));
        byte[] payload = ("Exif\0\0" + SECRET).getBytes(StandardCharsets.ISO_8859_1);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(jpeg, 0, app0End);
        out.write(0xFF);
        out.write(0xE1);
        out.write((payload.length + 2) >> 8);
        out.write((payload.length + 2) & 0xFF);
        out.write(payload);
        out.write(jpeg, app0End, jpeg.length - app0End);
        return out.toByteArray();
    }
}
