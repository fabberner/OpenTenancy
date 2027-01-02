package org.opentenancy.condominium;

import static org.opentenancy.jooq.Tables.CHARGE;
import static org.opentenancy.jooq.Tables.OUTGOING_EMAIL;
import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.opentenancy.IntegrationTest;
import org.opentenancy.TestDatabase;
import org.opentenancy.TestDatabase.TestUser;
import org.opentenancy.TestJwtConfiguration.TestTokens;
import org.opentenancy.shared.jobs.NightlyJobs;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * WEG community, budget and house money (requirement 029, ADR-020) with the reference example "Ahornweg 5": MEA
 * 300/250/250/200, house money 295.00/250.00/250.00/205.00.
 */
@IntegrationTest
class CondominiumIntegrationTest {

    // Per test, not static: a run across midnight would compare with the date of yesterday.
    private final LocalDate today = LocalDate.now(ZoneId.of("Europe/Berlin"));
    private final int year = today.getYear();

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private TestDatabase database;

    @Autowired
    private TestTokens tokens;

    @Autowired
    private CondominiumJob job;

    @Autowired
    private NightlyJobs nightly;

    private long tenant;
    private TestUser manager;
    private TestUser accountant;
    private TestUser clerk;
    private long propertyId;
    private long building;
    private long[] units;
    private long community;

    @BeforeEach
    void setUp() {
        tenant = database.createOrganization("WEG " + UUID.randomUUID());
        manager = database.createUser(tenant, "MANAGER");
        accountant = database.createUser(tenant, "ACCOUNTANT");
        clerk = database.createUser(tenant, "CLERK");
        propertyId = id(post(manager, "/api/v1/properties", """
                {"name": "Ahornweg 5", "address": {"street": "Ahornweg", "houseNumber": "5",
                 "zipCode": "10115", "city": "Berlin"}}
                """));
        building = ((Number) JsonPath.read(body(get(manager, "/api/v1/properties/" + propertyId)),
                "$.buildings[0].id")).longValue();
        int[] shares = {300, 250, 250, 200};
        units = new long[4];
        for (int i = 0; i < 4; i++) {
            units[i] = id(post(manager, "/api/v1/properties/" + propertyId + "/units", """
                    {"type": "APARTMENT", "name": "W%d", "buildingId": %d, "areaSqm": %d}
                    """.formatted(i + 1, building, shares[i] / 4 + 15)));
            id(post(manager, "/api/v1/properties/" + propertyId + "/allocation-values",
                    "{\"unitId\": %d, \"value\": %d}".formatted(units[i], shares[i])));
        }
        community = id(post(clerk, "/api/v1/properties/" + propertyId + "/community", """
                {"name": "WEG Ahornweg 5", "totalShares": 1000, "votingPrinciple": "HEAD",
                 "managementStart": "%d-01-01"}
                """.formatted(year)));
    }

