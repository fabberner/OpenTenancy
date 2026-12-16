package org.opentenancy.paperless;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import org.opentenancy.IntegrationTest;
import org.opentenancy.TestDatabase;
import org.opentenancy.TestDatabase.TestUser;
import org.opentenancy.TestJwtConfiguration.TestTokens;
import org.junit.jupiter.api.AfterEach;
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
 * Bills from Paperless-ngx against a stand-in (requirement 165). Hand example: the invoice of the caretaker with the
 * custom fields Rechnungsnummer "HS-2026-117" and Betrag "EUR357.00", dated 2026-11-28, from the correspondent
 * "Schmidt Hausmeisterservice", which is not assigned yet: the vendor "Hausmeisterservice Schmidt GmbH" is suggested by
 * its similar name, cost type and property come from its last bill (caretaker, the property), and the property tag
 * agrees.
 */
@IntegrationTest
class PaperlessBillIntegrationTest {

    private static final String URI = "/api/v1/paperless/documents";

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private TestDatabase database;

    @Autowired
    private TestTokens tokens;

    private FakePaperless paperless;
    private TestUser accountant;
    private TestUser clerk;
    private long inboxTag;
    private long invoice;
    private long dollars;
    private long property;
    private long vendor;
    private long caretaker;

    @BeforeEach
    void organization() {
        paperless = new FakePaperless();
        inboxTag = paperless.tag("opentenancy");
        long correspondent = paperless.correspondent("Schmidt Hausmeisterservice");
        long invoiceType = paperless.documentType("Rechnung");
        long number = paperless.customField("Rechnungsnummer", "string");
        long amount = paperless.customField("Betrag", "monetary");
        String name = "Lindenhof " + UUID.randomUUID().toString().substring(0, 8);
        long propertyTag = paperless.tag(name);
        long tenant = database.createOrganization("Bills " + UUID.randomUUID());
        TestUser admin = database.createUser(tenant, "ADMIN");
        accountant = database.createUser(tenant, "ACCOUNTANT");
        clerk = database.createUser(tenant, "CLERK");
        assertThat(put(admin, "/api/v1/paperless/connection", """
                {"baseUrl": "%s", "token": "%s", "inboxTag": "opentenancy", "filedTag": "opentenancy-übernommen",
                 "ignoredTag": "opentenancy-ignoriert", "invoiceNumberField": "Rechnungsnummer",
                 "amountField": "Betrag"}
                """.formatted(paperless.url(), FakePaperless.TOKEN))).hasStatusOk();
        property = id(post(admin, "/api/v1/properties", """
                {"name": "%s", "address": {"street": "Lindenstraße", "houseNumber": "12", "zipCode": "10969",
                 "city": "Berlin"}}
                """.formatted(name)));
        vendor = id(post(admin, "/api/v1/contacts", """
                {"kind": "COMPANY", "companyName": "Hausmeisterservice Schmidt GmbH"}
                """));
        List<Number> ids = JsonPath.read(body(get(admin, "/api/v1/cost-types")),
                "$[?(@.code == 'BETRKV_14_CARETAKER')].id");
        caretaker = ids.getFirst().longValue();
        assertThat(post(accountant, "/api/v1/bills", """
                {"propertyId": %d, "vendorContactId": %d, "costTypeId": %d, "invoiceNumber": "HS-2026-116",
                 "invoiceDate": "2026-10-31", "grossAmount": 357.00, "apportionableAmount": 357.00}
                """.formatted(property, vendor, caretaker))).hasStatus(HttpStatus.CREATED);
        invoice = paperless.document("Rechnung Hausmeisterdienst November 2026", "2026-11-28", correspondent,
                invoiceType, List.of(inboxTag, propertyTag), Map.of(number, "HS-2026-117", amount, "EUR357.00"),
                FakePaperless.pdf("caretaker november")).id();
        dollars = paperless.document("Invoice subscription", "2026-12-03", null, invoiceType, List.of(inboxTag),
                Map.of(number, "CT-88812", amount, "USD120.00"), FakePaperless.pdf("subscription")).id();
    }

    @AfterEach
    void stop() {
        paperless.close();
    }

