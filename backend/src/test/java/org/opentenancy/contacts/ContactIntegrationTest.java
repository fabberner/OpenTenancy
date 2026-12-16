package org.opentenancy.contacts;

import static org.opentenancy.jooq.Tables.BANK_ACCOUNT;
import static org.opentenancy.jooq.Tables.CONTACT;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.UnsupportedEncodingException;
import java.util.Map;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import org.opentenancy.IntegrationTest;
import org.opentenancy.TestDatabase;
import org.opentenancy.TestDatabase.TestUser;
import org.opentenancy.TestJwtConfiguration.TestTokens;
import org.opentenancy.shared.tenant.TenantContext;
import org.jooq.DSLContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MockMvcTester.MockMvcRequestBuilder;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** Contacts via the REST API (requirement 003), including the GDPR rules. */
@IntegrationTest
class ContactIntegrationTest {

    private static final String URI = "/api/v1/contacts";
    private static final String IBAN = "DE89370400440532013000";

    private static final String PERSON = """
            {"kind": "PERSON", "salutation": "MS", "academicTitle": "Dr.", "firstName": " Erika ",
             "lastName": "Musterfrau", "email": "erika@example.com", "phoneMobile": "0171 7654321",
             "personalDetails": {"dateOfBirth": "1980-05-17", "placeOfBirth": "Bonn", "nationality": "DE",
                                 "idCardNumber": "L01X00T47"}}
            """;

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private TestDatabase database;

    @Autowired
    private TestTokens tokens;

    @Autowired
    private DSLContext dsl;

    private long tenant;
    private TestUser manager;

    @BeforeEach
    void createOrganization() {
        tenant = database.createOrganization("Contacts " + UUID.randomUUID());
        manager = database.createUser(tenant, "MANAGER");
    }

    @Test
    void createsAPersonWithPersonalDetails() {
        MvcTestResult result = post(manager, URI, PERSON).exchange();

        assertThat(result).hasStatus(HttpStatus.CREATED);
        var body = assertThat(result).bodyJson();
        body.extractingPath("$.displayName").isEqualTo("Musterfrau, Erika");
        body.extractingPath("$.firstName").isEqualTo("Erika");
        body.extractingPath("$.personalDetails.idCardNumber").isEqualTo("L01X00T47");
        body.extractingPath("$.addresses").asArray().isEmpty();

        long id = id(result);
        assertThat(database.asOwner().select(CONTACT.CREATED_BY).from(CONTACT).where(CONTACT.ID.eq(id))
                .fetchSingle(CONTACT.CREATED_BY)).isEqualTo(manager.userId());
    }

