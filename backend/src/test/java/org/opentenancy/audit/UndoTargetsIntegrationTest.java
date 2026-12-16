package org.opentenancy.audit;

import static org.assertj.core.api.Assertions.assertThat;

import org.opentenancy.IntegrationTest;
import org.opentenancy.TestDatabase;
import org.opentenancy.TestDatabase.TestUser;
import org.opentenancy.TestJwtConfiguration.TestTokens;
import java.util.UUID;
import org.jooq.DSLContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

/**
 * The undo targets added with requirement 132 (decision 373): for each table a record is changed, the change is undone
 * from the history by an administrator, and the old value is back, written through the domain service as an UNDO entry
 * that names the undone entry.
 */
@IntegrationTest
class UndoTargetsIntegrationTest {

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private TestDatabase database;

    @Autowired
    private TestTokens tokens;

    private DSLContext owner;
    private long tenant;
    private TestUser admin;
    private long property;
    private long building;

    @BeforeEach
    void organization() {
        owner = database.asOwner();
        tenant = database.createOrganization("Undo targets " + UUID.randomUUID());
        admin = database.createUser(tenant, "ADMIN");
        property = insert("INSERT INTO property (tenant_id, name, street, house_number, zip_code, city) "
                + "VALUES (?, 'Lindenhof', 'Lindenstraße', '12', '10969', 'Berlin') RETURNING id", tenant);
        building = insert("INSERT INTO building (tenant_id, property_id, name) VALUES (?, ?, 'Haus A') RETURNING id",
                tenant, property);
    }

    @Test
    void building() {
        assertUndone("building", building, "name", "Haus A", "Haus B");
    }

    @Test
    void contactAddressAndBankAccount() {
        long contact = insert("INSERT INTO contact (tenant_id, kind, last_name) VALUES (?, 'PERSON', 'Schulz') "
                + "RETURNING id", tenant);
        long address = insert("INSERT INTO contact_address (tenant_id, contact_id, type, street, house_number, "
                + "zip_code, city) VALUES (?, ?, 'CURRENT', 'Gartenstraße', '5', '04107', 'Leipzig') RETURNING id",
                tenant, contact);
        assertUndone("contact_address", address, "city", "Leipzig", "Halle");

        long account = insert("INSERT INTO bank_account (tenant_id, contact_id, iban, account_holder) "
                + "VALUES (?, ?, 'DE89370400440532013000', 'Jonas Schulz') RETURNING id", tenant, contact);
        assertUndone("bank_account", account, "account_holder", "Jonas Schulz", "J. Schulz");
    }

    @Test
    void managedBankAccount() {
        long account = insert("INSERT INTO managed_bank_account (tenant_id, name, iban) "
                + "VALUES (?, 'Mietkonto', 'DE02120300000000202051') RETURNING id", tenant);
        assertUndone("managed_bank_account", account, "name", "Mietkonto", "Mietkonto alt");
    }

    @Test
    void meter() {
        long meter = insert("INSERT INTO meter (tenant_id, building_id, official_id, type, measurement_unit) "
                + "VALUES (?, ?, 'W-100', 'COLD_WATER', 'M3') RETURNING id", tenant, building);
        assertUndone("meter", meter, "official_id", "W-100", "W-200");
    }

    @Test
    void ticket() {
        long ticket = insert("INSERT INTO ticket (tenant_id, number, property_id, title, reported_at) "
                + "VALUES (?, 1, ?, 'Heizung ausgefallen', DATE '2026-11-30') RETURNING id", tenant, property);
        assertUndone("ticket", ticket, "title", "Heizung ausgefallen", "Heizung defekt");
    }

    @Test
    void community() {
        long community = insert("INSERT INTO community (tenant_id, property_id, name, total_shares) "
                + "VALUES (?, ?, 'WEG Lindenhof', 1000) RETURNING id", tenant, property);
        assertUndone("community", community, "name", "WEG Lindenhof", "WEG Lindenhof 12");
    }

    @Test
    void costTypeAndAllocationRule() {
        long costType = insert("INSERT INTO cost_type (tenant_id, code, name, apportionable_by_default, "
                + "default_allocation_key, expense_group, tax_category) "
                + "VALUES (?, 'X1', 'Gartenpflege', true, 'AREA', 'OPERATING', 'OPERATING_COSTS') RETURNING id",
                tenant);
        assertUndone("cost_type", costType, "name", "Gartenpflege", "Garten");

        long rule = insert("INSERT INTO cost_allocation_rule (tenant_id, property_id, cost_type_id, allocation_key, "
                + "unit_scope, valid_from) VALUES (?, ?, ?, 'AREA', 'ALL', DATE '2026-01-01') RETURNING id",
                tenant, property, costType);
        assertUndone("cost_allocation_rule", rule, "allocation_key", "AREA", "UNITS");
    }

    /** Changes the column from {@code before} to {@code after}, undoes the change and expects {@code before}. */
    private void assertUndone(String table, long id, String column, String before, String after) {
        owner.execute("UPDATE " + table + " SET " + column + " = ? WHERE id = ?", after, id);
        long change = owner.fetchSingle("SELECT max(id) FROM audit_entry WHERE table_name = ? AND record_id = ? "
                + "AND action = 'UPDATE'", table, id).into(Long.class);

        assertThat(mvc.post().uri("/api/v1/audit-log/entries/" + change + "/undo")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokens.forSubject(admin.subject())).exchange())
                .as(table).hasStatus(HttpStatus.NO_CONTENT);

        assertThat(owner.fetchSingle("SELECT " + column + "::text FROM " + table + " WHERE id = ?", id)
                .into(String.class)).as(table).isEqualTo(before);
        assertThat(owner.fetchSingle("SELECT undoes_id FROM audit_entry WHERE table_name = ? AND record_id = ? "
                + "AND action = 'UNDO'", table, id).into(Long.class)).as(table).isEqualTo(change);
    }

    private long insert(String sql, Object... args) {
        return owner.fetchSingle(sql, args).into(Long.class);
    }
}
