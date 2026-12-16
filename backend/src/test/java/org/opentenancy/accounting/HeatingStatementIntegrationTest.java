package org.opentenancy.accounting;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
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
 * Heating costs per HeizkostenV from setup, meters, readings and bills to the statements (requirement 028), with the
 * reference example of {@code phase-6.md}: A 1,828.00, B 2,910.00, C1 758.63, C2 503.37.
 */
@IntegrationTest
class HeatingStatementIntegrationTest {

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private TestDatabase database;

    @Autowired
    private TestTokens tokens;

    private TestUser manager;
    private TestUser accountant;
    private long propertyId;
    private long building;
    private long heatingCostType;

    @BeforeEach
    void setUp() {
        long tenant = database.createOrganization("Heating " + UUID.randomUUID());
        manager = database.createUser(tenant, "MANAGER");
        accountant = database.createUser(tenant, "ACCOUNTANT");
        propertyId = id(post(manager, "/api/v1/properties", """
                {"name": "Lindenhof", "address": {"street": "Lindenstraße", "houseNumber": "12",
                 "zipCode": "10969", "city": "Berlin"}}
                """));
        building = ((Number) JsonPath.read(body(get(manager, "/api/v1/properties/" + propertyId)),
                "$.buildings[0].id")).longValue();
        heatingCostType = JsonPath.<List<Number>>read(body(get(manager, "/api/v1/cost-types")),
                "$[?(@.code == 'BETRKV_06_HEATING_HOT_WATER')].id").getFirst().longValue();
    }

