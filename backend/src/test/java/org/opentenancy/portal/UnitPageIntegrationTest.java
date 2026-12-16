package org.opentenancy.portal;

import static org.opentenancy.portal.PortalFixture.body;
import static org.opentenancy.portal.PortalFixture.id;
import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;

import com.jayway.jsonpath.JsonPath;
import org.opentenancy.IntegrationTest;
import org.opentenancy.TestDatabase;
import org.opentenancy.TestJwtConfiguration.TestTokens;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

/**
 * The unit page (requirement 058): the unit by its ID, its leases with vacancies, its tasks and documents for staff,
 * and the reduced unit page of the owner portal (decision 167). WE 01 is let to Jonas, WE 02 to Mia; WE 03 had a lease
 * that ended 31 days before the fixture's start.
 */
@IntegrationTest
class UnitPageIntegrationTest {

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private TestDatabase database;

    @Autowired
    private TestTokens tokens;

    private PortalFixture a;
    private PortalFixture b;
    private long formerLease;

    @BeforeEach
    void setUp() {
        a = new PortalFixture(mvc, database, tokens);
        b = new PortalFixture(mvc, database, tokens);
        formerLease = a.lease(a.mia, a.flat3, LocalDate.of(2024, 1, 1), a.start.minusDays(31));
    }

    @Test
    void aUnitIsFoundByItsIdWithItsProperty() {
        String unit = body(a.get(a.manager, "/api/v1/units/" + a.flat1));
        assertThat(((Number) JsonPath.read(unit, "$.propertyId")).longValue()).isEqualTo(a.propertyId);
        assertThat(JsonPath.<String>read(unit, "$.unit.name")).isEqualTo("WE 01");
        assertThat(b.get(b.manager, "/api/v1/units/" + a.flat1)).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(a.get(a.manager, "/api/v1/change-info/unit/" + a.flat1)).hasStatusOk();
    }

    @Test
    void theOccupancyShowsTheCurrentLeaseOrTheVacancy() {
        String let = body(a.get(a.manager, "/api/v1/units/" + a.flat1 + "/occupancy"));
        assertThat(JsonPath.<Boolean>read(let, "$.let")).isTrue();
        assertThat(((Number) JsonPath.read(let, "$.currentLeaseId")).longValue()).isEqualTo(a.leaseJonas);
        assertThat(JsonPath.<List<String>>read(let, "$.entries[*].lease.tenantNames[0]"))
                .containsExactly("Schulz, Jonas");

        String vacant = body(a.get(a.manager, "/api/v1/units/" + a.flat3 + "/occupancy"));
        LocalDate since = a.start.minusDays(30);
        assertThat(JsonPath.<Boolean>read(vacant, "$.let")).isFalse();
        assertThat(JsonPath.<String>read(vacant, "$.vacantSince")).isEqualTo(since.toString());
        assertThat(JsonPath.<String>read(vacant, "$.entries[0].from")).isEqualTo(since.toString());
        assertThat(JsonPath.<Object>read(vacant, "$.entries[0].lease")).isNull();
        assertThat(((Number) JsonPath.read(vacant, "$.entries[1].lease.id")).longValue()).isEqualTo(formerLease);

        assertThat(b.get(b.manager, "/api/v1/units/" + a.flat3 + "/occupancy")).hasStatus(HttpStatus.NOT_FOUND);
    }

    @Test
    void tasksAndDocumentsCanBeFilteredByUnit() {
        long leaseTask = id(a.post(a.manager, "/api/v1/tasks", """
                {"type": "REMINDER", "title": "Lease of WE 01", "dueDate": "%s", "leaseId": %d}
                """.formatted(a.start.plusDays(10), a.leaseJonas)));
        long unitTask = id(a.post(a.manager, "/api/v1/tasks", """
                {"type": "REMINDER", "title": "WE 01 itself", "dueDate": "%s", "propertyId": %d, "unitId": %d}
                """.formatted(a.start.plusDays(10), a.propertyId, a.flat1)));
        id(a.post(a.manager, "/api/v1/tasks", """
                {"type": "REMINDER", "title": "Lease of WE 02", "dueDate": "%s", "leaseId": %d}
                """.formatted(a.start.plusDays(10), a.leaseMia)));
        List<Integer> tasks = JsonPath.read(body(a.get(a.manager, "/api/v1/tasks?unitId=" + a.flat1)),
                "$.items[*].id");
        assertThat(tasks).containsExactlyInAnyOrder((int) leaseTask, (int) unitTask);

        long unitDocument = upload(a.flat1);
        upload(a.flat2);
        List<Integer> documents = JsonPath.read(body(a.get(a.manager,
                "/api/v1/properties/" + a.propertyId + "/documents?unitId=" + a.flat1)), "$.items[*].id");
        assertThat(documents).containsExactly((int) unitDocument);
    }

