package org.opentenancy.finance;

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
 * The tax overview via the REST API (requirement 071), year 2025, hand-calculated:
 *
 * <pre>
 * Lease from 01.01.2025, 750.00 base rent + 200.00 prepayment; 11,400.00 paid on 15.12.2025 pays all twelve months:
 *   rent 9,000.00, prepayments 2,400.00                                             income 11,400.00
 * Loan 200,000.00 at 3.6 %, 1,000.00 a month from 01.02.2025: interest of 11 instalments    6,533.41
 * Property tax paid 15.02.2025                                                                400.00
 * Maintenance 3,000.00 paid 10.03.2025, spread over 3 years                                 1,000.00
 * Depreciation (400,000.00 − 100,000.00) × 2 % (completed 1990)                             6,000.00
 *                                                                                  expenses 13,933.41
 * Result 11,400.00 − 13,933.41 = −2,533.41
 * </pre>
 */
@IntegrationTest
class TaxOverviewIntegrationTest {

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
    private long buildingId;

    @BeforeEach
    void createPropertyWithIncomeAndExpenses() {
        long tenant = database.createOrganization("Tax " + UUID.randomUUID());
        manager = database.createUser(tenant, "MANAGER");
        accountant = database.createUser(tenant, "ACCOUNTANT");
        clerk = database.createUser(tenant, "CLERK");
        reader = database.createUser(tenant, "READONLY");
        propertyId = property("DE", "10969", "Berlin");
        buildingId = ((Number) JsonPath.read(body(get(manager, "/api/v1/properties/" + propertyId)),
                "$.buildings[0].id")).longValue();
        long unit = id(post(manager, "/api/v1/properties/" + propertyId + "/units", """
                {"type": "APARTMENT", "name": "A", "buildingId": %d, "areaSqm": 60}
                """.formatted(buildingId)));
        long contact = id(post(manager, "/api/v1/contacts",
                "{\"kind\": \"PERSON\", \"firstName\": \"Anna\", \"lastName\": \"Alpha\"}"));
        long lease = id(post(manager, "/api/v1/leases", """
                {"propertyId": %d, "unitIds": [%d], "usage": "RESIDENTIAL", "startDate": "2025-01-01",
                 "rentType": "STANDARD", "parties": [{"contactId": %d, "role": "TENANT"}],
                 "rentComponents": [{"type": "BASE_RENT", "amount": 750.00},
                                    {"type": "UTILITY_PREPAYMENT", "amount": 200.00}], "activate": true}
                """.formatted(propertyId, unit, contact)));
        assertThat(post(accountant, "/api/v1/leases/" + lease + "/payments",
                "{\"bookingDate\": \"2025-12-15\", \"amount\": 11400.00, \"purpose\": \"Miete 2025\"}"))
                .hasStatus(HttpStatus.CREATED);
        assertThat(post(accountant, "/api/v1/loans", """
                {"purpose": "PURCHASE", "type": "ANNUITY", "principal": 200000.00, "payoutDate": "2025-01-01",
                 "firstInstalmentDate": "2025-02-01", "interestRate": 3.600, "instalment": 1000.00,
                 "properties": [{"propertyId": %d, "sharePercent": 100}]}
                """.formatted(propertyId))).hasStatus(HttpStatus.CREATED);
        bill("BETRKV_01_PUBLIC_CHARGES", "400.00", "400.00", "2025-02-15", null);
        bill("MAINTENANCE", "3000.00", "0.00", "2025-03-10", 3);
    }

