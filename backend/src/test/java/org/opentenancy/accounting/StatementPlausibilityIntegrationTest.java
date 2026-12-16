package org.opentenancy.accounting;

import static org.opentenancy.jooq.Tables.AUDIT_ENTRY;
import static org.assertj.core.api.Assertions.assertThat;

import java.io.UnsupportedEncodingException;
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
 * Plausibility checks via the API (requirement 076): water 1,825.00 € in 2024 (final run) and 2,410.00 € in 2025,
 * + 32.1 %; a second bill of the same vendor and amount five days later is a possible duplicate.
 */
@IntegrationTest
class StatementPlausibilityIntegrationTest {

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private TestDatabase database;

    @Autowired
    private TestTokens tokens;

    private TestUser manager;
    private TestUser accountant;
    private long propertyId;
    private long water;
    private long vendor;

    @BeforeEach
    void setUp() {
        long tenant = database.createOrganization("Checks " + UUID.randomUUID());
        manager = database.createUser(tenant, "MANAGER");
        accountant = database.createUser(tenant, "ACCOUNTANT");
        propertyId = id(post(manager, "/api/v1/properties", """
                {"name": "Birkenhof", "address": {"street": "Birkenweg", "houseNumber": "3",
                 "zipCode": "10969", "city": "Berlin"}}
                """));
        long building = ((Number) JsonPath.read(body(get(manager, "/api/v1/properties/" + propertyId)),
                "$.buildings[0].id")).longValue();
        lease(unit(building, "W1", 72), 2);
        lease(unit(building, "W2", 348), 12);
        List<Number> ids = JsonPath.read(body(get(manager, "/api/v1/cost-types")),
                "$[?(@.code == 'BETRKV_02_WATER_SUPPLY')].id");
        water = ids.getFirst().longValue();
        vendor = id(post(manager, "/api/v1/contacts",
                "{\"kind\": \"COMPANY\", \"companyName\": \"Wasserwerk Birkenhof\"}"));
        bill("2024", "1825.00", "2025-02-01");
    }

