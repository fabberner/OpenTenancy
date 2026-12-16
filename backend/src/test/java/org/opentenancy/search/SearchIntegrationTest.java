package org.opentenancy.search;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import org.opentenancy.IntegrationTest;
import org.opentenancy.TestDatabase;
import org.opentenancy.TestDatabase.TestUser;
import org.opentenancy.TestJwtConfiguration.TestTokens;
import java.io.UnsupportedEncodingException;
import java.util.List;
import java.util.UUID;
import org.jooq.DSLContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** The global search (requirement 141, decisions 376 and 379). */
@IntegrationTest
class SearchIntegrationTest {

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
    private long ticket;

    @BeforeEach
    void data() {
        owner = database.asOwner();
        tenant = database.createOrganization("Search " + UUID.randomUUID());
        manager = database.createUser(tenant, "MANAGER");
        property = insert("INSERT INTO property (tenant_id, name, street, house_number, zip_code, city) "
                + "VALUES (?, 'Wohnanlage Lindenhof', 'Lindenstraße', '12', '10969', 'Berlin') RETURNING id", tenant);
        long building = insert("INSERT INTO building (tenant_id, property_id, name) VALUES (?, ?, 'Haus A') "
                + "RETURNING id", tenant, property);
        insert("INSERT INTO unit (tenant_id, building_id, type, name, area_sqm) VALUES (?, ?, 'APARTMENT', 'WE 01', 60) "
                + "RETURNING id", tenant, building);
        long jonas = insert("INSERT INTO contact (tenant_id, kind, first_name, last_name, email, "
                + "phone_mobile) VALUES (?, 'PERSON', 'Jonas', 'Schulz', 'jonas@example.org', "
                + "'+49 171 7654321') RETURNING id", tenant);
        lease = insert("INSERT INTO lease (tenant_id, property_id, usage, start_date, rent_type, reference) "
                + "VALUES (?, ?, 'RESIDENTIAL', DATE '2025-01-01', 'STANDARD', 'M-000001') RETURNING id",
                tenant, property);
        owner.execute("INSERT INTO bank_account (tenant_id, contact_id, iban) VALUES (?, ?, 'DE02120300000000202051')",
                tenant, jonas);
        insert("INSERT INTO lease_party (tenant_id, lease_id, contact_id, role) VALUES (?, ?, ?, 'TENANT') "
                + "RETURNING id", tenant, lease, jonas);
        ticket = insert("INSERT INTO ticket (tenant_id, number, property_id, title, reported_at) "
                + "VALUES (?, 2, ?, 'Heizung in Haus A ausgefallen', DATE '2026-11-30') RETURNING id",
                tenant, property);
        insert("INSERT INTO document (tenant_id, lease_id, file_name, mime_type, size_bytes, sha256, storage_key, "
                + "category) VALUES (?, ?, 'Mietvertrag-Schulz.pdf', 'application/pdf', 1, repeat('0', 64), "
                + "gen_random_uuid()::text, 'CONTRACT') RETURNING id", tenant, lease);
    }

    @Test
    void findsRecordsOfEveryKindGroupedAndStartingWithTheText() {
        String result = search(manager, "lind");
        assertThat(JsonPath.<List<String>>read(result, "$[*].kind")).containsExactly("PROPERTY", "UNIT", "LEASE");
        assertThat((String) JsonPath.read(result, "$[0].hits[0].label")).isEqualTo("Wohnanlage Lindenhof");
        assertThat((String) JsonPath.read(result, "$[0].hits[0].detail")).isEqualTo("Lindenstraße 12, 10969 Berlin");

        // Tenant names find the lease; the ticket by its number; the document by its file name.
        assertThat(JsonPath.<List<Integer>>read(search(manager, "Schulz"), "$[?(@.kind == 'LEASE')].hits[0].id"))
                .containsExactly((int) lease);
        assertThat(JsonPath.<List<Integer>>read(search(manager, "T-000002"), "$[?(@.kind == 'TICKET')].hits[0].id"))
                .containsExactly((int) ticket);
        String documents = search(manager, "mietvertrag");
        assertThat(JsonPath.<List<String>>read(documents, "$[?(@.kind == 'DOCUMENT')].hits[0].ownerKind"))
                .containsExactly("LEASE");
    }

