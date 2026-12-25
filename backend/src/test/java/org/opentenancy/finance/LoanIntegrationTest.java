package org.opentenancy.finance;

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
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** Loans via the REST API with the example of requirement 070 and the permissions of decision 236. */
@IntegrationTest
class LoanIntegrationTest {

    private static final String LOAN = """
            {"purpose": "PURCHASE", "type": "ANNUITY", "principal": 200000.00, "payoutDate": "2026-01-01",
             "firstInstalmentDate": "2026-02-01", "interestRate": 3.600, "instalment": 1000.00,
             "fixedUntil": "2036-01-31", "loanNumber": "4711",
             "properties": [{"propertyId": %d, "sharePercent": 100}]}
            """;

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private TestDatabase database;

    @Autowired
    private TestTokens tokens;

    private TestUser accountant;
    private TestUser clerk;
    private TestUser reader;
    private long propertyId;

    @BeforeEach
    void createProperty() {
        long tenant = database.createOrganization("Loans " + UUID.randomUUID());
        TestUser manager = database.createUser(tenant, "MANAGER");
        accountant = database.createUser(tenant, "ACCOUNTANT");
        clerk = database.createUser(tenant, "CLERK");
        reader = database.createUser(tenant, "READONLY");
        propertyId = id(post(manager, "/api/v1/properties", """
                {"name": "Lindenhof", "address": {"street": "Lindenstraße", "houseNumber": "12",
                 "zipCode": "10969", "city": "Berlin"}}
                """));
    }

