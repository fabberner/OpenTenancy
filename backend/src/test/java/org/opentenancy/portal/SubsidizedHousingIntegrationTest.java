package org.opentenancy.portal;

import static org.opentenancy.jooq.Tables.OUTGOING_EMAIL;
import static org.opentenancy.portal.PortalFixture.body;
import static org.opentenancy.portal.PortalFixture.id;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.List;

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
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

/**
 * Subsidized housing (requirement 048): the end of a binding is confirmed by the management or an owner in the
 * portal, and the WBS check of leases with the exemption of the housing office.
 */
@IntegrationTest
class SubsidizedHousingIntegrationTest {

    // Per test, not static: a run across midnight would compare with the date of yesterday.
    private final LocalDate today = BusinessDays.today();

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private TestDatabase database;

    @Autowired
    private TestTokens tokens;

    private PortalFixture f;
    private TestUser clerk;
    private long ended;
    private LocalDate bindingUntil;

    @BeforeEach
    void createSubsidizedUnits() {
        f = new PortalFixture(mvc, database, tokens);
        clerk = database.createUser(f.tenant, "CLERK");
        bindingUntil = today.minusDays(10);
        ended = subsidizedUnit("WE 07", bindingUntil);
    }

    @Test
    void theManagementConfirmsTheEndOfABindingAndTheOwnersAreInformed() {
        long olga = owner("Olga", "olga@example.com", ended);
        f.portalLogin(olga);
        assertThat(unit(ended)).satisfies(u -> {
            assertThat(JsonPath.<Boolean>read(u, "$.subsidyEndPending")).isTrue();
            assertThat(JsonPath.<Boolean>read(u, "$.subsidizedHousing")).isTrue();
        });

        // Clerks may not confirm (decision 143).
        assertThat(f.post(clerk, confirmUri(ended), ended(0))).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(f.post(f.manager, confirmUri(ended), ended(0))).hasStatusOk().bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.subsidizedHousing").isEqualTo(false);
            json.assertThat().extractingPath("$.subsidyBindingUntil").isNull();
            json.assertThat().extractingPath("$.subsidyEndedOn").isEqualTo(bindingUntil.toString());
            json.assertThat().extractingPath("$.subsidyEndConfirmedInPortal").isEqualTo(false);
            json.assertThat().extractingPath("$.subsidyEndNote").isEqualTo("Bescheid vom Amt");
            json.assertThat().extractingPath("$.subsidyEndPending").isEqualTo(false);
        });
        // One confirmation is enough.
        assertThat(f.post(f.manager, confirmUri(ended), ended(1))).hasStatus(HttpStatus.CONFLICT).bodyJson()
                .extractingPath("$.code").isEqualTo("SUBSIDY_END_NOT_PENDING");

        // The owner with portal access gets an email.
        List<String> subjects = database.asOwner().select(OUTGOING_EMAIL.SUBJECT).from(OUTGOING_EMAIL)
                .where(OUTGOING_EMAIL.TENANT_ID.eq(f.tenant), OUTGOING_EMAIL.SOURCE.eq("PORTAL"))
                .fetch(OUTGOING_EMAIL.SUBJECT);
        assertThat(subjects).singleElement().asString().startsWith("Sozialbindung Ihrer Wohnung");
    }

    @Test
    void aBindingThatRunsCannotBeConfirmedAndAnExtensionNeedsALaterDate() {
        long running = subsidizedUnit("WE 08", today.plusYears(2));
        assertThat(f.post(f.manager, confirmUri(running), ended(0))).hasStatus(HttpStatus.CONFLICT);

        String tooEarly = """
                {"outcome": "EXTENDED", "extendedUntil": "%s", "version": 0}""".formatted(bindingUntil);
        assertThat(f.post(f.manager, confirmUri(ended), tooEarly)).hasStatus(HttpStatus.BAD_REQUEST).bodyJson()
                .extractingPath("$.errors[0].code").isEqualTo("AfterBindingEnd");
        String extended = """
                {"outcome": "EXTENDED", "extendedUntil": "%s", "version": 0}""".formatted(today.plusYears(5));
        assertThat(f.post(f.manager, confirmUri(ended), extended)).hasStatusOk().bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.subsidizedHousing").isEqualTo(true);
            json.assertThat().extractingPath("$.subsidyBindingUntil").isEqualTo(today.plusYears(5).toString());
            json.assertThat().extractingPath("$.subsidyEndPending").isEqualTo(false);
            json.assertThat().extractingPath("$.subsidyEndConfirmedAt").isNotNull();
        });
        // A unit of another property is not found under this one.
        assertThat(f.post(f.manager, "/api/v1/properties/" + (f.propertyId + 1000) + "/units/" + ended
                + "/subsidy-end", ended(1))).hasStatus(HttpStatus.NOT_FOUND);
    }

    @Test
    void anOwnerConfirmsOnlyTheirOwnUnitInThePortal() {
        long olga = owner("Olga", "olga@example.com", ended);
        long paul = owner("Paul", null, f.flat3);
        String olgaLogin = f.portalLogin(olga);
        String paulLogin = f.portalLogin(paul);

        assertThat(JsonPath.<List<String>>read(body(f.get(olgaLogin, "/api/v1/portal/subsidy-ends")),
                "$[*].unitName")).containsExactly("WE 07");
        assertThat(JsonPath.<List<Object>>read(body(f.get(paulLogin, "/api/v1/portal/subsidy-ends")), "$"))
                .isEmpty();
        String portalUri = "/api/v1/portal/units/" + ended + "/subsidy-end";
        assertThat(f.post(paulLogin, portalUri, ended(0))).hasStatus(HttpStatus.NOT_FOUND);
        // An owner of another organization sees nothing and cannot confirm.
        PortalFixture other = new PortalFixture(mvc, database, tokens);
        long otherOwner = id(other.post(other.manager, "/api/v1/contacts",
                "{\"kind\": \"PERSON\", \"firstName\": \"Otto\", \"lastName\": \"Owner\"}"));
        id(other.post(other.manager, "/api/v1/properties/" + other.propertyId + "/ownerships", """
                {"ownerContactId": %d, "unitId": %d, "shareNumerator": 1, "shareDenominator": 1}
                """.formatted(otherOwner, other.flat1)));
        String otherLogin = other.portalLogin(otherOwner);
        assertThat(JsonPath.<List<Object>>read(body(other.get(otherLogin, "/api/v1/portal/subsidy-ends")), "$"))
                .isEmpty();
        assertThat(other.post(otherLogin, portalUri, ended(0))).hasStatus(HttpStatus.NOT_FOUND);
        // Tenants have no such endpoint data either.
        assertThat(f.post(f.portalLogin(f.jonas), portalUri, ended(0))).hasStatus(HttpStatus.NOT_FOUND);

        assertThat(f.post(olgaLogin, portalUri, ended(0))).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(unit(ended)).satisfies(u -> {
            assertThat(JsonPath.<Boolean>read(u, "$.subsidizedHousing")).isFalse();
            assertThat(JsonPath.<Boolean>read(u, "$.subsidyEndConfirmedInPortal")).isTrue();
        });
        assertThat(JsonPath.<List<Object>>read(body(f.get(olgaLogin, "/api/v1/portal/subsidy-ends")), "$"))
                .isEmpty();
        // The management gets a task to check the owner's confirmation (decision 144).
        assertThat(JsonPath.<List<String>>read(body(f.get(f.manager, "/api/v1/tasks?propertyId=" + f.propertyId)),
                "$.items[*].kind")).containsExactly("SUBSIDY_END_CONFIRMED_BY_OWNER");
    }

    @Test
    void theWbsCheckWarnsAndAnExemptionRemovesTheWarnings() {
        long subsidized = subsidizedUnit("WE 09", today.plusYears(5));
        long tenant = id(f.post(f.manager, "/api/v1/contacts",
                "{\"kind\": \"PERSON\", \"firstName\": \"Lena\", \"lastName\": \"Neumann\"}"));
        long lease = f.lease(tenant, subsidized, f.start, null);
        String check = "/api/v1/leases/" + lease + "/subsidy-check";

        assertThat(f.get(f.manager, check)).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.subsidized").isEqualTo(true);
            json.assertThat().extractingPath("$.warnings").asArray().containsExactly("WBS_MISSING");
        });
        assertThat(f.get(f.manager, "/api/v1/leases/" + f.leaseJonas + "/subsidy-check")).bodyJson()
                .extractingPath("$.subsidized").isEqualTo(false);
        assertThat(JsonPath.<List<Integer>>read(body(f.get(f.manager, "/api/v1/leases/subsidy-warnings")), "$"))
                .containsExactly((int) lease);

        // A WBS for one person but 70 m² allowed: fits the apartment of 60 m².
        long wbs = id(mvc.post().uri("/api/v1/contacts/" + tenant + "/documents")
                .header(HttpHeaders.AUTHORIZATION, f.bearer(f.manager.subject()))
                .multipart().file(new MockMultipartFile("file", "WBS.pdf", "application/pdf",
                        "%PDF-1.4".getBytes()))
                .param("category", "HOUSING_ENTITLEMENT").exchange());
        assertThat(f.put(f.manager, "/api/v1/documents/" + wbs + "/housing-entitlement", """
                {"issuingAuthority": "Bezirksamt", "issuedOn": "%s", "validUntil": "%s",
                 "householdSize": 1, "maxAreaSqm": 50}
                """.formatted(f.start.minusMonths(2), f.start.plusMonths(10)))).hasStatusOk();
        assertThat(f.get(f.manager, check)).bodyJson().extractingPath("$.warnings").asArray()
                .containsExactly("WBS_UNIT_TOO_LARGE");

        // The housing office granted an exemption (decision 142).
        String exemption = "/api/v1/leases/" + lease + "/subsidy-exemption";
        String request = """
                {"grantedOn": "%s", "reason": "Freistellung nach § 30 WoFG"}""".formatted(f.start);
        assertThat(f.put(clerk, exemption, request)).hasStatusOk();
        assertThat(f.get(f.manager, check)).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.warnings").asArray().isEmpty();
            json.assertThat().extractingPath("$.exemption.reason").isEqualTo("Freistellung nach § 30 WoFG");
        });
        assertThat(JsonPath.<List<Integer>>read(body(f.get(f.manager, "/api/v1/leases/subsidy-warnings")), "$"))
                .isEmpty();
        // A change needs the version; a document of another organization does not exist.
        assertThat(f.put(clerk, exemption, request)).hasStatus(HttpStatus.CONFLICT);
        assertThat(f.put(clerk, exemption, """
                {"grantedOn": "%s", "reason": "x", "documentId": 999999999, "version": 0}""".formatted(f.start)))
                .hasStatus(HttpStatus.BAD_REQUEST);

        TestUser reader = database.createUser(f.tenant, "READONLY");
        assertThat(mvc.delete().uri(exemption + "?version=0")
                .header(HttpHeaders.AUTHORIZATION, f.bearer(reader.subject())).exchange())
                .hasStatus(HttpStatus.FORBIDDEN);
        assertThat(mvc.delete().uri(exemption + "?version=0")
                .header(HttpHeaders.AUTHORIZATION, f.bearer(f.manager.subject())).exchange())
                .hasStatus(HttpStatus.NO_CONTENT);
        assertThat(f.get(f.manager, check)).bodyJson().extractingPath("$.warnings").asArray()
                .containsExactly("WBS_UNIT_TOO_LARGE");
    }

    private long subsidizedUnit(String name, LocalDate until) {
        return id(f.post(f.manager, "/api/v1/properties/" + f.propertyId + "/units", """
                {"type": "APARTMENT", "name": "%s", "buildingId": %d, "areaSqm": 60, "numberOfRooms": 2,
                 "subsidizedHousing": true, "subsidyBindingUntil": "%s"}
                """.formatted(name, f.building, until)));
    }

    private long owner(String firstName, String email, long unitId) {
        long contact = id(f.post(f.manager, "/api/v1/contacts", """
                {"kind": "PERSON", "firstName": "%s", "lastName": "Owner"%s}
                """.formatted(firstName, email == null ? "" : ", \"email\": \"" + email + "\"")));
        id(f.post(f.manager, "/api/v1/properties/" + f.propertyId + "/ownerships", """
                {"ownerContactId": %d, "unitId": %d, "shareNumerator": 1, "shareDenominator": 1}
                """.formatted(contact, unitId)));
        return contact;
    }

    private String unit(long unitId) {
        List<Object> found = JsonPath.parse(body(f.get(f.manager, "/api/v1/properties/" + f.propertyId + "/units")))
                .read("$[?(@.id == " + unitId + ")]");
        return JsonPath.parse(found.getFirst()).jsonString();
    }

    private String confirmUri(long unitId) {
        return "/api/v1/properties/" + f.propertyId + "/units/" + unitId + "/subsidy-end";
    }

    /** Versions above 127 are compared by value; comparing the boxed Integer objects refused them (SonarQube S4973). */
    @Test
    void changesWithAVersionAbove127AreAccepted() {
        long subsidized = subsidizedUnit("WE 10", today.plusYears(5));
        long tenant = id(f.post(f.manager, "/api/v1/contacts",
                "{\"kind\": \"PERSON\", \"firstName\": \"Paul\", \"lastName\": \"Wagner\"}"));
        long lease = f.lease(tenant, subsidized, f.start, null);
        String exemption = "/api/v1/leases/" + lease + "/subsidy-exemption";
        assertThat(f.put(clerk, exemption, """
                {"grantedOn": "%s", "reason": "Freistellung"}""".formatted(f.start))).hasStatusOk();
        bumpVersion("lease_subsidy_exemption", "lease_id", lease);
        assertThat(f.put(clerk, exemption, """
                {"grantedOn": "%s", "reason": "Freistellung", "version": 150}""".formatted(f.start))).hasStatusOk();
        assertThat(f.put(clerk, exemption, """
                {"grantedOn": "%s", "reason": "Freistellung", "version": 150}""".formatted(f.start)))
                .hasStatus(HttpStatus.CONFLICT);

        long wbs = id(mvc.post().uri("/api/v1/contacts/" + tenant + "/documents")
                .header(HttpHeaders.AUTHORIZATION, f.bearer(f.manager.subject()))
                .multipart().file(new MockMultipartFile("file", "WBS.pdf", "application/pdf",
                        "%PDF-1.4".getBytes()))
                .param("category", "HOUSING_ENTITLEMENT").exchange());
        String entitlement = "/api/v1/documents/" + wbs + "/housing-entitlement";
        String details = """
                {"issuingAuthority": "Bezirksamt", "issuedOn": "%s", "validUntil": "%s", "householdSize": 1,
                 "maxAreaSqm": 50%s}""";
        assertThat(f.put(f.manager, entitlement, details.formatted(f.start, f.start.plusYears(1), ""))).hasStatusOk();
        bumpVersion("housing_entitlement", "document_id", wbs);
        assertThat(f.put(f.manager, entitlement, details.formatted(f.start, f.start.plusYears(1), ", \"version\": 150")))
                .hasStatusOk();
    }

    /** Raises the version of a row to 150 (the audit trigger counts every update). */
    private void bumpVersion(String table, String column, long id) {
        database.asOwner().execute("DO $$ BEGIN FOR i IN 1..150 LOOP UPDATE " + table + " SET version = version WHERE "
                + column + " = " + id + "; END LOOP; END $$");
    }

    private static String ended(int version) {
        return """
                {"outcome": "ENDED", "note": "Bescheid vom Amt", "version": %d}""".formatted(version);
    }
}
