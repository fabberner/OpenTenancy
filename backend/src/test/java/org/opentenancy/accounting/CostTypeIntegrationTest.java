package org.opentenancy.accounting;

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

/** Cost types, allocation rules and co-ownership shares via the REST API (requirement 011). */
@IntegrationTest
class CostTypeIntegrationTest {

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private TestDatabase database;

    @Autowired
    private TestTokens tokens;

    private long tenant;
    private TestUser manager;
    private long propertyId;
    private long flat;
    private long garage;

    @BeforeEach
    void createPropertyWithUnits() {
        tenant = database.createOrganization("Costs " + UUID.randomUUID());
        manager = database.createUser(tenant, "MANAGER");
        propertyId = id(post(manager, "/api/v1/properties", """
                {"name": "Lindenhof", "address": {"street": "Lindenstraße", "houseNumber": "12",
                 "zipCode": "10969", "city": "Berlin"}}
                """));
        long building = ((Number) JsonPath.read(body(get(manager, "/api/v1/properties/" + propertyId)),
                "$.buildings[0].id")).longValue();
        flat = id(post(manager, "/api/v1/properties/" + propertyId + "/units", """
                {"type": "APARTMENT", "name": "WE 01", "buildingId": %d, "areaSqm": 60}
                """.formatted(building)));
        garage = id(post(manager, "/api/v1/properties/" + propertyId + "/units", """
                {"type": "GARAGE", "name": "Garage", "buildingId": %d}
                """.formatted(building)));
    }

    @Test
    void newOrganizationsGetTheBetrKvCatalogueAndOwnTypes() {
        MvcTestResult catalogue = get(manager, "/api/v1/cost-types");
        assertThat(catalogue).bodyJson().satisfies(json -> {
            // 19 types of § 2 BetrKV and smoke detectors plus 8 expenses that are never passed on (requirement 067).
            json.assertThat().extractingPath("$.length()").isEqualTo(27);
            json.assertThat().extractingPath("$[0].expenseGroup").isEqualTo("OPERATING");
            json.assertThat().extractingPath("$[0].taxCategory").isEqualTo("PROPERTY_TAX");
            json.assertThat().extractingPath("$[?(@.code == 'BETRKV_04_HEATING')].expenseGroup").asArray()
                    .containsExactly("HEATING");
            json.assertThat().extractingPath("$[?(@.code == 'MAINTENANCE')].taxCategory").asArray()
                    .containsExactly("MAINTENANCE");
            json.assertThat().extractingPath("$[?(@.code == 'MODERNIZATION')].taxCategory").asArray()
                    .containsExactly("DEPRECIABLE");
            json.assertThat().extractingPath("$[?(@.code == 'MANAGEMENT_FEE')].apportionableGroup").asArray()
                    .containsExactly(false);
            json.assertThat().extractingPath("$[0].code").isEqualTo("BETRKV_01_PUBLIC_CHARGES");
            json.assertThat().extractingPath("$[0].defaultAllocationKey").isEqualTo("AREA");
            json.assertThat().extractingPath("$[?(@.code == 'SMOKE_DETECTOR_RENTAL')].apportionableByDefault")
                    .asArray().containsExactly(false);
        });

        long own = id(post(manager, "/api/v1/cost-types",
                "{\"name\": \"Dachrinnenreinigung\", \"apportionableByDefault\": true, \"defaultAllocationKey\": \"AREA\"}"));
        assertThat(put(manager, "/api/v1/cost-types/" + own, """
                {"name": "Dachrinnenreinigung", "apportionableByDefault": true, "defaultAllocationKey": "UNITS",
                 "active": false, "version": 0}
                """)).hasStatusOk().bodyJson().extractingPath("$.active").isEqualTo(false);
        List<String> codes = JsonPath.read(body(get(manager, "/api/v1/cost-types")),
                "$[?(@.id == %d)].code".formatted(own));
        assertThat(codes.getFirst()).startsWith("CUSTOM_");
        // An own apportionable type is an operating cost by default.
        assertThat(get(manager, "/api/v1/cost-types")).bodyJson()
                .extractingPath("$[?(@.id == %d)].expenseGroup".formatted(own)).asArray().containsExactly("OPERATING");
        assertThat(post(manager, rules(), rule(own, "AREA", "ALL", null, List.of(), "2026-01-01")))
                .hasStatus(HttpStatus.BAD_REQUEST).bodyJson().extractingPath("$.errors[0].code")
                .isEqualTo("CostTypeInactive");
    }

