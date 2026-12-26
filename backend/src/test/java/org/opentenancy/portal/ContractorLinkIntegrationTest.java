package org.opentenancy.portal;

import static org.opentenancy.jooq.Tables.APPOINTMENT;
import static org.opentenancy.jooq.Tables.OUTGOING_EMAIL;
import static org.opentenancy.jooq.Tables.TASK;
import static org.opentenancy.portal.PortalFixture.body;
import static org.opentenancy.portal.PortalFixture.id;
import static org.assertj.core.api.Assertions.assertThat;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

import javax.imageio.ImageIO;

import com.jayway.jsonpath.JsonPath;
import org.opentenancy.IntegrationTest;
import org.opentenancy.TestDatabase;
import org.opentenancy.TestJwtConfiguration.TestTokens;
import org.opentenancy.shared.time.BusinessDays;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * The contractor link (requirement 184, decisions 527–530, ADR-058): the order page without login, tenant contact only
 * with consent or release, accept, dates, messages, done with photos, invoice, the tenant's objection, decline and
 * cancellation.
 */
@IntegrationTest
class ContractorLinkIntegrationTest {

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private TestDatabase database;

    @Autowired
    private TestTokens tokens;

    private PortalFixture a;
    private long contractor;

    @BeforeEach
    void setUp() {
        a = new PortalFixture(mvc, database, tokens);
        contractor = id(a.post(a.manager, "/api/v1/contacts", """
                {"kind": "COMPANY", "companyName": "Sanitär Krüger GmbH", "email": "auftrag@krueger.example",
                 "serviceProvider": true}
                """));
    }

    /** Orders the contractor and sends the link; returns the token. */
    private String order(long ticket) {
        int version = JsonPath.read(body(a.get(a.manager, "/api/v1/tickets/" + ticket)), "$.version");
        assertThat(a.post(a.manager, "/api/v1/tickets/" + ticket + "/order", """
                {"vendorContactId": %d, "costLimit": 500.00, "note": "Schlüssel beim Hausmeister", "version": %d}
                """.formatted(contractor, version))).hasStatusOk();
        MvcTestResult sent = a.post(a.manager, "/api/v1/tickets/" + ticket + "/contractor-link", "{}");
        assertThat(sent).hasStatusOk().bodyJson().extractingPath("$.emailSent").isEqualTo(true);
        String link = JsonPath.read(body(sent), "$.link");
        return link.substring(link.lastIndexOf('/') + 1);
    }

    private MvcTestResult open(String uri) {
        return mvc.get().uri(uri).exchange();
    }

    private MvcTestResult publicPost(String uri, String json) {
        return mvc.post().uri(uri).contentType(MediaType.APPLICATION_JSON).content(json).exchange();
    }

