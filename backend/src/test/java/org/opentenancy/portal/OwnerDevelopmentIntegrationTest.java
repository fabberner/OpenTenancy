package org.opentenancy.portal;

import static org.opentenancy.jooq.Tables.ORGANIZATION;
import static org.opentenancy.portal.PortalFixture.body;
import static org.opentenancy.portal.PortalFixture.id;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.YearMonth;

import com.jayway.jsonpath.JsonPath;
import org.opentenancy.IntegrationTest;
import org.opentenancy.TestDatabase;
import org.opentenancy.TestJwtConfiguration.TestTokens;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

/**
 * The page "Development" of the owner portal (requirement 073): Olga owns WE 01, let to Jonas (base rent 700.00 +
 * prepayment 150.00), with a management fee of 30.00 net (35.70 with VAT). This month Jonas pays the deposit 2,100.00
 * (no income) and the rent 850.00, and a repair of WE 01 costs 120.00: result 850.00 − 120.00 − 35.70 = 694.30, the same as Olga's owner statement of the month.
 */
@IntegrationTest
class OwnerDevelopmentIntegrationTest {

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private TestDatabase database;

    @Autowired
    private TestTokens tokens;

    private PortalFixture a;
    private PortalFixture b;
    private long olga;
    private String olgaLogin;
    private String jonasLogin;
    private String otherOwner;

    @BeforeEach
    void setUp() {
        a = new PortalFixture(mvc, database, tokens);
        b = new PortalFixture(mvc, database, tokens);
        olga = id(a.post(a.manager, "/api/v1/contacts",
                "{\"kind\": \"PERSON\", \"firstName\": \"Olga\", \"lastName\": \"Owner\"}"));
        id(a.post(a.manager, "/api/v1/properties/" + a.propertyId + "/ownerships", """
                {"ownerContactId": %d, "unitId": %d, "shareNumerator": 1, "shareDenominator": 1,
                 "validFrom": "%s"}
                """.formatted(olga, a.flat1, a.start)));
        assertThat(a.put(a.manager, "/api/v1/properties/" + a.propertyId + "/management-fees", """
                {"unitType": "APARTMENT", "monthlyNetAmount": 30.00, "validFrom": "%s"}
                """.formatted(a.start))).hasStatusOk();
        assertThat(a.post(a.manager, "/api/v1/leases/" + a.leaseJonas + "/payments",
                "{\"bookingDate\": \"%s\", \"amount\": 2950.00, \"purpose\": \"Kaution und Miete\"}".formatted(a.start)))
                .hasStatus(HttpStatus.CREATED);
        long maintenance = ((Number) JsonPath.<java.util.List<Number>>read(body(a.get(a.manager,
                "/api/v1/cost-types")), "$[?(@.code == 'MAINTENANCE')].id").getFirst()).longValue();
        id(a.post(a.manager, "/api/v1/bills", """
                {"propertyId": %d, "unitId": %d, "costTypeId": %d, "invoiceDate": "%s", "grossAmount": 120.00,
                 "apportionableAmount": 0, "paidDate": "%s"}
                """.formatted(a.propertyId, a.flat1, maintenance, a.start, a.start)));
        olgaLogin = a.portalLogin(olga);
        jonasLogin = a.portalLogin(a.jonas);
        long otherContact = id(b.post(b.manager, "/api/v1/contacts",
                "{\"kind\": \"PERSON\", \"firstName\": \"Otto\", \"lastName\": \"Other\"}"));
        id(b.post(b.manager, "/api/v1/properties/" + b.propertyId + "/ownerships", """
                {"ownerContactId": %d, "unitId": %d, "shareNumerator": 1, "shareDenominator": 1}
                """.formatted(otherContact, b.flat3)));
        otherOwner = b.portalLogin(otherContact);
    }

