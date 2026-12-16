package org.opentenancy.tenancy;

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
 * A tenant's notice of termination recorded from the letter (requirement 171, decisions 455–458). Hand example:
 * notice received Wed 2 Dec 2026 (deadline Thu 3 Dec) on a residential lease → end 28 Feb 2027.
 */
@IntegrationTest
class LeaseTerminationIntegrationTest {

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private TestDatabase database;

    @Autowired
    private TestTokens tokens;

    private DSLContext owner;
    private long tenant;
    private TestUser manager;
    private long property;
    private long lease;
    private long jonas;

    @BeforeEach
    void data() {
        owner = database.asOwner();
        tenant = database.createOrganization("Termination " + UUID.randomUUID());
        manager = database.createUser(tenant, "MANAGER");
        property = insert("INSERT INTO property (tenant_id, name, street, house_number, zip_code, city) "
                + "VALUES (?, 'Wohnanlage Lindenhof', 'Lindenstraße', '12', '10969', 'Berlin') RETURNING id", tenant);
        jonas = insert("INSERT INTO contact (tenant_id, kind, first_name, last_name) VALUES (?, 'PERSON', 'Jonas', "
                + "'Schulz') RETURNING id", tenant);
        lease = insert("INSERT INTO lease (tenant_id, property_id, usage, start_date, rent_type, reference, "
                + "activated_at) VALUES (?, ?, 'RESIDENTIAL', DATE '2025-01-01', 'STANDARD', 'M-000001', now()) "
                + "RETURNING id", tenant, property);
        insert("INSERT INTO lease_party (tenant_id, lease_id, contact_id, role) VALUES (?, ?, ?, 'TENANT') "
                + "RETURNING id", tenant, lease, jonas);
    }

    @Test
    void suggestsTheEndBySection573c() {
        String proposal = body(get("/api/v1/leases/" + lease + "/termination-proposal?receivedOn=2026-12-02"));

        assertThat(JsonPath.<String>read(proposal, "$.endDate")).isEqualTo("2027-02-28");
        assertThat(JsonPath.<String>read(proposal, "$.deadline")).isEqualTo("2026-12-03");
        assertThat(JsonPath.<Boolean>read(proposal, "$.inTime")).isTrue();
        assertThat(JsonPath.<String>read(proposal, "$.basis")).isEqualTo("RESIDENTIAL");
        assertThat(JsonPath.<List<String>>read(proposal, "$.tenants")).singleElement().asString().contains("Schulz");
        assertThat(JsonPath.<Boolean>read(proposal, "$.processRunning")).isFalse();
    }

    @Test
    void recordingSetsTheEndStartsTheProcessAndFilesTheLetter() {
        // The notice arrived as correspondence of the tenant: it is copied to the lease file.
        long letter = upload("/api/v1/contacts/" + jonas + "/documents", "Kuendigung.pdf", "CORRESPONDENCE");
        int version = JsonPath.read(body(get("/api/v1/leases/" + lease
                + "/termination-proposal?receivedOn=2026-12-02")), "$.version");

        String recorded = body(post("/api/v1/leases/" + lease + "/termination", """
                {"version": %d, "receivedOn": "2026-12-02", "endDate": "2027-02-28", "documentId": %d}
                """.formatted(version, letter)));
        long process = ((Number) JsonPath.read(recorded, "$.processId")).longValue();
        long copy = ((Number) JsonPath.read(recorded, "$.documentId")).longValue();

        String details = body(get("/api/v1/leases/" + lease));
        assertThat(JsonPath.<String>read(details, "$.endDate")).isEqualTo("2027-02-28");
        assertThat(JsonPath.<String>read(details, "$.status")).isEqualTo("TERMINATED");
        String started = body(get("/api/v1/processes/" + process));
        assertThat(JsonPath.<String>read(started, "$.templateCode")).isEqualTo("TERMINATION");
        assertThat(JsonPath.<String>read(started, "$.steps[0].status")).isEqualTo("DONE");
        assertThat(JsonPath.<String>read(started, "$.steps[1].status")).isNotEqualTo("DONE");
        String documents = body(get("/api/v1/leases/" + lease + "/documents"));
        assertThat(JsonPath.<List<Integer>>read(documents, "$.items[*].id")).containsExactly((int) copy);
        assertThat(JsonPath.<List<String>>read(documents, "$.items[*].category")).containsExactly("LETTER");
        assertThat(copy).isNotEqualTo(letter);

        // A second notice: the process is not started twice; another end needs "replace".
        int next = JsonPath.read(body(get("/api/v1/leases/" + lease + "/termination-proposal?receivedOn=2026-12-04")),
                "$.version");
        assertThat(post("/api/v1/leases/" + lease + "/termination", """
                {"version": %d, "receivedOn": "2026-12-04", "endDate": "2027-03-31"}
                """.formatted(next))).hasStatus(HttpStatus.CONFLICT);
        String replaced = body(post("/api/v1/leases/" + lease + "/termination", """
                {"version": %d, "receivedOn": "2026-12-04", "endDate": "2027-03-31", "replaceEndDate": true}
                """.formatted(next)));
        assertThat(JsonPath.<Object>read(replaced, "$.processId")).isNull();
    }

    @Test
    void noSuggestionForAFixedTermLease() {
        owner.execute("INSERT INTO lease_contract (tenant_id, lease_id, jurisdiction, language, clauses, condition, "
                + "attachments) VALUES (?, ?, 'DE', 'de', '[\"FIXED_TERM\"]'::jsonb, '{}'::jsonb, '[]'::jsonb)",
                tenant, lease);

        String proposal = body(get("/api/v1/leases/" + lease + "/termination-proposal?receivedOn=2026-12-02"));
        assertThat(JsonPath.<Object>read(proposal, "$.endDate")).isNull();
        assertThat(JsonPath.<String>read(proposal, "$.basis")).isEqualTo("FIXED_TERM");
    }

    @Test
    void draftsCannotBeTerminatedAndReadersMayNot() {
        long draft = insert("INSERT INTO lease (tenant_id, property_id, usage, start_date, rent_type) VALUES (?, ?, "
                + "'RESIDENTIAL', DATE '2025-01-01', 'STANDARD') RETURNING id", tenant, property);
        assertThat(get("/api/v1/leases/" + draft + "/termination-proposal?receivedOn=2026-12-02"))
                .hasStatus(HttpStatus.CONFLICT);
        TestUser reader = database.createUser(tenant, "READONLY");
        assertThat(mvc.get().uri("/api/v1/leases/" + lease + "/termination-proposal?receivedOn=2026-12-02")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokens.forSubject(reader.subject())).exchange())
                .hasStatus(HttpStatus.FORBIDDEN);
    }

    private long upload(String uri, String name, String category) {
        MvcTestResult result = mvc.post().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer()).multipart()
                .file(new MockMultipartFile("file", name, MediaType.APPLICATION_OCTET_STREAM_VALUE,
                        ("%PDF-1.4\n% " + name + " " + UUID.randomUUID() + "\n%%EOF\n")
                                .getBytes(StandardCharsets.US_ASCII)))
                .param("category", category).exchange();
        assertThat(result).hasStatus(HttpStatus.CREATED);
        return ((Number) JsonPath.read(body(result), "$.id")).longValue();
    }

    private MvcTestResult get(String uri) {
        return mvc.get().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer()).exchange();
    }

    private MvcTestResult post(String uri, String json) {
        return mvc.post().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer())
                .contentType(MediaType.APPLICATION_JSON).content(json).exchange();
    }

    private String bearer() {
        return "Bearer " + tokens.forSubject(manager.subject());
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
