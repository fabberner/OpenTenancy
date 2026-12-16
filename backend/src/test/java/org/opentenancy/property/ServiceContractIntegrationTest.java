package org.opentenancy.property;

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

/** Service providers and service contracts via the REST API (requirement 174, decisions 473–477). */
@IntegrationTest
class ServiceContractIntegrationTest {

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private TestDatabase database;

    @Autowired
    private TestTokens tokens;

    private TestUser manager;
    private TestUser accountant;
    private TestUser reader;
    private long propertyId;
    private long buildingId;
    private long caretaker;
    private long cleaningCostType;

    @BeforeEach
    void createPropertyAndProvider() {
        long tenant = database.createOrganization("Contracts " + UUID.randomUUID());
        manager = database.createUser(tenant, "MANAGER");
        accountant = database.createUser(tenant, "ACCOUNTANT");
        reader = database.createUser(tenant, "READONLY");
        propertyId = id(post(manager, "/api/v1/properties", """
                {"name": "Lindenhof", "address": {"street": "Lindenstraße", "houseNumber": "12",
                 "zipCode": "10969", "city": "Berlin"}}
                """));
        buildingId = ((Number) JsonPath.read(body(get(manager, "/api/v1/properties/" + propertyId)),
                "$.buildings[0].id")).longValue();
        caretaker = id(post(manager, "/api/v1/contacts", """
                {"kind": "COMPANY", "companyName": "Hausservice Kramer GmbH", "serviceProvider": true,
                 "trades": ["Hausmeister", "Reinigung"], "emergencyPhone": "+49 30 1234567"}
                """));
        List<Number> ids = JsonPath.read(body(get(manager, "/api/v1/cost-types")),
                "$[?(@.code == 'BETRKV_09_BUILDING_CLEANING')].id");
        cleaningCostType = ids.getFirst().longValue();
    }