    @Test
    void referenceBudgetGivesTheHouseMoneyAndChargesItMonthly() {
        owners();
        long reserve = ((Number) JsonPath.read(body(post(clerk, "/api/v1/communities/" + community + "/reserves", """
                {"name": "Erhaltungsrücklage", "openingBalance": 20000.00, "openingDate": "%d-01-01"}
                """.formatted(year))), "$.id")).longValue();
        long budget = id(post(clerk, "/api/v1/communities/" + community + "/budgets",
                "{\"year\": " + year + "}"));
        String details = body(put(clerk, "/api/v1/budgets/" + budget + "/lines", """
                {"version": 0, "lines": [
                  {"kind": "COST", "costTypeId": %1$d, "amount": 2400.00, "allocationKey": "CO_OWNERSHIP_SHARE"},
                  {"kind": "COST", "costTypeId": %2$d, "amount": 3600.00, "allocationKey": "CO_OWNERSHIP_SHARE"},
                  {"kind": "COST", "costTypeId": %3$d, "amount": 1200.00, "allocationKey": "CO_OWNERSHIP_SHARE"},
                  {"kind": "FEE", "description": "Verwaltervergütung", "amount": 1200.00, "allocationKey": "UNITS"},
                  {"kind": "RESERVE", "reserveId": %4$d, "amount": 3600.00, "allocationKey": "CO_OWNERSHIP_SHARE"}]}
                """.formatted(costType("BETRKV_13_INSURANCE"), costType("BETRKV_14_CARETAKER"),
                costType("BETRKV_11_LIGHTING"), reserve)));
        assertThat(JsonPath.<List<Double>>read(details, "$.units[*].monthly"))
                .containsExactly(295.0, 250.0, 250.0, 205.0);
        assertThat(JsonPath.<Double>read(details, "$.yearTotal")).isEqualTo(12000.0);

        // Clerks prepare, accountants and managers activate (decision 105).
        String activation = """
                {"activeFrom": "%d-01", "resolutionDate": "%d-01-01", "resolutionReference": "1/%d", "version": 1}
                """.formatted(year, year, year);
        assertThat(post(clerk, "/api/v1/budgets/" + budget + "/activation", activation))
                .hasStatus(HttpStatus.FORBIDDEN);
        assertThat(post(accountant, "/api/v1/budgets/" + budget + "/activation", activation)).hasStatusOk()
                .bodyJson().extractingPath("$.budget.status").isEqualTo("ACTIVE");

        int months = YearMonth.from(today).getMonthValue();
        assertThat(houseMoneyCharges()).isEqualTo(4 * months);
        nightly.runNow(job);
        assertThat(houseMoneyCharges()).isEqualTo(4 * months);

        List<Number> accounts = JsonPath.read(body(get(manager, "/api/v1/communities/" + community
                + "/unit-accounts")), "$[*].id");
        String w1Reference = JsonPath.read(body(get(manager, "/api/v1/communities/" + community
                + "/unit-accounts")), "$[0].reference");
        assertThat(w1Reference).matches("W-\\d{6}");
        assertThat(body(get(manager, "/api/v1/communities/" + community + "/unit-accounts")))
                .contains("Eigentümer, Erster");

        // A payment with the W-reference is matched automatically and allocated to W1's house money.
        long bankAccount = id(post(accountant, "/api/v1/bank-accounts", """
                {"name": "WEG Ahornweg 5", "iban": "DE89 3704 0044 0532 0130 00"}
                """));
        assertThat(put(accountant, "/api/v1/bank-accounts/" + bankAccount, """
                {"name": "WEG Ahornweg 5", "iban": "DE89 3704 0044 0532 0130 00", "version": 0,
                 "csvMapping": {"delimiter": ";", "encoding": "UTF-8", "dateFormat": "dd.MM.yyyy",
                 "decimalSeparator": ",", "bookingDateColumn": "Datum", "amountColumn": "Betrag",
                 "counterpartyNameColumn": "Name", "counterpartyIbanColumn": "IBAN",
                 "purposeColumn": "Zweck"}}
                """)).hasStatusOk();
        String csv = "Datum;Betrag;Name;IBAN;Zweck\n" + today.format(DateTimeFormatter.ofPattern("dd.MM.yyyy"))
                + ";295,00;Erster Eigentümer;DE02120300000000202051;Hausgeld " + w1Reference + "\n";
        assertThat(mvc.post().uri("/api/v1/bank-accounts/" + bankAccount + "/imports")
                .header(HttpHeaders.AUTHORIZATION, bearer(accountant)).multipart()
                .file(new MockMultipartFile("file", "weg.csv", "text/csv", csv.getBytes(StandardCharsets.UTF_8))))
                .hasStatusOk().bodyJson().extractingPath("$.allocated").isEqualTo(1);
        String account = body(get(manager, "/api/v1/unit-accounts/" + accounts.getFirst() + "/account"));
        assertThat(((Number) JsonPath.read(account, "$.paid")).doubleValue()).isEqualTo(295.0);
        assertThat(((Number) JsonPath.read(account, "$.charged")).doubleValue())
                .isLessThanOrEqualTo(295.0 * months);
        assertThat(body(get(accountant, "/api/v1/payments"))).contains(w1Reference);

        // Special levy 10,000 by MEA: W1 3,000, W2 2,500, W3 2,500, W4 2,000.
        assertThat(post(accountant, "/api/v1/communities/" + community + "/special-levies", """
                {"purpose": "Dachsanierung", "amount": 10000.00, "allocationKey": "CO_OWNERSHIP_SHARE",
                 "reserveId": %d, "dueDate": "%s", "resolutionDate": "%s"}
                """.formatted(reserve, today, today))).hasStatus(HttpStatus.CREATED);
        assertThat(database.asOwner().select(CHARGE.AMOUNT).from(CHARGE)
                .where(CHARGE.TENANT_ID.eq(tenant), CHARGE.TYPE.eq("SPECIAL_LEVY")).orderBy(CHARGE.UNIT_ACCOUNT_ID)
                .fetch(CHARGE.AMOUNT)).extracting(Number::doubleValue).containsExactly(3000.0, 2500.0, 2500.0, 2000.0);

        // Unpaid house money is dunned like rent: the letter goes to the owners of the unit account (ADR-020).
        if (months > 1) {
            assertThat(post(accountant, "/api/v1/dunning-notices/proposals", "")).hasStatusOk();
            String drafts = body(get(accountant, "/api/v1/dunning-notices?status=DRAFT&size=100"));
            List<Number> unitNotices = JsonPath.read(drafts, "$.items[?(@.unitAccountId)].id");
            assertThat(unitNotices).hasSize(4);
            String approved = body(post(accountant, "/api/v1/dunning-notices/" + unitNotices.getFirst() + "/approve",
                    "{\"version\": 0}"));
            assertThat(JsonPath.<String>read(approved, "$.status")).isEqualTo("APPROVED");
            assertThat(JsonPath.<String>read(approved, "$.leaseReference")).startsWith("W-");
            assertThat((Object) JsonPath.read(approved, "$.documentId")).isNotNull();
        }

        // Owner change of W4: the old account ends, a new one gets the charges from then on.
        assertThat(post(clerk, "/api/v1/communities/" + community + "/owner-changes", """
                {"unitId": %d, "transferDate": "%s"}
                """.formatted(units[3], today.plusDays(1)))).hasStatusOk().bodyJson()
                .extractingPath("$[?(@.unitName == 'W4')].validTo").asArray().contains(today.toString());
    }

