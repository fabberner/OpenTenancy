package org.opentenancy.property;

import static org.opentenancy.jooq.Tables.BUILDING;
import static org.opentenancy.jooq.Tables.COMMUNITY;
import static org.opentenancy.jooq.Tables.PROPERTY;
import static org.opentenancy.jooq.Tables.UNIT;
import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import org.opentenancy.IntegrationTest;
import org.opentenancy.TestDatabase;
import org.opentenancy.TestDatabase.TestUser;
import org.opentenancy.TestJwtConfiguration.TestTokens;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MockMvcTester.MockMvcRequestBuilder;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** Properties and buildings via the REST API (requirement 001). */
@IntegrationTest
class PropertyIntegrationTest {

    private static final String URI = "/api/v1/properties";

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private TestDatabase database;

    @Autowired
    private TestTokens tokens;

    private long tenant;
    private TestUser manager;

    @BeforeEach
    void createOrganization() {
        tenant = database.createOrganization("Properties " + UUID.randomUUID());
        manager = database.createUser(tenant, "MANAGER");
    }

    @Nested
    class Create {

        @Test
        void createsThePropertyWithAFirstBuilding() {
            MvcTestResult result = mvc.post().uri(URI)
                    .header(HttpHeaders.AUTHORIZATION, bearer(manager))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(propertyJson(" Lindenhof ", "Lindenstraße", "12", "10969", "Berlin", null)
                            .replace("\"description\": null", "\"description\": \"  \""))
                    .exchange();

            assertThat(result).hasStatus(HttpStatus.CREATED);
            long id = id(result);
            assertThat(result.getResponse().getHeader(HttpHeaders.LOCATION)).isEqualTo(URI + "/" + id);
            var body = assertThat(result).bodyJson();
            body.extractingPath("$.name").isEqualTo("Lindenhof");
            body.extractingPath("$.description").isNull();
            body.extractingPath("$.address.countryCode").isEqualTo("DE");
            body.extractingPath("$.version").isEqualTo(0);
            body.extractingPath("$.buildings.length()").isEqualTo(1);
            body.extractingPath("$.buildings[0].name").isEqualTo("Lindenhof");
            body.extractingPath("$.buildings[0].address").isNull();

            var stored = database.asOwner().selectFrom(PROPERTY).where(PROPERTY.ID.eq(id)).fetchSingle();
            assertThat(stored.getTenantId()).isEqualTo(tenant);
            assertThat(stored.getCreatedBy()).isEqualTo(manager.userId());
        }

        @Test
        void validatesRequiredFieldsAndTheGermanPostalCode() {
            var body = assertThat(post(manager, URI, """
                    {"name": "", "address": {"street": "Hauptstraße", "houseNumber": "",
                     "zipCode": "123", "city": "Bonn", "countryCode": "DE"}}
                    """)).hasStatus(HttpStatus.BAD_REQUEST).bodyJson();

            body.extractingPath("$.errors[*].field").asArray()
                    .containsExactlyInAnyOrder("name", "address.houseNumber", "address.zipCode");
            body.extractingPath("$.errors[?(@.field == 'address.zipCode')].code").asArray()
                    .containsExactly("ValidZipCode");
        }

        @Test
        void acceptsForeignPostalCodes() {
            assertThat(post(manager, URI, propertyJson("Wien", "Ring", "1", "1010", "Wien", "AT")))
                    .hasStatus(HttpStatus.CREATED);
        }

        @Test
        void rejectsAnInvalidCountryCode() {
            assertThat(post(manager, URI, propertyJson("X", "Ring", "1", "1010", "Wien", "at")))
                    .hasStatus(HttpStatus.BAD_REQUEST)
                    .bodyJson().extractingPath("$.errors[0].field").isEqualTo("address.countryCode");
        }

        @ParameterizedTest
        @ValueSource(strings = {"ACCOUNTANT", "READONLY"})
        void onlyAdminsAndManagersMayCreate(String role) {
            TestUser user = database.createUser(tenant, role);

            assertThat(post(user, URI, propertyJson("X", "S", "1", "12345", "C", null)))
                    .hasStatus(HttpStatus.FORBIDDEN);
        }
    }

    @Nested
    class List {

        @BeforeEach
        void createProperties() {
            create("Lindenhof", "Lindenstraße", "10969", "Berlin");
            create("Altbau", "Gartenstraße", "04107", "Leipzig");
            create("Markthaus", "Marktplatz", "80331", "München");
        }

