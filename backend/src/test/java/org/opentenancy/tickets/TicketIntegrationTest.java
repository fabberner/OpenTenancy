package org.opentenancy.tickets;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.io.UnsupportedEncodingException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import javax.imageio.ImageIO;

import com.jayway.jsonpath.JsonPath;
import org.opentenancy.IntegrationTest;
import org.opentenancy.TestDatabase.TestUser;
import org.opentenancy.TestDatabase;
import org.opentenancy.TestJwtConfiguration.TestTokens;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** Tickets with history, contractor order, bills, tasks and documents via the REST API (requirement 018). */
@IntegrationTest
class TicketIntegrationTest {

    private static final byte[] JPEG = jpeg();

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private TestDatabase database;

    @Autowired
    private TestTokens tokens;

    /** Business date as the server sees it (Europe/Berlin), also late in the evening in UTC. */
    private final LocalDate today = LocalDate.now(ZoneId.of("Europe/Berlin"));
    private long tenant;
    private TestUser manager;
    private long propertyId;
    private long building;
    private long flat;
    private long vendor;
    private long tenantContact;

    @BeforeEach
    void createProperty() {
        tenant = database.createOrganization("Tickets " + UUID.randomUUID());
        manager = database.createUser(tenant, "MANAGER");
        propertyId = id(post(manager, "/api/v1/properties", """
                {"name": "Lindenhof", "address": {"street": "Lindenstraße", "houseNumber": "12",
                 "zipCode": "10969", "city": "Berlin"}}
                """));
        building = ((Number) JsonPath.read(body(get(manager, "/api/v1/properties/" + propertyId)),
                "$.buildings[0].id")).longValue();
        flat = id(post(manager, "/api/v1/properties/" + propertyId + "/units", """
                {"type": "APARTMENT", "name": "WE 01", "buildingId": %d, "areaSqm": 60}
                """.formatted(building)));
        vendor = id(post(manager, "/api/v1/contacts",
                "{\"kind\": \"COMPANY\", \"companyName\": \"Sanitär Meyer GmbH\"}"));
        tenantContact = id(post(manager, "/api/v1/contacts",
                "{\"kind\": \"PERSON\", \"firstName\": \"Jonas\", \"lastName\": \"Schulz\"}"));
    }