    @Test
    void theContractorWorksThroughTheLinkAndTheTenantObjects() throws IOException {
        String jonas = a.portalLogin(a.jonas);
        MvcTestResult reported = a.post(jonas, "/api/v1/portal/tickets", """
                {"leaseId": %d, "unitId": %d, "title": "Wasserhahn tropft", "urgent": false, "contactConsent": true}
                """.formatted(a.leaseJonas, a.flat1));
        assertThat(reported).hasStatus(HttpStatus.CREATED);
        long ticket = ((Number) JsonPath.read(body(reported), "$.ticket.id")).longValue();
        String token = order(ticket);
        String page = "/api/v1/public/orders/" + token;
        assertThat(database.asOwner().fetchCount(OUTGOING_EMAIL, OUTGOING_EMAIL.TENANT_ID.eq(a.tenant),
                OUTGOING_EMAIL.SOURCE.eq("CONTRACTOR"))).isEqualTo(1);

        // The tenant agreed in the damage report: name shown to the contractor.
        assertThat(open(page)).hasStatusOk().bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.title").isEqualTo("Wasserhahn tropft");
            json.assertThat().extractingPath("$.address").isEqualTo("Lindenstraße 12, 10969 Berlin");
            json.assertThat().extractingPath("$.unitName").isEqualTo("WE 01");
            json.assertThat().extractingPath("$.note").isEqualTo("Schlüssel beim Hausmeister");
            json.assertThat().extractingPath("$.costLimit").isEqualTo(500.0);
            json.assertThat().extractingPath("$.tenantName").isEqualTo("Schulz, Jonas");
            json.assertThat().extractingPath("$.actionsAllowed").isEqualTo(true);
            json.assertThat().extractingPath("$.status").isEqualTo("SENT");
        });

        assertThat(publicPost(page + "/accept", "{}")).hasStatus(HttpStatus.NO_CONTENT);
        Instant start = Instant.now().plus(3, ChronoUnit.DAYS).truncatedTo(ChronoUnit.HOURS);
        assertThat(publicPost(page + "/slots", """
                {"slots": [{"startsAt": "%s", "endsAt": "%s"}, {"startsAt": "%s", "endsAt": "%s"}]}
                """.formatted(start, start.plus(2, ChronoUnit.HOURS), start.plus(1, ChronoUnit.DAYS),
                start.plus(26, ChronoUnit.HOURS)))).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(publicPost(page + "/slots", """
                {"slots": [{"startsAt": "2020-01-01T08:00:00Z", "endsAt": "2020-01-01T10:00:00Z"}]}
                """)).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(publicPost(page + "/messages", "{\"text\": \"Ersatzteil ist bestellt.\"}"))
                .hasStatus(HttpStatus.NO_CONTENT);
        assertThat(body(a.get(a.manager, "/api/v1/notifications"))).contains("CONTRACTOR_UPDATE");

        // Staff confirm the first date: an appointment of the ticket with contractor and reporter.
        String staffView = body(a.get(a.manager, "/api/v1/tickets/" + ticket + "/contractor-order"));
        long orderId = ((Number) JsonPath.read(staffView, "$.id")).longValue();
        long slot = ((Number) JsonPath.read(staffView, "$.slots[0].id")).longValue();
        assertThat((String) JsonPath.read(staffView, "$.status")).isEqualTo("ACCEPTED");
        assertThat((String) JsonPath.read(staffView, "$.messages[0].text")).isEqualTo("Ersatzteil ist bestellt.");
        assertThat(a.post(a.manager, "/api/v1/contractor-orders/" + orderId + "/slots/" + slot + "/confirm", "{}"))
                .hasStatusOk().bodyJson().extractingPath("$.slots[0].confirmed").isEqualTo(true);
        assertThat(database.asOwner().fetchCount(APPOINTMENT, APPOINTMENT.TENANT_ID.eq(a.tenant),
                APPOINTMENT.TICKET_ID.eq(ticket))).isEqualTo(1);
        assertThat(a.post(a.manager, "/api/v1/tickets/" + ticket + "/contractor-order/messages",
                "{\"text\": \"Bitte vorher klingeln.\"}")).hasStatusOk();
        assertThat(open(page)).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.messages[1].text").isEqualTo("Bitte vorher klingeln.");
            json.assertThat().extractingPath("$.messages[1].fromContractor").isEqualTo(false);
            json.assertThat().extractingPath("$.slots[0].confirmed").isEqualTo(true);
        });

        // Done with a photo: the ticket waits, the tenant sees it and objects.
        MvcTestResult done = mvc.post().uri(page + "/done").multipart()
                .file(new MockMultipartFile("photos", "fertig.png", "image/png", png()))
                .file(new MockMultipartFile("note", "", "text/plain", "Dichtung getauscht.".getBytes()))
                .exchange();
        assertThat(done).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(a.get(a.manager, "/api/v1/tickets/" + ticket)).bodyJson().extractingPath("$.status")
                .isEqualTo("WAITING");
        assertThat(open(page)).bodyJson().extractingPath("$.photoIds").asArray().hasSize(1);
        String portalTicket = body(a.get(jonas, "/api/v1/portal/tickets/" + ticket));
        assertThat(portalTicket).contains("CONTRACTOR_DONE").contains("CONTRACTOR_DATE");
        assertThat(a.post(jonas, "/api/v1/portal/tickets/" + ticket + "/not-done",
                "{\"text\": \"Tropft immer noch.\"}")).hasStatusOk();
        assertThat(a.get(a.manager, "/api/v1/tickets/" + ticket)).bodyJson().extractingPath("$.status")
                .isEqualTo("IN_PROGRESS");
        assertThat(a.post(jonas, "/api/v1/portal/tickets/" + ticket + "/not-done", "{\"text\": \"x\"}"))
                .hasStatus(HttpStatus.CONFLICT);

        // The invoice: a document of the ticket, a task, and an e-invoice proposes its ticket.
        MvcTestResult invoice = mvc.post().uri(page + "/invoice").multipart()
                .file(new MockMultipartFile("file", "rechnung.xml", "application/xml",
                        resource("/einvoice/demo-hausmeister.xml"))).exchange();
        assertThat(invoice).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(database.asOwner().fetchCount(TASK, TASK.TENANT_ID.eq(a.tenant), TASK.TICKET_ID.eq(ticket)))
                .isEqualTo(1);
        java.util.List<Number> bills = JsonPath.read(body(a.get(a.manager, "/api/v1/tickets/" + ticket
                + "/documents")), "$.items[?(@.category == 'BILL')].id");
        long document = bills.getFirst().longValue();
        TestDatabase.TestUser accountant = database.createUser(a.tenant, "ACCOUNTANT");
        assertThat(a.get(accountant, "/api/v1/documents/" + document + "/e-invoice")).hasStatusOk().bodyJson()
                .extractingPath("$.ticketId").isEqualTo((int) ticket);

        // Closed tickets end the actions; the link stays readable.
        int version = JsonPath.read(body(a.get(a.manager, "/api/v1/tickets/" + ticket)), "$.version");
        assertThat(a.post(a.manager, "/api/v1/tickets/" + ticket + "/status",
                "{\"status\": \"DONE\", \"version\": " + version + "}")).hasStatusOk();
        assertThat(open(page)).hasStatusOk().bodyJson().extractingPath("$.actionsAllowed").isEqualTo(false);
        assertThat(publicPost(page + "/messages", "{\"text\": \"Noch da?\"}")).hasStatus(HttpStatus.CONFLICT);
    }

    @Test
    void contactOnlyWithReleaseDeclineAndCancellation() {
        long ticket = id(a.post(a.manager, "/api/v1/tickets", """
                {"propertyId": %d, "unitId": %d, "title": "Heizung kalt", "priority": "NORMAL",
                 "reportedByContactId": %d, "reportedAt": "%s"}
                """.formatted(a.propertyId, a.flat2, a.mia, BusinessDays.today())));
        String token = order(ticket);
        String page = "/api/v1/public/orders/" + token;
        assertThat(open(page)).bodyJson().extractingPath("$.tenantName").isNull();
        assertThat(a.put(a.manager, "/api/v1/tickets/" + ticket + "/contact-release", "{\"release\": true}"))
                .hasStatus(HttpStatus.NO_CONTENT);
        assertThat(open(page)).bodyJson().extractingPath("$.tenantName").isEqualTo("Wagner, Mia");

        // Renewing replaces the link.
        String renewed = order(ticket);
        assertThat(open(page)).hasStatus(HttpStatus.NOT_FOUND);
        page = "/api/v1/public/orders/" + renewed;

        assertThat(publicPost(page + "/decline", "{\"reason\": \"\"}")).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(publicPost(page + "/decline", "{\"reason\": \"Keine Kapazität\"}"))
                .hasStatus(HttpStatus.NO_CONTENT);
        assertThat(a.get(a.manager, "/api/v1/tickets/" + ticket)).bodyJson().extractingPath("$.vendorContactId")
                .isNull();
        assertThat(open(page)).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.status").isEqualTo("DECLINED");
            json.assertThat().extractingPath("$.actionsAllowed").isEqualTo(false);
        });
        assertThat(publicPost(page + "/accept", "{}")).hasStatus(HttpStatus.CONFLICT);

        int version = JsonPath.read(body(a.get(a.manager, "/api/v1/tickets/" + ticket)), "$.version");
        assertThat(a.post(a.manager, "/api/v1/tickets/" + ticket + "/status",
                "{\"status\": \"CANCELLED\", \"version\": " + version + "}")).hasStatusOk();
        assertThat(open(page)).hasStatusOk().bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.active").isEqualTo(false);
            json.assertThat().extractingPath("$.title").isNull();
            json.assertThat().extractingPath("$.tenantName").isNull();
        });
        assertThat(open("/api/v1/public/orders/" + "x".repeat(43))).hasStatus(HttpStatus.NOT_FOUND);
        // Clerks see the order, readers may not send links.
        TestDatabase.TestUser reader = database.createUser(a.tenant, "READONLY");
        assertThat(a.post(reader, "/api/v1/tickets/" + ticket + "/contractor-link", "{}"))
                .hasStatus(HttpStatus.FORBIDDEN);
    }

    private static byte[] png() throws IOException {
        BufferedImage image = new BufferedImage(8, 8, BufferedImage.TYPE_INT_RGB);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(image, "png", out);
        return out.toByteArray();
    }

    private static byte[] resource(String path) throws IOException {
        try (InputStream in = ContractorLinkIntegrationTest.class.getResourceAsStream(path)) {
            return in.readAllBytes();
        }
    }
}