        @Test
        void listsTheOwnPropertiesSortedByName() {
            long other = database.createOrganization("Other " + UUID.randomUUID());
            TestUser stranger = database.createUser(other, "ADMIN");
            idOf(post(stranger, URI, propertyJson("Fremd", "S", "1", "12345", "C", null)));

            var body = assertThat(get(manager, URI)).hasStatusOk().bodyJson();
            body.extractingPath("$.items[*].name").asArray().containsExactly("Altbau", "Lindenhof", "Markthaus");
            body.extractingPath("$.totalItems").isEqualTo(3);
            body.extractingPath("$.items[0].buildingCount").isEqualTo(1);
        }

        @Test
        void filtersRentalPropertiesAndCondominiumsAndSortsByUnits() {
            long markthaus = database.asOwner().select(PROPERTY.ID).from(PROPERTY)
                    .where(PROPERTY.TENANT_ID.eq(tenant), PROPERTY.NAME.eq("Markthaus")).fetchSingle(PROPERTY.ID);
            long building = database.asOwner().select(BUILDING.ID).from(BUILDING)
                    .where(BUILDING.PROPERTY_ID.eq(markthaus)).fetchSingle(BUILDING.ID);
            database.asOwner().insertInto(UNIT).set(UNIT.TENANT_ID, tenant).set(UNIT.BUILDING_ID, building)
                    .set(UNIT.TYPE, "APARTMENT").set(UNIT.NAME, "WE 01").set(UNIT.AREA_SQM, BigDecimal.valueOf(50)).execute();
            database.asOwner().insertInto(COMMUNITY).set(COMMUNITY.TENANT_ID, tenant)
                    .set(COMMUNITY.PROPERTY_ID, markthaus).set(COMMUNITY.NAME, "WEG Markthaus")
                    .set(COMMUNITY.TOTAL_SHARES, BigDecimal.valueOf(1000)).execute();

            assertThat(get(manager, URI + "?kind=CONDOMINIUM")).bodyJson()
                    .extractingPath("$.items[*].name").asArray().containsExactly("Markthaus");
            assertThat(get(manager, URI + "?kind=RENTAL")).bodyJson()
                    .extractingPath("$.items[*].name").asArray().containsExactly("Altbau", "Lindenhof");
            assertThat(get(manager, URI + "?sort=units,desc")).bodyJson()
                    .extractingPath("$.items[0].name").isEqualTo("Markthaus");
        }

        @ParameterizedTest
        @CsvSource({"linden, Lindenhof", "GARTEN, Altbau", "8033, Markthaus", "münchen, Markthaus"})
        void searchesInNameStreetPostalCodeAndCity(String q, String expected) {
            assertThat(get(manager, URI + "?q=" + q)).bodyJson()
                    .extractingPath("$.items[*].name").asArray().containsExactly(expected);
        }

        @Test
        void sortsByCityDescendingAndPages() {
            var body = assertThat(get(manager, URI + "?sort=city,desc&size=2&page=0")).bodyJson();
            body.extractingPath("$.items[*].name").asArray().containsExactly("Markthaus", "Altbau");
            body.extractingPath("$.totalItems").isEqualTo(3);

            assertThat(get(manager, URI + "?sort=city,desc&size=2&page=1")).bodyJson()
                    .extractingPath("$.items[*].name").asArray().containsExactly("Lindenhof");
        }

        @Test
        void rejectsUnknownSortFields() {
            assertThat(get(manager, URI + "?sort=description")).hasStatus(HttpStatus.BAD_REQUEST)
                    .bodyJson().extractingPath("$.code").isEqualTo("INVALID_SORT");
        }

        @Test
        void readOnlyRolesCanList() {
            TestUser reader = database.createUser(tenant, "READONLY");

            assertThat(get(reader, URI)).hasStatusOk().bodyJson().extractingPath("$.totalItems").isEqualTo(3);
        }

        private void create(String name, String street, String zip, String city) {
            idOf(post(manager, URI, propertyJson(name, street, "1", zip, city, null)));
        }
    }

    @Nested
    class UpdateArchiveDelete {

        private long id;

        @BeforeEach
        void createProperty() {
            id = idOf(post(manager, URI, propertyJson("Lindenhof", "Lindenstraße", "12", "10969", "Berlin", null)
                    .replace("\"description\": null", "\"description\": \"Old\"")));
        }

        @Test
        void updatesWithTheCurrentVersionAndClearsOptionalValues() {
            var body = assertThat(put(manager, URI + "/" + id, """
                    {"name": "Lindenhof Nord", "address": {"street": "Lindenstraße", "houseNumber": "12a",
                     "zipCode": "10969", "city": "Berlin"}, "description": null, "version": 0}
                    """)).hasStatusOk().bodyJson();

            body.extractingPath("$.name").isEqualTo("Lindenhof Nord");
            body.extractingPath("$.address.houseNumber").isEqualTo("12a");
            body.extractingPath("$.description").isNull();
            body.extractingPath("$.version").isEqualTo(1);
        }

