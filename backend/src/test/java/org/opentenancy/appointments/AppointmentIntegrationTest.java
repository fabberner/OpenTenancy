package org.opentenancy.appointments;

import static org.opentenancy.jooq.Tables.NOTIFICATION;
import static org.opentenancy.jooq.Tables.OUTGOING_EMAIL;
import static org.assertj.core.api.Assertions.assertThat;

import java.io.UnsupportedEncodingException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import org.opentenancy.IntegrationTest;
import org.opentenancy.TestDatabase;
import org.opentenancy.TestDatabase.TestUser;
import org.opentenancy.TestJwtConfiguration.TestTokens;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** Appointments, invitations and the personal calendar feed (requirement 177, decisions 482–487, ADR-052). */
@IntegrationTest
class AppointmentIntegrationTest {

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private TestDatabase database;

    @Autowired
    private TestTokens tokens;

    private long tenant;
    private TestUser manager;
    private TestUser clerk;
    private TestUser reader;
    private long propertyId;
    private long contractor;
    private long tenantContact;
    private final Instant start = Instant.now().plus(2, ChronoUnit.DAYS).truncatedTo(ChronoUnit.HOURS);

    @BeforeEach
    void createProperty() {
        tenant = database.createOrganization("Appointments " + UUID.randomUUID());
        manager = database.createUser(tenant, "MANAGER");
        clerk = database.createUser(tenant, "CLERK");
        reader = database.createUser(tenant, "READONLY");
        propertyId = id(post(manager, "/api/v1/properties", """
                {"name": "Lindenhof", "address": {"street": "Lindenstraße", "houseNumber": "12",
                 "zipCode": "10969", "city": "Berlin"}}
                """));
        contractor = id(post(manager, "/api/v1/contacts", """
                {"kind": "COMPANY", "companyName": "Rohr Frei GmbH", "email": "service@example.com"}
                """));
        tenantContact = id(post(manager, "/api/v1/contacts",
                "{\"kind\": \"PERSON\", \"firstName\": \"Mia\", \"lastName\": \"Wagner\"}"));
    }

    private String appointment(String title, Instant from) {
        return """
                {"title": "%s", "startsAt": "%s", "endsAt": "%s", "place": "Lindenstraße 12",
                 "propertyId": %d, "userIds": [%d], "contactIds": [%d, %d]}
                """.formatted(title, from, from.plus(1, ChronoUnit.HOURS), propertyId, clerk.userId(), contractor,
                tenantContact);
    }

    @Test
    void invitationsWithCalendarFileAndAnUpdateWhenTheTimeChanges() {
        String created = body(post(manager, "/api/v1/appointments", appointment("Besichtigung Heizung", start)));
        assertThat(JsonPath.<List<String>>read(created, "$.notInvited")).containsExactly("Wagner, Mia");
        long id = ((Number) JsonPath.read(created, "$.appointment.id")).longValue();
        assertThat(emails()).isEqualTo(1);
        // The clerk taking part is notified.
        assertThat(database.asOwner().fetchCount(NOTIFICATION, NOTIFICATION.TENANT_ID.eq(tenant),
                NOTIFICATION.KIND.eq("APPOINTMENT"), NOTIFICATION.USER_ID.eq(clerk.userId()))).isEqualTo(1);

        int version = JsonPath.read(created, "$.appointment.version");
        assertThat(put(manager, "/api/v1/appointments/" + id, appointment("Besichtigung Heizung",
                start.plus(1, ChronoUnit.HOURS)).replace("}", ", \"invite\": false, \"version\": %d}"
                        .formatted(version)))).hasStatusOk();
        assertThat(emails()).isEqualTo(2);

        version = JsonPath.read(body(get(manager, "/api/v1/appointments/" + id)), "$.version");
        assertThat(post(manager, "/api/v1/appointments/" + id + "/cancellation", "{\"version\": %d}"
                .formatted(version))).hasStatusOk().bodyJson().extractingPath("$.status").isEqualTo("CANCELLED");
        assertThat(emails()).isEqualTo(3);
    }