    @Test
    void ticketIsRecordedOrderedAndFinishedWithHistory() {
        long first = id(post(manager, "/api/v1/tickets", ticket("Wasserhahn tropft", "NORMAL", flat)));
        long second = id(post(manager, "/api/v1/tickets", ticket("Heizung kalt", "URGENT", null)));
        assertThat(get(manager, "/api/v1/tickets/" + first)).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.reference").isEqualTo("T-000001");
            json.assertThat().extractingPath("$.status").isEqualTo("NEW");
            json.assertThat().extractingPath("$.unitName").isEqualTo("WE 01");
            json.assertThat().extractingPath("$.buildingName").isEqualTo("Lindenhof");
            json.assertThat().extractingPath("$.reportedByName").isEqualTo("Schulz, Jonas");
        });
        // Open tickets by priority: the urgent one first.
        assertThat(get(manager, "/api/v1/tickets?open=true")).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.items[0].reference").isEqualTo("T-000002");
            json.assertThat().extractingPath("$.totalItems").isEqualTo(2);
        });
        assertThat(get(manager, "/api/v1/tickets?q=000002")).bodyJson().extractingPath("$.items[0].id")
                .isEqualTo((int) second);

        // Order: contractor, cost limit, a new ticket is in progress.
        assertThat(post(manager, "/api/v1/tickets/" + first + "/order", """
                {"vendorContactId": %d, "costLimit": 250.00, "note": "Schlüssel beim Hausmeister", "version": 0}
                """.formatted(vendor))).hasStatusOk().bodyJson().satisfies(json -> {
                    json.assertThat().extractingPath("$.status").isEqualTo("IN_PROGRESS");
                    json.assertThat().extractingPath("$.vendorName").isEqualTo("Sanitär Meyer GmbH");
                    json.assertThat().extractingPath("$.costLimit").isEqualTo(250.0);
                });
        assertThat(post(manager, "/api/v1/tickets/" + first + "/events", "{\"text\": \"Termin am Montag\"}"))
                .hasStatusOk();
        assertThat(status(first, "WAITING", 1)).hasStatusOk();
        assertThat(status(first, "NEW", 2)).hasStatus(HttpStatus.CONFLICT).bodyJson().extractingPath("$.code")
                .isEqualTo("TICKET_STATUS_TRANSITION");
        assertThat(status(first, "DONE", 2)).hasStatusOk().bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.status").isEqualTo("DONE");
            json.assertThat().extractingPath("$.nextStatuses").isEqualTo(List.of("IN_PROGRESS"));
        });
        assertThat(put(manager, "/api/v1/tickets/" + first, ticket("x", "LOW", flat).replace("}", ", \"version\": 3}")))
                .hasStatus(HttpStatus.CONFLICT).bodyJson().extractingPath("$.code").isEqualTo("TICKET_CLOSED");

        List<String> types = JsonPath.read(body(get(manager, "/api/v1/tickets/" + first + "/events")),
                "$[*].type");
        assertThat(types).containsExactly("STATUS", "STATUS", "COMMENT", "STATUS", "ORDERED", "VENDOR", "CREATED");
        assertThat(get(manager, "/api/v1/tickets/" + first + "/events")).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$[0].oldValue").isEqualTo("WAITING");
            json.assertThat().extractingPath("$[0].newValue").isEqualTo("DONE");
            json.assertThat().extractingPath("$[4].text").isEqualTo("Schlüssel beim Hausmeister");
            json.assertThat().extractingPath("$[4].newValue").isEqualTo("250.00");
        });

        // Reopened, it is in progress again.
        assertThat(status(first, "IN_PROGRESS", 3)).hasStatusOk().bodyJson().extractingPath("$.doneAt").isNull();
        assertThat(get(manager, "/api/v1/tickets?propertyId=" + propertyId + "&vendorContactId=" + vendor))
                .bodyJson().extractingPath("$.totalItems").isEqualTo(1);
    }

    @Test
    void assignmentsBillsTasksAndPhotosBelongToTheTicket() {
        long ticket = id(post(manager, "/api/v1/tickets", ticket("Heizung kalt", "HIGH", null)));
        assertThat(put(manager, "/api/v1/tickets/" + ticket, """
                {"propertyId": %d, "buildingId": %d, "title": "Heizung kalt", "priority": "HIGH",
                 "reportedAt": "%s", "assigneeId": %d, "vendorContactId": %d, "version": 0}
                """.formatted(propertyId, building, today, manager.userId(), vendor))).hasStatusOk();
        List<String> types = JsonPath.read(body(get(manager, "/api/v1/tickets/" + ticket + "/events")), "$[*].type");
        assertThat(types).containsExactlyInAnyOrder("VENDOR", "ASSIGNED", "CREATED");

        // The contractor's invoice is a bill of the property linked to the ticket.
        List<Number> costTypes = JsonPath.read(body(get(manager, "/api/v1/cost-types")), "$[*].id");
        String bill = """
                {"propertyId": %d, "vendorContactId": %d, "costTypeId": %d, "invoiceNumber": "R-77",
                 "invoiceDate": "%s", "grossAmount": 238.00, "apportionableAmount": 0.00, "ticketId": %d}
                """;
        long billId = id(post(manager, "/api/v1/bills",
                bill.formatted(propertyId, vendor, costTypes.getFirst().longValue(), today, ticket)));
        assertThat(get(manager, "/api/v1/bills/" + billId)).bodyJson().extractingPath("$.ticketReference")
                .isEqualTo("T-000001");
        assertThat(get(manager, "/api/v1/tickets/" + ticket)).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.billCount").isEqualTo(1);
            json.assertThat().extractingPath("$.billTotal").isEqualTo(238.0);
        });
        assertThat(get(manager, "/api/v1/tickets/" + ticket + "/events")).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$[0].type").isEqualTo("BILL_LINKED");
            json.assertThat().extractingPath("$[0].newValue").isEqualTo("R-77 · 238.00");
        });
        assertThat(get(manager, "/api/v1/bills?ticketId=" + ticket)).bodyJson().extractingPath("$.totalItems")
                .isEqualTo(1);
        // Tickets of other properties cannot be linked.
        long other = id(post(manager, "/api/v1/properties", """
                {"name": "Gartenstraße", "address": {"street": "Gartenstraße", "houseNumber": "1",
                 "zipCode": "10969", "city": "Berlin"}}
                """));
        assertThat(post(manager, "/api/v1/bills", bill.formatted(other, vendor, costTypes.getFirst().longValue(),
                today, ticket))).hasStatus(HttpStatus.BAD_REQUEST);

        // A follow-up task appears on the ticket and the property.
        long task = id(post(manager, "/api/v1/tasks", """
                {"type": "CALL", "title": "Handwerker nachfassen", "dueDate": "%s", "ticketId": %d}
                """.formatted(today, ticket)));
        assertThat(get(manager, "/api/v1/tasks?ticketId=" + ticket)).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.items[0].id").isEqualTo((int) task);
            json.assertThat().extractingPath("$.items[0].ticketReference").isEqualTo("T-000001");
            json.assertThat().extractingPath("$.items[0].propertyId").isEqualTo((int) propertyId);
        });

        // Photos are documents of the ticket.
        assertThat(mvc.post().uri("/api/v1/tickets/" + ticket + "/documents")
                .header(HttpHeaders.AUTHORIZATION, bearer(manager))
                .multipart().file(new MockMultipartFile("file", "heizung.jpg", "image/jpeg", JPEG))
                .param("category", "PICTURE")).hasStatus(HttpStatus.CREATED);
        assertThat(get(manager, "/api/v1/tickets/" + ticket + "/documents")).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.totalItems").isEqualTo(1);
            json.assertThat().extractingPath("$.items[0].ticketId").isEqualTo((int) ticket);
        });
    }

    @Test
    void theBoardShowsTicketsDoneInTheLastThirtyDays() {
        long done = id(post(manager, "/api/v1/tickets", ticket("Licht im Flur", "NORMAL", null)));
        long open = id(post(manager, "/api/v1/tickets", ticket("Klingel defekt", "NORMAL", null)));
        assertThat(status(done, "DONE", 0)).hasStatusOk();

        assertThat(get(manager, "/api/v1/tickets?status=DONE&doneWithinDays=30")).bodyJson()
                .extractingPath("$.items[*].id").asArray().containsExactly((int) done);
        assertThat(get(manager, "/api/v1/tickets?status=NEW")).bodyJson()
                .extractingPath("$.items[*].id").asArray().containsExactly((int) open);
    }

    @Test
    void placeComponentsAndRoles() {
        long component = id(post(manager, "/api/v1/properties/" + propertyId + "/components", """
                {"buildingId": %d, "type": "HEATING_SYSTEM", "name": "Kessel"}
                """.formatted(building)));
        // The component sets the place; it fits units of its building too.
        long ticket = id(post(manager, "/api/v1/tickets", """
                {"propertyId": %d, "componentId": %d, "title": "Kessel Störung", "priority": "URGENT",
                 "reportedAt": "%s"}
                """.formatted(propertyId, component, today)));
        assertThat(get(manager, "/api/v1/tickets/" + ticket)).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.buildingId").isEqualTo((int) building);
            json.assertThat().extractingPath("$.componentName").isEqualTo("Kessel");
        });
        assertThat(post(manager, "/api/v1/tickets", """
                {"propertyId": %d, "unitId": %d, "componentId": %d, "title": "x", "priority": "LOW",
                 "reportedAt": "%s"}
                """.formatted(propertyId, flat, component, today))).hasStatus(HttpStatus.CREATED);
        assertThat(post(manager, "/api/v1/tickets", """
                {"propertyId": %d, "buildingId": %d, "unitId": %d, "title": "x", "priority": "LOW",
                 "reportedAt": "%s"}
                """.formatted(propertyId, building, flat, today))).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(post(manager, "/api/v1/tickets", """
                {"propertyId": %d, "title": "x", "priority": "LOW", "reportedAt": "%s"}
                """.formatted(propertyId, today.plusDays(1)))).hasStatus(HttpStatus.BAD_REQUEST);

        TestUser accountant = database.createUser(tenant, "ACCOUNTANT");
        TestUser reader = database.createUser(tenant, "READONLY");
        TestUser stranger = database.createUser(database.createOrganization("Other " + UUID.randomUUID()), "ADMIN");
        assertThat(get(reader, "/api/v1/tickets/" + ticket)).hasStatusOk();
        assertThat(get(accountant, "/api/v1/tickets/" + ticket + "/events")).hasStatusOk();
        assertThat(post(accountant, "/api/v1/tickets/" + ticket + "/events", "{\"text\": \"x\"}"))
                .hasStatus(HttpStatus.FORBIDDEN);
        assertThat(post(reader, "/api/v1/tickets", ticket("x", "LOW", null))).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(get(stranger, "/api/v1/tickets/" + ticket)).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(get(stranger, "/api/v1/tickets")).bodyJson().extractingPath("$.totalItems").isEqualTo(0);

        // Numbers count per organization.
        long foreign = id(post(stranger, "/api/v1/properties", """
                {"name": "Fremd", "address": {"street": "A", "houseNumber": "1", "zipCode": "10969", "city": "Berlin"}}
                """));
        assertThat(post(stranger, "/api/v1/tickets", """
                {"propertyId": %d, "title": "x", "priority": "LOW", "reportedAt": "%s"}
                """.formatted(foreign, today))).hasStatus(HttpStatus.CREATED).bodyJson().extractingPath("$.reference")
                .isEqualTo("T-000001");

        // Archived properties are read-only.
        int version = JsonPath.read(body(get(manager, "/api/v1/properties/" + propertyId)), "$.version");
        assertThat(post(manager, "/api/v1/properties/" + propertyId + "/archive", "{\"version\": %d}"
                .formatted(version))).hasStatusOk();
        assertThat(post(manager, "/api/v1/tickets/" + ticket + "/events", "{\"text\": \"x\"}"))
                .hasStatus(HttpStatus.CONFLICT);
    }

    @Test
    void listFiltersByAssigneeAndUnassigned() {
        TestUser clerk = database.createUser(tenant, "CLERK");
        long mine = id(post(manager, "/api/v1/tickets", ticket("Heizung kalt", "HIGH", null)));
        long theirs = id(post(manager, "/api/v1/tickets", ticket("Fenster klemmt", "NORMAL", null)));
        long nobodys = id(post(manager, "/api/v1/tickets", ticket("Licht im Flur", "LOW", null)));
        assign(mine, manager.userId());
        assign(theirs, clerk.userId());
        assertThat(status(mine, "WAITING", 1)).hasStatusOk();

        assertThat(ids("/api/v1/tickets?assigneeId=" + manager.userId())).containsExactly((int) mine);
        assertThat(ids("/api/v1/tickets?assigneeId=" + clerk.userId())).containsExactly((int) theirs);
        assertThat(ids("/api/v1/tickets?unassigned=true")).containsExactly((int) nobodys);
        assertThat(ids("/api/v1/tickets?unassigned=false")).hasSize(3);
        // Combined with the status: the manager's ticket waits, the clerk's is new.
        assertThat(ids("/api/v1/tickets?assigneeId=" + manager.userId() + "&status=WAITING"))
                .containsExactly((int) mine);
        assertThat(ids("/api/v1/tickets?assigneeId=" + clerk.userId() + "&status=WAITING")).isEmpty();
    }

    private void assign(long ticket, long userId) {
        assertThat(put(manager, "/api/v1/tickets/" + ticket, """
                {"propertyId": %d, "title": "Ticket", "priority": "NORMAL", "reportedAt": "%s", "assigneeId": %d,
                 "version": 0}
                """.formatted(propertyId, today, userId))).hasStatusOk();
    }

    private List<Integer> ids(String uri) {
        return JsonPath.read(body(get(manager, uri)), "$.items[*].id");
    }

    private String ticket(String title, String priority, Long unitId) {
        return """
                {"propertyId": %d, "unitId": %s, "title": "%s", "priority": "%s", "reportedAt": "%s",
                 "reportedByContactId": %d, "description": "Gemeldet am Telefon"}
                """.formatted(propertyId, unitId, title, priority, today, tenantContact);
    }

    private MvcTestResult status(long ticket, String status, int version) {
        return post(manager, "/api/v1/tickets/" + ticket + "/status",
                "{\"status\": \"%s\", \"version\": %d}".formatted(status, version));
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
