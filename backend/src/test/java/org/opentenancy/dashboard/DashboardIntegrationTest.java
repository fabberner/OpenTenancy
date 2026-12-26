package org.opentenancy.dashboard;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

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
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** Key figures of the dashboard via the REST API (requirement 021). */
@IntegrationTest
class DashboardIntegrationTest {

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private TestDatabase database;

    @Autowired
    private TestTokens tokens;

    private final LocalDate today = BusinessDays.today();
    private long tenant;
    private TestUser manager;
    private long propertyId;
    private long building;
    private long contact;

    @BeforeEach
    void createProperty() {
        tenant = database.createOrganization("Dashboard " + UUID.randomUUID());
        manager = database.createUser(tenant, "MANAGER");
        propertyId = property("Lindenhof");
        building = ((Number) JsonPath.read(body(get("/api/v1/properties/" + propertyId)), "$.buildings[0].id"))
                .longValue();
        contact = id(post("/api/v1/contacts", "{\"kind\": \"PERSON\", \"firstName\": \"Mia\", \"lastName\": \"Schulz\"}"));
    }

    @Test
    void vacancyCountsApartmentsAndCommercialUnitsWithoutALeaseToday() {
        // WE 01 let; WE 02 let until last month (lost rent 500.00); WE 03 let from next month; WE 04 only a draft;
        // shop let; parking space empty (counted separately).
        lease(unit("APARTMENT", "WE 01", 60), today.minusYears(1), null, "700.00", true);
        lease(unit("APARTMENT", "WE 02", 40), today.minusYears(2), today.minusMonths(1), "500.00", true);
        lease(unit("APARTMENT", "WE 03", 50), today.plusMonths(1), null, "650.00", true);
        lease(unit("APARTMENT", "WE 04", 30), today.minusMonths(2), null, "300.00", false);
        lease(unit("COMMERCIAL", "Laden", 100), today.minusYears(1), null, "1500.00", true);
        unit("PARKING_SPACE", "TG 01", 0);

        assertThat(get("/api/v1/dashboard")).hasStatusOk().bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.vacancy.residentialUnits").isEqualTo(4);
            json.assertThat().extractingPath("$.vacancy.residentialVacant").isEqualTo(3);
            json.assertThat().extractingPath("$.vacancy.commercialUnits").isEqualTo(1);
            json.assertThat().extractingPath("$.vacancy.commercialVacant").isEqualTo(0);
            json.assertThat().extractingPath("$.vacancy.otherUnits").isEqualTo(1);
            json.assertThat().extractingPath("$.vacancy.otherVacant").isEqualTo(1);
            // 40 + 50 + 30 of 280 m² = 42.9 %.
            json.assertThat().extractingPath("$.vacancy.totalArea").isEqualTo(280.0);
            json.assertThat().extractingPath("$.vacancy.vacantArea").isEqualTo(120.0);
            json.assertThat().extractingPath("$.vacancy.vacancyRate").isEqualTo(42.9);
            // Only WE 02 was let before; WE 03 starts later, WE 04 is a draft.
            json.assertThat().extractingPath("$.vacancy.lostBaseRent").isEqualTo(500.0);
            json.assertThat().extractingPath("$.vacancy.vacantUnits[*].unitName").asArray()
                    .containsExactly("TG 01", "WE 02", "WE 03", "WE 04");
        });
        // Another property: nothing of Lindenhof.
        long other = property("Gartenstraße");
        assertThat(get("/api/v1/dashboard?propertyId=" + other)).bodyJson()
                .extractingPath("$.vacancy.residentialUnits").isEqualTo(0);
    }

    @Test
    void openItemsMatchTheDunningListAndTicketsTasksAndDeadlinesAreListed() {
        long let = lease(unit("APARTMENT", "WE 01", 60), today.minusMonths(4).withDayOfMonth(1),
                today.plusDays(30), "700.00", true);
        // The charges of the past months are unpaid: the dashboard shows what the dunning list shows.
        List<Number> overdue = JsonPath.read(body(get("/api/v1/open-items?size=100")), "$.items[*].totalOverdue");
        double expected = overdue.stream().mapToDouble(Number::doubleValue).sum();
        assertThat(expected).isPositive();

        id(post("/api/v1/tickets", """
                {"propertyId": %d, "title": "Heizung kalt", "priority": "URGENT", "reportedAt": "%s"}
                """.formatted(propertyId, today)));
        id(post("/api/v1/tickets", """
                {"propertyId": %d, "title": "Wasserhahn", "priority": "NORMAL", "reportedAt": "%s"}
                """.formatted(propertyId, today)));
        id(post("/api/v1/tasks", """
                {"type": "CALL", "title": "Hausmeister anrufen", "dueDate": "%s", "assigneeId": %d,
                 "propertyId": %d}
                """.formatted(today.minusDays(1), manager.userId(), propertyId)));
        id(post("/api/v1/tasks", """
                {"type": "REMINDER", "title": "Angebot einholen", "dueDate": "%s", "propertyId": %d}
                """.formatted(today.plusDays(10), propertyId)));

        assertThat(get("/api/v1/dashboard?propertyId=" + propertyId)).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.openItems.overdueTotal").isEqualTo(expected);
            json.assertThat().extractingPath("$.openItems.leasesInArrears").isEqualTo(overdue.size());
            json.assertThat().extractingPath("$.tickets.openByStatus.NEW").isEqualTo(2);
            json.assertThat().extractingPath("$.tickets.urgent").isEqualTo(1);
            json.assertThat().extractingPath("$.tasks.dueForMe").isEqualTo(1);
            json.assertThat().extractingPath("$.tasks.overdue").isEqualTo(1);
            json.assertThat().extractingPath("$.tasks.unassigned").isEqualTo(1);
            // The overdue task is not a deadline of the next 60 days; the lease end in 30 days is. (Depending on
            // today the property's statement deadline can be in the list too.)
            json.assertThat().extractingPath("$.deadlines[?(@.kind != 'STATEMENT')].kind").asArray()
                    .containsExactly("TASK", "LEASE_END");
            json.assertThat().extractingPath("$.deadlines[?(@.kind == 'LEASE_END')].leaseId").asArray()
                    .containsExactly((int) let);
            json.assertThat().extractingPath("$.deadlines[?(@.kind != 'STATEMENT')].title").asArray()
                    .startsWith("Angebot einholen");
        });
        TestUser stranger = database.createUser(database.createOrganization("Other " + UUID.randomUUID()), "READONLY");
        assertThat(mvc.get().uri("/api/v1/dashboard").header(HttpHeaders.AUTHORIZATION, bearer(stranger)).exchange())
                .hasStatusOk().bodyJson().extractingPath("$.tickets.urgent").isEqualTo(0);
    }

    @Test
    void answersWithin500MillisecondsFor500Units() {
        // 500 let apartments with twelve monthly charges each, written directly into the database.
        var owner = database.asOwner();
        owner.execute("""
                INSERT INTO unit (tenant_id, building_id, type, name, area_sqm)
                SELECT %d, %d, 'APARTMENT', 'P-' || n, 50 FROM generate_series(1, 500) n
                """.formatted(tenant, building));
        owner.execute("""
                INSERT INTO lease (tenant_id, property_id, reference, usage, start_date, rent_type, activated_at)
                SELECT %d, %d, 'P-' || u.id, 'RESIDENTIAL', DATE '2025-01-01', 'STANDARD', now()
                FROM unit u WHERE u.building_id = %d
                """.formatted(tenant, propertyId, building));
        owner.execute("""
                INSERT INTO lease_unit (tenant_id, lease_id, unit_id)
                SELECT %d, l.id, u.id FROM unit u JOIN lease l ON l.reference = 'P-' || u.id AND l.tenant_id = %d
                WHERE u.building_id = %d
                """.formatted(tenant, tenant, building));
        owner.execute("""
                INSERT INTO charge (tenant_id, lease_id, type, rent_component_type, origin, period_from, period_to,
                                    amount, due_date)
                SELECT %d, l.id, 'RENT', 'BASE_RENT', 'GENERATED', m, (m + interval '1 month - 1 day')::date, 500,
                       (m + interval '2 days')::date
                FROM lease l, generate_series(DATE '2025-01-01', DATE '2025-12-01', interval '1 month') m
                WHERE l.tenant_id = %d
                """.formatted(tenant, tenant));
        // Up-to-date planner statistics, as autovacuum keeps them in operation. Without them, the planner may still
        // see the tables as almost empty (depending on the test order) and choose nested loops that take seconds.
        owner.execute("ANALYZE unit, lease, lease_unit, charge, payment_allocation");

        assertThat(get("/api/v1/dashboard")).hasStatusOk();
        // The fastest of three requests, so that a short stall of a shared CI machine does not fail the test.
        MvcTestResult result = null;
        long millis = Long.MAX_VALUE;
        for (int i = 0; i < 3; i++) {
            long start = System.nanoTime();
            result = get("/api/v1/dashboard");
            millis = Math.min(millis, (System.nanoTime() - start) / 1_000_000);
        }

        assertThat(result).hasStatusOk().bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.vacancy.residentialUnits").isEqualTo(500);
            json.assertThat().extractingPath("$.openItems.leasesInArrears").isEqualTo(500);
            json.assertThat().extractingPath("$.openItems.overdueTotal").isEqualTo(3_000_000.0);
        });
        assertThat(millis).as("fastest dashboard response time in ms").isLessThan(500);
    }

    // Helpers

    private long property(String name) {
        return id(post("/api/v1/properties", """
                {"name": "%s", "address": {"street": "Lindenstraße", "houseNumber": "12", "zipCode": "10969",
                 "city": "Berlin"}}
                """.formatted(name)));
    }

    private long unit(String type, String name, int area) {
        String areaJson = area > 0 ? ", \"areaSqm\": " + area : "";
        return id(post("/api/v1/properties/" + propertyId + "/units", """
                {"type": "%s", "name": "%s", "buildingId": %d%s}
                """.formatted(type, name, building, areaJson)));
    }

    private long lease(long unit, LocalDate start, LocalDate end, String baseRent, boolean activate) {
        return id(post("/api/v1/leases", """
                {"propertyId": %d, "unitIds": [%d], "usage": "RESIDENTIAL", "startDate": "%s", "endDate": %s,
                 "rentType": "STANDARD", "parties": [{"contactId": %d, "role": "TENANT"}],
                 "rentComponents": [{"type": "BASE_RENT", "amount": %s}], "activate": %s}
                """.formatted(propertyId, unit, start, end == null ? "null" : "\"" + end + "\"", contact, baseRent,
                activate)));
    }

    private MvcTestResult get(String uri) {
        return mvc.get().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer(manager)).exchange();
    }

    private MvcTestResult post(String uri, String json) {
        return mvc.post().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer(manager))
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
