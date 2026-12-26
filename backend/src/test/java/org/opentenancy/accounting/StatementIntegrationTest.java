package org.opentenancy.accounting;

import static org.opentenancy.jooq.Tables.CHARGE;
import static org.opentenancy.jooq.Tables.ORGANIZATION;
import static org.assertj.core.api.Assertions.assertThat;

import java.io.UnsupportedEncodingException;
import java.time.LocalDate;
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
 * Utility statement runs via the REST API (requirements 014, 015): the reference example of {@code phase-3.md} for
 * 2025 (also 365 days), with prepayment charges generated from the leases.
 */
@IntegrationTest
class StatementIntegrationTest {

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private TestDatabase database;

    @Autowired
    private TestTokens tokens;

    private long tenant;
    private TestUser manager;
    private TestUser accountant;
    private long propertyId;
    private long unitA;
    private long unitB;
    private long unitC;
    private long leaseA;
    private long leaseB;
    private long leaseC;

    @BeforeEach
    void createReferenceExample() {
        tenant = database.createOrganization("Statements " + UUID.randomUUID());
        manager = database.createUser(tenant, "MANAGER");
        accountant = database.createUser(tenant, "ACCOUNTANT");
        propertyId = id(post(manager, "/api/v1/properties", """
                {"name": "Lindenhof", "address": {"street": "Lindenstraße", "houseNumber": "12",
                 "zipCode": "10969", "city": "Berlin"}}
                """));
        long building = ((Number) JsonPath.read(body(get(manager, "/api/v1/properties/" + propertyId)),
                "$.buildings[0].id")).longValue();
        unitA = unit(building, "A", 60);
        unitB = unit(building, "B", 90);
        unitC = unit(building, "C", 50);
        leaseA = lease(unitA, "Alpha", null, 2, "100.00");
        leaseB = lease(unitB, "Beta", null, 3, "100.00");
        leaseC = lease(unitC, "Gamma", "2025-06-30", 1, "60.00");

        bill("BETRKV_01_PUBLIC_CHARGES", "1200.00");
        bill("BETRKV_02_WATER_SUPPLY", "900.00");
        bill("BETRKV_04_HEATING", "4000.00");
        // Requirement 067: a repair of the landlord never appears in the statement.
        bill("MAINTENANCE", "1500.00", "0.00");
    }

    @Test
    void theCompletenessCheckBlocksUntilFixedOrAcceptedWithANote() {
        long run = id(post(accountant, "/api/v1/statement-runs", """
                {"propertyId": %d, "periodFrom": "2025-01-01", "periodTo": "2025-12-31"}
                """.formatted(propertyId)));
        // Requirement 148: heating is allocated DIRECT but the metering service amounts are missing (error); the
        // property has no previous run (hint).
        String findings = body(get(accountant, runs(run) + "/completeness"));
        List<String> blocking = JsonPath.read(findings, "$[?(@.blocking == true)].subject");
        assertThat(blocking).singleElement().asString().startsWith("COMPLETENESS:MISSING_EXTERNAL_SHARES:");
        assertThat(JsonPath.<List<String>>read(findings, "$[?(@.blocking == true)].group")).containsExactly("HEATING");
        assertThat(JsonPath.<List<String>>read(findings, "$[?(@.severity == 'HINT')].code"))
                .contains("PLAUSIBILITY_NO_PREVIOUS");
        // Nothing was stored: the run is not calculated.
        assertThat(get(accountant, runs(run))).bodyJson().extractingPath("$.calculatedAt").isNull();
        // The server checks it as well, not only the steps of the page.
        int version = JsonPath.read(body(get(accountant, runs(run))), "$.version");
        assertThat(post(accountant, runs(run) + "/finalization", "{\"version\": %d}".formatted(version)))
                .hasStatus(HttpStatus.CONFLICT).bodyJson().extractingPath("$.code").isEqualTo("STATEMENT_INCOMPLETE");
        assertThat(get(accountant, runs(run))).bodyJson().extractingPath("$.status").isEqualTo("DRAFT");

        String subject = blocking.getFirst();
        assertThat(put(accountant, runs(run) + "/checks/" + subject, "{}")).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(put(accountant, runs(run) + "/checks/COMPLETENESS:MISSING_PERSONS:l1", "{\"note\": \"x\"}"))
                .hasStatus(HttpStatus.NOT_FOUND);
        assertThat(put(accountant, runs(run) + "/checks/" + subject,
                "{\"note\": \"Metering service sends the amounts in March\"}")).hasStatusOk();
        findings = body(get(accountant, runs(run) + "/completeness"));
        assertThat(JsonPath.<List<Object>>read(findings, "$[?(@.blocking == true)]")).isEmpty();
        assertThat(JsonPath.<List<String>>read(findings, "$[?(@.subject == '%s')].accepted.note".formatted(subject)))
                .containsExactly("Metering service sends the amounts in March");
    }

