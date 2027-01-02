package org.opentenancy.tenancy;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.UnsupportedEncodingException;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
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

/** Index, comparative and stepped rents via the REST API (requirement 010). */
@IntegrationTest
class RentIncreaseIntegrationTest {

    // Per test, not static: a run across midnight would compare with the date of yesterday.
    private final LocalDate today = LocalDate.now(ZoneId.of("Europe/Berlin"));
    private final YearMonth thisMonth = YearMonth.from(today);

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private TestDatabase database;

    @Autowired
    private TestTokens tokens;

    private long tenant;
    private TestUser manager;
    private long propertyId;
    private long building;
    private long contact;

    @BeforeEach
    void createPropertyAndTenant() {
        tenant = database.createOrganization("Rent " + UUID.randomUUID());
        manager = database.createUser(tenant, "MANAGER");
        propertyId = id(post("/api/v1/properties", """
                {"name": "Lindenhof", "address": {"street": "Lindenstraße", "houseNumber": "12",
                 "zipCode": "10969", "city": "Berlin"}}
                """));
        building = ((Number) JsonPath.read(body(get("/api/v1/properties/" + propertyId)), "$.buildings[0].id"))
                .longValue();
        contact = id(post("/api/v1/contacts", "{\"kind\": \"PERSON\", \"firstName\": \"Anna\", \"lastName\": \"Alt\"}"));
    }

