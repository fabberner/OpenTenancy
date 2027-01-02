package org.opentenancy.portal;

import static org.opentenancy.jooq.Tables.MEETING;
import static org.opentenancy.portal.PortalFixture.body;
import static org.opentenancy.portal.PortalFixture.id;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.List;

import com.jayway.jsonpath.JsonPath;
import org.opentenancy.IntegrationTest;
import org.opentenancy.TestDatabase;
import org.opentenancy.TestJwtConfiguration.TestTokens;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

/**
 * Isolation and content of the owner portal (requirement 032): the fixture's property becomes a WEG with owners Olga
 * (WE 01, advisory board), Paul (WE 02) and Quinn (WE 03); Jonas is only a tenant; another organization has its own
 * owner. House money 300.00 per month by units (100.00 each).
 */
@IntegrationTest
class OwnerPortalIntegrationTest {

    // Per test, not static: a run across midnight would compare with the date of yesterday.
    private final YearMonth month = YearMonth.now(ZoneId.of("Europe/Berlin"));

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private TestDatabase database;

    @Autowired
    private TestTokens tokens;

    private PortalFixture a;
    private PortalFixture b;
    private long olga;
    private long community;
    private String olgaLogin;
    private String paulLogin;
    private String jonasLogin;
    private String otherOwner;

    @BeforeEach
    void setUp() {
        a = new PortalFixture(mvc, database, tokens);
        b = new PortalFixture(mvc, database, tokens);
        olga = contact(a, "Olga", "olga@example.com");
        long paul = contact(a, "Paul", null);
        long quinn = contact(a, "Quinn", null);
        long[] units = {a.flat1, a.flat2, a.flat3};
        long[] owners = {olga, paul, quinn};
        int[] shares = {400, 300, 300};
        for (int i = 0; i < 3; i++) {
            id(a.post(a.manager, "/api/v1/properties/" + a.propertyId + "/allocation-values",
                    "{\"unitId\": %d, \"value\": %d}".formatted(units[i], shares[i])));
            id(a.post(a.manager, "/api/v1/properties/" + a.propertyId + "/ownerships", """
                    {"ownerContactId": %d, "unitId": %d, "shareNumerator": 1, "shareDenominator": 1}
                    """.formatted(owners[i], units[i])));
        }
        community = id(a.post(a.manager, "/api/v1/properties/" + a.propertyId + "/community", """
                {"name": "WEG Lindenhof", "totalShares": 1000, "votingPrinciple": "HEAD",
                 "managementStart": "%s"}
                """.formatted(month.atDay(1))));
        long budget = id(a.post(a.manager, "/api/v1/communities/" + community + "/budgets",
                "{\"year\": " + month.getYear() + "}"));
        assertThat(a.put(a.manager, "/api/v1/budgets/" + budget + "/lines", """
                {"version": 0, "lines": [{"kind": "FEE", "amount": 3600.00, "allocationKey": "UNITS"}]}
                """)).hasStatusOk();
        assertThat(a.post(a.manager, "/api/v1/budgets/" + budget + "/activation", """
                {"activeFrom": "%s", "resolutionDate": "%s", "version": 1}
                """.formatted(month, month.atDay(1)))).hasStatusOk();
        assertThat(a.post(a.manager, "/api/v1/communities/" + community + "/advisory-board", """
                {"contactId": %d, "chair": true, "validFrom": "%s"}
                """.formatted(olga, month.atDay(1)))).hasStatusOk();
        olgaLogin = a.portalLogin(olga);
        paulLogin = a.portalLogin(paul);
        jonasLogin = a.portalLogin(a.jonas);
        long otherContact = contact(b, "Fremd", null);
        id(b.post(b.manager, "/api/v1/properties/" + b.propertyId + "/ownerships", """
                {"ownerContactId": %d, "unitId": %d, "shareNumerator": 1, "shareDenominator": 1}
                """.formatted(otherContact, b.flat1)));
        otherOwner = b.portalLogin(otherContact);
    }

