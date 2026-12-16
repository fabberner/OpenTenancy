package org.opentenancy.tenancy;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import org.opentenancy.IntegrationTest;
import org.opentenancy.TestDatabase;
import org.opentenancy.TestDatabase.TestUser;
import org.opentenancy.TestJwtConfiguration.TestTokens;
import org.opentenancy.templates.DocumentType;
import org.opentenancy.templates.GoldenText;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * Lease contracts (requirement 065) with the reference example of {@code requirements/phase-11.md}: Lindenhof W5,
 * 58.40 m², tenants Anna and Ben Weber from 01.02.2027, base rent 680.00, prepayments 140.00 and 90.00, deposit
 * 2,040.00.
 */
@IntegrationTest
class LeaseContractIntegrationTest {

    private static final String REQUEST = """
            {"clauses": ["SMALL_REPAIRS", "PETS", "COSMETIC_REPAIRS"],
             "condition": {"state": "RENOVATED", "text": "frisch gestrichen", "equipment": ["Einbauküche"],
                           "keys": [{"kind": "Wohnungsschlüssel", "count": 2}]}}
            """;

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private TestDatabase database;

    @Autowired
    private TestTokens tokens;

    private TestUser manager;
    private TestUser accountant;
    private long property;
    private long lease;
    private String organization;

    @BeforeEach
    void setUp() {
        organization = "Contracts " + UUID.randomUUID();
        long tenant = database.createOrganization(organization);
        manager = database.createUser(tenant, "MANAGER");
        accountant = database.createUser(tenant, "ACCOUNTANT");
        property = property("DE", "10969", "Berlin");
        lease = lease(property, "STANDARD", null);
    }

    private long property(String country, String zip, String city) {
        long id = id(post(manager, "/api/v1/properties", """
                {"name": "Lindenhof %s", "address": {"street": "Lindenstraße", "houseNumber": "12",
                 "zipCode": "%s", "city": "%s", "countryCode": "%s"}}
                """.formatted(UUID.randomUUID(), zip, city, country)));
        long owner = id(post(manager, "/api/v1/contacts", """
                {"kind": "PERSON", "firstName": "Olivia", "lastName": "Ahorn"}
                """));
        assertThat(post(manager, "/api/v1/properties/" + id + "/ownerships", """
                {"ownerContactId": %d, "shareNumerator": 1, "shareDenominator": 1}
                """.formatted(owner))).hasStatus(HttpStatus.CREATED);
        String iban = switch (country) {
            case "DE" -> "DE02120300000000202051";
            case "CH" -> "CH9300762011623852957";
            default -> "AT611904300234573201";
        };
        assertThat(post(accountant, "/api/v1/bank-accounts", """
                {"name": "Mietkonto Lindenhof", "iban": "%s", "propertyIds": [%d]}
                """.formatted(iban, id))).hasStatus(HttpStatus.CREATED);
        return id;
    }

    private long lease(long propertyId, String rentType, String endDate) {
        long building = ((Number) JsonPath.read(body(get(manager, "/api/v1/properties/" + propertyId)),
                "$.buildings[0].id")).longValue();
        long unit = id(post(manager, "/api/v1/properties/" + propertyId + "/units", """
                {"type": "APARTMENT", "name": "W5 %s", "buildingId": %d, "floor": "2. OG", "areaSqm": 58.40,
                 "numberOfRooms": 2}
                """.formatted(UUID.randomUUID().toString().substring(0, 4), building)));
        long anna = id(post(manager, "/api/v1/contacts", """
                {"kind": "PERSON", "firstName": "Anna", "lastName": "Weber"}
                """));
        long ben = id(post(manager, "/api/v1/contacts", """
                {"kind": "PERSON", "firstName": "Ben", "lastName": "Weber"}
                """));
        boolean index = "INDEX".equals(rentType);
        return id(post(manager, "/api/v1/leases", """
                {"propertyId": %d, "unitIds": [%d], "usage": "RESIDENTIAL", "startDate": "2027-02-01",
                 "endDate": %s, "noticePeriodMonths": 3, "rentType": "%s",
                 "indexBaseMonth": %s, "indexBaseValue": %s,
                 "parties": [{"contactId": %d, "role": "TENANT"}, {"contactId": %d, "role": "TENANT"}],
                 "rentComponents": [{"type": "BASE_RENT", "amount": 680.00},
                                    {"type": "UTILITY_PREPAYMENT", "amount": 140.00},
                                    {"type": "HEATING_PREPAYMENT", "amount": 90.00}],
                 "deposit": {"type": "CASH", "amount": 2040.00}, "activate": false}
                """.formatted(propertyId, unit, endDate == null ? "null" : "\"" + endDate + "\"", rentType,
                index ? "\"2026-10-01\"" : "null", index ? "121.5" : "null", anna, ben)));
    }