    @Test
    void serviceProvidersHaveSeveralTradesAndAnEmergencyNumber() {
        assertThat(get(manager, "/api/v1/contacts/" + caretaker)).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.trades").asArray().containsExactly("Hausmeister", "Reinigung");
            json.assertThat().extractingPath("$.emergencyPhone").isEqualTo("+49 30 1234567");
        });
        assertThat(get(manager, "/api/v1/contacts?trade=Reinigung")).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.items[0].id").isEqualTo((int) caretaker);
            json.assertThat().extractingPath("$.items[0].trades").asArray().contains("Hausmeister");
        });
        assertThat(get(manager, "/api/v1/contacts?trade=Elektro")).bodyJson().extractingPath("$.items")
                .asArray().isEmpty();
    }

    @Test
    void aContractWithAPriceChangeAndANotice() {
        long contract = id(post(manager, "/api/v1/service-contracts", """
                {"propertyId": %d, "contactId": %d, "subject": "Hausmeisterdienst", "trade": "Hausmeister",
                 "costTypeId": %d, "apportionable": true, "startDate": "2026-01-01", "minimumTermMonths": 24,
                 "renewalMonths": 12, "noticeAmount": 3, "noticeUnit": "MONTHS", "noticeTo": "TERM",
                 "buildingIds": [%d], "amount": 250.00, "amountPeriod": "MONTH"}
                """.formatted(propertyId, caretaker, cleaningCostType, buildingId)));
        assertThat(post(manager, "/api/v1/service-contracts/" + contract + "/amounts", """
                {"validFrom": "2026-07-01", "amount": 265.00, "period": "MONTH"}
                """)).hasStatusOk().bodyJson().satisfies(json -> {
                    json.assertThat().extractingPath("$.amounts").asArray().hasSize(2);
                    json.assertThat().extractingPath("$.scope[0].buildingId").isEqualTo((int) buildingId);
                    json.assertThat().extractingPath("$.status").isEqualTo("RUNNING");
                    json.assertThat().extractingPath("$.nextEnd").isNotNull();
                });
        assertThat(post(manager, "/api/v1/service-contracts/" + contract + "/amounts", """
                {"validFrom": "2026-07-01", "amount": 270.00, "period": "MONTH"}
                """)).hasStatus(HttpStatus.BAD_REQUEST);

        assertThat(get(manager, "/api/v1/service-contracts/" + contract + "/notice-suggestion?noticeDate=2027-09-30"))
                .bodyJson().extractingPath("$.endDate").isEqualTo("2027-12-31");
        assertThat(get(manager, "/api/v1/service-contracts/" + contract + "/notice-suggestion?noticeDate=2027-10-01"))
                .bodyJson().extractingPath("$.endDate").isEqualTo("2028-12-31");
        int version = JsonPath.read(body(get(manager, "/api/v1/service-contracts/" + contract)), "$.version");
        assertThat(post(manager, "/api/v1/service-contracts/" + contract + "/notice", """
                {"noticeDate": "2026-09-15", "endDate": "2027-12-31", "version": %d}
                """.formatted(version))).hasStatusOk().bodyJson().satisfies(json -> {
                    json.assertThat().extractingPath("$.status").isEqualTo("NOTICE_GIVEN");
                    json.assertThat().extractingPath("$.endWithoutNotice").isEqualTo("2027-12-31");
                });
        assertThat(get(manager, "/api/v1/service-contracts?propertyId=" + propertyId + "&status=NOTICE_GIVEN"))
                .bodyJson().extractingPath("$.totalItems").isEqualTo(1);
    }

    @Test
    void theProviderOfAContractStaysAServiceProvider() {
        id(post(manager, "/api/v1/service-contracts", minimal()));
        int version = JsonPath.read(body(get(manager, "/api/v1/contacts/" + caretaker)), "$.version");
        assertThat(put(manager, "/api/v1/contacts/" + caretaker, """
                {"kind": "COMPANY", "companyName": "Hausservice Kramer GmbH", "serviceProvider": false,
                 "version": %d}
                """.formatted(version))).hasStatus(HttpStatus.CONFLICT).bodyJson().extractingPath("$.code")
                .isEqualTo("CONTACT_IS_CONTRACTOR");
    }

    @Test
    void recordedBillsLinkAndBlockTheDelete() {
        long contract = id(post(manager, "/api/v1/service-contracts", minimal()));
        id(post(accountant, "/api/v1/bills", """
                {"propertyId": %d, "costTypeId": %d, "vendorContactId": %d, "invoiceDate": "2026-03-01",
                 "grossAmount": 250.00, "apportionableAmount": 250.00, "serviceContractId": %d}
                """.formatted(propertyId, cleaningCostType, caretaker, contract)));
        assertThat(get(accountant, "/api/v1/bills?serviceContractId=" + contract)).bodyJson()
                .extractingPath("$.totalItems").isEqualTo(1);
        int version = JsonPath.read(body(get(manager, "/api/v1/service-contracts/" + contract)), "$.version");
        assertThat(mvc.delete().uri("/api/v1/service-contracts/" + contract + "?version=" + version)
                .header(HttpHeaders.AUTHORIZATION, bearer(manager)).exchange())
                .hasStatus(HttpStatus.CONFLICT).bodyJson().extractingPath("$.code").isEqualTo("CONTRACT_HAS_BILLS");
    }

    @Test
    void theStatementCheckNamesContractsWithoutBill() {
        id(post(manager, "/api/v1/service-contracts", minimal()));
        long run = id(post(accountant, "/api/v1/statement-runs", """
                {"propertyId": %d, "periodFrom": "2026-01-01", "periodTo": "2026-12-31"}
                """.formatted(propertyId)));
        String findings = body(get(accountant, "/api/v1/statement-runs/" + run + "/completeness"));
        assertThat(JsonPath.<List<String>>read(findings, "$[?(@.code == 'CONTRACT_WITHOUT_BILL')].params.contract"))
                .containsExactly("Treppenhausreinigung");

        // A bill of the vendor and cost type in the period is enough, even without the link.
        id(post(accountant, "/api/v1/bills", """
                {"propertyId": %d, "costTypeId": %d, "vendorContactId": %d, "invoiceDate": "2026-12-31",
                 "servicePeriodFrom": "2026-01-01", "servicePeriodTo": "2026-12-31",
                 "grossAmount": 3000.00, "apportionableAmount": 3000.00}
                """.formatted(propertyId, cleaningCostType, caretaker)));
        findings = body(get(accountant, "/api/v1/statement-runs/" + run + "/completeness"));
        assertThat(JsonPath.<List<Object>>read(findings, "$[?(@.code == 'CONTRACT_WITHOUT_BILL')]")).isEmpty();
    }

    @Test
    void readersSeeContractsButChangeNothing() {
        long contract = id(post(manager, "/api/v1/service-contracts", minimal()));
        assertThat(get(reader, "/api/v1/service-contracts/" + contract)).hasStatusOk().bodyJson()
                .extractingPath("$.currentAmount.amount").isEqualTo(250.0);
        assertThat(post(reader, "/api/v1/service-contracts", minimal())).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(post(manager, "/api/v1/service-contracts", minimal().replace("\"contactId\": " + caretaker,
                "\"contactId\": " + id(post(manager, "/api/v1/contacts", """
                        {"kind": "PERSON", "lastName": "Kein Dienstleister"}
                        """))))).hasStatus(HttpStatus.BAD_REQUEST).bodyJson().extractingPath("$.errors[0].code")
                .isEqualTo("ServiceProvider");
    }

    private String minimal() {
        return """
                {"propertyId": %d, "contactId": %d, "subject": "Treppenhausreinigung", "costTypeId": %d,
                 "apportionable": true, "startDate": "2025-01-01", "amount": 250.00, "amountPeriod": "MONTH"}
                """.formatted(propertyId, caretaker, cleaningCostType);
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