    @Test
    void planEventsAndYearlySums() {
        long loan = id(post(accountant, "/api/v1/loans", LOAN.formatted(propertyId)));

        assertThat(get(accountant, "/api/v1/loans/" + loan)).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.plan[0].interest").isEqualTo(600.0);
            json.assertThat().extractingPath("$.plan[1].repayment").isEqualTo(401.2);
            json.assertThat().extractingPath("$.loan.properties[0].propertyName").isEqualTo("Lindenhof");
        });
        // Special repayment of 10,000.00 on 1 July 2026: the August instalment pays 562.75 interest.
        assertThat(post(accountant, "/api/v1/loans/" + loan + "/events", """
                {"date": "2026-07-01", "type": "SPECIAL_REPAYMENT", "amount": 10000.00}
                """)).hasStatusOk().bodyJson().satisfies(json -> {
                    json.assertThat().extractingPath("$.plan[6].interest").isEqualTo(562.75);
                    json.assertThat().extractingPath("$.years[0].interest").isEqualTo(6382.51);
                });
        assertThat(post(accountant, "/api/v1/loans/" + loan + "/events", """
                {"date": "2026-08-01", "type": "SPECIAL_REPAYMENT", "amount": 500000.00}
                """)).hasStatus(HttpStatus.BAD_REQUEST).bodyJson().extractingPath("$.errors[0].code")
                .isEqualTo("AboveDebt");
        assertThat(get(accountant, "/api/v1/loans?propertyId=" + propertyId)).bodyJson()
                .extractingPath("$[0].loanNumber").isEqualTo("4711");
    }

    @ParameterizedTest
    @CsvSource({
            "'\"type\": \"SPECIAL_REPAYMENT\"', amount, NotNull",
            "'\"type\": \"SPECIAL_REPAYMENT\", \"amount\": 0.00', amount, Positive",
            "'\"type\": \"DEBT_CORRECTION\"', amount, NotNull",
            "'\"type\": \"RATE_CHANGE\", \"instalment\": 1200.00', interestRate, NotNull"})
    void eventWithoutItsValueIsRefused(String values, String field, String code) {
        long loan = id(post(accountant, "/api/v1/loans", LOAN.formatted(propertyId)));

        assertThat(post(accountant, "/api/v1/loans/" + loan + "/events", "{\"date\": \"2026-07-01\", " + values + "}"))
                .hasStatus(HttpStatus.BAD_REQUEST).bodyJson().satisfies(json -> {
                    json.assertThat().extractingPath("$.errors[0].field").isEqualTo(field);
                    json.assertThat().extractingPath("$.errors[0].code").isEqualTo(code);
                });
    }

    @Test
    void debtAtTheEndOfTheFixedInterestAndNeverRepaid() {
        // Requirement 214, L33: fixed until 31.03.2026 → 199,198.80 still owed after the instalment of 01.03.
        long loan = id(post(accountant, "/api/v1/loans",
                LOAN.formatted(propertyId).replace("2036-01-31", "2026-03-31")));

        assertThat(get(accountant, "/api/v1/loans/" + loan)).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.debtAtFixedInterestEnd").isEqualTo(199198.8);
            json.assertThat().extractingPath("$.neverRepaid").isEqualTo(false);
            json.assertThat().extractingPath("$.loan.debtAtFixedInterestEnd").isEqualTo(199198.8);
        });
        // 7.000 % from 01.03.2026: 1,161.99 interest > 1,000.00 instalment, the debt never falls.
        assertThat(post(accountant, "/api/v1/loans/" + loan + "/events", """
                {"date": "2026-03-01", "type": "RATE_CHANGE", "interestRate": 7.000}
                """)).hasStatusOk().bodyJson().extractingPath("$.neverRepaid").isEqualTo(true);
        assertThat(get(accountant, "/api/v1/loans")).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$[0].neverRepaid").isEqualTo(true);
            json.assertThat().extractingPath("$[0].debtAtFixedInterestEnd").isEqualTo(199198.8);
        });
    }

    @Test
    void withoutFixedInterestThereIsNoDebtAtItsEnd() {
        long loan = id(post(accountant, "/api/v1/loans",
                LOAN.formatted(propertyId).replace("\"fixedUntil\": \"2036-01-31\",", "")));

        assertThat(get(accountant, "/api/v1/loans/" + loan)).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.debtAtFixedInterestEnd").isNull();
            json.assertThat().extractingPath("$.neverRepaid").isEqualTo(false);
        });
    }

    @Test
    void annuityMustPayMoreThanTheInterestAndSharesAddUpTo100() {
        assertThat(post(accountant, "/api/v1/loans", LOAN.formatted(propertyId).replace("1000.00", "500.00")))
                .hasStatus(HttpStatus.BAD_REQUEST).bodyJson().extractingPath("$.errors[0].code")
                .isEqualTo("BelowInterest");
        assertThat(post(accountant, "/api/v1/loans", LOAN.formatted(propertyId).replace("\"sharePercent\": 100",
                "\"sharePercent\": 60"))).hasStatus(HttpStatus.BAD_REQUEST).bodyJson()
                .extractingPath("$.errors[0].code").isEqualTo("SharesSum100");
    }

    @Test
    void clerksSeeNoLoansAndReadersChangeNothing() {
        long loan = id(post(accountant, "/api/v1/loans", LOAN.formatted(propertyId)));

        assertThat(get(clerk, "/api/v1/loans")).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(get(clerk, "/api/v1/loans/" + loan)).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(get(reader, "/api/v1/loans/" + loan)).hasStatusOk();
        assertThat(post(reader, "/api/v1/loans", LOAN.formatted(propertyId))).hasStatus(HttpStatus.FORBIDDEN);
    }

    @Test
    void theFinanceReportShowsInterestAndRepayment() {
        id(post(accountant, "/api/v1/loans", LOAN.formatted(propertyId)));

        assertThat(get(accountant, "/api/v1/reports/finances?propertyId=" + propertyId
                + "&from=2026-02&to=2026-02")).bodyJson().satisfies(json -> {
                    json.assertThat().extractingPath("$.months[0].expenses.LOAN_INTEREST").isEqualTo(600.0);
                    json.assertThat().extractingPath("$.months[0].expenses.LOAN_REPAYMENT").isEqualTo(400.0);
                });
    }

    private MvcTestResult get(TestUser user, String uri) {
        return mvc.get().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer(user)).exchange();
    }

    private MvcTestResult post(TestUser user, String uri, String json) {
        return mvc.post().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer(user))
                .contentType(MediaType.APPLICATION_JSON).content(json).exchange();
    }

    private String bearer(TestUser user) {
        return "Bearer " + tokens.forSubject(user.subject());
    }

    private static long id(MvcTestResult result) {
        assertThat(result).hasStatus(HttpStatus.CREATED);
        String body = body(result);
        Object id = JsonPath.read(body, body.contains("\"loan\"") ? "$.loan.id" : "$.id");
        return ((Number) id).longValue();
    }

    private static String body(MvcTestResult result) {
        try {
            return result.getResponse().getContentAsString();
        } catch (UnsupportedEncodingException e) {
            throw new IllegalStateException(e);
        }
    }
}