    @Test
    void indexIncreaseFollowsTheIndexAndTakesEffectFromTheMonthAfterNext() {
        // Base 117.4, new index 121.8, base rent 800.00: at most 800.00 × 121.8 ÷ 117.4 = 829.98.
        LocalDate start = thisMonth.minusYears(2).atDay(1);
        long lease = lease("INDEX", start, "800.00", """
                , "indexBaseMonth": "%s", "indexBaseValue": 117.4""".formatted(start));
        LocalDate indexMonth = thisMonth.minusMonths(2).atDay(1);
        assertThat(put("/api/v1/price-index", "{\"month\": \"%s\", \"value\": 121.8}".formatted(indexMonth)))
                .hasStatusOk();

        assertValidationError(post(increases(lease), increase("INDEX", "830.00", indexMonth, null)), "newBaseRent",
                "AboveIndexChange");
        MvcTestResult created = post(increases(lease), increase("INDEX", "829.98", indexMonth, null));
        assertThat(created).hasStatus(HttpStatus.CREATED).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.maxBaseRent").isEqualTo(829.98);
            json.assertThat().extractingPath("$.indexOldValue").isEqualTo(117.4);
            json.assertThat().extractingPath("$.status").isEqualTo("DRAFT");
        });
        long id = id(created);
        assertThat(post(increases(lease), increase("INDEX", "820.00", indexMonth, null)))
                .hasStatus(HttpStatus.CONFLICT).bodyJson().extractingPath("$.code").isEqualTo("RENT_INCREASE_OPEN");

        LocalDate effective = thisMonth.plusMonths(2).atDay(1);
        assertThat(post(increases(lease) + "/" + id + "/declare",
                "{\"receivedDate\": \"%s\", \"version\": 0}".formatted(today))).hasStatusOk().bodyJson()
                .satisfies(json -> {
                    json.assertThat().extractingPath("$.status").isEqualTo("EFFECTIVE");
                    json.assertThat().extractingPath("$.effectiveDate").isEqualTo(effective.toString());
                });
        assertThat(get("/api/v1/leases/" + lease)).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.rentTerms[1].reason").isEqualTo("INDEX");
            json.assertThat().extractingPath("$.rentTerms[1].validFrom").isEqualTo(effective.toString());
            json.assertThat().extractingPath("$.rentTerms[1].total").isEqualTo(979.98);
        });
    }

    @Test
    void comparativeRentIsCappedNeedsJustificationAndConsent() {
        // 700.00 four years ago, 760.00 since two years: three years before the effective date the rent was 700.00,
        // so with 20 % at most 840.00.
        LocalDate start = thisMonth.minusYears(4).atDay(1);
        long lease = lease("STANDARD", start, "700.00", "");
        assertThat(post("/api/v1/leases/" + lease + "/rent-terms", term(thisMonth.minusYears(2).atDay(1),
                "AGREEMENT", "760.00"))).hasStatusOk();

        assertValidationError(post(increases(lease), increase("COMPARATIVE_RENT", "850.00", null, "Mietspiegel 2026")),
                "newBaseRent", "AboveCappingLimit");
        assertValidationError(post(increases(lease), increase("COMPARATIVE_RENT", "830.00", null, null)),
                "justification", "NotBlank");
        long id = id(post(increases(lease), increase("COMPARATIVE_RENT", "830.00", null, "Mietspiegel 2026, Feld B3")));

        LocalDate received = today;
        assertThat(post(increases(lease) + "/" + id + "/declare",
                "{\"receivedDate\": \"%s\", \"version\": 0}".formatted(received))).hasStatusOk().bodyJson()
                .satisfies(json -> {
                    json.assertThat().extractingPath("$.status").isEqualTo("DECLARED");
                    json.assertThat().extractingPath("$.consentDeadline")
                            .isEqualTo(YearMonth.from(received).plusMonths(2).atEndOfMonth().toString());
                    json.assertThat().extractingPath("$.effectiveDate")
                            .isEqualTo(YearMonth.from(received).plusMonths(3).atDay(1).toString());
                    json.assertThat().extractingPath("$.maxBaseRent").isEqualTo(840.0);
                });
        assertThat(post(increases(lease) + "/" + id + "/consent",
                "{\"consentDate\": \"%s\", \"version\": 1}".formatted(today))).hasStatusOk().bodyJson()
                .extractingPath("$.status").isEqualTo("EFFECTIVE");
        assertThat(get("/api/v1/leases/" + lease)).bodyJson()
                .extractingPath("$.rentTerms[2].reason").isEqualTo("COMPARATIVE_RENT");

        // With the capping limit of 15 % the maximum would be 805.00.
        int version = ((Number) JsonPath.read(body(get("/api/v1/properties/" + propertyId)), "$.version")).intValue();
        assertThat(put("/api/v1/properties/" + propertyId, """
                {"name": "Lindenhof", "address": {"street": "Lindenstraße", "houseNumber": "12",
                 "zipCode": "10969", "city": "Berlin"}, "cappingLimitPercent": 15, "version": %d}
                """.formatted(version))).hasStatusOk().bodyJson().extractingPath("$.cappingLimitPercent").isEqualTo(15);
    }

    @Test
    void comparativeRentNotWithinOneYearOfTheLastIncrease() {
        LocalDate start = thisMonth.minusYears(3).atDay(1);
        long lease = lease("STANDARD", start, "700.00", "");
        assertThat(post("/api/v1/leases/" + lease + "/rent-terms", term(thisMonth.minusMonths(6).atDay(1),
                "AGREEMENT", "720.00"))).hasStatusOk();
        long id = id(post(increases(lease), increase("COMPARATIVE_RENT", "740.00", null, "Mietspiegel")));

        assertValidationError(post(increases(lease) + "/" + id + "/declare",
                "{\"receivedDate\": \"%s\", \"version\": 0}".formatted(today)), "receivedDate", "TooEarly");
        assertThat(post(increases(lease) + "/" + id + "/cancel", "{\"version\": 0}")).hasStatusOk().bodyJson()
                .extractingPath("$.status").isEqualTo("CANCELLED");
    }

    @Test
    void stepsAreAtLeastOneYearApartAndSteppedLeasesGetNoOtherIncreases() {
        LocalDate start = thisMonth.minusMonths(2).atDay(1);
        long stepped = lease("STEPPED", start, "800.00", "");
        assertValidationError(post("/api/v1/leases/" + stepped + "/rent-terms", term(start.plusMonths(11), "STEP",
                "830.00")), "validFrom", "OneYearUnchanged");
        assertThat(post("/api/v1/leases/" + stepped + "/rent-terms", term(start.plusYears(1), "STEP", "830.00")))
                .hasStatusOk();
        assertThat(post(increases(stepped), increase("COMPARATIVE_RENT", "850.00", null, "x")))
                .hasStatus(HttpStatus.CONFLICT).bodyJson().extractingPath("$.code")
                .isEqualTo("RENT_INCREASE_NOT_POSSIBLE");

        long standard = lease("STANDARD", start, "800.00", "");
        assertValidationError(post("/api/v1/leases/" + standard + "/rent-terms", term(start.plusYears(1), "STEP",
                "830.00")), "reason", "StepRequiresSteppedRent");

        assertThat(get("/api/v1/rent-adjustments")).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$[?(@.leaseId == %d)].nextStepBaseRent".formatted(stepped)).asArray()
                    .containsExactly(830.0);
            json.assertThat().extractingPath("$[?(@.leaseId == %d)].earliestDeclaration".formatted(standard))
                    .asArray().containsExactly(start.plusYears(1).toString());
        });
    }

    @Test
    void readersCannotIncreaseAndOtherOrganizationsSeeNothing() {
        long lease = lease("STANDARD", thisMonth.minusYears(2).atDay(1), "700.00", "");
        TestUser reader = database.createUser(tenant, "READONLY");
        TestUser stranger = database.createUser(database.createOrganization("Other " + UUID.randomUUID()), "ADMIN");

        assertThat(mvc.post().uri(increases(lease)).header(HttpHeaders.AUTHORIZATION, bearer(reader))
                .contentType(MediaType.APPLICATION_JSON).content(increase("COMPARATIVE_RENT", "750.00", null, "x")))
                .hasStatus(HttpStatus.FORBIDDEN);
        assertThat(mvc.get().uri(increases(lease)).header(HttpHeaders.AUTHORIZATION, bearer(stranger)))
                .hasStatus(HttpStatus.NOT_FOUND);
        assertThat(mvc.get().uri("/api/v1/rent-adjustments").header(HttpHeaders.AUTHORIZATION, bearer(stranger)))
                .bodyJson().extractingPath("$").asArray().isEmpty();
    }

    private long lease(String rentType, LocalDate start, String baseRent, String extra) {
        long unit = id(post("/api/v1/properties/" + propertyId + "/units", """
                {"type": "APARTMENT", "name": "WE %s", "buildingId": %d, "areaSqm": 70}
                """.formatted(UUID.randomUUID().toString().substring(0, 8), building)));
        return id(post("/api/v1/leases", """
                {"propertyId": %d, "unitIds": [%d], "usage": "RESIDENTIAL", "startDate": "%s",
                 "rentType": "%s", "parties": [{"contactId": %d, "role": "TENANT"}],
                 "rentComponents": [{"type": "BASE_RENT", "amount": %s},
                                    {"type": "UTILITY_PREPAYMENT", "amount": 150.00}], "activate": true%s}
                """.formatted(propertyId, unit, start, rentType, contact, baseRent, extra)));
    }

    private static String increases(long lease) {
        return "/api/v1/leases/" + lease + "/rent-increases";
    }

    private static String increase(String kind, String rent, LocalDate indexMonth, String justification) {
        return """
                {"kind": "%s", "newBaseRent": %s, "indexNewMonth": %s, "justification": %s}
                """.formatted(kind, rent, indexMonth == null ? "null" : "\"" + indexMonth + "\"",
                justification == null ? "null" : "\"" + justification + "\"");
    }

    private static String term(LocalDate from, String reason, String baseRent) {
        return """
                {"validFrom": "%s", "reason": "%s", "components": [
                 {"type": "BASE_RENT", "amount": %s}, {"type": "UTILITY_PREPAYMENT", "amount": 150.00}]}
                """.formatted(from, reason, baseRent);
    }

    private static void assertValidationError(MvcTestResult result, String field, String code) {
        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.errors[0].field").isEqualTo(field);
            json.assertThat().extractingPath("$.errors[0].code").isEqualTo(code);
        });
    }

    private MvcTestResult get(String uri) {
        return mvc.get().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer(manager)).exchange();
    }

    private MvcTestResult post(String uri, String json) {
        return mvc.post().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer(manager))
                .contentType(MediaType.APPLICATION_JSON).content(json).exchange();
    }

    private MvcTestResult put(String uri, String json) {
        return mvc.put().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer(manager))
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