    @Test
    void ownersSeeOnlyTheirUnitsAccountsAndCommunity() {
        assertThat(JsonPath.<List<Integer>>read(body(a.get(olgaLogin, "/api/v1/portal/properties")), "$[*].unitId"))
                .containsExactly((int) a.flat1);
        assertThat(JsonPath.<List<Object>>read(body(a.get(jonasLogin, "/api/v1/portal/properties")), "$")).isEmpty();

        String communities = body(a.get(olgaLogin, "/api/v1/portal/communities"));
        assertThat(JsonPath.<List<Integer>>read(communities, "$[*].id")).containsExactly((int) community);
        assertThat(JsonPath.<List<Boolean>>read(communities, "$[*].boardMember")).containsExactly(true);
        assertThat(JsonPath.<List<Object>>read(body(a.get(jonasLogin, "/api/v1/portal/communities")), "$")).isEmpty();
        assertThat(JsonPath.<List<Object>>read(body(b.get(otherOwner, "/api/v1/portal/communities")), "$")).isEmpty();

        String view = body(a.get(olgaLogin, "/api/v1/portal/communities/" + community));
        assertThat(JsonPath.<List<String>>read(view, "$.accounts[*].unitName")).containsExactly("WE 01");
        assertThat(JsonPath.<List<String>>read(view, "$.budget.units[*].unitName")).containsExactly("WE 01");
        assertThat(((Number) JsonPath.read(view, "$.budget.units[0].monthly")).doubleValue()).isEqualTo(100.0);
        assertThat(JsonPath.<List<String>>read(view, "$.board[*].name")).containsExactly("Owner, Olga");
        long olgaAccount = ((Number) JsonPath.read(view, "$.accounts[0].id")).longValue();
        long paulAccount = ((Number) JsonPath.read(body(a.get(paulLogin, "/api/v1/portal/communities/" + community)),
                "$.accounts[0].id")).longValue();

        assertThat(a.get(olgaLogin, "/api/v1/portal/unit-accounts/" + olgaAccount)).hasStatusOk();
        assertThat(a.get(olgaLogin, "/api/v1/portal/unit-accounts/" + paulAccount)).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(a.get(jonasLogin, "/api/v1/portal/unit-accounts/" + olgaAccount))
                .hasStatus(HttpStatus.NOT_FOUND);
        assertThat(b.get(otherOwner, "/api/v1/portal/unit-accounts/" + olgaAccount))
                .hasStatus(HttpStatus.NOT_FOUND);
        for (String login : List.of(jonasLogin)) {
            assertThat(a.get(login, "/api/v1/portal/communities/" + community)).hasStatus(HttpStatus.NOT_FOUND);
            assertThat(a.get(login, "/api/v1/portal/communities/" + community + "/resolutions"))
                    .hasStatus(HttpStatus.NOT_FOUND);
        }
        assertThat(b.get(otherOwner, "/api/v1/portal/communities/" + community)).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(b.get(otherOwner, "/api/v1/portal/communities/" + community + "/resolutions"))
                .hasStatus(HttpStatus.NOT_FOUND);
        assertThat(a.get(paulLogin, "/api/v1/portal/communities/" + community + "/resolutions")).hasStatusOk();
    }

    @Test
    void theCommunitiesOfTheStartPageCarryTheOwnAccountsAndTheNextInvitedMeeting() {
        // Requirement 215 (L53): an invited meeting in 40 days, a planned one in 20 days (not invited yet) and an
        // invited one that has already taken place; only the first is the next meeting.
        long next = meeting(40, true);
        meeting(20, false);
        long past = meeting(10, true);
        database.asOwner().update(MEETING).set(MEETING.STARTS_AT, OffsetDateTime.now().minusDays(1))
                .where(MEETING.ID.eq(past)).execute();

        String communities = body(a.get(olgaLogin, "/api/v1/portal/communities"));
        String view = body(a.get(olgaLogin, "/api/v1/portal/communities/" + community));
        assertThat(JsonPath.<List<String>>read(communities, "$[0].accounts[*].unitName")).containsExactly("WE 01");
        assertThat(JsonPath.<List<String>>read(communities, "$[0].accounts[*].reference"))
                .isEqualTo(JsonPath.read(view, "$.accounts[*].reference"));
        assertThat(JsonPath.<List<Object>>read(communities, "$[0].accounts[*].balance"))
                .isEqualTo(JsonPath.read(view, "$.accounts[*].balance"));
        assertThat(((Number) JsonPath.read(communities, "$[0].nextMeeting.id")).longValue()).isEqualTo(next);
        assertThat((Object) JsonPath.read(communities, "$[0].nextMeeting.invitationDocumentId")).isNotNull();
        assertThat(JsonPath.<List<String>>read(body(a.get(paulLogin, "/api/v1/portal/communities")),
                "$[0].accounts[*].unitName")).containsExactly("WE 02");
    }

    /** A meeting in some days with one agenda item; invited if asked. */
    private long meeting(int daysAhead, boolean invite) {
        String at = OffsetDateTime.now().plusDays(daysAhead).withNano(0).toString();
        String created = body(a.post(a.manager, "/api/v1/communities/" + community + "/meetings", """
                {"kind": "ORDINARY", "startsAt": "%s", "place": "Gemeinschaftsraum", "online": false}
                """.formatted(at)));
        long meeting = ((Number) JsonPath.read(created, "$.meeting.id")).longValue();
        if (invite) {
            assertThat(a.put(a.manager, "/api/v1/meetings/" + meeting + "/agenda", """
                    {"version": 0, "items": [{"title": "Bericht der Verwaltung", "kind": "INFORMATION",
                      "majority": "SIMPLE"}]}
                    """)).hasStatusOk();
            assertThat(a.post(a.manager, "/api/v1/meetings/" + meeting + "/invitation", "")).hasStatusOk();
        }
        return meeting;
    }

