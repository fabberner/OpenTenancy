package org.opentenancy.accounting;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.UnsupportedEncodingException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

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
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** Bills from e-invoices via the REST API (requirement 182, decisions 516–520). */
@IntegrationTest
class EInvoiceIntegrationTest {

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private TestDatabase database;

    @Autowired
    private TestTokens tokens;

    private TestUser manager;
    private TestUser accountant;
    private long propertyId;
    private long cleaning;

    @BeforeEach
    void createProperty() {
        long tenant = database.createOrganization("E-invoices " + UUID.randomUUID());
        manager = database.createUser(tenant, "MANAGER");
        accountant = database.createUser(tenant, "ACCOUNTANT");
        propertyId = id(post(manager, "/api/v1/properties", """
                {"name": "Lindenhof", "address": {"street": "Lindenstraße", "houseNumber": "12",
                 "zipCode": "10969", "city": "Berlin"}}
                """));
        List<Number> ids = JsonPath.read(body(get(manager, "/api/v1/cost-types")),
                "$[?(@.code == 'BETRKV_09_BUILDING_CLEANING')].id");
        cleaning = ids.getFirst().longValue();
    }

    @Test
    void theProposalFindsVendorTicketAndContractAndTheXmlGetsAReadableView() {
        long vendor = id(post(manager, "/api/v1/contacts", """
                {"kind": "COMPANY", "companyName": "Glanz Gebäudereinigung GmbH", "serviceProvider": true,
                 "vatId": "de 123 456 789"}
                """));
        assertThat(get(manager, "/api/v1/contacts/" + vendor)).bodyJson().extractingPath("$.vatId")
                .isEqualTo("DE123456789");
        long contract = id(post(manager, "/api/v1/service-contracts", """
                {"propertyId": %d, "contactId": %d, "subject": "Treppenhausreinigung", "trade": "Reinigung",
                 "costTypeId": %d, "apportionable": true, "startDate": "2026-01-01", "amount": 120.00,
                 "amountPeriod": "MONTH"}
                """.formatted(propertyId, vendor, cleaning)));
        long ticket = id(post(manager, "/api/v1/tickets", """
                {"propertyId": %d, "title": "Treppenhaus grundreinigen", "priority": "NORMAL", "reportedAt": "%s"}
                """.formatted(propertyId, BusinessDays.today())));
        String reference = JsonPath.read(body(get(manager, "/api/v1/tickets/" + ticket)), "$.reference");
        byte[] xml = new String(EInvoiceReaderTest.resource("xrechnung-01.01a-INVOICE_uncefact.xml"),
                StandardCharsets.UTF_8).replace("<ram:BuyerReference>04011000-12345-03</ram:BuyerReference>",
                        "<ram:BuyerReference>" + reference + "</ram:BuyerReference>")
                .getBytes(StandardCharsets.UTF_8);

        MvcTestResult read = upload(accountant, "/api/v1/e-invoices/read", "rechnung.xml", xml);
        assertThat(read).hasStatusOk().bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.invoiceNumber").isEqualTo("123456XX");
            json.assertThat().extractingPath("$.grossAmount").isEqualTo(336.90);
            json.assertThat().extractingPath("$.vatTotal").isEqualTo(22.04);
            json.assertThat().extractingPath("$.vendorContactId").isEqualTo((int) vendor);
            json.assertThat().extractingPath("$.vendorSource").isEqualTo("VAT_ID");
            json.assertThat().extractingPath("$.ticketId").isEqualTo((int) ticket);
            json.assertThat().extractingPath("$.propertyId").isEqualTo((int) propertyId);
            json.assertThat().extractingPath("$.propertySource").isEqualTo("TICKET");
            json.assertThat().extractingPath("$.costTypeId").isEqualTo((int) cleaning);
            json.assertThat().extractingPath("$.costTypeSource").isEqualTo("CONTRACT");
            json.assertThat().extractingPath("$.serviceContractId").isEqualTo((int) contract);
            json.assertThat().extractingPath("$.apportionable").isEqualTo(true);
            json.assertThat().extractingPath("$.warnings").asArray().isEmpty();
            json.assertThat().extractingPath("$.lines").asArray().hasSize(2);
            json.assertThat().extractingPath("$.duplicateBillId").isNull();
        });

        // The bill dialog saves the bill, then attaches the XML: it stays the original beside a PDF view.
        long bill = id(post(accountant, "/api/v1/bills", """
                {"propertyId": %d, "vendorContactId": %d, "costTypeId": %d, "invoiceNumber": "123456XX",
                 "invoiceDate": "2016-04-04", "grossAmount": 336.90, "apportionableAmount": 336.90,
                 "ticketId": %d, "serviceContractId": %d}
                """.formatted(propertyId, vendor, cleaning, ticket, contract)));
        MvcTestResult attached = upload(accountant, "/api/v1/bills/" + bill + "/document", "rechnung.xml", xml);
        assertThat(attached).hasStatusOk();
        int view = JsonPath.read(body(attached), "$.documentId");
        int original = JsonPath.read(body(attached), "$.eInvoiceDocumentId");
        assertThat(view).isNotEqualTo(original);
        assertThat(get(accountant, "/api/v1/documents/" + original)).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.fileName").isEqualTo("rechnung.xml");
            json.assertThat().extractingPath("$.mimeType").isEqualTo("application/xml");
            json.assertThat().extractingPath("$.eInvoice").isEqualTo(true);
        });
        assertThat(get(accountant, "/api/v1/documents/" + view)).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.fileName").isEqualTo("rechnung.pdf");
            json.assertThat().extractingPath("$.mimeType").isEqualTo("application/pdf");
            json.assertThat().extractingPath("$.category").isEqualTo("BILL");
        });
        MvcTestResult pdf = mvc.get().uri("/api/v1/documents/" + view + "/content")
                .header(HttpHeaders.AUTHORIZATION, bearer(accountant)).exchange();
        assertThat(pdf).hasStatusOk();
        assertThat(new String(pdf.getResponse().getContentAsByteArray(), 0, 5, StandardCharsets.US_ASCII))
                .isEqualTo("%PDF-");

        // The stored e-invoice gives the same proposal, now with the recorded bill as duplicate.
        assertThat(get(accountant, "/api/v1/documents/" + original + "/e-invoice")).hasStatusOk().bodyJson()
                .extractingPath("$.duplicateBillId").isEqualTo((int) bill);
    }

    @Test
    void anUnknownVendorIsProposedForCreationAndLearnsTheVatIdWithItsFirstBill() {
        byte[] pdf = EInvoiceReaderTest.resource("zugferd-EN16931_Einfach.pdf");
        assertThat(upload(accountant, "/api/v1/e-invoices/read", "471102.pdf", pdf)).hasStatusOk().bodyJson()
                .satisfies(json -> {
                    json.assertThat().extractingPath("$.vendorContactId").isNull();
                    json.assertThat().extractingPath("$.seller.name").isEqualTo("Lieferant GmbH");
                    json.assertThat().extractingPath("$.seller.vatId").isEqualTo("DE123456789");
                    json.assertThat().extractingPath("$.seller.city").isEqualTo("München");
                    json.assertThat().extractingPath("$.grossAmount").isEqualTo(529.87);
                    json.assertThat().extractingPath("$.propertyId").isNull();
                });

        long vendor = id(post(manager, "/api/v1/contacts", """
                {"kind": "COMPANY", "companyName": "Lieferant GmbH", "serviceProvider": true}
                """));
        assertThat(upload(accountant, "/api/v1/e-invoices/read", "471102.pdf", pdf)).hasStatusOk().bodyJson()
                .satisfies(json -> {
                    json.assertThat().extractingPath("$.vendorContactId").isEqualTo((int) vendor);
                    json.assertThat().extractingPath("$.vendorSource").isEqualTo("NAME");
                });
        long bill = id(post(accountant, "/api/v1/bills", """
                {"propertyId": %d, "vendorContactId": %d, "costTypeId": %d, "invoiceNumber": "471102",
                 "invoiceDate": "2024-11-15", "grossAmount": 529.87, "apportionableAmount": 529.87}
                """.formatted(propertyId, vendor, cleaning)));
        MvcTestResult attached = upload(accountant, "/api/v1/bills/" + bill + "/document", "471102.pdf", pdf);
        // A ZUGFeRD PDF is readable itself: no view, no separate original.
        assertThat(attached).hasStatusOk().bodyJson().extractingPath("$.eInvoiceDocumentId").isNull();
        int document = JsonPath.read(body(attached), "$.documentId");
        assertThat(get(accountant, "/api/v1/documents/" + document)).bodyJson().extractingPath("$.eInvoice")
                .isEqualTo(true);
        assertThat(get(manager, "/api/v1/contacts/" + vendor)).bodyJson().extractingPath("$.vatId")
                .isEqualTo("DE123456789");

        // Next time the vendor is found by its VAT ID, and the property and cost type by its last bill.
        assertThat(upload(accountant, "/api/v1/e-invoices/read", "471102.pdf", pdf)).hasStatusOk().bodyJson()
                .satisfies(json -> {
                    json.assertThat().extractingPath("$.vendorSource").isEqualTo("VAT_ID");
                    json.assertThat().extractingPath("$.propertyId").isEqualTo((int) propertyId);
                    json.assertThat().extractingPath("$.propertySource").isEqualTo("LAST_BILL");
                    json.assertThat().extractingPath("$.costTypeId").isEqualTo((int) cleaning);
                    json.assertThat().extractingPath("$.costTypeSource").isEqualTo("LAST_BILL");
                    json.assertThat().extractingPath("$.duplicateBillId").isEqualTo((int) bill);
                });
    }

    @Test
    void otherFilesAreRejectedAndOnlyAccountingMayRead() {
        byte[] plain = "%PDF-1.7\nbill\n%%EOF".getBytes(StandardCharsets.US_ASCII);
        assertThat(upload(accountant, "/api/v1/e-invoices/read", "scan.pdf", plain))
                .hasStatus(HttpStatus.BAD_REQUEST).bodyJson().extractingPath("$.errors[0].code")
                .isEqualTo("EInvoice");
        TestUser reader = database.createUser(database.createOrganization("R " + UUID.randomUUID()), "READONLY");
        assertThat(upload(reader, "/api/v1/e-invoices/read", "rechnung.xml",
                EInvoiceReaderTest.resource("xrechnung-01.01a-INVOICE_ubl.xml"))).hasStatus(HttpStatus.FORBIDDEN);

        // XML is kept only as a bill document.
        MvcTestResult other = mvc.post().uri("/api/v1/properties/" + propertyId + "/documents")
                .header(HttpHeaders.AUTHORIZATION, bearer(manager)).multipart()
                .file(new MockMultipartFile("file", "rechnung.xml", "application/xml",
                        EInvoiceReaderTest.resource("xrechnung-01.01a-INVOICE_ubl.xml")))
                .param("category", "OTHER").exchange();
        assertThat(other).hasStatus(HttpStatus.BAD_REQUEST);
    }

    private MvcTestResult upload(TestUser user, String uri, String name, byte[] content) {
        return mvc.post().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer(user)).multipart()
                .file(new MockMultipartFile("file", name, "application/octet-stream", content)).exchange();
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
