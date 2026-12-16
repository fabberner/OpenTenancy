package org.opentenancy.property;

import static org.opentenancy.jooq.Tables.UNIT;
import static org.assertj.core.api.Assertions.assertThat;

import java.io.UnsupportedEncodingException;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import org.opentenancy.IntegrationTest;
import org.opentenancy.TestDatabase;
import org.opentenancy.TestDatabase.TestUser;
import org.opentenancy.TestJwtConfiguration.TestTokens;
import org.junit.jupiter.api.BeforeEach;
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

/** Units via the REST API (requirement 002). */
@IntegrationTest
class UnitIntegrationTest {

    private static final String PROPERTIES = "/api/v1/properties";

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private TestDatabase database;

    @Autowired
    private TestTokens tokens;

    private long tenant;
    private TestUser manager;
    private long propertyId;
    private long houseA;
    private long houseB;

    @BeforeEach
    void createPropertyWithTwoBuildings() {
        tenant = database.createOrganization("Units " + UUID.randomUUID());
        manager = database.createUser(tenant, "MANAGER");
        MvcTestResult created = post(PROPERTIES, """
                {"name": "Lindenhof", "address": {"street": "Lindenstraße", "houseNumber": "12",
                 "zipCode": "10969", "city": "Berlin"}}
                """).exchange();
        propertyId = id(created);
        houseA = ((Number) JsonPath.read(body(created), "$.buildings[0].id")).longValue();
        houseB = idOf(post(PROPERTIES + "/" + propertyId + "/buildings", "{\"name\": \"Haus B\"}"));
    }

    @Test
    void createsAnApartmentWithAllDetails() {
        var body = assertThat(post(units(), """
                {"type": "APARTMENT", "name": " WE 01 ", "buildingId": %d, "floor": " 1. OG links ",
                 "areaSqm": 72.5, "numberOfRooms": 2.5, "numberOfBathrooms": 1, "numberOfBalconies": 1,
                 "hasBuiltInKitchen": true, "yearOfLastRenovation": 2015,
                 "subsidizedHousing": true, "subsidyBindingUntil": "2031-12-31"}
                """.formatted(houseA))).hasStatus(HttpStatus.CREATED).bodyJson();

        body.extractingPath("$.name").isEqualTo("WE 01");
        body.extractingPath("$.floor").isEqualTo("1. OG links");
        body.extractingPath("$.numberOfRooms").isEqualTo(2.5);
        body.extractingPath("$.hasBuiltInKitchen").isEqualTo(true);
        body.extractingPath("$.hasGarden").isEqualTo(false);
        body.extractingPath("$.subsidyBindingUntil").isEqualTo("2031-12-31");
        body.extractingPath("$.version").isEqualTo(0);
    }