    @Test
    void landlordExpensesCannotBePassedOn() {
        // Requirement 067, decision 226: only operating and heating costs are apportionable.
        assertThat(post(manager, "/api/v1/cost-types", """
                {"name": "Dachsanierung", "apportionableByDefault": true, "defaultAllocationKey": "AREA",
                 "expenseGroup": "MAINTENANCE"}
                """)).hasStatus(HttpStatus.BAD_REQUEST).bodyJson().extractingPath("$.errors[0].code")
                .isEqualTo("NotApportionableGroup");
        long repair = id(post(manager, "/api/v1/cost-types", """
                {"name": "Dachsanierung", "apportionableByDefault": false, "defaultAllocationKey": "DIRECT",
                 "expenseGroup": "MAINTENANCE"}
                """));
        assertThat(get(manager, "/api/v1/cost-types")).bodyJson()
                .extractingPath("$[?(@.id == %d)].taxCategory".formatted(repair)).asArray()
                .containsExactly("MAINTENANCE");
        // Changing the group of an apportionable type is refused as long as it is apportionable by default.
        long own = id(post(manager, "/api/v1/cost-types",
                "{\"name\": \"Dachrinne\", \"apportionableByDefault\": true, \"defaultAllocationKey\": \"AREA\"}"));
        assertThat(put(manager, "/api/v1/cost-types/" + own, """
                {"name": "Dachrinne", "apportionableByDefault": true, "defaultAllocationKey": "AREA",
                 "expenseGroup": "MAINTENANCE", "version": 0}
                """)).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(put(manager, "/api/v1/cost-types/" + own, """
                {"name": "Dachrinne", "apportionableByDefault": false, "defaultAllocationKey": "AREA",
                 "expenseGroup": "MAINTENANCE", "version": 0}
                """)).hasStatusOk().bodyJson().extractingPath("$.taxCategory").isEqualTo("MAINTENANCE");
    }

    @Test
    void propertiesOverrideKeyAndParticipatingUnits() {
        long water = costType("BETRKV_02_WATER_SUPPLY");
        long rule = id(post(manager, rules(), rule(water, "CONSUMPTION", "SELECTED", "COLD_WATER",
                List.of(flat, garage), "2026-01-01")));

        assertThat(get(manager, rules())).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$[0].allocationKey").isEqualTo("CONSUMPTION");
            json.assertThat().extractingPath("$[0].meterType").isEqualTo("COLD_WATER");
            json.assertThat().extractingPath("$[0].unitIds").asArray().containsExactlyInAnyOrder((int) flat,
                    (int) garage);
        });
        assertThat(post(manager, rules(), rule(water, "AREA", "ALL", null, List.of(), "2026-01-01")))
                .hasStatus(HttpStatus.BAD_REQUEST).bodyJson().extractingPath("$.errors[0].code").isEqualTo("Unique");
        assertThat(post(manager, rules(), rule(water, "CONSUMPTION", "ALL", null, List.of(), "2027-01-01")))
                .hasStatus(HttpStatus.BAD_REQUEST).bodyJson().extractingPath("$.errors[0].field")
                .isEqualTo("meterType");

        assertThat(put(manager, rules() + "/" + rule, rule(water, "PERSONS", "RESIDENTIAL", "COLD_WATER", List.of(),
                "2026-01-01").replace("}\n", ", \"version\": 0}\n"))).hasStatusOk().bodyJson().satisfies(json -> {
                    json.assertThat().extractingPath("$.meterType").isNull();
                    json.assertThat().extractingPath("$.unitIds").asArray().isEmpty();
                });
        assertThat(delete(manager, rules() + "/" + rule + "?version=1")).hasStatus(HttpStatus.NO_CONTENT);
    }

    @Test
    void coOwnershipSharesPerUnit() {
        String values = "/api/v1/properties/" + propertyId + "/allocation-values";
        long value = id(post(manager, values, "{\"unitId\": %d, \"value\": 125}".formatted(flat)));
        assertThat(get(manager, values)).bodyJson().extractingPath("$[0].value").isEqualTo(125.0);
        assertThat(put(manager, values + "/" + value, "{\"unitId\": %d, \"value\": 130, \"version\": 0}"
                .formatted(flat))).hasStatusOk();
        long otherProperty = id(post(manager, "/api/v1/properties", """
                {"name": "Birkenweg", "address": {"street": "Birkenweg", "houseNumber": "3",
                 "zipCode": "50667", "city": "Köln"}}
                """));
        assertThat(post(manager, "/api/v1/properties/" + otherProperty + "/allocation-values",
                "{\"unitId\": %d, \"value\": 1}".formatted(flat))).hasStatus(HttpStatus.BAD_REQUEST);
    }

    @Test
    void readersCannotChangeAndOtherOrganizationsSeeNothing() {
        TestUser reader = database.createUser(tenant, "READONLY");
        TestUser stranger = database.createUser(database.createOrganization("Other " + UUID.randomUUID()), "ADMIN");
        long water = costType("BETRKV_02_WATER_SUPPLY");

        assertThat(get(reader, "/api/v1/cost-types")).hasStatusOk();
        assertThat(post(reader, rules(), rule(water, "AREA", "ALL", null, List.of(), "2026-01-01")))
                .hasStatus(HttpStatus.FORBIDDEN);
        assertThat(get(stranger, rules())).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(get(stranger, "/api/v1/cost-types")).bodyJson()
                .extractingPath("$[?(@.id == %d)]".formatted(water)).asArray().isEmpty();
    }

    private long costType(String code) {
        List<Number> ids = JsonPath.read(body(get(manager, "/api/v1/cost-types")),
                "$[?(@.code == '" + code + "')].id");
        return ids.getFirst().longValue();
    }

    private String rules() {
        return "/api/v1/properties/" + propertyId + "/allocation-rules";
    }

    private static String rule(long costType, String key, String scope, String meterType, List<Long> units,
            String from) {
        return """
                {"costTypeId": %d, "allocationKey": "%s", "unitScope": "%s", "meterType": %s, "unitIds": %s,
                 "validFrom": "%s"}
                """.formatted(costType, key, scope, meterType == null ? "null" : "\"" + meterType + "\"", units,
                from);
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