    @Test
    void activationNeedsCompleteSharesAndOwners() {
        long budget = id(post(clerk, "/api/v1/communities/" + community + "/budgets", "{\"year\": " + year + "}"));
        put(clerk, "/api/v1/budgets/" + budget + "/lines", """
                {"version": 0, "lines": [{"kind": "FEE", "amount": 1200.00, "allocationKey": "UNITS"}]}
                """);
        String activation = """
                {"activeFrom": "%d-01", "resolutionDate": "%d-01-01", "version": 1}
                """.formatted(year, year);
        assertThat(post(manager, "/api/v1/budgets/" + budget + "/activation", activation))
                .hasStatus(HttpStatus.CONFLICT).bodyJson().extractingPath("$.code").isEqualTo("UNIT_WITHOUT_OWNER");

        assertThat(put(manager, "/api/v1/communities/" + community, """
                {"name": "WEG Ahornweg 5", "totalShares": 1200, "votingPrinciple": "SHARE", "version": 0}
                """)).hasStatusOk();
        assertThat(post(manager, "/api/v1/budgets/" + budget + "/activation", activation))
                .hasStatus(HttpStatus.CONFLICT).bodyJson().extractingPath("$.code").isEqualTo("SHARES_INCOMPLETE");
        assertThat(post(manager, "/api/v1/properties/" + propertyId + "/community", """
                {"name": "Zweite", "totalShares": 1000, "votingPrinciple": "HEAD"}
                """)).hasStatus(HttpStatus.CONFLICT).bodyJson().extractingPath("$.code").isEqualTo("COMMUNITY_EXISTS");

        TestUser reader = database.createUser(tenant, "READONLY");
        TestUser stranger = database.createUser(database.createOrganization("Other " + UUID.randomUUID()), "ADMIN");
        assertThat(get(reader, "/api/v1/budgets/" + budget)).hasStatusOk();
        assertThat(post(reader, "/api/v1/communities/" + community + "/budgets", "{\"year\": 2030}"))
                .hasStatus(HttpStatus.FORBIDDEN);
        assertThat(get(stranger, "/api/v1/communities/" + community)).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(get(stranger, "/api/v1/communities")).bodyJson().extractingPath("$").asArray().isEmpty();
    }