    @Test
    void overviewWithDepreciationAndSpreadMaintenance() {
        // Without depreciation data the building is marked as missing.
        assertThat(get(reader, overview(2025))).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.buildings[0].missing").isEqualTo(true);
            json.assertThat().extractingPath("$.buildings[0].suggestedRate").isEqualTo(2.0);
        });
        assertThat(put(accountant, depreciation(), """
                {"acquisitionDate": "2020-01-01", "acquisitionCost": 400000.00, "landShareAmount": 100000.00,
                 "completionYear": 1990}
                """)).hasStatus(HttpStatus.NO_CONTENT);

        assertThat(get(reader, overview(2025))).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.lines[?(@.kind == 'RENT')].amount").asArray()
                    .containsExactly(9000.0);
            json.assertThat().extractingPath("$.lines[?(@.kind == 'PREPAYMENTS')].amount").asArray()
                    .containsExactly(2400.0);
            json.assertThat().extractingPath("$.lines[?(@.kind == 'LOAN_INTEREST')].amount").asArray()
                    .containsExactly(6533.41);
            json.assertThat().extractingPath("$.lines[?(@.kind == 'PROPERTY_TAX')].amount").asArray()
                    .containsExactly(400.0);
            json.assertThat().extractingPath("$.lines[?(@.kind == 'MAINTENANCE')].amount").asArray()
                    .containsExactly(1000.0);
            json.assertThat().extractingPath("$.lines[?(@.kind == 'DEPRECIATION')].amount").asArray()
                    .containsExactly(6000.0);
            json.assertThat().extractingPath("$.totalIncome").isEqualTo(11400.0);
            json.assertThat().extractingPath("$.totalExpenses").isEqualTo(13933.41);
            json.assertThat().extractingPath("$.result").isEqualTo(-2533.41);
            json.assertThat().extractingPath("$.buildings[0].version").isEqualTo(0);
        });
        // The second year of the spread maintenance; no loan interest of 2025 in 2026 any more.
        assertThat(get(reader, overview(2026))).bodyJson()
                .extractingPath("$.lines[?(@.kind == 'MAINTENANCE')].amount").asArray().containsExactly(1000.0);

        // Saving again without the version is a concurrent change; with the version it updates.
        String data = """
                {"acquisitionDate": "2020-01-01", "acquisitionCost": 400000.00, "landShareAmount": 100000.00,
                 "ratePercent": 2.5, "version": %s}
                """;
        assertThat(put(accountant, depreciation(), data.formatted("null"))).hasStatus(HttpStatus.CONFLICT);
        assertThat(put(accountant, depreciation(), data.formatted("0"))).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(get(reader, overview(2025))).bodyJson()
                .extractingPath("$.lines[?(@.kind == 'DEPRECIATION')].amount").asArray().containsExactly(7500.0);
    }

    /**
     * A sale during the year through the API (requirement 213, decisions 601 and 602): Anna owns the whole property
     * since 2020 and sells it to Bert with transfer on 01.07.2025. Anna: January to June, 6,000.00 × 6 ÷ 12 =
     * 3,000.00. Bert bought after the acquisition of the building data: nothing, with his acquisition date as hint.
     */
    @Test
    void theBuyerOfARecordedSaleGetsTheHint() {
        assertThat(put(accountant, depreciation(), """
                {"acquisitionDate": "2020-01-01", "acquisitionCost": 400000.00, "landShareAmount": 100000.00,
                 "completionYear": 1990}
                """)).hasStatus(HttpStatus.NO_CONTENT);
        long anna = id(post(manager, "/api/v1/contacts",
                "{\"kind\": \"PERSON\", \"firstName\": \"Anna\", \"lastName\": \"Ahorn\"}"));
        long bert = id(post(manager, "/api/v1/contacts",
                "{\"kind\": \"PERSON\", \"firstName\": \"Bert\", \"lastName\": \"Birke\"}"));
        long ownership = id(post(manager, "/api/v1/properties/" + propertyId + "/ownerships", """
                {"ownerContactId": %d, "shareNumerator": 1, "shareDenominator": 1, "validFrom": "2020-01-01"}
                """.formatted(anna)));
        assertThat(post(manager, "/api/v1/properties/" + propertyId + "/sales", """
                {"contractDate": "2025-05-02", "transferDate": "2025-07-01", "items": [
                  {"sellerOwnershipId": %d, "soldShareNumerator": 1, "soldShareDenominator": 1,
                   "buyers": [{"contactId": %d, "shareNumerator": 1, "shareDenominator": 1}]}]}
                """.formatted(ownership, bert))).hasStatus(HttpStatus.CREATED);

        assertThat(get(reader, overview(2025) + "&ownerId=" + anna)).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.buildings[0].amount").isEqualTo(3000.0);
            json.assertThat().extractingPath("$.buildings[0].ownAcquisitionDate").isNull();
        });
        assertThat(get(reader, overview(2025) + "&ownerId=" + bert)).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.buildings[0].amount").isEqualTo(0.0);
            json.assertThat().extractingPath("$.buildings[0].ownAcquisitionDate").isEqualTo("2025-07-01");
            json.assertThat().extractingPath("$.lines[?(@.kind == 'DEPRECIATION')].amount").asArray()
                    .containsExactly(0.0);
        });
    }

    @Test
    void validationAndPermissions() {
        // Only maintenance can be spread.
        assertThat(bill("BETRKV_01_PUBLIC_CHARGES", "100.00", "100.00", "2025-04-01", 2))
                .hasStatus(HttpStatus.BAD_REQUEST).bodyJson().extractingPath("$.errors[0].code")
                .isEqualTo("MaintenanceOnly");
        // The land share must be below the purchase price.
        assertThat(put(accountant, depreciation(), """
                {"acquisitionDate": "2020-01-01", "acquisitionCost": 100000.00, "landShareAmount": 100000.00}
                """)).hasStatus(HttpStatus.BAD_REQUEST);
        // Clerks see no finances; read-only users neither change nor export.
        assertThat(get(clerk, overview(2025))).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(put(reader, depreciation(), """
                {"acquisitionDate": "2020-01-01", "acquisitionCost": 400000.00, "landShareAmount": 0}
                """)).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(get(reader, "/api/v1/tax-overview/export?year=2025&propertyId=" + propertyId))
                .hasStatus(HttpStatus.FORBIDDEN);
        MvcTestResult export = get(accountant, "/api/v1/tax-overview/export?year=2025&format=CSV&language=de"
                + "&propertyId=" + propertyId);
        assertThat(export).hasStatusOk();
        assertThat(body(export)).contains("Schuldzinsen").contains("Ergebnis");
        // Only German properties.
        long vienna = property("AT", "1060", "Wien");
        assertThat(get(accountant, "/api/v1/tax-overview?year=2025&propertyId=" + vienna))
                .hasStatus(HttpStatus.CONFLICT).bodyJson().extractingPath("$.code")
                .isEqualTo("LEGAL_AREA_NOT_COVERED");
    }

    private String overview(int year) {
        return "/api/v1/tax-overview?year=" + year + "&propertyId=" + propertyId;
    }

    private String depreciation() {
        return "/api/v1/tax-overview/buildings/" + buildingId + "/depreciation";
    }

    private long property(String country, String zip, String city) {
        return id(post(manager, "/api/v1/properties", """
                {"name": "Haus %s", "address": {"street": "Hauptstraße", "houseNumber": "1",
                 "zipCode": "%s", "city": "%s", "countryCode": "%s"}}
                """.formatted(country, zip, city, country)));
    }

    private MvcTestResult bill(String costTypeCode, String gross, String apportionable, String paid, Integer spread) {
        List<Number> ids = JsonPath.read(body(get(manager, "/api/v1/cost-types")),
                "$[?(@.code == '" + costTypeCode + "')].id");
        MvcTestResult result = post(accountant, "/api/v1/bills", """
                {"propertyId": %d, "costTypeId": %d, "invoiceDate": "%s", "grossAmount": %s,
                 "apportionableAmount": %s, "paidDate": "%s", "spreadYears": %s}
                """.formatted(propertyId, ids.getFirst().longValue(), paid, gross, apportionable, paid, spread));
        if (spread == null || costTypeCode.equals("MAINTENANCE")) {
            assertThat(result).hasStatus(HttpStatus.CREATED);
        }
        return result;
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