    @Test
    void ownersSeeTheirUnitWithoutTenantNames() {
        long olga = owner(a.flat1);
        String olgaLogin = a.portalLogin(olga);
        assertThat(a.post(a.manager, "/api/v1/tickets", """
                {"propertyId": %d, "unitId": %d, "title": "Dripping tap", "priority": "NORMAL",
                 "reportedAt": "%s"}
                """.formatted(a.propertyId, a.flat1, a.start))).hasStatus(HttpStatus.CREATED);

        String unit = body(a.get(olgaLogin, "/api/v1/portal/units/" + a.flat1));
        assertThat(JsonPath.<String>read(unit, "$.name")).isEqualTo("WE 01");
        assertThat(JsonPath.<Boolean>read(unit, "$.currentOwner")).isTrue();
        assertThat(JsonPath.<Boolean>read(unit, "$.let")).isTrue();
        assertThat(JsonPath.<List<String>>read(unit, "$.tickets[*].title")).containsExactly("Dripping tap");
        assertThat(unit).doesNotContain("Schulz").doesNotContain("Jonas");

        assertThat(a.get(olgaLogin, "/api/v1/portal/units/" + a.flat2)).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(a.get(olgaLogin, "/api/v1/portal/properties/" + a.propertyId + "/units"))
                .hasStatus(HttpStatus.NOT_FOUND);
        assertThat(a.get(a.portalLogin(a.jonas), "/api/v1/portal/units/" + a.flat1))
                .hasStatus(HttpStatus.NOT_FOUND);
        String otherOwner = b.portalLogin(owner(b, b.flat1));
        assertThat(b.get(otherOwner, "/api/v1/portal/units/" + a.flat1)).hasStatus(HttpStatus.NOT_FOUND);
    }

    @Test
    void ownersOfTheWholePropertySeeEachUnit() {
        long paul = contact(a, "Paul");
        id(a.post(a.manager, "/api/v1/properties/" + a.propertyId + "/ownerships", """
                {"ownerContactId": %d, "shareNumerator": 1, "shareDenominator": 2}
                """.formatted(paul)));
        String paulLogin = a.portalLogin(paul);

        List<String> units = JsonPath.read(body(a.get(paulLogin,
                "/api/v1/portal/properties/" + a.propertyId + "/units")), "$[*].name");
        assertThat(units).containsExactly("WE 01", "WE 02", "WE 03");
        String unit = body(a.get(paulLogin, "/api/v1/portal/units/" + a.flat3));
        assertThat(JsonPath.<Boolean>read(unit, "$.let")).isFalse();
        assertThat(JsonPath.<Boolean>read(unit, "$.shares[0].wholeProperty")).isTrue();
        assertThat(JsonPath.<Integer>read(unit, "$.shares[0].shareDenominator")).isEqualTo(2);
    }

    private long owner(long unit) {
        return owner(a, unit);
    }

    private static long owner(PortalFixture f, long unit) {
        long contact = contact(f, "Olga");
        id(f.post(f.manager, "/api/v1/properties/" + f.propertyId + "/ownerships", """
                {"ownerContactId": %d, "unitId": %d, "shareNumerator": 1, "shareDenominator": 1}
                """.formatted(contact, unit)));
        return contact;
    }

    private static long contact(PortalFixture f, String firstName) {
        return id(f.post(f.manager, "/api/v1/contacts", """
                {"kind": "PERSON", "firstName": "%s", "lastName": "Owner"}
                """.formatted(firstName)));
    }

    private long upload(long unit) {
        return id(mvc.post().uri("/api/v1/properties/" + a.propertyId + "/documents")
                .header(HttpHeaders.AUTHORIZATION, a.bearer(a.manager.subject()))
                .multipart()
                .file(new MockMultipartFile("file", "floor-plan.pdf", "application/pdf",
                        "%PDF-1.4 unit page".getBytes(StandardCharsets.US_ASCII)))
                .param("category", "CONTRACT")
                .param("unitId", String.valueOf(unit))
                .exchange());
    }
}