    @Test
    void ignoresDetailsThatDoNotApplyToTheType() {
        var body = assertThat(post(units(), """
                {"type": "PARKING_SPACE", "name": "TG 01", "buildingId": %d, "numberOfRooms": 2,
                 "hasGarden": true, "subsidizedHousing": true, "subsidyBindingUntil": "2031-12-31"}
                """.formatted(houseA))).hasStatus(HttpStatus.CREATED).bodyJson();

        body.extractingPath("$.areaSqm").isNull();
        body.extractingPath("$.numberOfRooms").isNull();
        body.extractingPath("$.hasGarden").isEqualTo(false);
        body.extractingPath("$.subsidizedHousing").isEqualTo(false);
        body.extractingPath("$.subsidyBindingUntil").isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"APARTMENT", "COMMERCIAL"})
    void areaIsRequiredForApartmentsAndCommercialUnits(String type) {
        var body = assertThat(post(units(), """
                {"type": "%s", "name": "X", "buildingId": %d}
                """.formatted(type, houseA))).hasStatus(HttpStatus.BAD_REQUEST).bodyJson();

        body.extractingPath("$.errors[0].field").isEqualTo("areaSqm");
        body.extractingPath("$.errors[0].code").isEqualTo("AreaRequiredForType");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "\"subsidizedHousing\": true | subsidyBindingUntil | SubsidyBindingDate",
            "\"subsidyBindingUntil\": \"2031-12-31\" | subsidyBindingUntil | SubsidyBindingDate",
            "\"numberOfRooms\": 2.3 | numberOfRooms | HalfSteps",
            "\"numberOfRooms\": 0 | numberOfRooms | DecimalMin",
            "\"areaSqm\": 0 | areaSqm | DecimalMin",
            "\"numberOfBathrooms\": 21 | numberOfBathrooms | Max",
            "\"yearOfLastRenovation\": 2999 | yearOfLastRenovation | PlausibleYear",
            "\"floor\": \"012345678901234567890123456789012345678901234567890\" | floor | Size"})
    void validatesApartmentValues(String value, String field, String code) {
        var body = assertThat(post(units(), """
                {"type": "APARTMENT", "name": "X", "buildingId": %d, "areaSqm": 50, %s}
                """.formatted(houseA, value))).hasStatus(HttpStatus.BAD_REQUEST).bodyJson();

        body.extractingPath("$.errors[?(@.field == '" + field + "')].code").asArray().containsExactly(code);
    }

    @Test
    void namesAreUniquePerBuildingOnly() {
        idOf(post(units(), parking("TG 01", houseA)));

        assertThat(post(units(), parking("TG 01", houseA)))
                .hasStatus(HttpStatus.BAD_REQUEST)
                .bodyJson().extractingPath("$.errors[0].code").isEqualTo("Unique");
        assertThat(post(units(), parking("TG 01", houseB))).hasStatus(HttpStatus.CREATED);
    }

    @Test
    void listsTheUnitsOfAllBuildingsSortedByBuildingAndName() {
        idOf(post(units(), parking("TG 02", houseB)));
        idOf(post(units(), parking("TG 02", houseA)));
        idOf(post(units(), parking("TG 01", houseA)));

        // Buildings by name: "Haus B" before "Lindenhof" (the first building has the property name).
        var body = assertThat(get(units())).hasStatusOk().bodyJson();
        body.extractingPath("$[*].name").asArray().containsExactly("TG 02", "TG 01", "TG 02");
        body.extractingPath("$[0].buildingId").isEqualTo((int) houseB);
        body.extractingPath("$[1].buildingId").isEqualTo((int) houseA);
    }

    @Test
    void movesAUnitToAnotherBuildingOfTheSamePropertyOnly() {
        long unit = idOf(post(units(), parking("TG 01", houseA)));

        assertThat(put(units() + "/" + unit, parking("TG 01", houseB).replace("}\n", ", \"version\": 0}\n")))
                .hasStatusOk().bodyJson().extractingPath("$.buildingId").isEqualTo((int) houseB);

        long otherProperty = idOf(post(PROPERTIES, """
                {"name": "Other", "address": {"street": "S", "houseNumber": "1", "zipCode": "12345", "city": "C"}}
                """));
        long foreignBuilding = ((Number) JsonPath.read(body(get(PROPERTIES + "/" + otherProperty).exchange()),
                "$.buildings[0].id")).longValue();
        assertThat(put(units() + "/" + unit, parking("TG 01", foreignBuilding)
                .replace("}\n", ", \"version\": 1}\n")))
                .hasStatus(HttpStatus.BAD_REQUEST)
                .bodyJson().extractingPath("$.errors[0].field").isEqualTo("buildingId");
        assertThat(delete(PROPERTIES + "/" + otherProperty + "/units/" + unit + "?version=1"))
                .hasStatus(HttpStatus.NOT_FOUND);
    }

    @Test
    void updatesWithVersionAndClearsOptionalValues() {
        long unit = idOf(post(units(), """
                {"type": "APARTMENT", "name": "WE 01", "buildingId": %d, "areaSqm": 50, "floor": "EG",
                 "description": "Old"}
                """.formatted(houseA)));

        var body = assertThat(put(units() + "/" + unit, """
                {"type": "APARTMENT", "name": "WE 01", "buildingId": %d, "areaSqm": 51, "version": 0}
                """.formatted(houseA))).hasStatusOk().bodyJson();
        body.extractingPath("$.floor").isNull();
        body.extractingPath("$.description").isNull();
        body.extractingPath("$.version").isEqualTo(1);

        assertThat(put(units() + "/" + unit, """
                {"type": "APARTMENT", "name": "WE 01", "buildingId": %d, "areaSqm": 52, "version": 0}
                """.formatted(houseA))).hasStatus(HttpStatus.CONFLICT);
    }

    @Test
    void buildingsAndPropertiesWithUnitsCannotBeDeleted() {
        long unit = idOf(post(units(), parking("TG 01", houseB)));

        assertThat(delete(PROPERTIES + "/" + propertyId + "/buildings/" + houseB + "?version=0"))
                .hasStatus(HttpStatus.CONFLICT)
                .bodyJson().extractingPath("$.code").isEqualTo("BUILDING_HAS_UNITS");
        assertThat(delete(PROPERTIES + "/" + propertyId + "?version=0"))
                .hasStatus(HttpStatus.CONFLICT)
                .bodyJson().extractingPath("$.code").isEqualTo("PROPERTY_HAS_UNITS");

        assertThat(delete(units() + "/" + unit + "?version=0")).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(database.asOwner().fetchCount(UNIT, UNIT.ID.eq(unit))).isZero();
        assertThat(delete(PROPERTIES + "/" + propertyId + "?version=0")).hasStatus(HttpStatus.NO_CONTENT);
    }

    @Test
    void thePropertyListCountsTheUnits() {
        idOf(post(units(), parking("TG 01", houseA)));
        idOf(post(units(), parking("TG 02", houseB)));

        assertThat(get(PROPERTIES)).bodyJson().extractingPath("$.items[0].unitCount").isEqualTo(2);
    }

    @Test
    void unitsOfArchivedPropertiesAreReadOnly() {
        long unit = idOf(post(units(), parking("TG 01", houseA)));
        assertThat(post(PROPERTIES + "/" + propertyId + "/archive", "{\"version\": 0}")).hasStatusOk();

        assertThat(get(units())).hasStatusOk();
        assertThat(post(units(), parking("TG 02", houseA))).hasStatus(HttpStatus.CONFLICT);
        assertThat(delete(units() + "/" + unit + "?version=0"))
                .hasStatus(HttpStatus.CONFLICT)
                .bodyJson().extractingPath("$.code").isEqualTo("PROPERTY_ARCHIVED");
    }

    @Test
    void unitsOfOtherOrganizationsAreNotFoundAndReadersCannotWrite() {
        long otherTenant = database.createOrganization("Other " + UUID.randomUUID());
        TestUser stranger = database.createUser(otherTenant, "ADMIN");
        TestUser reader = database.createUser(tenant, "READONLY");

        assertThat(mvc.get().uri(units()).header(HttpHeaders.AUTHORIZATION, bearer(stranger)))
                .hasStatus(HttpStatus.NOT_FOUND);
        assertThat(mvc.get().uri(units()).header(HttpHeaders.AUTHORIZATION, bearer(reader))).hasStatusOk();
        assertThat(mvc.post().uri(units()).header(HttpHeaders.AUTHORIZATION, bearer(reader))
                .contentType(MediaType.APPLICATION_JSON).content(parking("TG 09", houseA)))
                .hasStatus(HttpStatus.FORBIDDEN);
    }

    private String units() {
        return PROPERTIES + "/" + propertyId + "/units";
    }

    private static String parking(String name, long buildingId) {
        return """
                {"type": "PARKING_SPACE", "name": "%s", "buildingId": %d}
                """.formatted(name, buildingId);
    }

    private MockMvcRequestBuilder get(String uri) {
        return mvc.get().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer(manager));
    }

    private MockMvcRequestBuilder post(String uri, String json) {
        return mvc.post().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer(manager))
                .contentType(MediaType.APPLICATION_JSON).content(json);
    }

    private MockMvcRequestBuilder put(String uri, String json) {
        return mvc.put().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer(manager))
                .contentType(MediaType.APPLICATION_JSON).content(json);
    }

    private MockMvcRequestBuilder delete(String uri) {
        return mvc.delete().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer(manager));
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
        } catch (UnsupportedEncodingException e) {
            throw new IllegalStateException(e);
        }
    }
}