    @Test
    void theCalendarShowsAppointmentsAndTheFeedHasNoNamesOfContacts() {
        post(manager, "/api/v1/appointments", appointment("Übergabe WE 01", start));
        LocalDate day = start.atZone(IcsWriter.BERLIN).toLocalDate();
        assertThat(get(reader, "/api/v1/calendar?from=" + day + "&to=" + day.plusDays(1))).bodyJson()
                .extractingPath("$.appointments[0].title").isEqualTo("Übergabe WE 01");

        String url = JsonPath.read(body(post(clerk, "/api/v1/calendar/feed", "{}")), "$.url");
        String path = url.substring(url.indexOf("/api/v1/calendar/feed/"));
        MvcTestResult feed = mvc.get().uri(path).exchange();
        assertThat(feed).hasStatusOk();
        String ics = body(feed).replace("\r\n ", "");
        assertThat(ics).contains("BEGIN:VCALENDAR").contains("SUMMARY:Übergabe WE 01").doesNotContain("Wagner")
                .doesNotContain("Rohr Frei");

        // Renewing stops the old address.
        post(clerk, "/api/v1/calendar/feed", "{}");
        assertThat(mvc.get().uri(path).exchange()).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(mvc.get().uri("/api/v1/calendar/feed/unknown-token-1234567890.ics").exchange())
                .hasStatus(HttpStatus.NOT_FOUND);
        assertThat(mvc.get().uri("/api/v1/calendar/feed/" + "x".repeat(4000) + ".ics").exchange())
                .hasStatus(HttpStatus.NOT_FOUND);
    }

    @Test
    void readersSeeButDoNotPlan() {
        assertThat(post(reader, "/api/v1/appointments", appointment("x", start))).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(post(manager, "/api/v1/appointments", appointment("x", start)
                .replace("\"endsAt\": \"" + start.plus(1, ChronoUnit.HOURS), "\"endsAt\": \"" + start.minusSeconds(60))))
                .hasStatus(HttpStatus.BAD_REQUEST);
    }

    private long unit(String name) {
        long building = ((Number) JsonPath.read(body(get(manager, "/api/v1/properties/" + propertyId)),
                "$.buildings[0].id")).longValue();
        return id(post(manager, "/api/v1/properties/" + propertyId + "/units", """
                {"type": "APARTMENT", "name": "%s", "buildingId": %d, "areaSqm": 60}
                """.formatted(name, building)));
    }

    private long appointmentOfUnit(long unit, Instant from, boolean invite) {
        return ((Number) JsonPath.read(body(post(manager, "/api/v1/appointments", """
                {"title": "Ablesung", "startsAt": "%s", "endsAt": "%s", "propertyId": %d, "unitId": %d,
                 "userIds": [%d], "contactIds": [%d], "invite": %s}
                """.formatted(from, from.plus(1, ChronoUnit.HOURS), propertyId, unit, clerk.userId(), contractor,
                invite))), "$.appointment.id")).longValue();
    }

    @Test
    void deletingAUnitCancelsItsUpcomingAppointmentsAndKeepsThePastOnes() {
        long unit = unit("WE 01");
        long other = unit("WE 02");
        long upcoming = appointmentOfUnit(unit, start, true);
        long past = appointmentOfUnit(unit, start.minus(10, ChronoUnit.DAYS), false);
        long cancelled = appointmentOfUnit(unit, start.plus(1, ChronoUnit.DAYS), false);
        assertThat(post(manager, "/api/v1/appointments/" + cancelled + "/cancellation", "{\"version\": 0}"))
                .hasStatusOk();
        appointmentOfUnit(other, start, false);

        // Only the planned future appointment of the unit is named, for every member of staff.
        assertThat(get(reader, "/api/v1/appointments/upcoming?unitId=" + unit)).hasStatusOk().bodyJson()
                .extractingPath("$[*].id").asArray().containsExactly((int) upcoming);
        assertThat(get(manager, "/api/v1/appointments/upcoming?unitId=" + unit + "&propertyId=" + propertyId))
                .hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(get(manager, "/api/v1/appointments/upcoming")).hasStatus(HttpStatus.BAD_REQUEST);
        // Another organization sees nothing.
        TestUser stranger = database.createUser(database.createOrganization("Other " + UUID.randomUUID()),
                "MANAGER");
        assertThat(get(stranger, "/api/v1/appointments/upcoming?unitId=" + unit)).hasStatusOk().bodyJson()
                .extractingPath("$").asArray().isEmpty();

        int before = emails();
        assertThat(mvc.delete().uri("/api/v1/properties/" + propertyId + "/units/" + unit + "?version=0")
                .header(HttpHeaders.AUTHORIZATION, bearer(manager)).exchange()).hasStatus(HttpStatus.NO_CONTENT);

        String afterUpcoming = body(get(manager, "/api/v1/appointments/" + upcoming));
        assertThat(JsonPath.<String>read(afterUpcoming, "$.status")).isEqualTo("CANCELLED");
        assertThat(JsonPath.<Object>read(afterUpcoming, "$.unitId")).isNull();
        // The invited contractor gets the cancellation with its calendar file; nobody else is written to.
        assertThat(emails()).isEqualTo(before + 1);
        String afterPast = body(get(manager, "/api/v1/appointments/" + past));
        assertThat(JsonPath.<String>read(afterPast, "$.status")).isEqualTo("PLANNED");
        assertThat(JsonPath.<Object>read(afterPast, "$.unitId")).isNull();
        assertThat(JsonPath.<Integer>read(afterPast, "$.propertyId")).isEqualTo((int) propertyId);
    }