    @Test
    void referenceExampleWithTenantChangeFromReadingsToLetter() {
        long a = unit("A", 60);
        long b = unit("B", 90);
        long c = unit("C", 50);
        long leaseA = lease(a, "Alpha", "2024-01-01", null);
        long leaseB = lease(b, "Beta", "2024-01-01", null);
        long leaseC1 = lease(c, "Gamma", "2024-01-01", "2025-06-30");
        long leaseC2 = lease(c, "Delta", "2025-07-01", null);
        readings(a, "HEAT_COST_ALLOCATOR", "UNITS", Map.of("2025-01-01", 0, "2025-12-31", 1200));
        readings(b, "HEAT_COST_ALLOCATOR", "UNITS", Map.of("2025-01-01", 0, "2025-12-31", 2000));
        readings(c, "HEAT_COST_ALLOCATOR", "UNITS", Map.of("2025-01-01", 0, "2025-06-30", 500, "2025-12-31", 800));
        readings(a, "HOT_WATER", "M3", Map.of("2025-01-01", 100, "2025-12-31", 120));
        readings(b, "HOT_WATER", "M3", Map.of("2025-01-01", 200, "2025-12-31", 230));
        readings(c, "HOT_WATER", "M3", Map.of("2025-01-01", 50, "2025-06-30", 56, "2025-12-31", 60));
        long heatMeter = meter(null, "HEATING", "KWH");
        reading(heatMeter, "2025-01-01", 10000);
        reading(heatMeter, "2025-12-31", 16000);

        // 80 % is above the HeizkostenV range; staff without STATEMENT_PREPARE cannot set up.
        TestUser reader = database.createUser(manager.tenantId(), "READONLY");
        String setup = """
                {"validFrom": "2025-01-01", "system": "COMBINED", "fuel": "GAS",
                 "heatingMeterType": "HEAT_COST_ALLOCATOR", "heatingPercent": %d, "hotWaterPercent": 70,
                 "hotWaterHeatMeterId": %d}
                """;
        assertThat(post(accountant, "/api/v1/properties/" + propertyId + "/heating-setups",
                setup.formatted(80, heatMeter))).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(post(reader, "/api/v1/properties/" + propertyId + "/heating-setups",
                setup.formatted(70, heatMeter))).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(post(accountant, "/api/v1/properties/" + propertyId + "/heating-setups",
                setup.formatted(70, heatMeter))).hasStatus(HttpStatus.CREATED);
        assertThat(post(manager, "/api/v1/properties/" + propertyId + "/allocation-rules", """
                {"costTypeId": %d, "allocationKey": "HEATING_COSTS", "unitScope": "ALL", "validFrom": "2025-01-01"}
                """.formatted(heatingCostType))).hasStatus(HttpStatus.CREATED);
        // Gas 30,000 kWh; CO₂ 2,000 kg on 200 m² = 10 kg/m² → tenants bear all CO₂ costs (no deduction).
        bill("5400.00", "30000", "2000", "110.00");
        bill("600.00", null, null, null);

        long run = id(post(accountant, "/api/v1/statement-runs", """
                {"propertyId": %d, "periodFrom": "2025-01-01", "periodTo": "2025-12-31"}
                """.formatted(propertyId)));
        String calculated = body(post(accountant, "/api/v1/statement-runs/" + run + "/calculation", ""));
        assertThat(JsonPath.<List<?>>read(calculated, "$.warnings[?(@.group != 'PLAUSIBILITY')]")).isEmpty();
        assertThat(((Number) JsonPath.read(calculated, "$.heating.hotWaterCosts")).doubleValue()).isEqualTo(1200.0);
        assertThat(((Number) JsonPath.read(calculated, "$.heating.heatingConsumptionRate")).doubleValue())
                .isEqualTo(0.84);
        assertThat(JsonPath.<Integer>read(calculated, "$.heating.co2TenantPercent")).isEqualTo(100);

        String statements = body(get(accountant, "/api/v1/statement-runs/" + run + "/statements"));
        assertThat(heatingAmount(statements, leaseA)).isEqualTo("1828.00");
        assertThat(heatingAmount(statements, leaseB)).isEqualTo("2910.00");
        assertThat(heatingAmount(statements, leaseC1)).isEqualTo("758.63");
        assertThat(heatingAmount(statements, leaseC2)).isEqualTo("503.37");
        long statementC1 = statementId(statements, leaseC1);
        String details = body(get(accountant, "/api/v1/statements/" + statementC1));
        assertThat(((Number) JsonPath.read(details, "$.lines[0].heating.heatingConsumption")).doubleValue())
                .isEqualTo(420.0);
        assertThat(((Number) JsonPath.read(details, "$.lines[0].heating.hotWaterArea")).doubleValue())
                .isEqualTo(44.63);
        assertThat(JsonPath.<String>read(details, "$.lines[0].allocationKey")).isEqualTo("HEATING_COSTS");

        // The letter explains the split and the tenant's parts.
        int version = JsonPath.read(body(get(accountant, "/api/v1/statement-runs/" + run)), "$.version");
        assertThat(post(accountant, "/api/v1/statement-runs/" + run + "/finalization",
                "{\"version\": " + version + "}")).hasStatusOk();
        // Finalizing calculates again, so the statements are new.
        long finalC1 = statementId(body(get(accountant, "/api/v1/statement-runs/" + run + "/statements")), leaseC1);
        String letter = text(get(accountant, "/api/v1/statements/" + finalC1 + "/letter"));
        // The heating page (requirement 075): system costs, the split and the tenant's parts as formulas.
        assertThat(letter).contains("Heizung und Warmwasser", "davon Warmwasser (20 %, nach § 9 HeizkostenV) 1.200,00 €",
                "davon Heizung 4.800,00 €", "× 500 Einh. 420,00 €", "Ihre Heiz- und Warmwasserkosten 758,63 €");
    }