    @Test
    void dunningLettersOfUnitAccountsGoToTheRecipientOfLettersAtTheOwnersAddress() throws IOException {
        // Requirement 215 (L51) and decision 613. W1: Erster and Carla Co, Carla is the recipient of letters.
        // W2: Zweite without a postal address – the letter goes to the property. W3: Dritter and Dora Dorn, no
        // recipient – both names, Dora's address (the first owner with one). W4: Vierte.
        long erster = contact("Erster", "Eigentümer", "erster@example.org", "Birkenweg");
        long carla = contact("Carla", "Co", "carla@example.org", "Ulmenstraße");
        long dritter = contact("Dritter", "Eigentümer-Drei", "dritter@example.org", null);
        long dora = contact("Dora", "Dorn", "dora@example.org", "Eichenallee");
        ownership(erster, units[0], false);
        ownership(carla, units[0], true);
        ownership(contact("Zweite", "Eigentümerin", null, null), units[1], false);
        ownership(dritter, units[2], false);
        ownership(dora, units[2], false);
        ownership(contact("Vierte", "Eigentümerin-Vier", null, null), units[3], false);
        // Last year's budget: its house money is overdue whatever the day.
        long budget = id(post(clerk, "/api/v1/communities/" + community + "/budgets", "{\"year\": " + (year - 1) + "}"));
        assertThat(put(clerk, "/api/v1/budgets/" + budget + "/lines", """
                {"version": 0, "lines": [{"kind": "FEE", "amount": 1200.00, "allocationKey": "UNITS"}]}
                """)).hasStatusOk();
        assertThat(post(manager, "/api/v1/budgets/" + budget + "/activation", """
                {"activeFrom": "%d-01", "resolutionDate": "%d-01-01", "version": 1}
                """.formatted(year - 1, year - 1))).hasStatusOk();
        assertThat(post(accountant, "/api/v1/dunning-notices/proposals", "")).hasStatusOk();
        String drafts = body(get(accountant, "/api/v1/dunning-notices?status=DRAFT&size=100"));

        long w1 = notice(drafts, units[0]);
        assertThat(JsonPath.<List<String>>read(drafts, "$.items[?(@.id == " + w1 + ")].tenantNames[*]"))
                .containsExactly("Co, Carla");
        String w1Letter = approveAndRead(w1);
        assertThat(w1Letter).contains("Co, Carla", "Ulmenstraße 5", "10115 Berlin")
                .doesNotContain("Eigentümer, Erster", "Birkenweg");
        assertThat(post(accountant, "/api/v1/dunning-notices/" + w1 + "/email", "{}")).hasStatusOk();
        assertThat(emailedContacts(w1)).containsExactly(carla);

        long w2 = notice(drafts, units[1]);
        assertThat(JsonPath.<List<Boolean>>read(drafts, "$.items[?(@.id == " + w2 + ")].ownerAddressMissing"))
                .containsExactly(true);
        assertThat(JsonPath.<List<Boolean>>read(drafts, "$.items[?(@.id == " + w1 + ")].ownerAddressMissing"))
                .containsExactly(false);
        assertThat(approveAndRead(w2)).contains("Eigentümerin, Zweite", "Ahornweg 5");

        long w3 = notice(drafts, units[2]);
        assertThat(approveAndRead(w3)).contains("Dorn, Dora, Eigentümer-Drei, Dritter", "Eichenallee 5")
                .doesNotContain("Ahornweg 5");
        assertThat(post(accountant, "/api/v1/dunning-notices/" + w3 + "/email", "{}")).hasStatusOk();
        assertThat(emailedContacts(w3)).containsExactlyInAnyOrder(dritter, dora);
    }

    /** A person with an optional email and a current postal address "street 5, 10115 Berlin". */
    private long contact(String firstName, String lastName, String email, String street) {
        long contact = id(post(manager, "/api/v1/contacts", """
                {"kind": "PERSON", "firstName": "%s", "lastName": "%s", "email": %s}
                """.formatted(firstName, lastName, email == null ? "null" : "\"" + email + "\"")));
        if (street != null) {
            id(post(manager, "/api/v1/contacts/" + contact + "/addresses", """
                    {"type": "CURRENT", "address": {"street": "%s", "houseNumber": "5", "zipCode": "10115",
                     "city": "Berlin"}}
                    """.formatted(street)));
        }
        return contact;
    }

