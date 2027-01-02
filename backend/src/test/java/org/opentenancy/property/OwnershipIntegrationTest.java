package org.opentenancy.property;

import static org.opentenancy.jooq.Tables.CONTACT;
import static org.opentenancy.jooq.Tables.OWNERSHIP;
import static org.assertj.core.api.Assertions.assertThat;

import java.io.UnsupportedEncodingException;
import java.time.LocalDate;
import java.time.ZoneId;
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
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MockMvcTester.MockMvcRequestBuilder;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** Owners of properties and units via the REST API (requirement 004). */
@IntegrationTest
class OwnershipIntegrationTest {

    private static final String PROPERTIES = "/api/v1/properties";
    private static final String CONTACTS = "/api/v1/contacts";
    // Per test, not static: a run across midnight would compare with the date of yesterday.
    private final LocalDate today = LocalDate.now(ZoneId.of("Europe/Berlin"));

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private TestDatabase database;

    @Autowired
    private TestTokens tokens;

    private long tenant;
    private TestUser manager;
    private long propertyId;
    private long unitId;
    private long anna;
    private long ben;

    @BeforeEach
    void createPropertyWithUnitAndTwoContacts() {
        tenant = database.createOrganization("Ownership " + UUID.randomUUID());
        manager = database.createUser(tenant, "MANAGER");
        MvcTestResult created = post(PROPERTIES, """
                {"name": "Lindenhof", "address": {"street": "Lindenstraße", "houseNumber": "12",
                 "zipCode": "10969", "city": "Berlin"}}
                """).exchange();
        propertyId = id(created);
        long building = ((Number) JsonPath.read(body(created), "$.buildings[0].id")).longValue();
        unitId = idOf(post(PROPERTIES + "/" + propertyId + "/units", """
                {"type": "APARTMENT", "name": "WE 01", "buildingId": %d, "areaSqm": 70}
                """.formatted(building)));
        anna = idOf(post(CONTACTS, "{\"kind\": \"PERSON\", \"firstName\": \"Anna\", \"lastName\": \"Alt\"}"));
        ben = idOf(post(CONTACTS, "{\"kind\": \"PERSON\", \"firstName\": \"Ben\", \"lastName\": \"Berg\"}"));
    }

    @Test
    void listsOwnershipsWithNamesAndTheSumOfTheCurrentSharesPerScope() {
        idOf(post(ownerships(), ownership(anna, null, 1, 2, null, null)));
        long benWhole = idOf(post(ownerships(), ownership(ben, null, 1, 4, null, null)));
        idOf(post(ownerships(), ownership(ben, unitId, 1, 1, null, null)));

        var body = assertThat(get(ownerships())).hasStatusOk().bodyJson();
        body.extractingPath("$.ownerships[*].ownerName").asArray().containsExactly("Alt, Anna", "Berg, Ben",
                "Berg, Ben");
        body.extractingPath("$.ownerships[2].unitName").isEqualTo("WE 01");
        body.extractingPath("$.ownerships[0].propertyName").isEqualTo("Lindenhof");
        body.extractingPath("$.ownerships[0].status").isEqualTo("CURRENT");
        // Whole property: 1/2 + 1/4 = 3/4; unit: 1/1.
        body.extractingPath("$.shareTotals[0].unitId").isNull();
        body.extractingPath("$.shareTotals[0].total").isEqualTo("3/4");
        body.extractingPath("$.shareTotals[0].complete").isEqualTo(false);
        body.extractingPath("$.shareTotals[1].unitId").isEqualTo((int) unitId);
        body.extractingPath("$.shareTotals[1].complete").isEqualTo(true);

        // 1/2 + 2/4 = 1/1
        assertThat(put(ownerships() + "/" + benWhole, ownership(ben, null, 2, 4, null, null, 0)))
                .hasStatusOk().bodyJson().extractingPath("$.shareNumerator").isEqualTo(2);
        var updated = assertThat(get(ownerships())).hasStatusOk().bodyJson();
        updated.extractingPath("$.shareTotals[0].total").isEqualTo("1/1");
        updated.extractingPath("$.shareTotals[0].complete").isEqualTo(true);
    }