    @Test
    void theContractShowsTheHandCalculatedAmountsOfTheReferenceExample() throws IOException {
        String draft = body(get(manager, "/api/v1/leases/" + lease + "/contract-draft"));
        assertThat(JsonPath.<List<String>>read(draft, "$.gaps")).isEmpty();
        assertThat(JsonPath.<String>read(draft, "$.jurisdiction")).isEqualTo("DE");
        assertThat(JsonPath.<List<String>>read(draft, "$.clauses[?(@.optional == true)].clause"))
                .contains("COSMETIC_REPAIRS", "SMALL_REPAIRS", "PETS", "TERMINATION_WAIVER");

        MvcTestResult preview = post(manager, "/api/v1/leases/" + lease + "/contracts/preview", REQUEST);
        assertThat(preview).hasStatusOk();
        String text = text(preview.getResponse().getContentAsByteArray());
        // Rent: 680.00 + 140.00 + 90.00 = 910.00; 680.00 / 58.40 m² = 11.6438 → 11.64 €/m².
        assertThat(text).contains("680,00 €", "140,00 €", "90,00 €", "910,00 €", "11,64 €")
                // Deposit 2,040.00 = 3 × 680.00, in three instalments of 680.00 (§ 551 BGB).
                .contains("2.040,00 €", "Teilzahlung beträgt 680,00 €")
                // Small repairs: 680.00 × 12 × 8 % = 652.80 per year, 100.00 per repair.
                .contains("100,00 € je Reparatur", "652,80 €")
                .contains("Ahorn, Olivia", "Weber, Anna", "Mietkonto Lindenhof", "DE02 1203 0000 0000 2020 51")
                .contains("renoviert", "2 × Wohnungsschlüssel", "Einbauküche")
                .contains("Schönheitsreparaturen während der Mietzeit", "Kleintiere")
                .contains("unbestimmte Zeit").doesNotContain("Kein rechtlich geprüfter Text");
        // Requirement 217, L38: the text of the contract stays as it is.
        golden(DocumentType.LEASE_CONTRACT_DE, lease, preview.getResponse().getContentAsByteArray());
    }

    @Test
    void cosmeticRepairsNeedARenovatedFlatAndFixedTermsAReason() throws IOException {
        String notRenovated = REQUEST.replace("\"RENOVATED\"", "\"NOT_RENOVATED\"");
        String text = text(post(manager, "/api/v1/leases/" + lease + "/contracts/preview", notRenovated)
                .getResponse().getContentAsByteArray());
        assertThat(text).contains("Die Schönheitsreparaturen trägt der Vermieter")
                .doesNotContain("Schönheitsreparaturen während der Mietzeit");

        long fixed = lease(property, "STANDARD", "2030-01-31");
        assertThat(post(manager, "/api/v1/leases/" + fixed + "/contracts/preview", REQUEST))
                .hasStatus(HttpStatus.BAD_REQUEST);
        String withReason = text(post(manager, "/api/v1/leases/" + fixed + "/contracts/preview",
                REQUEST.replace("{\"clauses\"", "{\"fixedTermReason\": \"OWN_USE\", \"clauses\""))
                .getResponse().getContentAsByteArray());
        assertThat(withReason).contains("befristet", "für sich, seine Familienangehörigen");
    }

    @Test
    void anIndexLeaseGetsTheIndexClause() throws IOException {
        long index = lease(property, "INDEX", null);
        String text = text(post(manager, "/api/v1/leases/" + index + "/contracts/preview", REQUEST)
                .getResponse().getContentAsByteArray());
        assertThat(text).contains("Verbraucherpreisindex", "121,5");
    }