    /**
     * Requirement 213 (decisions 603, 604), the example of {@code meters.md#consumption}: water by consumption, C's
     * meter 120.000 on 01.01., 170.000 on 31.12., C moves out on 30.06. without reading. The nearest reading is 180
     * days away: an error for the meter and the date that blocks step 2 until accepted with a note; then the
     * calculation interpolates as before, 50.000 × 180 ÷ 364 = 24.725 m³ for C.
     */
    @Test
    void aMissingMoveOutReadingBlocksUntilAcceptedWithANote() {
        long water = JsonPath.<List<Number>>read(body(get(manager, "/api/v1/cost-types")),
                "$[?(@.code == 'BETRKV_02_WATER_SUPPLY')].id").getFirst().longValue();
        assertThat(post(manager, "/api/v1/properties/" + propertyId + "/allocation-rules", """
                {"costTypeId": %d, "allocationKey": "CONSUMPTION", "unitScope": "ALL", "meterType": "COLD_WATER",
                 "validFrom": "2025-01-01"}
                """.formatted(water))).hasStatus(HttpStatus.CREATED);
        waterMeter(unitA, "WZ-A", "0", "50");
        waterMeter(unitB, "WZ-B", "0", "0");
        long meterC = waterMeter(unitC, "WZ-C", "120", "170");
        long run = id(post(accountant, "/api/v1/statement-runs", """
                {"propertyId": %d, "periodFrom": "2025-01-01", "periodTo": "2025-12-31"}
                """.formatted(propertyId)));

        String findings = body(get(accountant, runs(run) + "/completeness"));
        List<String> missing = JsonPath.read(findings, "$[?(@.code == 'READING_MISSING')].subject");
        assertThat(missing).containsExactly("COMPLETENESS:READING_MISSING:u%dm%dd2025-06-30".formatted(unitC, meterC));
        assertThat(JsonPath.<List<Boolean>>read(findings, "$[?(@.code == 'READING_MISSING')].blocking"))
                .containsExactly(true);
        assertThat(JsonPath.<List<String>>read(findings, "$[?(@.code == 'READING_MISSING')].group"))
                .containsExactly("READINGS");
        assertThat(JsonPath.<List<String>>read(findings, "$[?(@.code == 'READING_MISSING')].params.meter"))
                .singleElement().asString().startsWith("WZ-C-");
        assertThat(JsonPath.<List<String>>read(findings, "$[?(@.code == 'READING_MISSING')].params.kind"))
                .containsExactly("CHANGE");
        assertThat(JsonPath.<List<String>>read(findings, "$[*].code")).doesNotContain("ESTIMATED_CONSUMPTION");

        assertThat(put(accountant, runs(run) + "/checks/" + missing.getFirst(),
                "{\"note\": \"Tenant moved out without handover\"}")).hasStatusOk();
        findings = body(get(accountant, runs(run) + "/completeness"));
        assertThat(JsonPath.<List<Boolean>>read(findings, "$[?(@.code == 'READING_MISSING')].blocking"))
                .containsExactly(false);

        assertThat(post(accountant, runs(run) + "/calculation", "")).hasStatusOk();
        List<Integer> ids = JsonPath.read(body(get(accountant, runs(run) + "/statements")),
                "$[?(@.leaseId == %d)].id".formatted(leaseC));
        assertThat(JsonPath.<List<Double>>read(body(get(accountant, "/api/v1/statements/" + ids.getFirst())),
                "$.lines[?(@.costTypeId == %d)].basis".formatted(water))).containsExactly(24.725);
    }

    private long waterMeter(long unit, String number, String start, String end) {
        long meter = id(post(manager, "/api/v1/properties/" + propertyId + "/meters", """
                {"unitId": %d, "officialId": "%s-%s", "type": "COLD_WATER", "measurementUnit": "M3"}
                """.formatted(unit, number, UUID.randomUUID().toString().substring(0, 8))));
        for (String[] reading : new String[][] {{"2025-01-01", start}, {"2025-12-31", end}}) {
            assertThat(post(accountant, "/api/v1/meters/" + meter + "/readings", """
                    {"readingDate": "%s", "value": %s, "reason": "REGULAR"}
                    """.formatted(reading[0], reading[1]))).hasStatus(HttpStatus.CREATED);
        }
        return meter;
    }