    @Test
    void theRunShowsTheWaterIncreaseAndTheDuplicateAndAWarningCanBeMarkedAsChecked() {
        // The first year has no previous run: checks 1, 2 and 4 are skipped with a note.
        long first = run("2024");
        assertThat(get(accountant, runs(first))).bodyJson().extractingPath(
                "$.warnings[?(@.group == 'PLAUSIBILITY')].code").asArray().contains("PLAUSIBILITY_NO_PREVIOUS");
        int version = JsonPath.read(body(get(accountant, runs(first))), "$.version");
        assertThat(post(accountant, runs(first) + "/finalization", "{\"version\": " + version + "}")).hasStatusOk();

        bill("2025", "1205.00", "2026-01-10");
        bill("2025", "1205.00", "2026-01-15");
        long second = run("2025");
        String body = body(get(accountant, runs(second)));
        List<String> changes = JsonPath.read(body, "$.warnings[?(@.code == 'PLAUSIBILITY_COST_CHANGE')].subject");
        assertThat(changes).containsExactly("COST_CHANGE:" + water);
        assertThat(get(accountant, runs(second))).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.warnings[?(@.code == 'PLAUSIBILITY_COST_CHANGE')].params.percent")
                    .asArray().containsExactly("32.1");
            json.assertThat().extractingPath("$.warnings[?(@.code == 'PLAUSIBILITY_COST_CHANGE')].params.amount")
                    .asArray().containsExactly("2410.00");
            json.assertThat().extractingPath("$.warnings[?(@.code == 'PLAUSIBILITY_COST_CHANGE')].costTypeName")
                    .asArray().containsExactly("Wasserversorgung");
            json.assertThat().extractingPath("$.warnings[?(@.code == 'PLAUSIBILITY_DUPLICATE_BILL')].billIds[*]")
                    .asArray().hasSize(2);
            json.assertThat().extractingPath("$.warnings[?(@.code == 'PLAUSIBILITY_NO_PREVIOUS')]").asArray()
                    .isEmpty();
        });

        // Marked as checked with a note: visible in the run and in the audit log; finalizing stays possible.
        assertThat(put(accountant, runs(second) + "/checks/COST_CHANGE:" + water,
                "{\"note\": \"Neuer Wasserpreis laut Versorger\"}")).hasStatusOk().bodyJson()
                .extractingPath("$.warnings[?(@.code == 'PLAUSIBILITY_COST_CHANGE')].acknowledged.note").asArray()
                .containsExactly("Neuer Wasserpreis laut Versorger");
        assertThat(database.asOwner().fetchExists(AUDIT_ENTRY, AUDIT_ENTRY.TABLE_NAME.eq("utility_statement_check_ack")
                .and(AUDIT_ENTRY.CHANGES.cast(String.class).contains("Neuer Wasserpreis laut Versorger")))).isTrue();
        assertThat(put(accountant, runs(second) + "/checks/UNKNOWN:1", "{}")).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(put(manager, runs(second) + "/checks/COST_CHANGE:" + water, "{}")).hasStatusOk();
        assertThat(delete(accountant, runs(second) + "/checks/COST_CHANGE:" + water)).hasStatusOk().bodyJson()
                .extractingPath("$.warnings[?(@.code == 'PLAUSIBILITY_COST_CHANGE')].acknowledged").asArray()
                .containsOnlyNulls();

        // A higher threshold: no change warning after the next calculation; only accountants change it.
        String settings = body(get(manager, "/api/v1/statement-check-settings"));
        assertThat(JsonPath.<Number>read(settings, "$.costChangePercent").doubleValue()).isEqualTo(25.0);
        String higher = settings.replaceFirst("\"costChangePercent\":25\\.?0?", "\"costChangePercent\":40");
        assertThat(put(manager, "/api/v1/statement-check-settings", higher)).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(put(accountant, "/api/v1/statement-check-settings", higher)).hasStatusOk();
        assertThat(post(accountant, runs(second) + "/calculation", "")).hasStatusOk().bodyJson()
                .extractingPath("$.warnings[?(@.code == 'PLAUSIBILITY_COST_CHANGE')]").asArray().isEmpty();
    }

    private long run(String year) {
        long run = id(post(accountant, "/api/v1/statement-runs", """
                {"propertyId": %d, "periodFrom": "%s-01-01", "periodTo": "%s-12-31"}
                """.formatted(propertyId, year, year)));
        assertThat(post(accountant, runs(run) + "/calculation", "")).hasStatusOk();
        return run;
    }

    private void bill(String year, String amount, String invoiceDate) {
        id(post(accountant, "/api/v1/bills", """
                {"propertyId": %d, "costTypeId": %d, "vendorContactId": %d, "invoiceDate": "%s",
                 "servicePeriodFrom": "%s-01-01", "servicePeriodTo": "%s-12-31", "grossAmount": %s,
                 "apportionableAmount": %s}
                """.formatted(propertyId, water, vendor, invoiceDate, year, year, amount, amount)));
    }

    private long unit(long building, String name, int area) {
        return id(post(manager, "/api/v1/properties/" + propertyId + "/units", """
                {"type": "APARTMENT", "name": "%s", "buildingId": %d, "areaSqm": %d}
                """.formatted(name, building, area)));
    }

    private void lease(long unit, int persons) {
        long contact = id(post(manager, "/api/v1/contacts",
                "{\"kind\": \"PERSON\", \"firstName\": \"Test\", \"lastName\": \"Mieter\"}"));
        id(post(manager, "/api/v1/leases", """
                {"propertyId": %d, "unitIds": [%d], "usage": "RESIDENTIAL", "startDate": "2023-01-01",
                 "rentType": "STANDARD", "numberOfPersons": %d,
                 "parties": [{"contactId": %d, "role": "TENANT"}],
                 "rentComponents": [{"type": "BASE_RENT", "amount": 500.00},
                                    {"type": "UTILITY_PREPAYMENT", "amount": 100.00}], "activate": true}
                """.formatted(propertyId, unit, persons, contact)));
    }

    private static String runs(long run) {
        return "/api/v1/statement-runs/" + run;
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

    private MvcTestResult delete(TestUser user, String uri) {
        return mvc.delete().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer(user)).exchange();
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