    private void ownership(long contact, long unit, boolean letterRecipient) {
        id(post(manager, "/api/v1/properties/" + propertyId + "/ownerships", """
                {"ownerContactId": %d, "unitId": %d, "shareNumerator": 1, "shareDenominator": 2,
                 "letterRecipient": %s}
                """.formatted(contact, unit, letterRecipient)));
    }

    private long notice(String drafts, long unit) {
        long account = JsonPath.<List<Number>>read(body(get(manager, "/api/v1/communities/" + community
                + "/unit-accounts")), "$[?(@.unitId == " + unit + ")].id").getFirst().longValue();
        return JsonPath.<List<Number>>read(drafts, "$.items[?(@.unitAccountId == " + account + ")].id").getFirst()
                .longValue();
    }

    private String approveAndRead(long notice) throws IOException {
        MvcTestResult approved = post(accountant, "/api/v1/dunning-notices/" + notice + "/approve",
                "{\"version\": 0}");
        assertThat(approved).hasStatusOk();
        long document = ((Number) JsonPath.read(body(approved), "$.documentId")).longValue();
        MvcTestResult pdf = get(accountant, "/api/v1/documents/" + document + "/content");
        assertThat(pdf).hasStatusOk();
        try (PDDocument letter = Loader.loadPDF(pdf.getResponse().getContentAsByteArray())) {
            return new PDFTextStripper().getText(letter);
        }
    }

    private List<Long> emailedContacts(long notice) {
        return database.asOwner().select(OUTGOING_EMAIL.CONTACT_ID).from(OUTGOING_EMAIL)
                .where(OUTGOING_EMAIL.TENANT_ID.eq(tenant), OUTGOING_EMAIL.SOURCE.eq("DUNNING_NOTICE"),
                        OUTGOING_EMAIL.SOURCE_ID.eq(notice))
                .fetch(OUTGOING_EMAIL.CONTACT_ID);
    }

    private void owners() {
        String[][] names = {{"Erster", "Eigentümer"}, {"Zweite", "Eigentümerin"}, {"Dritter", "Eigentümer-Drei"},
            {"Vierte", "Eigentümerin-Vier"}};
        for (int i = 0; i < 4; i++) {
            long contact = id(post(manager, "/api/v1/contacts", """
                    {"kind": "PERSON", "firstName": "%s", "lastName": "%s"}
                    """.formatted(names[i][0], names[i][1])));
            if (i == 0) {
                assertThat(post(manager, "/api/v1/contacts/" + contact + "/bank-accounts",
                        "{\"iban\": \"DE02120300000000202051\"}")).hasStatus(HttpStatus.CREATED);
            }
            id(post(manager, "/api/v1/properties/" + propertyId + "/ownerships", """
                    {"ownerContactId": %d, "unitId": %d, "shareNumerator": 1, "shareDenominator": 1}
                    """.formatted(contact, units[i])));
        }
    }

    private int houseMoneyCharges() {
        return database.asOwner().fetchCount(CHARGE, CHARGE.TENANT_ID.eq(tenant), CHARGE.TYPE.eq("HOUSE_MONEY"));
    }

    private long costType(String code) {
        return JsonPath.<List<Number>>read(body(get(manager, "/api/v1/cost-types")),
                "$[?(@.code == '" + code + "')].id").getFirst().longValue();
    }

    private MvcTestResult get(TestUser user, String uri) {
        return mvc.get().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer(user)).exchange();
    }

    private MvcTestResult post(TestUser user, String uri, String json) {
        return mvc.post().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer(user))
                .contentType(MediaType.APPLICATION_JSON).content(json.getBytes(StandardCharsets.UTF_8)).exchange();
    }

    private MvcTestResult put(TestUser user, String uri, String json) {
        return mvc.put().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer(user))
                .contentType(MediaType.APPLICATION_JSON).content(json.getBytes(StandardCharsets.UTF_8)).exchange();
    }

    private String bearer(TestUser user) {
        return "Bearer " + tokens.forSubject(user.subject());
    }

    private static long id(MvcTestResult result) {
        assertThat(result).hasStatus(HttpStatus.CREATED);
        return ((Number) JsonPath.read(body(result), "$.id")).longValue();
    }

    private static String body(MvcTestResult result) {
        return new String(result.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8);
    }
}
