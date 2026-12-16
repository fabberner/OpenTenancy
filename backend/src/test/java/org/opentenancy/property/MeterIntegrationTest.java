package org.opentenancy.property;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.UnsupportedEncodingException;
import java.time.LocalDate;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import org.opentenancy.IntegrationTest;
import org.opentenancy.TestDatabase;
import org.opentenancy.TestDatabase.TestUser;
import org.opentenancy.TestJwtConfiguration.TestTokens;
import org.opentenancy.shared.tenant.TenantContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** Meters and readings via the REST API (requirement 013). */
@IntegrationTest
class MeterIntegrationTest {

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private TestDatabase database;

    @Autowired
    private TestTokens tokens;

    @Autowired
    private MeterConsumptionQuery consumption;

    private long tenant;
    private TestUser manager;
    private TestUser accountant;
    private long propertyId;
    private long building;
    private long flat;

    @BeforeEach
    void createPropertyWithUnit() {
        tenant = database.createOrganization("Meters " + UUID.randomUUID());
        manager = database.createUser(tenant, "MANAGER");
        accountant = database.createUser(tenant, "ACCOUNTANT");
        propertyId = id(post(manager, "/api/v1/properties", """
                {"name": "Lindenhof", "address": {"street": "Lindenstraße", "houseNumber": "12",
                 "zipCode": "10969", "city": "Berlin"}}
                """));
        building = ((Number) JsonPath.read(body(get(manager, "/api/v1/properties/" + propertyId)),
                "$.buildings[0].id")).longValue();
        flat = id(post(manager, "/api/v1/properties/" + propertyId + "/units", """
                {"type": "APARTMENT", "name": "WE 01", "buildingId": %d, "areaSqm": 60}
                """.formatted(building)));
    }