    @Test
    void formerAndFutureOwnershipsFollowTheCurrentOnesAndAreNotCounted() {
        idOf(post(ownerships(), ownership(anna, null, 1, 1, null, today.minusDays(1))));
        idOf(post(ownerships(), ownership(ben, null, 1, 1, today.plusDays(1), null)));
        idOf(post(ownerships(), ownership(ben, null, 1, 2, today, today)));

        var body = assertThat(get(ownerships())).hasStatusOk().bodyJson();
        body.extractingPath("$.ownerships[*].status").asArray().containsExactly("CURRENT", "FUTURE", "FORMER");
        body.extractingPath("$.shareTotals[*].total").asArray().containsExactly("1/2");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "\"shareNumerator\": 3, \"shareDenominator\": 2 | shareNumerator | ShareAtMostOne",
            "\"shareNumerator\": 0, \"shareDenominator\": 2 | shareNumerator | Min",
            "\"shareNumerator\": 1, \"shareDenominator\": 10001 | shareDenominator | Max",
            "\"shareNumerator\": 1 | shareDenominator | NotNull",
            "\"shareNumerator\": 1, \"shareDenominator\": 1, \"validFrom\": \"2024-01-02\", \"validTo\": \"2024-01-01\" | validTo | ValidPeriod"})
    void validatesShareAndPeriod(String values, String field, String code) {
        var body = assertThat(post(ownerships(), "{\"ownerContactId\": %d, %s}".formatted(anna, values)))
                .hasStatus(HttpStatus.BAD_REQUEST).bodyJson();

        body.extractingPath("$.errors[?(@.field == '" + field + "')].code").asArray().containsExactly(code);
    }

    @Test
    void theSameOwnerCannotOwnTheSameScopeInOverlappingPeriods() {
        long first = idOf(post(ownerships(), ownership(anna, null, 1, 2, LocalDate.of(2020, 1, 1),
                LocalDate.of(2020, 12, 31))));

        // Overlaps on the last day (both ends are inclusive).
        assertThat(post(ownerships(), ownership(anna, null, 1, 2, LocalDate.of(2020, 12, 31), null)))
                .hasStatus(HttpStatus.BAD_REQUEST)
                .bodyJson().extractingPath("$.errors[0].code").isEqualTo("NoOverlap");
        // An open start reaches back indefinitely: ending within the first period overlaps, ending before not.
        assertThat(post(ownerships(), ownership(anna, null, 1, 2, null, LocalDate.of(2020, 6, 30))))
                .hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(post(ownerships(), ownership(anna, null, 1, 2, null, LocalDate.of(2019, 12, 31))))
                .hasStatus(HttpStatus.CREATED);

        // The following day, another scope or another owner is fine.
        assertThat(post(ownerships(), ownership(anna, null, 1, 2, LocalDate.of(2021, 1, 1), null)))
                .hasStatus(HttpStatus.CREATED);
        assertThat(post(ownerships(), ownership(anna, unitId, 1, 1, LocalDate.of(2020, 1, 1), null)))
                .hasStatus(HttpStatus.CREATED);
        assertThat(post(ownerships(), ownership(ben, null, 1, 2, LocalDate.of(2020, 1, 1), null)))
                .hasStatus(HttpStatus.CREATED);
        // An ownership does not overlap with itself.
        assertThat(put(ownerships() + "/" + first, ownership(anna, null, 1, 3, LocalDate.of(2020, 1, 1),
                LocalDate.of(2020, 12, 31), 0))).hasStatusOk();
    }

    @Test
    void oneOwnerOfAUnitCanBeTheRecipientOfLetters() {
        // Requirement 215 (L51): co-owners of a unit name one of them to receive letters for all.
        MvcTestResult created = post(ownerships(), recipient(anna, unitId, null, null, true)).exchange();
        assertThat(created).hasStatus(HttpStatus.CREATED).bodyJson().extractingPath("$.letterRecipient")
                .isEqualTo(true);
        long annaUnit = id(created);
        long benUnit = idOf(post(ownerships(), ownership(ben, unitId, 1, 2, null, LocalDate.of(2030, 12, 31))));
        assertThat(get(ownerships())).hasStatusOk().bodyJson()
                .extractingPath("$.ownerships[*].letterRecipient").asArray().containsExactlyInAnyOrder(true, false);

        // A second recipient of the same unit in an overlapping period is refused.
        assertThat(put(ownerships() + "/" + benUnit, recipient(ben, unitId, null, LocalDate.of(2030, 12, 31), true,
                0))).hasStatus(HttpStatus.BAD_REQUEST).bodyJson().satisfies(json -> {
                    json.assertThat().extractingPath("$.errors[0].field").isEqualTo("letterRecipient");
                    json.assertThat().extractingPath("$.errors[0].code").isEqualTo("OneRecipientPerUnit");
                });
        // Only an ownership of a unit can be the recipient.
        assertThat(post(ownerships(), recipient(ben, null, null, null, true))).hasStatus(HttpStatus.BAD_REQUEST)
                .bodyJson().extractingPath("$.errors[0].code").isEqualTo("UnitOwnershipOnly");

        // After a sale the new owner may be marked: the periods do not overlap.
        assertThat(put(ownerships() + "/" + annaUnit, recipient(anna, unitId, null, LocalDate.of(2030, 12, 31),
                true, 0))).hasStatusOk();
        long buyer = idOf(post(CONTACTS, """
                {"kind": "PERSON", "firstName": "Cem", "lastName": "Cin"}
                """));
        assertThat(post(ownerships(), recipient(buyer, unitId, LocalDate.of(2031, 1, 1), null, true)))
                .hasStatus(HttpStatus.CREATED);

        // Clerks may set it, readers may not.
        TestUser clerk = database.createUser(tenant, "CLERK");
        TestUser reader = database.createUser(tenant, "READONLY");
        assertThat(mvc.put().uri(ownerships() + "/" + annaUnit).header(HttpHeaders.AUTHORIZATION, bearer(clerk))
                .contentType(MediaType.APPLICATION_JSON)
                .content(recipient(anna, unitId, null, LocalDate.of(2030, 12, 31), false, 1))).hasStatusOk()
                .bodyJson().extractingPath("$.letterRecipient").isEqualTo(false);
        assertThat(mvc.put().uri(ownerships() + "/" + annaUnit).header(HttpHeaders.AUTHORIZATION, bearer(reader))
                .contentType(MediaType.APPLICATION_JSON)
                .content(recipient(anna, unitId, null, LocalDate.of(2030, 12, 31), true, 2)))
                .hasStatus(HttpStatus.FORBIDDEN);
    }

    private static String recipient(long owner, Long unit, LocalDate from, LocalDate to, boolean recipient) {
        return recipient(owner, unit, from, to, recipient, null);
    }

    private static String recipient(long owner, Long unit, LocalDate from, LocalDate to, boolean recipient,
            Integer version) {
        return """
                {"ownerContactId": %d, "unitId": %s, "shareNumerator": 1, "shareDenominator": 2,
                 "validFrom": %s, "validTo": %s, "letterRecipient": %s, "version": %s}
                """.formatted(owner, unit, quoted(from), quoted(to), recipient, version);
    }

    @Test
    void ownerAndUnitMustBelongToTheOrganizationAndTheProperty() {
        long otherTenant = database.createOrganization("Other " + UUID.randomUUID());
        long foreignContact = database.asOwner().insertInto(CONTACT)
                .set(CONTACT.TENANT_ID, otherTenant)
                .set(CONTACT.KIND, "PERSON")
                .set(CONTACT.LAST_NAME, "Fremd")
                .returning(CONTACT.ID).fetchSingle(CONTACT.ID);
        long otherProperty = idOf(post(PROPERTIES, """
                {"name": "Other", "address": {"street": "S", "houseNumber": "1", "zipCode": "12345", "city": "C"}}
                """));

        assertThat(post(ownerships(), ownership(foreignContact, null, 1, 1, null, null)))
                .hasStatus(HttpStatus.BAD_REQUEST)
                .bodyJson().extractingPath("$.errors[0].code").isEqualTo("ContactExists");
        assertThat(post(PROPERTIES + "/" + otherProperty + "/ownerships", ownership(anna, unitId, 1, 1, null, null)))
                .hasStatus(HttpStatus.BAD_REQUEST)
                .bodyJson().extractingPath("$.errors[0].code").isEqualTo("UnitOfProperty");
    }

    @Test
    void theContactListsWhatItOwns() {
        idOf(post(ownerships(), ownership(anna, unitId, 1, 1, null, null)));
        idOf(post(ownerships(), ownership(anna, null, 1, 2, null, today.minusYears(1))));

        var body = assertThat(get(CONTACTS + "/" + anna + "/ownerships")).hasStatusOk().bodyJson();
        body.extractingPath("$[*].status").asArray().containsExactly("CURRENT", "FORMER");
        body.extractingPath("$[0].propertyId").isEqualTo((int) propertyId);
        body.extractingPath("$[0].propertyName").isEqualTo("Lindenhof");
        body.extractingPath("$[0].unitName").isEqualTo("WE 01");
        body.extractingPath("$[1].unitName").isNull();

        assertThat(get(CONTACTS + "/" + ben + "/ownerships")).hasStatusOk().bodyJson().isEqualTo("[]");
        assertThat(get(CONTACTS + "/999999999/ownerships")).hasStatus(HttpStatus.NOT_FOUND);
    }

    @Test
    void contactsAndUnitsWithOwnershipsCannotBeDeleted() {
        long owned = idOf(post(ownerships(), ownership(anna, unitId, 1, 1, null, null)));

        assertThat(delete(CONTACTS + "/" + anna + "?version=0"))
                .hasStatus(HttpStatus.CONFLICT)
                .bodyJson().extractingPath("$.code").isEqualTo("CONTACT_IN_USE");
        assertThat(delete(PROPERTIES + "/" + propertyId + "/units/" + unitId + "?version=0"))
                .hasStatus(HttpStatus.CONFLICT)
                .bodyJson().extractingPath("$.code").isEqualTo("UNIT_HAS_OWNERS");

        assertThat(delete(ownerships() + "/" + owned + "?version=0")).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(delete(CONTACTS + "/" + anna + "?version=0")).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(delete(PROPERTIES + "/" + propertyId + "/units/" + unitId + "?version=0"))
                .hasStatus(HttpStatus.NO_CONTENT);
    }

    @Test
    void deletingAPropertyDeletesItsOwnerships() {
        long emptyProperty = idOf(post(PROPERTIES, """
                {"name": "Empty", "address": {"street": "S", "houseNumber": "1", "zipCode": "12345", "city": "C"}}
                """));
        long owned = idOf(post(PROPERTIES + "/" + emptyProperty + "/ownerships", ownership(ben, null, 1, 1, null,
                null)));

        assertThat(delete(PROPERTIES + "/" + emptyProperty + "?version=0")).hasStatus(HttpStatus.NO_CONTENT);

        assertThat(database.asOwner().fetchCount(OWNERSHIP, OWNERSHIP.ID.eq(owned))).isZero();
        assertThat(delete(CONTACTS + "/" + ben + "?version=0")).hasStatus(HttpStatus.NO_CONTENT);
    }

    @Test
    void updatesWithVersionOnly() {
        long owned = idOf(post(ownerships(), ownership(anna, null, 1, 1, null, null)));

        assertThat(put(ownerships() + "/" + owned, ownership(anna, null, 1, 2, null, null, 0)))
                .hasStatusOk().bodyJson().extractingPath("$.version").isEqualTo(1);
        assertThat(put(ownerships() + "/" + owned, ownership(anna, null, 1, 3, null, null, 0)))
                .hasStatus(HttpStatus.CONFLICT)
                .bodyJson().extractingPath("$.code").isEqualTo("CONCURRENT_MODIFICATION");
        assertThat(put(ownerships() + "/" + owned, ownership(anna, null, 1, 3, null, null)))
                .hasStatus(HttpStatus.BAD_REQUEST)
                .bodyJson().extractingPath("$.errors[0].field").isEqualTo("version");
        assertThat(delete(ownerships() + "/" + owned + "?version=0")).hasStatus(HttpStatus.CONFLICT);
    }

    @Test
    void ownershipsOfArchivedPropertiesAreReadOnly() {
        long owned = idOf(post(ownerships(), ownership(anna, null, 1, 1, null, null)));
        assertThat(post(PROPERTIES + "/" + propertyId + "/archive", "{\"version\": 0}")).hasStatusOk();

        assertThat(get(ownerships())).hasStatusOk();
        assertThat(post(ownerships(), ownership(ben, null, 1, 1, null, null)))
                .hasStatus(HttpStatus.CONFLICT)
                .bodyJson().extractingPath("$.code").isEqualTo("PROPERTY_ARCHIVED");
        assertThat(delete(ownerships() + "/" + owned + "?version=0")).hasStatus(HttpStatus.CONFLICT);
    }

    @Test
    void ownershipsOfOtherOrganizationsAreNotFoundAndReadersCannotWrite() {
        long owned = idOf(post(ownerships(), ownership(anna, null, 1, 1, null, null)));
        long otherTenant = database.createOrganization("Other " + UUID.randomUUID());
        TestUser stranger = database.createUser(otherTenant, "ADMIN");
        TestUser reader = database.createUser(tenant, "READONLY");

        assertThat(mvc.get().uri(ownerships()).header(HttpHeaders.AUTHORIZATION, bearer(stranger)))
                .hasStatus(HttpStatus.NOT_FOUND);
        assertThat(mvc.get().uri(CONTACTS + "/" + anna + "/ownerships")
                .header(HttpHeaders.AUTHORIZATION, bearer(stranger))).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(mvc.delete().uri(ownerships() + "/" + owned + "?version=0")
                .header(HttpHeaders.AUTHORIZATION, bearer(stranger))).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(mvc.get().uri(ownerships()).header(HttpHeaders.AUTHORIZATION, bearer(reader))).hasStatusOk();
        assertThat(mvc.post().uri(ownerships()).header(HttpHeaders.AUTHORIZATION, bearer(reader))
                .contentType(MediaType.APPLICATION_JSON).content(ownership(ben, null, 1, 1, null, null)))
                .hasStatus(HttpStatus.FORBIDDEN);
    }

    private String ownerships() {
        return PROPERTIES + "/" + propertyId + "/ownerships";
    }

    private static String ownership(long owner, Long unit, int numerator, int denominator, LocalDate from,
            LocalDate to) {
        return ownership(owner, unit, numerator, denominator, from, to, null);
    }

    private static String ownership(long owner, Long unit, int numerator, int denominator, LocalDate from,
            LocalDate to, Integer version) {
        return """
                {"ownerContactId": %d, "unitId": %s, "shareNumerator": %d, "shareDenominator": %d,
                 "validFrom": %s, "validTo": %s, "version": %s}
                """.formatted(owner, unit, numerator, denominator, quoted(from), quoted(to), version);
    }

    private static String quoted(LocalDate date) {
        return date == null ? "null" : "\"" + date + "\"";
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