    private static String text(MvcTestResult result) {
        assertThat(result).hasStatusOk();
        try (var document = org.apache.pdfbox.Loader.loadPDF(result.getResponse().getContentAsByteArray())) {
            return new org.apache.pdfbox.text.PDFTextStripper().getText(document)
                    .replaceAll("[\\s\\u00A0\\u202F]+", " ");
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    @Test
    void missingSetupAndInterimReadingAreReported() {
        long a = unit("A", 60);
        long b = unit("B", 50);
        lease(a, "Alpha", "2024-01-01", null);
        lease(b, "Gamma", "2024-01-01", "2025-06-30");
        lease(b, "Delta", "2025-07-01", null);
        readings(a, "HEAT_COST_ALLOCATOR", "UNITS", Map.of("2025-01-01", 0, "2025-12-31", 1200));
        readings(b, "HEAT_COST_ALLOCATOR", "UNITS", Map.of("2025-01-01", 0, "2025-12-31", 800));
        assertThat(post(manager, "/api/v1/properties/" + propertyId + "/allocation-rules", """
                {"costTypeId": %d, "allocationKey": "HEATING_COSTS", "unitScope": "ALL", "validFrom": "2025-01-01"}
                """.formatted(heatingCostType))).hasStatus(HttpStatus.CREATED);
        bill("3000.00", null, null, null);
        long run = id(post(accountant, "/api/v1/statement-runs", """
                {"propertyId": %d, "periodFrom": "2025-01-01", "periodTo": "2025-12-31"}
                """.formatted(propertyId)));

        assertThat(post(accountant, "/api/v1/statement-runs/" + run + "/calculation", "")).hasStatusOk().bodyJson()
                .extractingPath("$.warnings[*].code").asArray().contains("HEATING_SETUP_MISSING");

        assertThat(post(accountant, "/api/v1/properties/" + propertyId + "/heating-setups", """
                {"validFrom": "2025-01-01", "system": "HEATING", "fuel": "DISTRICT_HEATING",
                 "heatingMeterType": "HEAT_COST_ALLOCATOR", "heatingPercent": 70}
                """)).hasStatus(HttpStatus.CREATED);
        assertThat(post(accountant, "/api/v1/statement-runs/" + run + "/calculation", "")).hasStatusOk().bodyJson()
                .extractingPath("$.warnings[?(@.group != 'PLAUSIBILITY')].code").asArray()
                // Requirement 213: the change reading is 180 days from the nearest one – an error as well.
                .containsExactlyInAnyOrder("INTERIM_READING_MISSING", "READING_MISSING");
    }

    /**
     * Requirement 213 (decision 603): oil without opening and closing stock is an error that blocks step 2 until
     * accepted with a note; the calculation then takes the fuel bills of the period as they are (2,400.00).
     */
    @Test
    void oilWithoutStockBlocksUntilAccepted() {
        long a = unit("A", 100);
        lease(a, "Alpha", "2024-01-01", null);
        readings(a, "HEAT_COST_ALLOCATOR", "UNITS", Map.of("2025-01-01", 0, "2025-12-31", 1000));
        assertThat(post(accountant, "/api/v1/properties/" + propertyId + "/heating-setups", """
                {"validFrom": "2025-01-01", "system": "HEATING", "fuel": "OIL",
                 "heatingMeterType": "HEAT_COST_ALLOCATOR", "heatingPercent": 70}
                """)).hasStatus(HttpStatus.CREATED);
        assertThat(post(manager, "/api/v1/properties/" + propertyId + "/allocation-rules", """
                {"costTypeId": %d, "allocationKey": "HEATING_COSTS", "unitScope": "ALL", "validFrom": "2025-01-01"}
                """.formatted(heatingCostType))).hasStatus(HttpStatus.CREATED);
        oil("2024-10-01", "3000", "3000.00");
        oil("2025-03-01", "2000", "2400.00");
        long run = id(post(accountant, "/api/v1/statement-runs", """
                {"propertyId": %d, "periodFrom": "2025-01-01", "periodTo": "2025-12-31"}
                """.formatted(propertyId)));

        String findings = body(get(accountant, "/api/v1/statement-runs/" + run + "/completeness"));
        List<String> stock = JsonPath.read(findings, "$[?(@.code == 'FUEL_STOCK_MISSING')].subject");
        assertThat(stock).hasSize(1);
        assertThat(JsonPath.<List<String>>read(findings, "$[?(@.code == 'FUEL_STOCK_MISSING')].severity"))
                .containsExactly("ERROR");
        assertThat(JsonPath.<List<String>>read(findings, "$[?(@.code == 'FUEL_STOCK_MISSING')].group"))
                .containsExactly("HEATING");
        assertThat(JsonPath.<List<Boolean>>read(findings, "$[?(@.code == 'FUEL_STOCK_MISSING')].blocking"))
                .containsExactly(true);

        assertThat(put(accountant, "/api/v1/statement-runs/" + run + "/checks/" + stock.getFirst(),
                "{\"note\": \"Tank not measured at the start\"}")).hasStatusOk();
        findings = body(get(accountant, "/api/v1/statement-runs/" + run + "/completeness"));
        assertThat(JsonPath.<List<Object>>read(findings, "$[?(@.blocking == true)]")).isEmpty();

        String calculated = body(post(accountant, "/api/v1/statement-runs/" + run + "/calculation", ""));
        assertThat(((Number) JsonPath.read(calculated, "$.heating.totalCosts")).doubleValue()).isEqualTo(2400.0);
    }

    @Test
    void oilIsValuedFromTheStock() {
        long a = unit("A", 100);
        lease(a, "Alpha", "2024-01-01", null);
        readings(a, "HEAT_COST_ALLOCATOR", "UNITS", Map.of("2025-01-01", 0, "2025-12-31", 1000));
        assertThat(post(accountant, "/api/v1/properties/" + propertyId + "/heating-setups", """
                {"validFrom": "2025-01-01", "system": "HEATING", "fuel": "OIL",
                 "heatingMeterType": "HEAT_COST_ALLOCATOR", "heatingPercent": 70}
                """)).hasStatus(HttpStatus.CREATED);
        assertThat(post(manager, "/api/v1/properties/" + propertyId + "/allocation-rules", """
                {"costTypeId": %d, "allocationKey": "HEATING_COSTS", "unitScope": "ALL", "validFrom": "2025-01-01"}
                """.formatted(heatingCostType))).hasStatus(HttpStatus.CREATED);
        // October 2024: 3,000 l for 3,000.00 €; March 2025: 2,000 l for 2,400.00 €. Stock 2,000 l on 31.12.2024,
        // 1,500 l on 31.12.2025: 2,000 + 2,000 − 1,500 = 2,500 l consumed = 2,000 × 1.00 + 500 × 1.20 = 2,600.00 €.
        oil("2024-10-01", "3000", "3000.00");
        oil("2025-03-01", "2000", "2400.00");
        stock("2024-12-31", "2000");
        stock("2025-12-31", "1500");
        long run = id(post(accountant, "/api/v1/statement-runs", """
                {"propertyId": %d, "periodFrom": "2025-01-01", "periodTo": "2025-12-31"}
                """.formatted(propertyId)));

        String calculated = body(post(accountant, "/api/v1/statement-runs/" + run + "/calculation", ""));
        assertThat(((Number) JsonPath.read(calculated, "$.heating.totalCosts")).doubleValue()).isEqualTo(2600.0);
        // Oil bills without CO₂ figures: the split cannot be applied.
        assertThat(JsonPath.<List<String>>read(calculated, "$.warnings[?(@.group != 'PLAUSIBILITY')].code")).containsExactly("CO2_MISSING");
    }

    private String heatingAmount(String statements, long leaseId) {
        long statement = statementId(statements, leaseId);
        String details = body(get(accountant, "/api/v1/statements/" + statement));
        List<Number> amounts = JsonPath.read(details, "$.lines[?(@.allocationKey == 'HEATING_COSTS')].amount");
        return String.format(java.util.Locale.ROOT, "%.2f", amounts.getFirst().doubleValue());
    }

    private static long statementId(String statements, long leaseId) {
        List<Number> ids = JsonPath.read(statements, "$[?(@.leaseId == " + leaseId + ")].id");
        return ids.getFirst().longValue();
    }

    private long unit(String name, int area) {
        return id(post(manager, "/api/v1/properties/" + propertyId + "/units", """
                {"type": "APARTMENT", "name": "%s", "buildingId": %d, "areaSqm": %d}
                """.formatted(name, building, area)));
    }

    private long lease(long unit, String tenantName, String start, String end) {
        long contact = id(post(manager, "/api/v1/contacts",
                "{\"kind\": \"PERSON\", \"firstName\": \"Test\", \"lastName\": \"" + tenantName + "\"}"));
        return id(post(manager, "/api/v1/leases", """
                {"propertyId": %d, "unitIds": [%d], "usage": "RESIDENTIAL", "startDate": "%s", "endDate": %s,
                 "rentType": "STANDARD", "numberOfPersons": 1, "parties": [{"contactId": %d, "role": "TENANT"}],
                 "rentComponents": [{"type": "BASE_RENT", "amount": 500.00},
                                    {"type": "HEATING_PREPAYMENT", "amount": 100.00}], "activate": true}
                """.formatted(propertyId, unit, start, end == null ? "null" : "\"" + end + "\"", contact)));
    }

    private long meter(Long unitId, String type, String measurementUnit) {
        return id(post(manager, "/api/v1/properties/" + propertyId + "/meters", """
                {"%s": %d, "officialId": "M-%s", "type": "%s", "measurementUnit": "%s"}
                """.formatted(unitId == null ? "buildingId" : "unitId", unitId == null ? building : unitId,
                UUID.randomUUID(), type, measurementUnit)));
    }

    private void readings(long unitId, String type, String measurementUnit, Map<String, Integer> values) {
        long meter = meter(unitId, type, measurementUnit);
        values.entrySet().stream().sorted(Map.Entry.comparingByKey())
                .forEach(e -> reading(meter, e.getKey(), e.getValue()));
    }

    private void reading(long meter, String date, int value) {
        assertThat(post(accountant, "/api/v1/meters/" + meter + "/readings", """
                {"readingDate": "%s", "value": %d, "reason": "REGULAR"}
                """.formatted(date, value))).hasStatus(HttpStatus.CREATED);
    }

    private void bill(String amount, String energy, String co2Kg, String co2Costs) {
        id(post(accountant, "/api/v1/bills", """
                {"propertyId": %d, "costTypeId": %d, "invoiceDate": "2026-01-15", "servicePeriodFrom": "2025-01-01",
                 "servicePeriodTo": "2025-12-31", "grossAmount": %s, "apportionableAmount": %s,
                 "fuelEnergyKwh": %s, "co2Kg": %s, "co2Costs": %s}
                """.formatted(propertyId, heatingCostType, amount, amount, energy, co2Kg, co2Costs)));
    }

    private void oil(String date, String litres, String amount) {
        id(post(accountant, "/api/v1/bills", """
                {"propertyId": %d, "costTypeId": %d, "invoiceDate": "%s", "grossAmount": %s,
                 "apportionableAmount": %s, "fuelQuantity": %s}
                """.formatted(propertyId, heatingCostType, date, amount, amount, litres)));
    }

    private void stock(String date, String quantity) {
        assertThat(post(accountant, "/api/v1/properties/" + propertyId + "/fuel-stocks", """
                {"date": "%s", "quantity": %s}
                """.formatted(date, quantity))).hasStatus(HttpStatus.CREATED);
    }

    private MvcTestResult get(TestUser user, String uri) {
        return mvc.get().uri(uri).header(HttpHeaders.AUTHORIZATION, "Bearer " + tokens.forSubject(user.subject()))
                .exchange();
    }

    private MvcTestResult post(TestUser user, String uri, String json) {
        return mvc.post().uri(uri).header(HttpHeaders.AUTHORIZATION, "Bearer " + tokens.forSubject(user.subject()))
                .contentType(MediaType.APPLICATION_JSON).content(json.getBytes(StandardCharsets.UTF_8)).exchange();
    }

    private MvcTestResult put(TestUser user, String uri, String json) {
        return mvc.put().uri(uri).header(HttpHeaders.AUTHORIZATION, "Bearer " + tokens.forSubject(user.subject()))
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