    @Test
    void companiesIgnorePersonFields() {
        var body = assertThat(post(manager, URI, """
                {"kind": "COMPANY", "companyName": "Hausmeister Schmidt GmbH", "lastName": "Ignored",
                 "personalDetails": {"idCardNumber": "L01X00T47"}}
                """)).hasStatus(HttpStatus.CREATED).bodyJson();

        body.extractingPath("$.displayName").isEqualTo("Hausmeister Schmidt GmbH");
        body.extractingPath("$.lastName").isNull();
        body.extractingPath("$.personalDetails").isNull();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "{\"kind\": \"PERSON\", \"firstName\": \"Max\"} | lastName | RequiredNameForKind",
            "{\"kind\": \"COMPANY\", \"lastName\": \"X\"} | companyName | RequiredNameForKind",
            "{\"kind\": \"PERSON\", \"lastName\": \"X\", \"email\": \"no-mail\"} | email | Email",
            "{\"kind\": \"PERSON\", \"lastName\": \"X\", \"personalDetails\": {\"dateOfBirth\": \"2999-01-01\"}} | personalDetails.dateOfBirth | Past",
            "{\"kind\": \"PERSON\", \"lastName\": \"X\", \"personalDetails\": {\"nationality\": \"de\"}} | personalDetails.nationality | Pattern",
            "{\"kind\": \"PERSON\", \"lastName\": \"X\", \"email\": \"erika@example\"} | email | Email",
            "{\"kind\": \"PERSON\", \"lastName\": \"X\", \"phoneMobile\": \"see note\"} | phoneMobile | PhoneNumber",
            "{\"kind\": \"PERSON\", \"lastName\": \"X\", \"phoneLandline\": \"0171 12\"} | phoneLandline | PhoneNumber",
            "{\"kind\": \"PERSON\", \"lastName\": \"Muster1\"} | lastName | PersonName",
            "{\"kind\": \"PERSON\", \"lastName\": \"X\", \"firstName\": \"M@x\"} | firstName | PersonName",
            "{\"kind\": \"PERSON\", \"lastName\": \"X\", \"personalDetails\": {\"dateOfBirth\": \"1850-01-01\"}} | personalDetails.dateOfBirth | PlausibleBirthDate",
            "{\"kind\": \"PERSON\", \"lastName\": \"X\", \"personalDetails\": {\"idCardNumber\": \"L01-X00\"}} | personalDetails.idCardNumber | Pattern"})
    void validatesContacts(String json, String field, String code) {
        var body = assertThat(post(manager, URI, json)).hasStatus(HttpStatus.BAD_REQUEST).bodyJson();

        body.extractingPath("$.errors[0].field").isEqualTo(field);
        body.extractingPath("$.errors[0].code").isEqualTo(code);
    }

    @ParameterizedTest
    @ValueSource(strings = {"ACCOUNTANT", "READONLY"})
    void readOnlyRolesGetNoPersonalDetailsAndCannotWrite(String role) {
        long id = idOf(post(manager, URI, PERSON));
        TestUser reader = database.createUser(tenant, role);

        MvcTestResult result = get(reader, URI + "/" + id).exchange();
        assertThat(result).hasStatusOk().bodyJson().extractingPath("$.personalDetails").isNull();
        assertThat(body(result)).doesNotContain("L01X00T47").doesNotContain("1980-05-17").doesNotContain("Bonn");

        assertThat(post(reader, URI, PERSON)).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(delete(reader, URI + "/" + id + "?version=0")).hasStatus(HttpStatus.FORBIDDEN);
    }

    @Test
    void theListContainsNoPersonalDetailsAndFindsByNameEmailAndCity() {
        long erika = idOf(post(manager, URI, PERSON));
        idOf(post(manager, URI, "{\"kind\": \"COMPANY\", \"companyName\": \"Elektro Weber KG\"}"));
        idOf(post(manager, URI + "/" + erika + "/addresses", address("CURRENT", "Leipzig")));

        MvcTestResult all = get(manager, URI).exchange();
        assertThat(all).bodyJson().extractingPath("$.items[*].displayName").asArray()
                .containsExactly("Elektro Weber KG", "Musterfrau, Erika");
        assertThat(body(all)).doesNotContain("L01X00T47").doesNotContain("1980-05-17");
        assertThat(all).bodyJson().extractingPath("$.items[1].city").isEqualTo("Leipzig");
        assertThat(all).bodyJson().extractingPath("$.items[1].phone").isEqualTo("+49 171 7654321");

        for (String q : new String[] {"muster", "ERIKA@", "leipzig"}) {
            assertThat(get(manager, URI + "?q=" + q)).bodyJson()
                    .extractingPath("$.items[*].displayName").asArray().containsExactly("Musterfrau, Erika");
        }
    }

    @Test
    void filtersByKindAndSortsByEmailAndCity() {
        long erika = idOf(post(manager, URI, PERSON));
        idOf(post(manager, URI + "/" + erika + "/addresses", address("CURRENT", "Leipzig")));
        long weber = idOf(post(manager, URI, """
                {"kind": "COMPANY", "companyName": "Elektro Weber KG", "email": "info@weber.example"}
                """));
        idOf(post(manager, URI + "/" + weber + "/addresses", address("CURRENT", "Aachen")));

        assertThat(get(manager, URI + "?kind=COMPANY")).bodyJson()
                .extractingPath("$.items[*].displayName").asArray().containsExactly("Elektro Weber KG");
        assertThat(get(manager, URI + "?kind=PERSON")).bodyJson()
                .extractingPath("$.items[*].displayName").asArray().containsExactly("Musterfrau, Erika");
        assertThat(get(manager, URI + "?sort=email")).bodyJson()
                .extractingPath("$.items[*].displayName").asArray()
                .containsExactly("Musterfrau, Erika", "Elektro Weber KG");
        assertThat(get(manager, URI + "?sort=city,desc")).bodyJson()
                .extractingPath("$.items[*].displayName").asArray()
                .containsExactly("Musterfrau, Erika", "Elektro Weber KG");
        assertThat(get(manager, URI + "?kind=SOMETHING").exchange()).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(get(manager, URI + "?sort=lastName").exchange()).hasStatus(HttpStatus.BAD_REQUEST);
    }

    @Test
    void updatesWithVersionAndClearsPersonalDetails() {
        long id = idOf(post(manager, URI, PERSON));

        var body = assertThat(put(manager, URI + "/" + id, """
                {"kind": "PERSON", "lastName": "Musterfrau", "version": 0}
                """)).hasStatusOk().bodyJson();
        body.extractingPath("$.firstName").isNull();
        body.extractingPath("$.salutation").isEqualTo("NONE");
        body.extractingPath("$.personalDetails.idCardNumber").isNull();
        body.extractingPath("$.version").isEqualTo(1);

        assertThat(put(manager, URI + "/" + id, "{\"kind\": \"PERSON\", \"lastName\": \"X\", \"version\": 0}"))
                .hasStatus(HttpStatus.CONFLICT);
    }

    @Test
    void storesPhoneNumbersInTheInternationalFormat() {
        String json = """
                {"kind": "PERSON", "lastName": "Musterfrau", "phoneLandline": "030/1234567",
                 "phoneMobile": "+43 664 1234567", "personalDetails": {"idCardNumber": "l01x 00t47"}}
                """;
        var body = assertThat(post(manager, URI, json)).hasStatus(HttpStatus.CREATED).bodyJson();

        body.extractingPath("$.phoneLandline").isEqualTo("+49 30 1234567");
        body.extractingPath("$.phoneMobile").isEqualTo("+43 664 1234567");
        body.extractingPath("$.personalDetails.idCardNumber").isEqualTo("L01X00T47");
    }

    @Test
    void houseNumbersStartWithADigit() {
        long id = idOf(post(manager, URI, PERSON));

        assertThat(post(manager, URI + "/" + id + "/addresses",
                address("CURRENT", "Leipzig").replace("\"houseNumber\": \"5\"", "\"houseNumber\": \"fünf\"")))
                .hasStatus(HttpStatus.BAD_REQUEST)
                .bodyJson().extractingPath("$.errors[0]").isEqualTo(
                        Map.of("field", "address.houseNumber", "code", "HouseNumber"));
    }

    @Test
    void allowsOnlyOneCurrentAddressAndChecksThePeriod() {
        long id = idOf(post(manager, URI, PERSON));
        long current = idOf(post(manager, URI + "/" + id + "/addresses", address("CURRENT", "Leipzig")));

        assertThat(post(manager, URI + "/" + id + "/addresses", address("CURRENT", "Berlin")))
                .hasStatus(HttpStatus.BAD_REQUEST)
                .bodyJson().extractingPath("$.errors[0].code").isEqualTo("OneCurrentAddress");
        assertThat(post(manager, URI + "/" + id + "/addresses", address("FORWARDING", "Berlin")))
                .hasStatus(HttpStatus.CREATED);
        assertThat(post(manager, URI + "/" + id + "/addresses", address("PREVIOUS", "Bonn")
                .replace("\"type\"", "\"validFrom\": \"2020-01-01\", \"validTo\": \"2019-01-01\", \"type\"")))
                .hasStatus(HttpStatus.BAD_REQUEST)
                .bodyJson().extractingPath("$.errors[0].field").isEqualTo("validTo");

        // Moving: the old current address becomes a previous one, then the new one can be current.
        assertThat(put(manager, URI + "/" + id + "/addresses/" + current, address("PREVIOUS", "Leipzig")
                .replace("}\n", ", \"version\": 0}\n"))).hasStatusOk();
        assertThat(post(manager, URI + "/" + id + "/addresses", address("CURRENT", "Berlin")))
                .hasStatus(HttpStatus.CREATED);
        assertThat(get(manager, URI + "/" + id)).bodyJson()
                .extractingPath("$.addresses[*].type").asArray().containsExactly("CURRENT", "FORWARDING", "PREVIOUS");
    }

    @Test
    void bankAccountsHaveAValidUniqueIban() {
        long id = idOf(post(manager, URI, PERSON));

        var created = assertThat(post(manager, URI + "/" + id + "/bank-accounts", """
                {"iban": "de89 3704 0044 0532 0130 00", "bic": "cobadeffxxx"}
                """)).hasStatus(HttpStatus.CREATED).bodyJson();
        created.extractingPath("$.iban").isEqualTo(IBAN);
        created.extractingPath("$.bic").isEqualTo("COBADEFFXXX");

        assertThat(post(manager, URI + "/" + id + "/bank-accounts", "{\"iban\": \"" + IBAN + "\"}"))
                .hasStatus(HttpStatus.BAD_REQUEST)
                .bodyJson().extractingPath("$.errors[0].code").isEqualTo("Unique");
        assertThat(post(manager, URI + "/" + id + "/bank-accounts", "{\"iban\": \"DE89370400440532013001\"}"))
                .hasStatus(HttpStatus.BAD_REQUEST)
                .bodyJson().extractingPath("$.errors[0].code").isEqualTo("ValidIban");
        assertThat(post(manager, URI + "/" + id + "/bank-accounts", "{\"iban\": \"" + IBAN + "\", \"bic\": \"X\"}"))
                .hasStatus(HttpStatus.BAD_REQUEST)
                .bodyJson().extractingPath("$.errors[0].field").isEqualTo("bic");
    }

    /**
     * Constraint violations must not carry row values into exception messages (and from there into
     * logs). Guaranteed by row-level security (PostgreSQL then omits the values) and additionally by
     * {@code logServerErrorDetail=false}.
     */
    @Test
    void databaseErrorsContainNoPersonalData() {
        long id = idOf(post(manager, URI, PERSON));
        idOf(post(manager, URI + "/" + id + "/bank-accounts", "{\"iban\": \"" + IBAN + "\"}"));

        assertThatThrownBy(() -> TenantContext.callWithTenant(tenant, () -> dsl.insertInto(BANK_ACCOUNT)
                .set(BANK_ACCOUNT.CONTACT_ID, id).set(BANK_ACCOUNT.IBAN, IBAN).execute()))
                .isInstanceOf(DuplicateKeyException.class)
                .hasMessageContaining("bank_account_iban_unique")
                .satisfies(e -> assertThat(stackMessages(e)).doesNotContain(IBAN));
    }

    @Test
    void deletesTheContactWithAddressesAndBankAccounts() {
        long id = idOf(post(manager, URI, PERSON));
        idOf(post(manager, URI + "/" + id + "/addresses", address("CURRENT", "Leipzig")));
        idOf(post(manager, URI + "/" + id + "/bank-accounts", "{\"iban\": \"" + IBAN + "\"}"));

        assertThat(delete(manager, URI + "/" + id + "?version=0")).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(get(manager, URI + "/" + id)).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(database.asOwner().fetchCount(BANK_ACCOUNT, BANK_ACCOUNT.CONTACT_ID.eq(id))).isZero();
    }

    @Test
    void contactsOfOtherOrganizationsAreNotFound() {
        long id = idOf(post(manager, URI, PERSON));
        long other = database.createOrganization("Other " + UUID.randomUUID());
        TestUser stranger = database.createUser(other, "ADMIN");

        assertThat(get(stranger, URI + "/" + id)).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(post(stranger, URI + "/" + id + "/addresses", address("CURRENT", "X")))
                .hasStatus(HttpStatus.NOT_FOUND);
        assertThat(get(stranger, URI)).bodyJson().extractingPath("$.totalItems").isEqualTo(0);
    }

    private static String address(String type, String city) {
        return """
                {"type": "%s", "address": {"street": "Gartenstraße", "houseNumber": "5", "zipCode": "04107",
                 "city": "%s"}}
                """.formatted(type, city);
    }

    private static String stackMessages(Throwable e) {
        StringBuilder messages = new StringBuilder();
        for (Throwable t = e; t != null; t = t.getCause()) {
            messages.append(t.getMessage()).append('\n');
        }
        return messages.toString();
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
        } catch (UnsupportedEncodingException e) {
            throw new IllegalStateException(e);
        }
    }
}
