package org.opentenancy.reports;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.UnsupportedEncodingException;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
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

/**
 * Reports via the REST API (requirement 068): units A 60 m² and B 90 m² let since three months ago, C 50 m² never
 * let; a maintenance bill and an operating cost bill of this year.
 */
@IntegrationTest
class ReportIntegrationTest {

    // Per test, not static: a run across midnight would compare with the date of yesterday.
    private final LocalDate today = LocalDate.now(ZoneId.of("Europe/Berlin"));
    private final LocalDate start = YearMonth.from(today).minusMonths(3).atDay(1);

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private TestDatabase database;

    @Autowired
    private TestTokens tokens;

    private TestUser manager;
    private TestUser accountant;
    private TestUser clerk;
    private TestUser reader;
    private long propertyId;
    private long unitA;
    private long leaseA;
    private long ownerA;

    @BeforeEach
    void createPropertyWithLeases() {
        long tenant = database.createOrganization("Reports " + UUID.randomUUID());
        manager = database.createUser(tenant, "MANAGER");
        accountant = database.createUser(tenant, "ACCOUNTANT");
        clerk = database.createUser(tenant, "CLERK");
        reader = database.createUser(tenant, "READONLY");
        propertyId = id(post(manager, "/api/v1/properties", """
                {"name": "Lindenhof", "address": {"street": "Lindenstraße", "houseNumber": "12",
                 "zipCode": "10969", "city": "Berlin"}}
                """));
        long building = ((Number) JsonPath.read(body(get(manager, "/api/v1/properties/" + propertyId)),
                "$.buildings[0].id")).longValue();
        unitA = unit(building, "A", 60);
        long unitB = unit(building, "B", 90);
        unit(building, "C", 50);
        leaseA = lease(unitA, "Alpha");
        lease(unitB, "Beta");
        ownerA = id(post(manager, "/api/v1/contacts", "{\"kind\": \"PERSON\", \"firstName\": \"Olga\", "
                + "\"lastName\": \"Owner\"}"));
        id(post(manager, "/api/v1/properties/" + propertyId + "/ownerships", """
                {"ownerContactId": %d, "unitId": %d, "shareNumerator": 1, "shareDenominator": 1}
                """.formatted(ownerA, unitA)));
        bill("MAINTENANCE", "1200.00", "0.00");
        bill("BETRKV_10_GARDEN", "600.00", "600.00");
    }

    @Test
    void vacancyRentRollAndOwnerFilter() {
        // C (50 of 200 m²) is vacant all the time: 25.0 % in the current month; never let, so no lost rent.
        assertThat(get(clerk, "/api/v1/reports/letting/vacancy?propertyId=" + propertyId)).bodyJson()
                .satisfies(json -> {
                    json.assertThat().extractingPath("$.months.length()").isEqualTo(24);
                    json.assertThat().extractingPath("$.months[23].rate").isEqualTo(25.0);
                    json.assertThat().extractingPath("$.months[23].lostBaseRent").isEqualTo(0.0);
                    json.assertThat().extractingPath("$.properties[0].propertyName").isEqualTo("Lindenhof");
                });
        assertThat(get(clerk, "/api/v1/reports/rents/roll?propertyId=" + propertyId)).bodyJson()
                .satisfies(json -> {
                    json.assertThat().extractingPath("$.length()").isEqualTo(3);
                    json.assertThat().extractingPath("$[?(@.leaseId == %d)].total".formatted(leaseA)).asArray()
                            .containsExactly(950.0);
                    // 750.00 ÷ 60 m² = 12.50 €/m².
                    json.assertThat().extractingPath("$[?(@.leaseId == %d)].baseRentPerSqm".formatted(leaseA))
                            .asArray().containsExactly(12.5);
                    json.assertThat().extractingPath("$[?(@.vacant == true)].unitNames[0]").asArray()
                            .containsExactly("C");
                });
        // The owner of A sees only A.
        assertThat(get(manager, "/api/v1/reports/rents/roll?ownerId=" + ownerA)).bodyJson()
                .extractingPath("$[*].leaseId").asArray().containsExactly((int) leaseA);
    }

    @Test
    void expectedRentAndArrears() {
        // Nothing was paid: every rent charge since start is missing once it is past its due date plus 3 days.
        assertThat(get(accountant, "/api/v1/reports/rents/received?propertyId=" + propertyId)).bodyJson()
                .satisfies(json -> {
                    json.assertThat().extractingPath("$.missingAfterDays").isEqualTo(3);
                    json.assertThat().extractingPath("$.months.length()").isEqualTo(12);
                    // Three months ago: 2 × 950.00 expected, nothing received.
                    json.assertThat().extractingPath("$.months[8].expected").isEqualTo(1900.0);
                    json.assertThat().extractingPath("$.months[8].missing").isEqualTo(1900.0);
                    json.assertThat().extractingPath("$.leases.length()").isEqualTo(2);
                    json.assertThat().extractingPath("$.leases[0].months[8].status").isEqualTo("MISSING");
                });
        assertThat(get(accountant, "/api/v1/reports/rents/arrears?propertyId=" + propertyId)).bodyJson()
                .satisfies(json -> {
                    json.assertThat().extractingPath("$.leases.length()").isEqualTo(2);
                    json.assertThat().extractingPath("$.bands.length()").isEqualTo(4);
                    json.assertThat().extractingPath("$.leases[0].ageBand").isIn("DAYS_61_TO_90", "OVER_90");
                });
    }

