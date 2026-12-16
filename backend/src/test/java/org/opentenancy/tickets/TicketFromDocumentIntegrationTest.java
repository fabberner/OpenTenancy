package org.opentenancy.tickets;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import org.opentenancy.IntegrationTest;
import org.opentenancy.TestDatabase;
import org.opentenancy.TestDatabase.TestUser;
import org.opentenancy.TestJwtConfiguration.TestTokens;
import org.jooq.DSLContext;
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
 * Tickets and bills from stored documents (requirement 170, decisions 453–454): the proposal, the link that keeps the
 * document where it is, and a bill that uses an existing document instead of a copy.
 */
@IntegrationTest
class TicketFromDocumentIntegrationTest {

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private TestDatabase database;

    @Autowired
    private TestTokens tokens;

    private DSLContext owner;
    private long tenant;
    private TestUser manager;
    private TestUser clerk;
    private long property;
    private long lease;
    private long jonas;

    @BeforeEach
    void data() {
        owner = database.asOwner();
        tenant = database.createOrganization("Tickets " + UUID.randomUUID());
        manager = database.createUser(tenant, "MANAGER");
        clerk = database.createUser(tenant, "CLERK");
        property = insert("INSERT INTO property (tenant_id, name, street, house_number, zip_code, city) "
                + "VALUES (?, 'Wohnanlage Lindenhof', 'Lindenstraße', '12', '10969', 'Berlin') RETURNING id", tenant);
        jonas = insert("INSERT INTO contact (tenant_id, kind, first_name, last_name) VALUES (?, 'PERSON', 'Jonas', "
                + "'Schulz') RETURNING id", tenant);
        lease = insert("INSERT INTO lease (tenant_id, property_id, usage, start_date, rent_type, reference) "
                + "VALUES (?, ?, 'RESIDENTIAL', DATE '2025-01-01', 'STANDARD', 'M-000001') RETURNING id",
                tenant, property);
        insert("INSERT INTO lease_party (tenant_id, lease_id, contact_id, role) VALUES (?, ?, ?, 'TENANT') "
                + "RETURNING id", tenant, lease, jonas);
    }

    @Test
    void aLetterOfThePropertyBecomesATicketAndStaysWithTheProperty() {
        long letter = upload("/api/v1/properties/" + property + "/documents", "Scan_0042.pdf", "LETTER",
                "Mängelanzeige Fahrradkeller");
        owner.execute("UPDATE document_text SET status = 'DONE', content = 'Das Schloss des Fahrradkellers "
                + "lässt sich nicht mehr abschließen.' WHERE document_id = ?", letter);

        String proposal = body(get(clerk, "/api/v1/documents/" + letter + "/ticket-proposal"));
        assertThat(JsonPath.<String>read(proposal, "$.title")).isEqualTo("Mängelanzeige Fahrradkeller");
        assertThat(((Number) JsonPath.read(proposal, "$.propertyId")).longValue()).isEqualTo(property);
        assertThat(JsonPath.<String>read(proposal, "$.description")).startsWith("Das Schloss des Fahrradkellers");
        assertThat(JsonPath.<List<String>>read(proposal, "$.linkedTickets")).isEmpty();

        String ticket = body(post(clerk, "/api/v1/tickets", """
                {"propertyId": %d, "title": "Mängelanzeige Fahrradkeller", "priority": "NORMAL",
                 "reportedAt": "2026-12-05", "documentId": %d}
                """.formatted(property, letter)));
        long ticketId = ((Number) JsonPath.read(ticket, "$.id")).longValue();
        String reference = JsonPath.read(ticket, "$.reference");

        assertThat(JsonPath.<List<Integer>>read(body(get(clerk, "/api/v1/tickets/" + ticketId + "/documents")),
                "$.items[*].id")).containsExactly((int) letter);
        assertThat(JsonPath.<List<Integer>>read(body(get(clerk, "/api/v1/properties/" + property + "/documents")),
                "$.items[*].id")).contains((int) letter);
        assertThat(JsonPath.<List<String>>read(body(get(clerk, "/api/v1/documents/" + letter + "/ticket-proposal")),
                "$.linkedTickets")).containsExactly(reference);
    }

