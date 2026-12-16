package org.opentenancy.accounting;

import static org.opentenancy.jooq.Tables.PAYMENT;
import static org.assertj.core.api.Assertions.assertThat;

import java.io.UnsupportedEncodingException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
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
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** Bills via the REST API (requirement 012). */
@IntegrationTest
class BillIntegrationTest {

    private static final String VENDOR_IBAN = "DE27100777770209299700";

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private TestDatabase database;

    @Autowired
    private TestTokens tokens;

    private long tenant;
    private TestUser manager;
    private TestUser accountant;
    private long propertyId;
    private long unitId;
    private long vendor;
    private long insurance;

    @BeforeEach
    void createPropertyAndVendor() {
        tenant = database.createOrganization("Bills " + UUID.randomUUID());
        manager = database.createUser(tenant, "MANAGER");
        accountant = database.createUser(tenant, "ACCOUNTANT");
        propertyId = id(post(manager, "/api/v1/properties", """
                {"name": "Lindenhof", "address": {"street": "Lindenstraße", "houseNumber": "12",
                 "zipCode": "10969", "city": "Berlin"}}
                """));
        long building = ((Number) JsonPath.read(body(get(manager, "/api/v1/properties/" + propertyId)),
                "$.buildings[0].id")).longValue();
        unitId = id(post(manager, "/api/v1/properties/" + propertyId + "/units", """
                {"type": "APARTMENT", "name": "WE 01", "buildingId": %d, "areaSqm": 60}
                """.formatted(building)));
        vendor = id(post(manager, "/api/v1/contacts",
                "{\"kind\": \"COMPANY\", \"companyName\": \"Musterhaus Versicherung AG\"}"));
        assertThat(post(manager, "/api/v1/contacts/" + vendor + "/bank-accounts",
                "{\"iban\": \"" + VENDOR_IBAN + "\"}")).hasStatus(HttpStatus.CREATED);
        List<Number> ids = JsonPath.read(body(get(manager, "/api/v1/cost-types")),
                "$[?(@.code == 'BETRKV_13_INSURANCE')].id");
        insurance = ids.getFirst().longValue();
    }