    @Test
    void onlyTheAdvisoryBoardSeesBillsAndTransactions() {
        assertThat(a.get(olgaLogin, "/api/v1/portal/communities/" + community + "/audit?year=" + month.getYear()))
                .hasStatusOk().bodyJson().extractingPath("$.year").isEqualTo(month.getYear());
        assertThat(a.get(paulLogin, "/api/v1/portal/communities/" + community + "/audit"))
                .hasStatus(HttpStatus.NOT_FOUND);
        assertThat(b.get(otherOwner, "/api/v1/portal/communities/" + community + "/audit"))
                .hasStatus(HttpStatus.NOT_FOUND);
    }

    @Test
    void documentsReachTheirAudience() {
        long common = a.staffDocument("/api/v1/properties/" + a.propertyId + "/documents", "Hausordnung.pdf");
        audience(common, "OWNERS");
        long paulsUnit = a.staffDocument("/api/v1/properties/" + a.propertyId + "/documents?unitId=" + a.flat2,
                "WE02-Gutachten.pdf");
        audience(paulsUnit, "OWNERS");

        assertThat(fileNames(olgaLogin)).containsExactly("Hausordnung.pdf");
        assertThat(fileNames(paulLogin)).containsExactlyInAnyOrder("Hausordnung.pdf", "WE02-Gutachten.pdf");
        // Jonas is a tenant of the property: documents for owners are not for him.
        assertThat(fileNames(jonasLogin)).isEmpty();
        assertThat(a.get(olgaLogin, "/api/v1/portal/documents/" + paulsUnit + "/content"))
                .hasStatus(HttpStatus.NOT_FOUND);
        assertThat(a.get(jonasLogin, "/api/v1/portal/documents/" + common + "/content"))
                .hasStatus(HttpStatus.NOT_FOUND);
        audience(common, "BOTH");
        assertThat(fileNames(jonasLogin)).containsExactly("Hausordnung.pdf");
    }

    /**
     * The let WE 01 owes 100.00 house money this month: an expense of Olga's owner statement (decision 115), which
     * she sees and downloads once it is final; Paul does not.
     */
    @Test
    void finalOwnerStatementsWithHouseMoneyAreVisibleToTheirOwner() {
        assertThat(JsonPath.<List<Object>>read(body(a.get(olgaLogin, "/api/v1/portal/owner-statements")), "$"))
                .isEmpty();
        assertThat(a.put(a.manager, "/api/v1/properties/" + a.propertyId + "/management-fees",
                "{\"unitType\": \"APARTMENT\", \"monthlyNetAmount\": 0.00, \"validFrom\": \"2020-01-01\"}"))
                .hasStatusOk();
        var accountant = database.createUser(a.tenant, "ACCOUNTANT");
        long statement = id(a.post(a.manager, "/api/v1/owner-statements", """
                {"propertyId": %d, "periodFrom": "%s", "periodTo": "%s"}
                """.formatted(a.propertyId, month.atDay(1), month.atEndOfMonth())));
        String shares = body(a.get(a.manager, "/api/v1/owner-statements/" + statement + "/shares"));
        assertThat(JsonPath.<List<Double>>read(shares, "$[?(@.ownerName == 'Owner, Olga')].expenses"))
                .extracting(Number::doubleValue).containsExactly(100.0);
        assertThat(a.post(accountant, "/api/v1/owner-statements/" + statement + "/finalization", "{\"version\": 1}"))
                .hasStatusOk();

        String own = body(a.get(olgaLogin, "/api/v1/portal/owner-statements"));
        assertThat(JsonPath.<List<String>>read(own, "$[*].propertyName")).containsExactly("Lindenhof");
        long share = ((Number) JsonPath.read(own, "$[0].shareId")).longValue();
        assertThat(a.get(olgaLogin, "/api/v1/portal/owner-statements/" + share + "/letter")).hasStatusOk()
                .hasContentType(MediaType.APPLICATION_PDF);
        assertThat(a.get(paulLogin, "/api/v1/portal/owner-statements/" + share + "/letter"))
                .hasStatus(HttpStatus.NOT_FOUND);
        assertThat(b.get(otherOwner, "/api/v1/portal/owner-statements/" + share + "/letter"))
                .hasStatus(HttpStatus.NOT_FOUND);
    }

    private List<String> fileNames(String login) {
        return JsonPath.read(body(a.get(login, "/api/v1/portal/documents")), "$.items[*].fileName");
    }

    private void audience(long documentId, String audience) {
        int version = JsonPath.read(body(a.get(a.manager, "/api/v1/documents/" + documentId)), "$.version");
        assertThat(a.put(a.manager, "/api/v1/documents/" + documentId + "/portal-visibility",
                "{\"audience\": \"%s\", \"version\": %d}".formatted(audience, version))).hasStatusOk();
    }

    private static long contact(PortalFixture f, String firstName, String email) {
        return id(f.post(f.manager, "/api/v1/contacts", """
                {"kind": "PERSON", "firstName": "%s", "lastName": "Owner"%s}
                """.formatted(firstName, email == null ? "" : ", \"email\": \"" + email + "\"")));
    }
}