    @Test
    void theOwnerSeesTheirUnitWithTheAmountsOfTheOwnerStatement() {
        String month = YearMonth.from(a.start).toString();
        assertThat(a.get(olgaLogin, "/api/v1/portal/me")).bodyJson().extractingPath("$.development").isEqualTo(true);
        assertThat(a.get(olgaLogin, "/api/v1/portal/owner/development")).hasStatusOk().bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.units[*].name").asArray().containsExactly("WE 01");
            json.assertThat().extractingPath("$.years.length()").isEqualTo(5);
            json.assertThat().extractingPath("$.months.length()").isEqualTo(12);
            json.assertThat().extractingPath("$.months[11].period").isEqualTo(month);
            json.assertThat().extractingPath("$.months[11].income").isEqualTo(850.0);
            json.assertThat().extractingPath("$.months[11].expenses.MAINTENANCE").isEqualTo(120.0);
            json.assertThat().extractingPath("$.months[11].managementFee").isEqualTo(35.7);
            json.assertThat().extractingPath("$.months[11].result").isEqualTo(694.3);
            json.assertThat().extractingPath("$.months[10].beforeOwnership").isEqualTo(true);
            json.assertThat().extractingPath("$.years[4].result").isEqualTo(694.3);
        });
        // No tenant names: units by number and location.
        assertThat(body(a.get(olgaLogin, "/api/v1/portal/owner/development"))).doesNotContain("Jonas", "Schulz");
        // The owner statement of the month says the same.
        long statement = id(a.post(a.manager, "/api/v1/owner-statements", """
                {"propertyId": %d, "periodFrom": "%s", "periodTo": "%s"}
                """.formatted(a.propertyId, a.start, YearMonth.from(a.start).atEndOfMonth())));
        assertThat(a.get(a.manager, "/api/v1/owner-statements/" + statement + "/shares")).bodyJson()
                .satisfies(json -> {
                    json.assertThat().extractingPath("$[?(@.ownerContactId == %d)].income".formatted(olga))
                            .asArray().containsExactly(850.0);
                    json.assertThat().extractingPath("$[?(@.ownerContactId == %d)].expenses".formatted(olga))
                            .asArray().containsExactly(120.0);
                    json.assertThat().extractingPath("$[?(@.ownerContactId == %d)].managementFee".formatted(olga))
                            .asArray().containsExactly(30.0);
                });
    }

    @Test
    void othersSeeNothingAndTheSettingHidesThePage() {
        // Another unit of the property, another organization's owner, a tenant: not found.
        assertThat(a.get(olgaLogin, "/api/v1/portal/owner/development?unitId=" + a.flat2))
                .hasStatus(HttpStatus.NOT_FOUND);
        assertThat(b.get(otherOwner, "/api/v1/portal/owner/development?unitId=" + a.flat1))
                .hasStatus(HttpStatus.NOT_FOUND);
        // Otto's WE 03 is not let: no page.
        assertThat(b.get(otherOwner, "/api/v1/portal/owner/development")).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(b.get(otherOwner, "/api/v1/portal/me")).bodyJson().extractingPath("$.development")
                .isEqualTo(false);
        assertThat(a.get(jonasLogin, "/api/v1/portal/owner/development")).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(a.get(olgaLogin, "/api/v1/portal/owner/development?unitId=" + a.flat1)).hasStatusOk();

        database.asOwner().update(ORGANIZATION).set(ORGANIZATION.OWNER_PORTAL_CHARTS, false)
                .where(ORGANIZATION.ID.eq(a.tenant)).execute();
        assertThat(a.get(olgaLogin, "/api/v1/portal/owner/development")).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(a.get(olgaLogin, "/api/v1/portal/me")).bodyJson().extractingPath("$.development")
                .isEqualTo(false);
        // Staff switch it on again with the organization settings.
        assertThat(a.get(a.manager, "/api/v1/organization")).bodyJson().extractingPath("$.ownerPortalCharts")
                .isEqualTo(false);
    }
}