    @Test
    void deletingAHandoverDraftWithdrawsItsOpenOffer() {
        long unit = unit("WE 03");
        long lease = id(post(manager, "/api/v1/leases", """
                {"propertyId": %d, "unitIds": [%d], "usage": "RESIDENTIAL", "startDate": "2025-01-01",
                 "rentType": "STANDARD", "parties": [{"contactId": %d, "role": "TENANT"}],
                 "rentComponents": [{"type": "BASE_RENT", "amount": 500.00}], "activate": true}
                """.formatted(propertyId, unit, tenantContact)));
        long protocol = id(post(manager, "/api/v1/leases/" + lease + "/handover-protocols",
                "{\"kind\": \"MOVE_IN\"}"));
        assertThat(post(manager, "/api/v1/appointment-offers", """
                {"leaseId": %d, "title": "Übergabe", "handoverProtocolId": %d,
                 "slots": [{"startsAt": "%s", "endsAt": "%s"}]}
                """.formatted(lease, protocol, start, start.plus(1, ChronoUnit.HOURS))))
                .hasStatus(HttpStatus.CREATED);
        long planned = ((Number) JsonPath.read(body(post(manager, "/api/v1/appointments", """
                {"title": "Übergabe", "startsAt": "%s", "endsAt": "%s", "leaseId": %d, "handoverProtocolId": %d,
                 "userIds": [%d]}
                """.formatted(start, start.plus(1, ChronoUnit.HOURS), lease, protocol, clerk.userId()))),
                "$.appointment.id")).longValue();
        assertThat(get(manager, "/api/v1/appointments/upcoming?handoverProtocolId=" + protocol)).bodyJson()
                .extractingPath("$[*].id").asArray().containsExactly((int) planned);

        assertThat(mvc.delete().uri("/api/v1/handover-protocols/" + protocol + "?version=0")
                .header(HttpHeaders.AUTHORIZATION, bearer(manager)).exchange()).hasStatus(HttpStatus.NO_CONTENT);

        assertThat(get(manager, "/api/v1/leases/" + lease + "/appointment-offers")).bodyJson()
                .extractingPath("$[*].status").asArray().containsExactly("WITHDRAWN");
        assertThat(get(manager, "/api/v1/appointments/" + planned)).bodyJson().extractingPath("$.status")
                .isEqualTo("CANCELLED");
        // The clerk taking part learns of it.
        assertThat(database.asOwner().fetchCount(NOTIFICATION, NOTIFICATION.TENANT_ID.eq(tenant),
                NOTIFICATION.KIND.eq("APPOINTMENT"), NOTIFICATION.USER_ID.eq(clerk.userId()))).isEqualTo(2);
    }

    private int emails() {
        return database.asOwner().fetchCount(OUTGOING_EMAIL, OUTGOING_EMAIL.TENANT_ID.eq(tenant),
                OUTGOING_EMAIL.SOURCE.eq("APPOINTMENT"), OUTGOING_EMAIL.CALENDAR.isNotNull());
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
}