    @Test
    void theTenantOfALeaseDocumentIsTheReporter() {
        long letter = upload("/api/v1/leases/" + lease + "/documents", "Brief.pdf", "LETTER", null);

        String proposal = body(get(clerk, "/api/v1/documents/" + letter + "/ticket-proposal"));
        assertThat(JsonPath.<String>read(proposal, "$.title")).isEqualTo("Brief");
        assertThat(((Number) JsonPath.read(proposal, "$.propertyId")).longValue()).isEqualTo(property);
        assertThat(((Number) JsonPath.read(proposal, "$.reporterContactId")).longValue()).isEqualTo(jonas);
        assertThat(JsonPath.<String>read(proposal, "$.reporterName")).contains("Schulz");
    }

    @Test
    void documentsOfOtherOrganizationsCannotBeLinked() {
        long other = database.createOrganization("Other " + UUID.randomUUID());
        long stranger = insert("INSERT INTO contact (tenant_id, kind, last_name) VALUES (?, 'PERSON', 'X') "
                + "RETURNING id", other);
        long foreign = insert("INSERT INTO document (tenant_id, file_name, mime_type, size_bytes, sha256, storage_key, "
                + "category, contact_id) VALUES (?, 'x.pdf', 'application/pdf', 1, repeat('0', 64), "
                + "gen_random_uuid()::text, 'OTHER', ?) RETURNING id", other, stranger);

        assertThat(post(clerk, "/api/v1/tickets", """
                {"propertyId": %d, "title": "Fremd", "priority": "NORMAL", "reportedAt": "2026-12-05",
                 "documentId": %d}
                """.formatted(property, foreign))).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(get(clerk, "/api/v1/documents/" + foreign + "/ticket-proposal")).hasStatus(HttpStatus.NOT_FOUND);
    }

    @Test
    void anInvoiceStoredWithTheVendorBecomesABillWithoutACopy() {
        long vendor = insert("INSERT INTO contact (tenant_id, kind, company_name) VALUES (?, 'COMPANY', "
                + "'Hausmeisterservice Schmidt GmbH') RETURNING id", tenant);
        long invoice = upload("/api/v1/contacts/" + vendor + "/documents", "Rechnung.pdf", "BILL", null);
        long costType = ((Number) JsonPath.<List<Number>>read(body(get(manager, "/api/v1/cost-types")),
                "$[?(@.code == 'BETRKV_14_CARETAKER')].id").getFirst()).longValue();
        long documents = owner.fetchSingle("SELECT count(*) FROM document WHERE tenant_id = ?", tenant)
                .into(Long.class);

        String bill = body(post(manager, "/api/v1/bills", """
                {"propertyId": %d, "vendorContactId": %d, "costTypeId": %d, "invoiceNumber": "HS-2026-117",
                 "invoiceDate": "2026-11-28", "grossAmount": 357.00, "apportionableAmount": 357.00,
                 "documentId": %d}
                """.formatted(property, vendor, costType, invoice)));
        assertThat(((Number) JsonPath.read(bill, "$.documentId")).longValue()).isEqualTo(invoice);
        assertThat(owner.fetchSingle("SELECT count(*) FROM document WHERE tenant_id = ?", tenant).into(Long.class))
                .isEqualTo(documents);
    }

    private long upload(String uri, String name, String category, String description) {
        var request = mvc.post().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer(manager)).multipart()
                .file(new MockMultipartFile("file", name, MediaType.APPLICATION_OCTET_STREAM_VALUE,
                        ("%PDF-1.4\n% " + name + " " + UUID.randomUUID() + "\n%%EOF\n")
                                .getBytes(StandardCharsets.US_ASCII)))
                .param("category", category);
        if (description != null) {
            request = request.param("description", description);
        }
        MvcTestResult result = request.exchange();
        assertThat(result).hasStatus(HttpStatus.CREATED);
        return ((Number) JsonPath.read(body(result), "$.id")).longValue();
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

    private long insert(String sql, Object... args) {
        return owner.fetchSingle(sql, args).into(Long.class);
    }

    private static String body(MvcTestResult result) {
        try {
            return result.getResponse().getContentAsString(StandardCharsets.UTF_8);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