    @Test
    void readingsIncreaseAndConsumptionIsInterpolated() {
        long meter = meter(flat, "KW-1", "2020-01-01");
        assertThat(post(accountant, readings(meter), reading("2027-01-01", "120.000", "REGULAR")))
                .hasStatus(HttpStatus.CREATED);
        assertThat(post(accountant, readings(meter), reading("2027-12-31", "170.000", "REGULAR")))
                .hasStatus(HttpStatus.CREATED);

        // Lower than the previous reading, higher than the next one, same day twice, before installation.
        assertThat(post(accountant, readings(meter), reading("2027-06-30", "110.000", "SPECIAL")))
                .hasStatus(HttpStatus.BAD_REQUEST).bodyJson().extractingPath("$.errors[0].code")
                .isEqualTo("MonotonicReading");
        assertThat(post(accountant, readings(meter), reading("2027-06-30", "171.000", "REGULAR")))
                .hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(post(accountant, readings(meter), reading("2027-01-01", "120.000", "REGULAR")))
                .hasStatus(HttpStatus.BAD_REQUEST).bodyJson().extractingPath("$.errors[0].code").isEqualTo("Unique");
        assertThat(post(accountant, readings(meter), reading("2019-12-31", "0.000", "REGULAR")))
                .hasStatus(HttpStatus.BAD_REQUEST).bodyJson().extractingPath("$.errors[0].code")
                .isEqualTo("WithinMeterPeriod");
        assertThat(post(accountant, readings(meter), reading("2027-06-30", "140.000", "SPECIAL")))
                .hasStatus(HttpStatus.BAD_REQUEST).bodyJson().extractingPath("$.errors[0].field")
                .isEqualTo("comment");

        // Hand-calculated example: 50.000 × 180 / 364 = 24.725.
        Consumption.Result result = TenantContext.callWithTenant(tenant, () -> consumption.consumption(flat,
                MeterType.COLD_WATER, LocalDate.of(2027, 1, 1), LocalDate.of(2027, 6, 30)));
        assertThat(result.value()).isEqualByComparingTo("24.725");
        assertThat(result.estimated()).isTrue();

        assertThat(get(manager, "/api/v1/properties/" + propertyId + "/meters")).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$[0].place").isEqualTo("WE 01");
            json.assertThat().extractingPath("$[0].lastReadingDate").isEqualTo("2027-12-31");
            json.assertThat().extractingPath("$[0].lastReadingValue").isEqualTo(170.0);
            json.assertThat().extractingPath("$[0].calibrationExpired").isEqualTo(false);
        });
    }

    @Test
    void replacementContinuesTheConsumption() {
        long old = meter(flat, "KW-1", "2020-01-01");
        post(accountant, readings(old), reading("2027-01-01", "100.000", "REGULAR"));

        MvcTestResult replaced = post(manager, "/api/v1/properties/" + propertyId + "/meters/" + old + "/replacement",
                """
                {"date": "2027-07-01", "finalValue": 130, "officialId": "KW-2", "startValue": 0,
                 "calibratedUntil": "2033-12-31", "version": 0}
                """);
        assertThat(replaced).hasStatusOk().bodyJson().extractingPath("$.officialId").isEqualTo("KW-2");
        long replacement = ((Number) JsonPath.read(body(replaced), "$.id")).longValue();
        post(accountant, readings(replacement), reading("2027-12-31", "25.000", "REGULAR"));

        assertThat(post(accountant, readings(old), reading("2027-08-01", "131.000", "REGULAR")))
                .hasStatus(HttpStatus.BAD_REQUEST).bodyJson().extractingPath("$.errors[0].code")
                .isEqualTo("WithinMeterPeriod");
        assertThat(delete(manager, "/api/v1/properties/" + propertyId + "/meters/" + old + "?version=1"))
                .hasStatus(HttpStatus.CONFLICT);
        Consumption.Result year = TenantContext.callWithTenant(tenant, () -> consumption.consumption(flat,
                MeterType.COLD_WATER, LocalDate.of(2027, 1, 1), LocalDate.of(2027, 12, 31)));
        assertThat(year.value()).isEqualByComparingTo("55.000");
    }

    @Test
    void moveOutReadingsForTheMetersOfALease() {
        long cold = meter(flat, "KW-1", "2020-01-01");
        long hot = id(post(manager, "/api/v1/properties/" + propertyId + "/meters", """
                {"unitId": %d, "officialId": "WW-1", "type": "HOT_WATER", "measurementUnit": "M3",
                 "calibratedUntil": "2020-12-31"}
                """.formatted(flat)));
        meter(null, "HZ-1", null);
        long lease = id(post(manager, "/api/v1/leases", """
                {"propertyId": %d, "unitIds": [%d], "usage": "RESIDENTIAL", "startDate": "2026-01-01",
                 "rentType": "STANDARD", "parties": [],
                 "rentComponents": [{"type": "BASE_RENT", "amount": 500.00}], "activate": false}
                """.formatted(propertyId, flat)));

        assertThat(get(accountant, "/api/v1/leases/" + lease + "/meters")).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$[*].officialId").asArray().containsExactly("KW-1", "WW-1");
            json.assertThat().extractingPath("$[1].calibrationExpired").isEqualTo(true);
        });
        assertThat(post(accountant, "/api/v1/leases/" + lease + "/meter-readings", """
                {"readingDate": "2027-06-30", "reason": "MOVE_OUT", "reader": "Hausmeister",
                 "readings": [{"meterId": %d, "value": 145.5}, {"meterId": %d, "value": 40}]}
                """.formatted(cold, hot))).hasStatusOk().bodyJson().extractingPath("$[*].reason").asArray()
                .containsExactly("MOVE_OUT", "MOVE_OUT");
        assertThat(post(accountant, "/api/v1/leases/" + lease + "/meter-readings", """
                {"readingDate": "2027-07-01", "reason": "REGULAR", "readings": [{"meterId": %d, "value": 146}]}
                """.formatted(cold))).hasStatus(HttpStatus.BAD_REQUEST);
    }

    @Test
    void aValueIsCheckedAgainstTheReadingsBeforeItsDate() {
        // Requirement 220 (L29), reference example: 950.000 on 31/12/2025, 1,000.000 on 31/12/2026; a correction to
        // 1,075.500 on 30/06/2027 -> 75.500 / 181 = 0.417127 a day against 50.000 / 365 = 0.136986: factor 3.045.
        // The reading of 31/12/2027 lies after the date and does not count.
        long meter = meter(flat, "KW-0815", "2020-01-01");
        post(accountant, readings(meter), reading("2025-12-31", "950.000", "REGULAR"));
        post(accountant, readings(meter), reading("2026-12-31", "1000.000", "REGULAR"));
        post(accountant, readings(meter), reading("2027-12-31", "1200.000", "REGULAR"));
        String check = "/api/v1/meters/" + meter + "/reading-check";

        assertThat(post(manager, check, "{\"readingDate\": \"2027-06-30\", \"value\": 1075.500}")).hasStatusOk()
                .bodyJson().satisfies(json -> {
                    json.assertThat().extractingPath("$.level").isEqualTo("HIGH");
                    json.assertThat().extractingPath("$.factor").isEqualTo(3.045);
                    json.assertThat().extractingPath("$.errors").asArray().isEmpty();
                });
        assertThat(post(manager, check, "{\"readingDate\": \"2027-06-30\", \"value\": 1030.000}"))
                .bodyJson().extractingPath("$.factor").isEqualTo(1.21);
        assertThat(post(manager, check, "{\"readingDate\": \"2027-06-30\", \"value\": 990}"))
                .bodyJson().extractingPath("$.errors[0]").isEqualTo("LowerThanLastReading");
        assertThat(post(database.createUser(tenant, "READONLY"), check,
                "{\"readingDate\": \"2027-06-30\", \"value\": 1075.500}")).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(post(accountant, check, "{\"readingDate\": \"2027-06-30\", \"value\": 1075.500}"))
                .hasStatus(HttpStatus.FORBIDDEN);
    }

    @Test
    void accountantsReadButDoNotManageMetersAndOtherOrganizationsSeeNothing() {
        long meter = meter(flat, "KW-1", null);
        TestUser stranger = database.createUser(database.createOrganization("Other " + UUID.randomUUID()), "ADMIN");
        TestUser reader = database.createUser(tenant, "READONLY");

        assertThat(post(accountant, "/api/v1/properties/" + propertyId + "/meters", """
                {"buildingId": %d, "officialId": "X", "type": "GAS", "measurementUnit": "KWH"}
                """.formatted(building))).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(post(reader, readings(meter), reading("2027-01-01", "1", "REGULAR")))
                .hasStatus(HttpStatus.FORBIDDEN);
        assertThat(get(reader, readings(meter))).hasStatusOk();
        assertThat(get(stranger, readings(meter))).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(post(manager, "/api/v1/properties/" + propertyId + "/meters", """
                {"buildingId": %d, "unitId": %d, "officialId": "X", "type": "GAS", "measurementUnit": "KWH"}
                """.formatted(building, flat))).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(delete(manager, "/api/v1/properties/" + propertyId + "/units/" + flat + "?version=0"))
                .hasStatus(HttpStatus.CONFLICT).bodyJson().extractingPath("$.code").isEqualTo("HAS_METERS");
    }

    /** A cold water meter of the unit, or of the building if {@code unitId} is null. */
    private long meter(Long unitId, String officialId, String installationDate) {
        String place = unitId == null ? "\"buildingId\": " + building : "\"unitId\": " + unitId;
        return id(post(manager, "/api/v1/properties/" + propertyId + "/meters", """
                {%s, "officialId": "%s", "type": "COLD_WATER", "measurementUnit": "M3", "installationDate": %s}
                """.formatted(place, officialId, installationDate == null ? "null" : "\"" + installationDate + "\"")));
    }

    private static String readings(long meterId) {
        return "/api/v1/meters/" + meterId + "/readings";
    }

    private static String reading(String date, String value, String reason) {
        return "{\"readingDate\": \"%s\", \"value\": %s, \"reason\": \"%s\"}".formatted(date, value, reason);
    }

    private MvcTestResult get(TestUser user, String uri) {
        return mvc.get().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer(user)).exchange();
    }

    private MvcTestResult post(TestUser user, String uri, String json) {
        return mvc.post().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer(user))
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