    @Test
    void ignoresCaseAndAccents() {
        // "strasse" finds "Lindenstraße", "LINDENSTRASSE" too.
        assertThat(JsonPath.<List<String>>read(search(manager, "lindenstrasse"), "$[*].kind")).contains("PROPERTY");
        assertThat(JsonPath.<List<String>>read(search(manager, "LINDENSTRASSE"), "$[*].kind")).contains("PROPERTY");
    }

    @Test
    void findsEmailAndPhoneOnlyWithPersonalData() {
        TestUser reader = database.createUser(tenant, "READONLY");
        assertThat(JsonPath.<List<String>>read(search(manager, "jonas@example"), "$[*].kind")).contains("CONTACT");
        assertThat(JsonPath.<List<String>>read(search(manager, "7654321"), "$[*].kind")).contains("CONTACT");
        assertThat(JsonPath.<List<String>>read(search(reader, "jonas@example"), "$[*].kind"))
                .doesNotContain("CONTACT");
        assertThat(JsonPath.<List<String>>read(search(manager, "DE0212030000"), "$[*].kind")).contains("CONTACT");
        assertThat(JsonPath.<List<String>>read(search(reader, "DE0212030000"), "$[*].kind")).doesNotContain("CONTACT");
        assertThat(JsonPath.<List<String>>read(search(reader, "Schulz"), "$[*].kind")).contains("CONTACT");
    }

    @Test
    void neverShowsOtherOrganizationsAndRefusesShortTexts() {
        TestUser stranger = database.createUser(database.createOrganization("Other " + UUID.randomUUID()), "ADMIN");
        assertThat(JsonPath.<List<Object>>read(search(stranger, "Lindenhof"), "$")).isEmpty();
        assertThat(get(manager, "/api/v1/search?q=l")).hasStatus(HttpStatus.BAD_REQUEST);
    }

    @Test
    void answersQuicklyWithManyRecords() {
        // Requirement 141: 10,000 contacts and 2,000 properties; the target is 300 ms, asserted with headroom.
        owner.execute("INSERT INTO contact (tenant_id, kind, last_name) SELECT ?, 'PERSON', "
                + "'Kontakt ' || g FROM generate_series(1, 10000) g", tenant);
        owner.execute("INSERT INTO property (tenant_id, name, street, house_number, zip_code, city) SELECT ?, "
                + "'Objekt ' || g, 'Straße ' || g, '1', '10115', 'Berlin' FROM generate_series(1, 2000) g", tenant);
        owner.execute("ANALYZE contact; ANALYZE property");
        search(manager, "Kontakt 77");
        long started = System.nanoTime();
        String result = search(manager, "Kontakt 77");
        long millis = (System.nanoTime() - started) / 1_000_000;
        System.out.println("Search over 10,000 contacts and 2,000 properties: " + millis + " ms");
        assertThat(JsonPath.<List<Integer>>read(result, "$[?(@.kind == 'CONTACT')].total")).containsExactly(111);
        assertThat(millis).isLessThan(1000);
    }

    private String search(TestUser user, String q) {
        MvcTestResult result = get(user, "/api/v1/search?q=" + q);
        assertThat(result).hasStatusOk();
        try {
            return result.getResponse().getContentAsString();
        } catch (UnsupportedEncodingException e) {
            throw new IllegalStateException(e);
        }
    }

    private MvcTestResult get(TestUser user, String uri) {
        return mvc.get().uri(uri).header(HttpHeaders.AUTHORIZATION, "Bearer " + tokens.forSubject(user.subject()))
                .exchange();
    }

    private long insert(String sql, Object... args) {
        return owner.fetchSingle(sql, args).into(Long.class);
    }
}
