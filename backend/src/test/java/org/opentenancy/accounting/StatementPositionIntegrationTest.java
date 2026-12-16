package org.opentenancy.accounting;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.UnsupportedEncodingException;
import java.util.List;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import org.opentenancy.IntegrationTest;
import org.opentenancy.TestDatabase;
import org.opentenancy.TestDatabase.TestUser;
import org.opentenancy.TestJwtConfiguration.TestTokens;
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
 * Statement positions and mixed keys (requirement 074) with the layout example: the apartment W1 has 72 of 420 m² and
 * 2 of 14 persons all year 2025 (730 of 5,110 person-days). Water 1,825.00 € and sewage 1,460.00 € by persons:
 * 1,825.00 × 730 ÷ 5,110 = 260.714… → 260.71 and 1,460.00 × 730 ÷ 5,110 = 208.571… → 208.57, so the position
 * "Wasser und Abwasser" shows 469.28 € (each cost type rounded on its own line).
 */
@IntegrationTest
class StatementPositionIntegrationTest {

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private TestDatabase database;

    @Autowired
    private TestTokens tokens;

    private TestUser manager;
    private TestUser accountant;
    private long propertyId;
    private long leaseW1;
    private long water;
    private long sewage;

    @BeforeEach
    void createLayoutExample() {
        long tenant = database.createOrganization("Positions " + UUID.randomUUID());
        manager = database.createUser(tenant, "MANAGER");
        accountant = database.createUser(tenant, "ACCOUNTANT");
        propertyId = id(post(manager, "/api/v1/properties", """
                {"name": "Ahornhof", "address": {"street": "Ahornweg", "houseNumber": "7",
                 "zipCode": "10969", "city": "Berlin"}}
                """));
        long building = ((Number) JsonPath.read(body(get(manager, "/api/v1/properties/" + propertyId)),
                "$.buildings[0].id")).longValue();
        leaseW1 = lease(unit(building, "W1", 72), "Winter", 2);
        lease(unit(building, "W2", 348), "Sommer", 12);
        water = costType("BETRKV_02_WATER_SUPPLY");
        sewage = costType("BETRKV_03_SEWAGE");
        bill(water, "1825.00");
        bill(sewage, "1460.00");
    }