        @Test
        void outdatedVersionIsAConflictAndMissingVersionIsInvalid() {
            String update = propertyJson("Changed", "S", "1", "12345", "C", null);
            assertThat(put(manager, URI + "/" + id, update.replace("}\n", ", \"version\": 0}\n")))
                    .hasStatusOk();

            assertThat(put(manager, URI + "/" + id, update.replace("}\n", ", \"version\": 0}\n")))
                    .hasStatus(HttpStatus.CONFLICT)
                    .bodyJson().extractingPath("$.code").isEqualTo("CONCURRENT_MODIFICATION");
            assertThat(put(manager, URI + "/" + id, update))
                    .hasStatus(HttpStatus.BAD_REQUEST)
                    .bodyJson().extractingPath("$.errors[0].field").isEqualTo("version");
        }

        @Test
        void archivedPropertiesAreHiddenAndReadOnlyUntilRestored() {
            assertThat(post(manager, URI + "/" + id + "/archive", "{\"version\": 0}"))
                    .hasStatusOk().bodyJson().extractingPath("$.archivedAt").isNotNull();

            assertThat(get(manager, URI)).bodyJson().extractingPath("$.totalItems").isEqualTo(0);
            assertThat(get(manager, URI + "?includeArchived=true")).bodyJson()
                    .extractingPath("$.items[0].archived").isEqualTo(true);
            assertThat(put(manager, URI + "/" + id, propertyJson("X", "S", "1", "12345", "C", null)
                    .replace("}\n", ", \"version\": 1}\n")))
                    .hasStatus(HttpStatus.CONFLICT)
                    .bodyJson().extractingPath("$.code").isEqualTo("PROPERTY_ARCHIVED");
            assertThat(post(manager, URI + "/" + id + "/buildings", "{\"name\": \"Haus B\"}"))
                    .hasStatus(HttpStatus.CONFLICT);

            assertThat(post(manager, URI + "/" + id + "/restore", "{\"version\": 1}"))
                    .hasStatusOk().bodyJson().extractingPath("$.archivedAt").isNull();
            assertThat(post(manager, URI + "/" + id + "/buildings", "{\"name\": \"Haus B\"}"))
                    .hasStatus(HttpStatus.CREATED);
        }

        @Test
        void deletesThePropertyWithItsBuildings() {
            assertThat(delete(manager, URI + "/" + id + "?version=0")).hasStatus(HttpStatus.NO_CONTENT);

            assertThat(get(manager, URI + "/" + id)).hasStatus(HttpStatus.NOT_FOUND);
            assertThat(database.asOwner().fetchCount(BUILDING, BUILDING.PROPERTY_ID.eq(id))).isZero();
        }

        @Test
        void propertiesOfOtherOrganizationsAreNotFound() {
            long other = database.createOrganization("Other " + UUID.randomUUID());
            TestUser stranger = database.createUser(other, "ADMIN");

            assertThat(get(stranger, URI + "/" + id)).hasStatus(HttpStatus.NOT_FOUND);
            assertThat(put(stranger, URI + "/" + id, propertyJson("X", "S", "1", "12345", "C", null)
                    .replace("}\n", ", \"version\": 0}\n"))).hasStatus(HttpStatus.NOT_FOUND);
            assertThat(delete(stranger, URI + "/" + id + "?version=0")).hasStatus(HttpStatus.NOT_FOUND);
            assertThat(post(stranger, URI + "/" + id + "/buildings", "{\"name\": \"X\"}"))
                    .hasStatus(HttpStatus.NOT_FOUND);
        }
    }

    @Nested
    class Buildings {

        private long propertyId;
        private long firstBuildingId;

        @BeforeEach
        void createProperty() {
            MvcTestResult result = post(manager, URI, propertyJson("Lindenhof", "Lindenstraße", "12", "10969",
                    "Berlin", null)).exchange();
            propertyId = id(result);
            firstBuildingId = ((Number) JsonPath.read(body(result), "$.buildings[0].id")).longValue();
        }