    @Test
    void costReportsSplitByGroup() {
        int year = today.getYear();
        assertThat(get(clerk, "/api/v1/reports/costs/repairs?propertyId=" + propertyId)).bodyJson()
                .satisfies(json -> {
                    json.assertThat().extractingPath("$.totals['" + year + "']").isEqualTo(1200.0);
                    json.assertThat().extractingPath("$.largest[0].amount").isEqualTo(1200.0);
                });
        // Garden 600.00 ÷ (200 m² × 12) = 0.25 €/m² and month; the repair is not an operating cost.
        assertThat(get(clerk, "/api/v1/reports/costs/operating?propertyId=" + propertyId)).bodyJson()
                .satisfies(json -> {
                    json.assertThat().extractingPath("$.totals['" + year + "']").isEqualTo(600.0);
                    json.assertThat().extractingPath("$.perSqmMonth['" + year + "']").isEqualTo(0.25);
                    json.assertThat().extractingPath("$.costTypes.length()").isEqualTo(1);
                });
        assertThat(get(clerk, "/api/v1/reports/costs/per-unit?propertyId=" + propertyId)).bodyJson()
                .extractingPath("$.units.length()").isEqualTo(0);
        assertThat(get(clerk, "/api/v1/reports/letting/turnover?propertyId=" + propertyId)).bodyJson()
                .extractingPath("$.tenure.running").isEqualTo(2);
    }

    @Test
    void financesNeedFinancePermission() {
        // Decision 236: no financing data for clerks; read-only users see them.
        assertThat(get(clerk, "/api/v1/reports/finances")).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(get(reader, "/api/v1/reports/finances")).hasStatusOk();
        assertThat(get(accountant, "/api/v1/reports/finances?propertyId=" + propertyId)).bodyJson()
                .satisfies(json -> {
                    json.assertThat().extractingPath("$.months.length()").isEqualTo(12);
                    // The bills have no payment: both are open.
                    json.assertThat().extractingPath("$.openBills.length()").isEqualTo(2);
                });
        assertThat(get(clerk, "/api/v1/reports/dashboard")).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.finances.length()").isEqualTo(0);
            json.assertThat().extractingPath("$.received.length()").isEqualTo(12);
        });
        assertThat(get(accountant, "/api/v1/reports/dashboard")).bodyJson()
                .extractingPath("$.finances.length()").isEqualTo(12);
        assertThat(get(clerk, "/api/v1/reports/letting/vacancy?from=2026-13")).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(get(clerk, "/api/v1/reports/letting/vacancy?from=2010-01&to=2026-01"))
                .hasStatus(HttpStatus.BAD_REQUEST);
    }

    private long unit(long building, String name, int area) {
        return id(post(manager, "/api/v1/properties/" + propertyId + "/units", """
                {"type": "APARTMENT", "name": "%s", "buildingId": %d, "areaSqm": %d}
                """.formatted(name, building, area)));
    }

    private long lease(long unit, String lastName) {
        long contact = id(post(manager, "/api/v1/contacts",
                "{\"kind\": \"PERSON\", \"firstName\": \"Anna\", \"lastName\": \"" + lastName + "\"}"));
        return id(post(manager, "/api/v1/leases", """
                {"propertyId": %d, "unitIds": [%d], "usage": "RESIDENTIAL", "startDate": "%s",
                 "rentType": "STANDARD", "parties": [{"contactId": %d, "role": "TENANT"}],
                 "rentComponents": [{"type": "BASE_RENT", "amount": 750.00},
                                    {"type": "UTILITY_PREPAYMENT", "amount": 200.00}], "activate": true}
                """.formatted(propertyId, unit, start, contact)));
    }

    private void bill(String costTypeCode, String gross, String apportionable) {
        List<Number> ids = JsonPath.read(body(get(manager, "/api/v1/cost-types")),
                "$[?(@.code == '" + costTypeCode + "')].id");
        id(post(accountant, "/api/v1/bills", """
                {"propertyId": %d, "costTypeId": %d, "invoiceDate": "%s", "grossAmount": %s,
                 "apportionableAmount": %s}
                """.formatted(propertyId, ids.getFirst().longValue(), today.withDayOfMonth(1), gross,
                apportionable)));
    }

    private MvcTestResult get(TestUser user, String uri) {
        return mvc.get().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer(user)).exchange();
    }

    private MvcTestResult post(TestUser user, String uri, String json) {
        return mvc.post().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer(user))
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
