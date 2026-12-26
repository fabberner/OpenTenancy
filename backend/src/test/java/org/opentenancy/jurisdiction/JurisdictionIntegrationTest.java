package org.opentenancy.jurisdiction;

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

/**
 * Jurisdiction per property (requirement 064): a property in Austria works as framework – no German legal automatics,
 * refused functions answer {@code LEGAL_AREA_NOT_COVERED} – while a German property behaves as before.
 */
@IntegrationTest
class JurisdictionIntegrationTest {

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private TestDatabase database;

    @Autowired
    private TestTokens tokens;

    private TestUser manager;
    private final LocalDate start = BusinessDays.today().minusYears(2).withDayOfMonth(1);

    @BeforeEach
    void setUp() {
        long tenant = database.createOrganization("Jurisdictions " + UUID.randomUUID());
        manager = database.createUser(tenant, "MANAGER");
    }

    private long property(String country, String zip, String city) {
        return id(post("/api/v1/properties", """
                {"name": "Haus %s", "address": {"street": "Hauptstraße", "houseNumber": "1",
                 "zipCode": "%s", "city": "%s", "countryCode": "%s"}}
                """.formatted(country, zip, city, country)));
    }

    /** An activated residential lease with base rent 700.00 and a deposit of four base rents (2,800.00). */
    private long lease(long propertyId) {
        long building = ((Number) JsonPath.read(body(get("/api/v1/properties/" + propertyId)),
                "$.buildings[0].id")).longValue();
        long unit = id(post("/api/v1/properties/" + propertyId + "/units", """
                {"type": "APARTMENT", "name": "Top 1", "buildingId": %d, "areaSqm": 60}
                """.formatted(building)));
        long contact = id(post("/api/v1/contacts", """
                {"kind": "PERSON", "firstName": "Anna", "lastName": "Huber"}
                """));
        return id(post("/api/v1/leases", """
                {"propertyId": %d, "unitIds": [%d], "usage": "RESIDENTIAL", "startDate": "%s",
                 "noticePeriodMonths": 3, "rentType": "STANDARD",
                 "parties": [{"contactId": %d, "role": "TENANT"}],
                 "rentComponents": [{"type": "BASE_RENT", "amount": 700.00}],
                 "deposit": {"type": "CASH", "amount": 2800.00}, "activate": true}
                """.formatted(propertyId, unit, start, contact)));
    }

    @Test
    void anAustrianPropertyWorksWithoutGermanLegalAutomatics() {
        long property = property("AT", "1060", "Wien");
        assertThat(JsonPath.<String>read(body(get("/api/v1/properties/" + property)), "$.jurisdiction"))
                .isEqualTo("AT");
        long lease = lease(property);
        String details = body(get("/api/v1/leases/" + lease));
        assertThat(JsonPath.<String>read(details, "$.jurisdiction")).isEqualTo("AT");
        // § 551 BGB is not checked: four base rents give no warning.
        assertThat(JsonPath.<Boolean>read(details, "$.depositAboveLimit")).isFalse();

        // Rent is due on the first of the month (decision 198).
        String charges = body(get("/api/v1/leases/" + lease + "/charges?size=100"));
        List<String> dueDates = JsonPath.read(charges, "$.items[?(@.type == 'RENT')].dueDate");
        assertThat(dueDates).isNotEmpty().allMatch(d -> d.endsWith("-01"));

        // Rent increases follow German law only (decision 199).
        MvcTestResult increase = post("/api/v1/leases/" + lease + "/rent-increases", """
                {"kind": "COMPARATIVE_RENT", "newBaseRent": 750.00, "justification": "Mietspiegel"}
                """);
        assertThat(increase).hasStatus(HttpStatus.CONFLICT);
        assertThat(JsonPath.<String>read(body(increase), "$.code")).isEqualTo("LEGAL_AREA_NOT_COVERED");
        assertThat(JsonPath.<String>read(body(increase), "$.area")).isEqualTo("RENT_INCREASE");
        // Rent changes are entered as rent terms by hand.
        assertThat(post("/api/v1/leases/" + lease + "/rent-terms", """
                {"validFrom": "%s", "reason": "AGREEMENT", "components": [{"type": "BASE_RENT", "amount": 720.00}]}
                """.formatted(start.plusYears(1)))).hasStatusOk();

        // No landlord confirmation of § 19 BMG (decision 204).
        MvcTestResult confirmation = post("/api/v1/leases/" + lease + "/landlord-confirmation", """
                {"event": "MOVE_IN", "date": "%s", "persons": ["Anna Huber"]}
                """.formatted(start));
        assertThat(confirmation).hasStatus(HttpStatus.CONFLICT);
        assertThat(JsonPath.<String>read(body(confirmation), "$.code")).isEqualTo("LEGAL_AREA_NOT_COVERED");

        // Utility statements: no legal deadline (decision 200).
        String run = body(post("/api/v1/statement-runs", """
                {"propertyId": %d, "periodFrom": "%s", "periodTo": "%s"}
                """.formatted(property, start, start.plusYears(1).minusDays(1))));
        assertThat(JsonPath.<String>read(run, "$.deadline")).isNull();
        assertThat(JsonPath.<String>read(run, "$.jurisdiction")).isEqualTo("AT");
        assertThat(JsonPath.<List<Integer>>read(body(get("/api/v1/statement-deadlines")), "$[*].propertyId"))
                .doesNotContain((int) property);

        // Heating: any consumption share (decision 201).
        assertThat(post("/api/v1/properties/" + property + "/heating-setups", """
                {"validFrom": "%s", "system": "HEATING", "fuel": "GAS", "heatingMeterType": "HEATING",
                 "heatingPercent": 100}
                """.formatted(start))).hasStatus(HttpStatus.CREATED);
    }