        @Test
        void addsAndChangesBuildings() {
            var created = assertThat(post(manager, buildings(), """
                    {"name": "Haus B", "address": {"street": "Lindenstraße", "houseNumber": "14",
                     "zipCode": "10969", "city": "Berlin"}, "yearOfConstruction": 2001,
                     "historicPreservation": true, "residentialAreaSqm": 980.5, "commercialAreaSqm": 120,
                     "numberOfFloors": 4, "description": "Rear building"}
                    """)).hasStatus(HttpStatus.CREATED).bodyJson();
            created.extractingPath("$.address.houseNumber").isEqualTo("14");
            created.extractingPath("$.residentialAreaSqm").isEqualTo(980.5);

            var changed = assertThat(put(manager, buildings() + "/" + firstBuildingId, """
                    {"name": "Haus A", "yearOfConstruction": 1998, "residentialAreaSqm": 1250.25, "version": 0}
                    """)).hasStatusOk().bodyJson();
            changed.extractingPath("$.name").isEqualTo("Haus A");
            changed.extractingPath("$.version").isEqualTo(1);

            assertThat(get(manager, URI + "/" + propertyId)).bodyJson()
                    .extractingPath("$.buildings[*].name").asArray().containsExactly("Haus A", "Haus B");
        }

        @Test
        void buildingNamesAreUniqueWithinTheProperty() {
            assertThat(post(manager, buildings(), "{\"name\": \"Lindenhof\"}"))
                    .hasStatus(HttpStatus.BAD_REQUEST)
                    .bodyJson().extractingPath("$.errors[0].code").isEqualTo("Unique");
        }

        @ParameterizedTest
        @CsvSource(delimiter = '|', value = {
                "\"yearOfConstruction\": 999 | yearOfConstruction",
                "\"yearOfConstruction\": 2999 | yearOfConstruction",
                "\"numberOfFloors\": 0 | numberOfFloors",
                "\"residentialAreaSqm\": -1 | residentialAreaSqm",
                "\"commercialAreaSqm\": 1.005 | commercialAreaSqm",
                "\"address\": {\"street\": \"S\"} | address.houseNumber"})
        void validatesBuildingValues(String value, String field) {
            assertThat(post(manager, buildings(), "{\"name\": \"Haus B\", " + value + "}"))
                    .hasStatus(HttpStatus.BAD_REQUEST)
                    .bodyJson().extractingPath("$.errors[*].field").asArray().contains(field);
        }

        @Test
        void theLastBuildingCannotBeDeleted() {
            assertThat(delete(manager, buildings() + "/" + firstBuildingId + "?version=0"))
                    .hasStatus(HttpStatus.CONFLICT)
                    .bodyJson().extractingPath("$.code").isEqualTo("LAST_BUILDING");

            long second = idOf(post(manager, buildings(), "{\"name\": \"Haus B\"}"));
            assertThat(delete(manager, buildings() + "/" + second + "?version=0")).hasStatus(HttpStatus.NO_CONTENT);
        }

        @Test
        void buildingsOfAnotherPropertyAreNotFound() {
            long otherProperty = idOf(post(manager, URI, propertyJson("Other", "S", "1", "12345", "C", null)));

            assertThat(put(manager, URI + "/" + otherProperty + "/buildings/" + firstBuildingId,
                    "{\"name\": \"X\", \"version\": 0}")).hasStatus(HttpStatus.NOT_FOUND);
        }

        private String buildings() {
            return URI + "/" + propertyId + "/buildings";
        }
    }

    private static String propertyJson(String name, String street, String houseNumber, String zip, String city,
            String country) {
        return """
                {"name": "%s", "address": {"street": "%s", "houseNumber": "%s", "zipCode": "%s", "city": "%s"%s},
                 "description": null}
                """.formatted(name, street, houseNumber, zip, city,
                country == null ? "" : ", \"countryCode\": \"" + country + "\"");
    }

    private MockMvcRequestBuilder get(TestUser user, String uri) {
        return mvc.get().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer(user));
    }

    private MockMvcRequestBuilder post(TestUser user, String uri, String json) {
        return mvc.post().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer(user))
                .contentType(MediaType.APPLICATION_JSON).content(json);
    }

    private MockMvcRequestBuilder put(TestUser user, String uri, String json) {
        return mvc.put().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer(user))
                .contentType(MediaType.APPLICATION_JSON).content(json);
    }

    private MockMvcRequestBuilder delete(TestUser user, String uri) {
        return mvc.delete().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer(user));
    }

    private String bearer(TestUser user) {
        return "Bearer " + tokens.forSubject(user.subject());
    }

    private long idOf(MockMvcRequestBuilder request) {
        MvcTestResult result = request.exchange();
        assertThat(result).hasStatus(HttpStatus.CREATED);
        return id(result);
    }

    private static long id(MvcTestResult result) {
        return ((Number) JsonPath.read(body(result), "$.id")).longValue();
    }

    private static String body(MvcTestResult result) {
        try {
            return result.getResponse().getContentAsString();
        } catch (java.io.UnsupportedEncodingException e) {
            throw new IllegalStateException(e);
        }
    }
}