    @Test
    void theDefaultGroupsWaterAndSewageAndTheLetterShowsTheSum() throws IOException {
        assertThat(get(manager, "/api/v1/statement-positions")).hasStatusOk().bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.defaultStored").isEqualTo(false);
            json.assertThat().extractingPath("$.positions[1].nameDe").isEqualTo("Wasser und Abwasser");
            json.assertThat().extractingPath("$.positions[1].costTypeIds").asArray()
                    .containsExactly((int) water, (int) sewage);
            json.assertThat().extractingPath("$.positions[1].consistent").isEqualTo(true);
        });

        long statement = finalRun();
        assertThat(get(accountant, "/api/v1/statements/" + statement)).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.lines[*].amount").asArray().containsExactly(260.71, 208.57);
            json.assertThat().extractingPath("$.lines[*].positionNameDe").asArray()
                    .containsExactly("Wasser und Abwasser", "Wasser und Abwasser");
        });
        String letter = text(get(accountant, "/api/v1/statements/" + statement + "/letter"));
        assertThat(letter).contains("Wasser und Abwasser nach Personen",
                "Wasserversorgung 1.825,00 € + Entwässerung 1.460,00 € 3.285,00 € 5.110 Pers.-Tage 730 Pers.-Tage "
                        + "469,28 €");

        // Renamed later: the final statement keeps the old name.
        assertThat(put(accountant, "/api/v1/statement-positions", positions("Frischwasser und Abwasser",
                water, sewage))).hasStatusOk();
        assertThat(get(accountant, "/api/v1/statements/" + statement)).bodyJson()
                .extractingPath("$.lines[0].positionNameDe").isEqualTo("Wasser und Abwasser");
        assertThat(get(accountant, "/api/v1/statement-positions")).bodyJson()
                .extractingPath("$.defaultStored").isEqualTo(true);
    }

    @Test
    void ownPositionsOfAPropertyStayWhenTheDefaultChanges() {
        assertThat(put(manager, "/api/v1/properties/" + propertyId + "/statement-positions",
                list(position("Wasser", water), position("Abwasser", sewage))))
                .hasStatusOk().bodyJson().extractingPath("$.own").isEqualTo(true);
        assertThat(put(accountant, "/api/v1/statement-positions", positions("Alles Wasser", water, sewage)))
                .hasStatusOk();

        assertThat(get(manager, "/api/v1/properties/" + propertyId + "/statement-positions")).bodyJson()
                .satisfies(json -> {
                    json.assertThat().extractingPath("$.own").isEqualTo(true);
                    json.assertThat().extractingPath("$.positions[0].nameDe").isEqualTo("Wasser");
                    json.assertThat().extractingPath("$.positions[1].nameDe").isEqualTo("Abwasser");
                });
        // Cost types not in a position follow at the end, e.g. property tax.
        assertThat(get(manager, "/api/v1/properties/" + propertyId + "/statement-positions")).bodyJson()
                .extractingPath("$.positions[2].nameDe").isEqualTo("Grundsteuer und öffentliche Lasten");

        assertThat(delete(manager, "/api/v1/properties/" + propertyId + "/statement-positions")).hasStatusOk()
                .bodyJson().satisfies(json -> {
                    json.assertThat().extractingPath("$.own").isEqualTo(false);
                    json.assertThat().extractingPath("$.positions[0].nameDe").isEqualTo("Alles Wasser");
                });
        // Each cost type in one position; the settings need the accounting settings permission.
        assertThat(put(accountant, "/api/v1/statement-positions",
                list(position("Wasser", water), position("Nochmal", water))))
                .hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(put(manager, "/api/v1/statement-positions", positions("Wasser", water)))
                .hasStatus(HttpStatus.FORBIDDEN);
    }

    @Test
    void differentKeysInOnePositionAreFlaggedAndListedSeparately() throws IOException {
        assertThat(post(manager, "/api/v1/properties/" + propertyId + "/allocation-rules", """
                {"costTypeId": %d, "allocationKey": "AREA", "unitScope": "ALL", "validFrom": "2025-01-01"}
                """.formatted(sewage))).hasStatus(HttpStatus.CREATED);

        assertThat(get(manager, "/api/v1/properties/" + propertyId + "/statement-positions")).bodyJson()
                .extractingPath("$.positions[1].consistent").isEqualTo(false);
        // Sewage by area: 1,460.00 × 72 ÷ 420 = 250.29; the letter lists both under the heading.
        String letter = text(get(accountant, "/api/v1/statements/" + finalRun() + "/letter"));
        assertThat(letter).contains("Wasser und Abwasser 3.285,00 € 511,00 €",
                "Wasserversorgung nach Personen 1.825,00 € 5.110 Pers.-Tage 730 Pers.-Tage 260,71 €",
                "Entwässerung nach Wohnfläche 1.460,00 € 420,00 m² 72,00 m² 250,29 €");
    }

    /** Requirement 074: 3,285.00 € by 50 % area and 50 % persons gives 281.57 + 234.64 = 516.21 for W1. */
    @Test
    void mixedKey() {
        long other = costType("BETRKV_17_OTHER");
        bill(other, "3285.00");
        String rule = """
                {"costTypeId": %d, "allocationKey": "MIXED", "unitScope": "ALL", "validFrom": "2025-01-01",
                 "parts": [{"allocationKey": "AREA", "percent": 50}, {"allocationKey": "PERSONS", "percent": %s}]}
                """;
        assertThat(post(manager, "/api/v1/properties/" + propertyId + "/allocation-rules",
                rule.formatted(other, "40"))).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(post(manager, "/api/v1/properties/" + propertyId + "/allocation-rules",
                rule.formatted(other, "50"))).hasStatus(HttpStatus.CREATED).bodyJson()
                .extractingPath("$.parts[*].allocationKey").asArray().containsExactly("AREA", "PERSONS");
        // A mixed key is not a default of a cost type.
        assertThat(put(manager, "/api/v1/cost-types/" + other, """
                {"name": "Sonstige", "apportionableByDefault": true, "defaultAllocationKey": "MIXED", "version": 0}
                """)).hasStatus(HttpStatus.BAD_REQUEST);

        long statement = finalRun();
        assertThat(get(accountant, "/api/v1/statements/" + statement)).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.lines[?(@.costTypeId == %d)].amount".formatted(other)).asArray()
                    .containsExactly(281.57, 234.64);
            json.assertThat().extractingPath("$.lines[?(@.costTypeId == %d)].percent".formatted(other)).asArray()
                    .containsExactly(50.0, 50.0);
            json.assertThat().extractingPath("$.statement.totalCosts").isEqualTo(985.49);
        });
    }

    /** Calculates and finalizes the 2025 run; the statement of W1. */
    private long finalRun() {
        long run = id(post(accountant, "/api/v1/statement-runs", """
                {"propertyId": %d, "periodFrom": "2025-01-01", "periodTo": "2025-12-31"}
                """.formatted(propertyId)));
        assertThat(post(accountant, "/api/v1/statement-runs/" + run + "/finalization", "{\"version\": 0}"))
                .hasStatusOk();
        List<Integer> ids = JsonPath.read(body(get(accountant, "/api/v1/statement-runs/" + run + "/statements")),
                "$[?(@.leaseId == %d)].id".formatted(leaseW1));
        return ids.getFirst();
    }

    private static String positions(String name, long... costTypes) {
        return list(position(name, costTypes));
    }

    private static String list(String... positions) {
        return "{\"positions\": [" + String.join(", ", positions) + "]}";
    }

    private static String position(String name, long... costTypes) {
        StringBuilder ids = new StringBuilder();
        for (long id : costTypes) {
            ids.append(ids.isEmpty() ? "" : ", ").append(id);
        }
        return "{\"nameDe\": \"%s\", \"nameEn\": \"%s\", \"costTypeIds\": [%s]}".formatted(name, name, ids);
    }

    private long unit(long building, String name, int area) {
        return id(post(manager, "/api/v1/properties/" + propertyId + "/units", """
                {"type": "APARTMENT", "name": "%s", "buildingId": %d, "areaSqm": %d}
                """.formatted(name, building, area)));
    }

    private long lease(long unit, String tenantName, int persons) {
        long contact = id(post(manager, "/api/v1/contacts",
                "{\"kind\": \"PERSON\", \"firstName\": \"Test\", \"lastName\": \"" + tenantName + "\"}"));
        return id(post(manager, "/api/v1/leases", """
                {"propertyId": %d, "unitIds": [%d], "usage": "RESIDENTIAL", "startDate": "2024-01-01",
                 "rentType": "STANDARD", "numberOfPersons": %d,
                 "parties": [{"contactId": %d, "role": "TENANT"}],
                 "rentComponents": [{"type": "BASE_RENT", "amount": 500.00},
                                    {"type": "UTILITY_PREPAYMENT", "amount": 100.00}], "activate": true}
                """.formatted(propertyId, unit, persons, contact)));
    }

    private long costType(String code) {
        List<Number> ids = JsonPath.read(body(get(manager, "/api/v1/cost-types")), "$[?(@.code == '" + code + "')].id");
        return ids.getFirst().longValue();
    }

    private void bill(long costTypeId, String amount) {
        id(post(accountant, "/api/v1/bills", """
                {"propertyId": %d, "costTypeId": %d, "invoiceDate": "2025-03-01", "servicePeriodFrom": "2025-01-01",
                 "servicePeriodTo": "2025-12-31", "grossAmount": %s, "apportionableAmount": %s}
                """.formatted(propertyId, costTypeId, amount, amount)));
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

    private static String text(MvcTestResult pdf) throws IOException {
        assertThat(pdf).hasStatusOk();
        try (PDDocument document = Loader.loadPDF(pdf.getResponse().getContentAsByteArray())) {
            return new PDFTextStripper().getText(document).replaceAll("[\\s\\u00A0\\u202F]+", " ");
        }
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