    @Test
    void aGermanPropertyKeepsItsLegalRules() {
        long property = property("DE", "10969", "Berlin");
        long lease = lease(property);
        String details = body(get("/api/v1/leases/" + lease));
        assertThat(JsonPath.<String>read(details, "$.jurisdiction")).isEqualTo("DE");
        assertThat(JsonPath.<Boolean>read(details, "$.depositAboveLimit")).isTrue();
        MvcTestResult heating = post("/api/v1/properties/" + property + "/heating-setups", """
                {"validFrom": "%s", "system": "HEATING", "fuel": "GAS", "heatingMeterType": "HEATING",
                 "heatingPercent": 100}
                """.formatted(start));
        assertThat(heating).hasStatus(HttpStatus.BAD_REQUEST);
        String run = body(post("/api/v1/statement-runs", """
                {"propertyId": %d, "periodFrom": "%s", "periodTo": "%s"}
                """.formatted(property, start, start.plusYears(1).minusDays(1))));
        assertThat(JsonPath.<String>read(run, "$.deadline")).isEqualTo(start.plusYears(2).minusDays(1).toString());
    }

    @Test
    void otherCountriesAreFrameworkAndBuildingsLieInTheCountryOfTheirProperty() {
        long property = property("NL", "1011 AB", "Amsterdam");
        assertThat(JsonPath.<String>read(body(get("/api/v1/properties/" + property)), "$.jurisdiction"))
                .isEqualTo("OTHER");
        MvcTestResult building = post("/api/v1/properties/" + property + "/buildings", """
                {"name": "Haus B", "address": {"street": "Lindenstraße", "houseNumber": "2",
                 "zipCode": "10969", "city": "Berlin", "countryCode": "DE"}}
                """);
        assertThat(building).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(body(building)).contains("SameCountryAsProperty");
    }

    @Test
    void aProcessSkipsStepsWhoseActionIsNotCovered() {
        long property = property("CH", "8001", "Zürich");
        long lease = lease(property);
        String started = body(post("/api/v1/processes", """
                {"templateCode": "NEW_LETTING", "objectType": "LEASE", "objectId": %d}
                """.formatted(lease)));
        List<String> skipped = JsonPath.read(started, "$.steps[?(@.status == 'SKIPPED')].skipReason");
        assertThat(skipped).isNotEmpty().allMatch(r -> r.contains("Switzerland") || r.contains("Schweiz"));
    }

    private MvcTestResult get(String uri) {
        return mvc.get().uri(uri).header(HttpHeaders.AUTHORIZATION, "Bearer " + tokens.forSubject(manager.subject())).exchange();
    }

    private MvcTestResult post(String uri, String json) {
        return mvc.post().uri(uri).header(HttpHeaders.AUTHORIZATION, "Bearer " + tokens.forSubject(manager.subject()))
                .contentType(MediaType.APPLICATION_JSON).content(json.getBytes(StandardCharsets.UTF_8)).exchange();
    }

    private static long id(MvcTestResult result) {
        assertThat(result).hasStatus(HttpStatus.CREATED);
        return ((Number) JsonPath.read(body(result), "$.id")).longValue();
    }

    private static String body(MvcTestResult result) {
        return new String(result.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8);
    }
}