    @Test
    void accountantRecordsBillsWithServicePeriodAndSeesDuplicates() {
        long bill = id(post(accountant, "/api/v1/bills", bill("V-778", "1460.00", "1460.00", "null")));

        assertThat(get(accountant, "/api/v1/bills/" + bill)).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.vendorName").isEqualTo("Musterhaus Versicherung AG");
            json.assertThat().extractingPath("$.costTypeName").isEqualTo("Sach- und Haftpflichtversicherung");
            json.assertThat().extractingPath("$.status").isEqualTo("RECORDED");
            json.assertThat().extractingPath("$.possibleDuplicate").isEqualTo(false);
        });
        // The service period overlaps 2026 and 2027, not 2028.
        assertThat(get(accountant, "/api/v1/bills?year=2027&propertyId=" + propertyId)).bodyJson()
                .extractingPath("$.totalItems").isEqualTo(1);
        assertThat(get(accountant, "/api/v1/bills?year=2028")).bodyJson().extractingPath("$.totalItems")
                .isEqualTo(0);

        // Same vendor and invoice number: allowed, but marked.
        long duplicate = id(post(accountant, "/api/v1/bills", bill("v-778", "100.00", "100.00", "null")));
        assertThat(get(accountant, "/api/v1/bills/" + duplicate)).bodyJson()
                .extractingPath("$.possibleDuplicate").isEqualTo(true);
        assertThat(post(accountant, "/api/v1/bills/" + duplicate + "/void", "{\"version\": 0}")).hasStatusOk()
                .bodyJson().extractingPath("$.status").isEqualTo("VOID");
        assertThat(get(accountant, "/api/v1/bills/" + bill)).bodyJson().extractingPath("$.possibleDuplicate")
                .isEqualTo(false);
        assertThat(put(accountant, "/api/v1/bills/" + duplicate,
                bill("v-778", "100.00", "100.00", "null").replace("}\n", ", \"version\": 1}\n")))
                .hasStatus(HttpStatus.CONFLICT).bodyJson().extractingPath("$.code").isEqualTo("BILL_VOID");
    }

    @Test
    void amountsAndScopeAreValidated() {
        assertThat(post(accountant, "/api/v1/bills", bill("1", "100.00", "100.01", "null")))
                .hasStatus(HttpStatus.BAD_REQUEST).bodyJson().extractingPath("$.errors[0].code")
                .isEqualTo("AtMostGross");
        assertThat(post(accountant, "/api/v1/bills", bill("1", "100.00", "80.00", "80.01")))
                .hasStatus(HttpStatus.BAD_REQUEST).bodyJson().extractingPath("$.errors[0].code")
                .isEqualTo("AtMostApportionable");
        assertThat(post(accountant, "/api/v1/bills", bill("1", "100.00", "80.00", "null")
                .replace("\"servicePeriodTo\": \"2027-06-30\"", "\"servicePeriodTo\": \"2026-06-30\"")))
                .hasStatus(HttpStatus.BAD_REQUEST).bodyJson().extractingPath("$.errors[0].code")
                .isEqualTo("ValidPeriod");

        long otherProperty = id(post(manager, "/api/v1/properties", """
                {"name": "Birkenweg", "address": {"street": "Birkenweg", "houseNumber": "3",
                 "zipCode": "50667", "city": "Köln"}}
                """));
        String withUnit = bill("1", "100.00", "80.00", "null").replace("{\"propertyId\"",
                "{\"unitId\": " + unitId + ", \"propertyId\"");
        assertThat(post(accountant, "/api/v1/bills", withUnit)).hasStatus(HttpStatus.CREATED).bodyJson()
                .extractingPath("$.scopeName").isEqualTo("WE 01");
        assertThat(post(accountant, "/api/v1/bills", withUnit.replace("\"propertyId\": " + propertyId,
                "\"propertyId\": " + otherProperty))).hasStatus(HttpStatus.BAD_REQUEST).bodyJson()
                .extractingPath("$.errors[0].field").isEqualTo("unitId");
    }

    @Test
    void maintenanceBillsHaveNoApportionableAmount() {
        // Requirement 067: a repair is a cost of the landlord.
        List<Number> ids = JsonPath.read(body(get(manager, "/api/v1/cost-types")), "$[?(@.code == 'MAINTENANCE')].id");
        String repair = bill("R-1", "1200.00", "1200.00", "null").replace("\"costTypeId\": " + insurance,
                "\"costTypeId\": " + ids.getFirst().longValue());
        assertThat(post(accountant, "/api/v1/bills", repair)).hasStatus(HttpStatus.BAD_REQUEST).bodyJson()
                .extractingPath("$.errors[0].code").isEqualTo("NotApportionableGroup");
        assertThat(post(accountant, "/api/v1/bills", repair.replace("\"apportionableAmount\": 1200.00",
                "\"apportionableAmount\": 0.00"))).hasStatus(HttpStatus.CREATED);
    }

    @Test
    void outgoingPaymentsAreSuggestedAndLinked() {
        long bill = id(post(accountant, "/api/v1/bills", bill("V-778", "1460.00", "1460.00", "null")));
        long byIban = outgoingPayment("1000.00", VENDOR_IBAN, LocalDate.of(2026, 7, 10));
        long byAmount = outgoingPayment("1460.00", null, LocalDate.of(2026, 9, 1));
        long both = outgoingPayment("1460.00", VENDOR_IBAN, LocalDate.of(2026, 7, 2));
        outgoingPayment("99.00", null, LocalDate.of(2026, 7, 2));

        assertThat(get(accountant, "/api/v1/bills/" + bill + "/payment-suggestions")).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$[*].paymentId").asArray()
                    .containsExactly((int) both, (int) byAmount, (int) byIban);
            json.assertThat().extractingPath("$[0].ibanMatches").isEqualTo(true);
            json.assertThat().extractingPath("$[1].ibanMatches").isEqualTo(false);
        });

        assertThat(put(accountant, "/api/v1/bills/" + bill + "/payment",
                "{\"paymentId\": %d, \"version\": 0}".formatted(both))).hasStatusOk().bodyJson().satisfies(json -> {
                    json.assertThat().extractingPath("$.paymentId").isEqualTo((int) both);
                    json.assertThat().extractingPath("$.paidDate").isEqualTo("2026-07-02");
                });
        assertThat(get(accountant, "/api/v1/payments?direction=OUT&status=ALLOCATED")).bodyJson()
                .extractingPath("$.totalItems").isEqualTo(1);
        // Unlinking happens at the bill, not at the payment.
        assertThat(delete(accountant, "/api/v1/payments/" + both + "/allocation?version=1"))
                .hasStatus(HttpStatus.CONFLICT);

        // Voiding the bill releases the payment.
        assertThat(post(accountant, "/api/v1/bills/" + bill + "/void", "{\"version\": 1}")).hasStatusOk();
        assertThat(get(accountant, "/api/v1/payments?direction=OUT&status=ALLOCATED")).bodyJson()
                .extractingPath("$.totalItems").isEqualTo(0);
        assertThat(get(accountant, "/api/v1/bills/" + bill)).bodyJson().extractingPath("$.paidDate").isNull();
    }

    @Test
    void accountantAttachesTheScannedBillAsPropertyDocument() {
        long bill = id(post(accountant, "/api/v1/bills", bill("V-778", "1460.00", "1460.00", "null")));
        byte[] pdf = "%PDF-1.7\nbill\n%%EOF".getBytes(StandardCharsets.US_ASCII);

        MvcTestResult attached = mvc.post().uri("/api/v1/bills/" + bill + "/document")
                .header(HttpHeaders.AUTHORIZATION, bearer(accountant)).multipart()
                .file(new MockMultipartFile("file", "Rechnung V-778.pdf", "application/pdf", pdf)).exchange();
        assertThat(attached).hasStatusOk();
        int documentId = JsonPath.read(body(attached), "$.documentId");

        assertThat(get(accountant, "/api/v1/documents/" + documentId)).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.category").isEqualTo("BILL");
            json.assertThat().extractingPath("$.fileName").isEqualTo("Rechnung V-778.pdf");
        });
        assertThat(mvc.post().uri("/api/v1/bills/" + bill + "/document")
                .header(HttpHeaders.AUTHORIZATION, bearer(accountant)).multipart()
                .file(new MockMultipartFile("file", "tool.exe", "application/octet-stream", new byte[] {'M', 'Z'})))
                .hasStatus(HttpStatus.BAD_REQUEST);
    }

    @Test
    void readersCannotRecordAndOtherOrganizationsSeeNothing() {
        TestUser reader = database.createUser(tenant, "READONLY");
        TestUser stranger = database.createUser(database.createOrganization("Other " + UUID.randomUUID()), "ADMIN");
        long bill = id(post(accountant, "/api/v1/bills", bill("V-1", "10.00", "10.00", "null")));

        assertThat(get(reader, "/api/v1/bills/" + bill)).hasStatusOk();
        assertThat(post(reader, "/api/v1/bills", bill("V-2", "10.00", "10.00", "null")))
                .hasStatus(HttpStatus.FORBIDDEN);
        assertThat(get(stranger, "/api/v1/bills/" + bill)).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(get(stranger, "/api/v1/bills")).bodyJson().extractingPath("$.totalItems").isEqualTo(0);
    }

    private String bill(String invoiceNumber, String gross, String apportionable, String laborCost) {
        return """
                {"propertyId": %d, "vendorContactId": %d, "costTypeId": %d, "invoiceNumber": "%s",
                 "invoiceDate": "2026-06-15", "servicePeriodFrom": "2026-07-01", "servicePeriodTo": "2027-06-30",
                 "grossAmount": %s, "apportionableAmount": %s, "laborCost": %s}
                """.formatted(propertyId, vendor, insurance, invoiceNumber, gross, apportionable, laborCost);
    }

    private long outgoingPayment(String amount, String iban, LocalDate bookingDate) {
        return database.asOwner().insertInto(PAYMENT)
                .set(PAYMENT.TENANT_ID, tenant)
                .set(PAYMENT.BOOKING_DATE, bookingDate)
                .set(PAYMENT.AMOUNT, new BigDecimal(amount))
                .set(PAYMENT.DIRECTION, "OUT")
                .set(PAYMENT.COUNTERPARTY_NAME, "Versicherung")
                .set(PAYMENT.COUNTERPARTY_IBAN, iban)
                .set(PAYMENT.SOURCE, "BANK_IMPORT")
                .set(PAYMENT.STATUS, "OPEN")
                .returning(PAYMENT.ID).fetchSingle(PAYMENT.ID);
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

    private MvcTestResult delete(TestUser user, String uri) {
        return mvc.delete().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer(user)).exchange();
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