    @Test
    void generatingStoresTheContractAndSigningSetsTheContractDate() {
        MvcTestResult created = post(manager, "/api/v1/leases/" + lease + "/contracts", REQUEST);
        assertThat(created).hasStatus(HttpStatus.CREATED);
        long contract = ((Number) JsonPath.read(body(created), "$.id")).longValue();
        assertThat(JsonPath.<Integer>read(body(created), "$.documentId")).isNotNull();
        // A second generation before signing is a new version (decision 217).
        assertThat(post(manager, "/api/v1/leases/" + lease + "/contracts", REQUEST)).hasStatus(HttpStatus.CREATED);
        assertThat(JsonPath.<List<Object>>read(body(get(manager, "/api/v1/leases/" + lease + "/contract-draft")),
                "$.contracts")).hasSize(2);

        assertThat(put(manager, "/api/v1/leases/" + lease + "/contracts/" + contract + "/signed", """
                {"signedOn": "2026-11-20", "version": 0}
                """)).hasStatusOk();
        assertThat(JsonPath.<String>read(body(get(manager, "/api/v1/leases/" + lease)), "$.contractDate"))
                .isEqualTo("2026-11-20");
        MvcTestResult again = post(manager, "/api/v1/leases/" + lease + "/contracts", REQUEST);
        assertThat(again).hasStatus(HttpStatus.CONFLICT);
        assertThat(JsonPath.<String>read(body(again), "$.code")).isEqualTo("LEASE_CONTRACT_SIGNED");
    }

    @Test
    void missingDataAndPermissionsAreRefused() {
        long withoutAccount = id(post(manager, "/api/v1/properties", """
                {"name": "Ohne Eigentümer", "address": {"street": "Weg", "houseNumber": "1", "zipCode": "10115",
                 "city": "Berlin"}}
                """));
        long incomplete = lease(withoutAccount, "STANDARD", null);
        assertThat(JsonPath.<List<String>>read(body(get(manager, "/api/v1/leases/" + incomplete
                + "/contract-draft")), "$.gaps")).contains("NO_OWNER");
        MvcTestResult refused = post(manager, "/api/v1/leases/" + incomplete + "/contracts", REQUEST);
        assertThat(refused).hasStatus(HttpStatus.CONFLICT);
        assertThat(JsonPath.<String>read(body(refused), "$.code")).isEqualTo("LEASE_CONTRACT_INCOMPLETE");
        // Accountants write letters but do not see contact details (decision 208).
        assertThat(post(accountant, "/api/v1/leases/" + lease + "/contracts", REQUEST))
                .hasStatus(HttpStatus.FORBIDDEN);
    }

    @Test
    void anAustrianLeaseGetsTheFrameworkTemplate() throws IOException {
        long vienna = property("AT", "1060", "Wien");
        long austrian = lease(vienna, "STANDARD", null);
        String draft = body(get(manager, "/api/v1/leases/" + austrian + "/contract-draft"));
        assertThat(JsonPath.<String>read(draft, "$.jurisdiction")).isEqualTo("AT");
        assertThat(JsonPath.<List<Object>>read(draft, "$.clauses")).isEmpty();
        byte[] pdf = post(manager, "/api/v1/leases/" + austrian + "/contracts/preview", REQUEST).getResponse()
                .getContentAsByteArray();
        assertThat(text(pdf)).contains("Kein rechtlich geprüfter Text für Österreich", "680,00 €")
                .doesNotContain("§ 551", "Schönheitsreparaturen während der Mietzeit");
        golden(DocumentType.LEASE_CONTRACT_AT, austrian, pdf);

        // The same for Switzerland (requirement 217, L38: its golden text).
        long swiss = lease(property("CH", "8001", "Zürich"), "STANDARD", null);
        golden(DocumentType.LEASE_CONTRACT_CH, swiss, post(manager, "/api/v1/leases/" + swiss
                + "/contracts/preview", REQUEST).getResponse().getContentAsByteArray());
    }

    /** The unit names carry a random suffix; the organization too. */
    private void golden(DocumentType type, long leaseId, byte[] pdf) {
        String unit = JsonPath.read(body(get(manager, "/api/v1/leases/" + leaseId)), "$.units[0].name");
        GoldenText.assertMatches(type, "de", pdf, GoldenText.values(
                Map.of("organization", organization, "unit", unit),
                GoldenText.dates("today", LocalDate.now(ZoneId.of("Europe/Berlin")))));
    }

    private static String text(byte[] pdf) throws IOException {
        try (PDDocument document = Loader.loadPDF(pdf)) {
            PDFTextStripper stripper = new PDFTextStripper();
            stripper.setSortByPosition(true);
            return stripper.getText(document).replace('\u00a0', ' ').replaceAll("\\s+", " ");
        }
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
        return new String(result.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8);
    }
}