    @Test
    void calculatesTheReferenceExampleWithMeteringServiceAmounts() {
        long run = id(post(accountant, "/api/v1/statement-runs", """
                {"propertyId": %d, "periodFrom": "2025-01-01", "periodTo": "2025-12-31"}
                """.formatted(propertyId)));
        // Requirement 147: a new run continues at step 2; the flow remembers the furthest step only.
        assertThat(get(accountant, runs(run))).bodyJson().extractingPath("$.currentStep").isEqualTo(2);
        assertThat(put(accountant, runs(run) + "/step", "{\"step\": 3}")).hasStatusOk().bodyJson()
                .extractingPath("$.currentStep").isEqualTo(3);
        assertThat(put(accountant, runs(run) + "/step", "{\"step\": 2}")).hasStatusOk().bodyJson()
                .extractingPath("$.currentStep").isEqualTo(3);
        assertThat(put(accountant, runs(run) + "/step", "{\"step\": 7}")).hasStatus(HttpStatus.BAD_REQUEST);
        // List filters (requirement 043): year, status and property name.
        assertThat(get(accountant, "/api/v1/statement-runs?year=2025&status=DRAFT&sort=deadline,desc")).bodyJson()
                .extractingPath("$.items[*].id").asArray().containsExactly((int) run);
        assertThat(get(accountant, "/api/v1/statement-runs?year=2024")).bodyJson()
                .extractingPath("$.totalItems").isEqualTo(0);
        assertThat(get(accountant, "/api/v1/statement-runs?status=FINAL")).bodyJson()
                .extractingPath("$.totalItems").isEqualTo(0);

        assertThat(get(accountant, runs(run) + "/costs")).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.length()").isEqualTo(3);
            json.assertThat().extractingPath("$[0].allocationKey").isEqualTo("AREA");
            json.assertThat().extractingPath("$[0].amount").isEqualTo(1200.0);
            json.assertThat().extractingPath("$[?(@.allocationKey == 'DIRECT')].amount").asArray()
                    .containsExactly(4000.0);
        });
        // Proposal: A, B, C (tenant until 30 June), C vacant from 1 July.
        assertThat(get(accountant, runs(run) + "/external-shares")).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.occupancies.length()").isEqualTo(4);
            json.assertThat().extractingPath("$.occupancies[3].leaseId").isNull();
            json.assertThat().extractingPath("$.occupancies[3].periodFrom").isEqualTo("2025-07-01");
            json.assertThat().extractingPath("$.costTypes[0].billTotal").isEqualTo(4000.0);
        });
        long heating = ((Number) JsonPath.read(body(get(accountant, runs(run) + "/external-shares")),
                "$.costTypes[0].id")).longValue();
        assertThat(put(accountant, runs(run) + "/external-shares", """
                {"totals": [{"costTypeId": %1$d, "amount": 4000.00}],
                 "shares": [
                   {"unitId": %2$d, "leaseId": %5$d, "periodFrom": "2025-01-01", "periodTo": "2025-12-31",
                    "costTypeId": %1$d, "amount": 1250.40},
                   {"unitId": %3$d, "periodFrom": "2025-01-01", "periodTo": "2025-12-31", "costTypeId": %1$d,
                    "amount": 1980.10, "leaseId": %7$d},
                   {"unitId": %4$d, "leaseId": %6$d, "periodFrom": "2025-01-01", "periodTo": "2025-06-30",
                    "costTypeId": %1$d, "amount": 402.75, "laborCost": 40.00},
                   {"unitId": %4$d, "periodFrom": "2025-07-01", "periodTo": "2025-12-31", "costTypeId": %1$d,
                    "amount": 366.75}]}
                """.formatted(heating, unitA, unitB, unitC, leaseA, leaseC, leaseB)))
                .hasStatusOk().bodyJson().extractingPath("$.costTypes[0].entered").isEqualTo(4000.0);

        assertThat(post(accountant, runs(run) + "/calculation", "")).hasStatusOk().bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.statementCount").isEqualTo(4);
            json.assertThat().extractingPath("$.currentStep").isEqualTo(4);
            json.assertThat().extractingPath("$.warnings[?(@.group != 'PLAUSIBILITY')]").asArray().isEmpty();
            json.assertThat().extractingPath("$.deadline").isEqualTo("2026-12-31");
        });
        List<Integer> ids = JsonPath.read(body(get(accountant, runs(run) + "/statements")),
                "$[?(@.leaseId == %d)].id".formatted(leaseC));
        // C: 148.77 + 74.38 + 402.75 = 625.90 − 6 × 60.00 = 265.90.
        assertThat(get(accountant, "/api/v1/statements/" + ids.getFirst())).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.statement.totalCosts").isEqualTo(625.90);
            json.assertThat().extractingPath("$.statement.totalPrepayments").isEqualTo(360.0);
            json.assertThat().extractingPath("$.statement.balance").isEqualTo(265.90);
            json.assertThat().extractingPath("$.statement.laborCost").isEqualTo(40.0);
            json.assertThat().extractingPath("$.statement.tenantNames[0]").isEqualTo("Gamma, Test");
            json.assertThat().extractingPath("$.lines[*].amount").asArray().containsExactly(148.77, 74.38, 402.75);
            json.assertThat().extractingPath("$.lines[0].costTypeName").isEqualTo("Grundsteuer und öffentliche Lasten");
        });
        assertThat(get(accountant, runs(run) + "/statements")).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$[3].leaseId").isNull();
            json.assertThat().extractingPath("$[3].totalCosts").isEqualTo(593.60);
            // A: (360.00 + 300.00 + 1,250.40) ÷ 12 = 159.20 → 160.00.
            json.assertThat().extractingPath("$[0].proposedPrepayment").isEqualTo(160.0);
        });

        long statementA = ((Number) JsonPath.read(body(get(accountant, runs(run) + "/statements")), "$[0].id"))
                .longValue();
        assertThat(put(accountant, "/api/v1/statements/" + statementA + "/prepayment",
                "{\"amount\": 170.00, \"version\": 0}")).hasStatusOk().bodyJson()
                .extractingPath("$.acceptedPrepayment").isEqualTo(170.0);

        int version = JsonPath.read(body(get(accountant, runs(run))), "$.version");
        assertThat(post(accountant, runs(run) + "/finalization", "{\"version\": %d}".formatted(version)))
                .hasStatusOk().bodyJson().extractingPath("$.status").isEqualTo("FINAL");
        assertThat(post(accountant, runs(run) + "/calculation", "")).hasStatus(HttpStatus.CONFLICT).bodyJson()
                .extractingPath("$.code").isEqualTo("STATEMENT_RUN_FINAL");
        assertThat(delete(accountant, runs(run) + "?version=" + (version + 2))).hasStatus(HttpStatus.CONFLICT);
    }

    @Test
    void takesThePrepaymentsOfMonthsBeforeTheAccountingStartFromTheLease() {
        // The organization starts its accounting in April 2025; C's prepayments of January to March were never
        // charged (decision 127). A and B keep their charges of all months.
        database.asOwner().update(ORGANIZATION).set(ORGANIZATION.ACCOUNTING_START_DATE, LocalDate.of(2025, 4, 1))
                .where(ORGANIZATION.ID.eq(tenant)).execute();
        database.asOwner().deleteFrom(CHARGE)
                .where(CHARGE.LEASE_ID.eq(leaseC), CHARGE.PERIOD_FROM.lt(LocalDate.of(2025, 4, 1))).execute();
        long run = id(post(accountant, "/api/v1/statement-runs", """
                {"propertyId": %d, "periodFrom": "2025-01-01", "periodTo": "2025-12-31"}
                """.formatted(propertyId)));

        assertThat(post(accountant, runs(run) + "/calculation", "")).hasStatusOk().bodyJson()
                .extractingPath("$.warnings[?(@.code == 'PREPAYMENTS_FROM_LEASE')].leaseId").asArray()
                .containsExactly((int) leaseC);

        // C: 3 × 60.00 agreed (January to March) + 3 × 60.00 charged (April to June); A: 12 charges, nothing twice.
        assertThat(get(accountant, runs(run) + "/statements")).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$[?(@.leaseId == %d)].totalPrepayments".formatted(leaseC)).asArray()
                    .containsExactly(360.0);
            json.assertThat().extractingPath("$[?(@.leaseId == %d)].totalPrepayments".formatted(leaseA)).asArray()
                    .containsExactly(1200.0);
        });
    }

    @Test
    void warnsAboutMissingMeteringServiceAmountsAndDifferences() {
        long run = id(post(accountant, "/api/v1/statement-runs", """
                {"propertyId": %d, "periodFrom": "2025-01-01", "periodTo": "2025-12-31"}
                """.formatted(propertyId)));
        assertThat(post(accountant, runs(run) + "/calculation", "")).hasStatusOk().bodyJson()
                .extractingPath("$.warnings[?(@.group != 'PLAUSIBILITY')].code").asArray().containsExactly("MISSING_EXTERNAL_SHARES");

        long heating = ((Number) JsonPath.read(body(get(accountant, runs(run) + "/external-shares")),
                "$.costTypes[0].id")).longValue();
        put(accountant, runs(run) + "/external-shares", """
                {"totals": [{"costTypeId": %d, "amount": 4000.00}],
                 "shares": [{"unitId": %d, "leaseId": %d, "periodFrom": "2025-01-01", "periodTo": "2025-12-31",
                             "costTypeId": %d, "amount": 1000.00}]}
                """.formatted(heating, unitA, leaseA, heating));
        assertThat(post(accountant, runs(run) + "/calculation", "")).hasStatusOk().bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.warnings[?(@.group != 'PLAUSIBILITY')].code").asArray().containsExactly("EXTERNAL_TOTAL_DIFFERENCE");
            json.assertThat().extractingPath("$.warnings[?(@.group != 'PLAUSIBILITY')].costTypeName").asArray().containsExactly("Heizung");
        });
    }

    @Test
    void periodsAreCheckedAndRunsBelongToTheOrganization() {
        assertThat(post(accountant, "/api/v1/statement-runs", """
                {"propertyId": %d, "periodFrom": "2025-01-01", "periodTo": "2026-01-01"}
                """.formatted(propertyId))).hasStatus(HttpStatus.BAD_REQUEST).bodyJson()
                .extractingPath("$.errors[0].code").isEqualTo("StatementPeriod");
        long run = id(post(accountant, "/api/v1/statement-runs", """
                {"propertyId": %d, "periodFrom": "2025-01-01", "periodTo": "2025-12-31"}
                """.formatted(propertyId)));
        assertThat(post(accountant, "/api/v1/statement-runs", """
                {"propertyId": %d, "periodFrom": "2025-01-01", "periodTo": "2025-06-30"}
                """.formatted(propertyId))).hasStatus(HttpStatus.BAD_REQUEST);

        TestUser reader = database.createUser(tenant, "READONLY");
        TestUser stranger = database.createUser(database.createOrganization("Other " + UUID.randomUUID()), "ADMIN");
        assertThat(get(reader, runs(run))).hasStatusOk();
        assertThat(post(reader, runs(run) + "/calculation", "")).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(get(stranger, runs(run))).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(get(stranger, "/api/v1/statement-runs")).bodyJson().extractingPath("$.totalItems").isEqualTo(0);
        assertThat(delete(accountant, runs(run) + "?version=0")).hasStatus(HttpStatus.NO_CONTENT);
    }

    private long unit(long building, String name, int area) {
        return id(post(manager, "/api/v1/properties/" + propertyId + "/units", """
                {"type": "APARTMENT", "name": "%s", "buildingId": %d, "areaSqm": %d}
                """.formatted(name, building, area)));
    }

    private long lease(long unit, String tenantName, String endDate, int persons, String prepayment) {
        long contact = id(post(manager, "/api/v1/contacts",
                "{\"kind\": \"PERSON\", \"firstName\": \"Test\", \"lastName\": \"" + tenantName + "\"}"));
        return id(post(manager, "/api/v1/leases", """
                {"propertyId": %d, "unitIds": [%d], "usage": "RESIDENTIAL", "startDate": "2024-01-01",
                 "endDate": %s, "rentType": "STANDARD", "numberOfPersons": %d,
                 "parties": [{"contactId": %d, "role": "TENANT"}],
                 "rentComponents": [{"type": "BASE_RENT", "amount": 500.00},
                                    {"type": "UTILITY_PREPAYMENT", "amount": %s}], "activate": true}
                """.formatted(propertyId, unit, endDate == null ? "null" : "\"" + endDate + "\"", persons, contact,
                prepayment)));
    }

    private void bill(String costTypeCode, String amount) {
        bill(costTypeCode, amount, amount);
    }

    private void bill(String costTypeCode, String amount, String apportionable) {
        List<Number> ids = JsonPath.read(body(get(manager, "/api/v1/cost-types")),
                "$[?(@.code == '" + costTypeCode + "')].id");
        id(post(accountant, "/api/v1/bills", """
                {"propertyId": %d, "costTypeId": %d, "invoiceDate": "2025-03-01", "servicePeriodFrom": "2025-01-01",
                 "servicePeriodTo": "2025-12-31", "grossAmount": %s, "apportionableAmount": %s}
                """.formatted(propertyId, ids.getFirst().longValue(), amount, apportionable)));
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