    @Test
    void anInvoiceBecomesABillWithTheValuesOfPaperless() {
        String proposal = body(get(accountant, URI + "/" + invoice + "/bill-proposal"));
        assertThat(JsonPath.<String>read(proposal, "$.invoiceNumber")).isEqualTo("HS-2026-117");
        assertThat(JsonPath.<Double>read(proposal, "$.grossAmount")).isEqualTo(357.00);
        assertThat(JsonPath.<String>read(proposal, "$.invoiceDate")).isEqualTo("2026-11-28");
        assertThat(((Number) JsonPath.read(proposal, "$.vendorContactId")).longValue()).isEqualTo(vendor);
        assertThat(JsonPath.<String>read(proposal, "$.vendorSource")).isEqualTo("SIMILAR");
        assertThat(((Number) JsonPath.read(proposal, "$.propertyId")).longValue()).isEqualTo(property);
        assertThat(JsonPath.<String>read(proposal, "$.propertySource")).isEqualTo("TAG");
        assertThat(((Number) JsonPath.read(proposal, "$.costTypeId")).longValue()).isEqualTo(caretaker);
        assertThat(JsonPath.<Boolean>read(proposal, "$.apportionable")).isTrue();
        assertThat(JsonPath.<List<String>>read(proposal, "$.missingFields")).isEmpty();

        // The dialog saves the bill with the file (as for uploads), then the filing is recorded.
        long bill = id(post(accountant, "/api/v1/bills", """
                {"propertyId": %d, "vendorContactId": %d, "costTypeId": %d, "invoiceNumber": "HS-2026-117",
                 "invoiceDate": "2026-11-28", "grossAmount": 357.00, "apportionableAmount": 357.00}
                """.formatted(property, vendor, caretaker)));
        MvcTestResult attached = mvc.post().uri("/api/v1/bills/" + bill + "/document")
                .header(HttpHeaders.AUTHORIZATION, bearer(accountant)).multipart()
                .file(new MockMultipartFile("file", "Rechnung.pdf", "application/pdf",
                        FakePaperless.pdf("caretaker november"))).exchange();
        assertThat(attached).hasStatusOk();
        long documentId = ((Number) JsonPath.read(body(attached), "$.documentId")).longValue();

        String filed = body(post(accountant, URI + "/" + invoice + "/bill-filing", "{\"billId\": " + bill + "}"));
        assertThat(JsonPath.<Boolean>read(filed, "$.tagsUpdated")).isTrue();
        assertThat(paperless.documents.get(invoice).tags()).doesNotContain(inboxTag)
                .contains(paperless.tagId("opentenancy-übernommen"));
        assertThat(((Number) JsonPath.read(body(get(accountant, "/api/v1/documents/" + documentId)),
                "$.paperlessDocumentId")).longValue()).isEqualTo(invoice);
        // The bill leads back to Paperless-ngx (requirement 218); one with an uploaded file does not.
        assertThat(((Number) JsonPath.read(body(get(accountant, "/api/v1/bills/" + bill)), "$.paperlessDocumentId"))
                .longValue()).isEqualTo(invoice);
        long uploaded = id(post(accountant, "/api/v1/bills", """
                {"propertyId": %d, "vendorContactId": %d, "costTypeId": %d, "invoiceNumber": "HS-2026-118",
                 "invoiceDate": "2026-12-28", "grossAmount": 357.00, "apportionableAmount": 357.00}
                """.formatted(property, vendor, caretaker)));
        assertThat(mvc.post().uri("/api/v1/bills/" + uploaded + "/document")
                .header(HttpHeaders.AUTHORIZATION, bearer(accountant)).multipart()
                .file(new MockMultipartFile("file", "Rechnung.pdf", "application/pdf",
                        FakePaperless.pdf("caretaker december"))).exchange()).hasStatusOk();
        assertThat(JsonPath.<Object>read(body(get(accountant, "/api/v1/bills/" + uploaded)),
                "$.paperlessDocumentId")).isNull();

        // The correspondent is now assigned to the vendor.
        long next = paperless.document("Rechnung Dezember", "2026-12-28",
                paperless.documents.get(invoice).correspondent(), null, List.of(inboxTag), Map.of(),
                FakePaperless.pdf("caretaker december")).id();
        assertThat(JsonPath.<String>read(body(get(accountant, URI + "/" + next + "/bill-proposal")),
                "$.vendorSource")).isEqualTo("ASSIGNED");
    }

    @Test
    void anotherCurrencyIsNotTakenOver() {
        String proposal = body(get(accountant, URI + "/" + dollars + "/bill-proposal"));
        assertThat(JsonPath.<Object>read(proposal, "$.grossAmount")).isNull();
        assertThat(JsonPath.<Object>read(proposal, "$.vendorContactId")).isNull();
        assertThat(JsonPath.<String>read(proposal, "$.amountNotTaken")).isEqualTo("USD120.00");
        assertThat(JsonPath.<String>read(proposal, "$.invoiceNumber")).isEqualTo("CT-88812");
    }

    @Test
    void missingCustomFieldsAreNamedForTheHint() {
        // Requirement 218: an empty field on the document, or no such custom field in Paperless-ngx at all.
        long withoutAmount = paperless.document("Rechnung ohne Betrag", "2026-12-01", null, null, List.of(inboxTag),
                Map.of(paperless.customFields.keySet().iterator().next(), "HS-2026-120"),
                FakePaperless.pdf("without amount")).id();
        String proposal = body(get(accountant, URI + "/" + withoutAmount + "/bill-proposal"));
        assertThat(JsonPath.<List<String>>read(proposal, "$.missingFields")).containsExactly("AMOUNT");
        assertThat(JsonPath.<List<String>>read(proposal, "$.missingFieldNames")).containsExactly("Betrag");

        paperless.customFields.clear();
        assertThat(JsonPath.<List<String>>read(body(get(accountant, URI + "/" + invoice + "/bill-proposal")),
                "$.missingFields")).containsExactly("INVOICE_NUMBER", "AMOUNT");
    }

    @Test
    void clerksDoNotRecordBills() {
        assertThat(get(clerk, URI + "/" + invoice + "/bill-proposal")).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(post(clerk, URI + "/" + invoice + "/bill-filing", "{\"billId\": 1}"))
                .hasStatus(HttpStatus.FORBIDDEN);
    }

    private long id(MvcTestResult result) {
        assertThat(result).hasStatus(HttpStatus.CREATED);
        return ((Number) JsonPath.read(body(result), "$.id")).longValue();
    }

    private MvcTestResult get(TestUser user, String uri) {
        return mvc.get().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer(user)).exchange();
    }

    private MvcTestResult put(TestUser user, String uri, String json) {
        return mvc.put().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer(user))
                .contentType(MediaType.APPLICATION_JSON).content(json).exchange();
    }

    private MvcTestResult post(TestUser user, String uri, String json) {
        var request = mvc.post().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer(user));
        if (json != null) {
            request = request.contentType(MediaType.APPLICATION_JSON).content(json);
        }
        return request.exchange();
    }

    private String bearer(TestUser user) {
        return "Bearer " + tokens.forSubject(user.subject());
    }

    private static String body(MvcTestResult result) {
        try {
            return result.getResponse().getContentAsString(StandardCharsets.UTF_8);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
