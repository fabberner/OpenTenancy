package org.opentenancy.audit;

import static org.opentenancy.jooq.Tables.APP_USER;
import static org.opentenancy.jooq.Tables.AUDIT_ENTRY;
import static org.opentenancy.jooq.Tables.BANK_ACCOUNT;
import static org.opentenancy.jooq.Tables.CONTACT;
import static org.opentenancy.jooq.Tables.CONTACT_ADDRESS;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.UnsupportedEncodingException;
import java.time.LocalDate;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import org.opentenancy.IntegrationTest;
import org.opentenancy.TestDatabase;
import org.opentenancy.TestDatabase.TestUser;
import org.opentenancy.TestJwtConfiguration.TestTokens;
import org.opentenancy.shared.tenant.TenantContext;
import org.opentenancy.shared.time.BusinessDays;
import org.jooq.DSLContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** The audit log (requirement 025): changes with user and old/new values, masking, history, access, immutability. */
@IntegrationTest
class AuditLogIntegrationTest {

    private static final String PROPERTY = """
            {"name": "%s", "address": {"street": "Lindenstraße", "houseNumber": "12", "zipCode": "10969",
             "city": "Berlin"}%s}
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
    private TestUser admin;
    private TestUser manager;

    @BeforeEach
    void organization() {
        tenant = database.createOrganization("Audit " + UUID.randomUUID());
        admin = database.createUser(tenant, "ADMIN");
        manager = database.createUser(tenant, "MANAGER");
    }

    @Test
    void changesAreLoggedWithUserAndOldAndNewValues() {
        long property = id(send("POST", manager, "/api/v1/properties", PROPERTY.formatted("Lindenhof", "")));
        assertThat(send("PUT", manager, "/api/v1/properties/" + property,
                PROPERTY.formatted("Lindenhof Nord", ", \"version\": 0"))).hasStatusOk();
        // Saving unchanged values creates a new version but no entry.
        assertThat(send("PUT", manager, "/api/v1/properties/" + property,
                PROPERTY.formatted("Lindenhof Nord", ", \"version\": 1"))).hasStatusOk();

        assertThat(get(admin, "/api/v1/audit-log/records/property/" + property)).hasStatusOk().bodyJson()
                .satisfies(json -> {
                    // Newest first: the rename, the first building (a child of the property), the creation.
                    json.assertThat().extractingPath("$.length()").isEqualTo(3);
                    json.assertThat().extractingPath("$[0].action").isEqualTo("UPDATE");
                    json.assertThat().extractingPath("$[0].userId").isEqualTo((int) manager.userId());
                    json.assertThat().extractingPath("$[0].recordLabel").isEqualTo("Lindenhof Nord");
                    json.assertThat().extractingPath("$[0].changes.length()").isEqualTo(1);
                    json.assertThat().extractingPath("$[0].changes[0].field").isEqualTo("name");
                    json.assertThat().extractingPath("$[0].changes[0].oldValue").isEqualTo("Lindenhof");
                    json.assertThat().extractingPath("$[0].changes[0].newValue").isEqualTo("Lindenhof Nord");
                    json.assertThat().extractingPath("$[1].table").isEqualTo("building");
                    json.assertThat().extractingPath("$[2].action").isEqualTo("INSERT");
                });
        assertThat(get(admin, "/api/v1/audit-log?table=property&action=UPDATE")).bodyJson()
                .extractingPath("$.totalItems").isEqualTo(1);

        assertThat(send("DELETE", manager, "/api/v1/properties/" + property + "?version=2", null))
                .hasStatus(HttpStatus.NO_CONTENT);
        assertThat(get(admin, "/api/v1/audit-log?table=property&action=DELETE")).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.items[0].recordId").isEqualTo((int) property);
            json.assertThat().extractingPath("$.items[0].changes[?(@.field == 'name')].oldValue").asArray()
                    .containsExactly("Lindenhof Nord");
        });
    }

    @Test
    void theLogFiltersByUserAndByRecordId() {
        long first = id(send("POST", manager, "/api/v1/properties", PROPERTY.formatted("Lindenhof", "")));
        long second = id(send("POST", admin, "/api/v1/properties", PROPERTY.formatted("Ahornweg", "")));

        assertThat(get(admin, "/api/v1/audit-log?table=property&userId=" + manager.userId())).bodyJson()
                .satisfies(json -> {
                    json.assertThat().extractingPath("$.totalItems").isEqualTo(1);
                    json.assertThat().extractingPath("$.items[0].recordId").isEqualTo((int) first);
                });
        assertThat(get(admin, "/api/v1/audit-log?table=property&recordId=" + second)).bodyJson()
                .satisfies(json -> {
                    json.assertThat().extractingPath("$.totalItems").isEqualTo(1);
                    json.assertThat().extractingPath("$.items[0].userId").isEqualTo((int) admin.userId());
                });
        assertThat(get(admin, "/api/v1/audit-log?recordId=" + second + "&userId=" + manager.userId())).bodyJson()
                .extractingPath("$.items[?(@.table == 'property')]").asArray().isEmpty();
    }

    @Test
    void sensitiveValuesAreMaskedAndChildrenBelongToTheHistory() {
        DSLContext owner = database.asOwner();
        long contact = owner.insertInto(CONTACT).set(CONTACT.TENANT_ID, tenant).set(CONTACT.KIND, "PERSON")
                .set(CONTACT.LAST_NAME, "Schulz").set(CONTACT.ID_CARD_NUMBER, "L01X00T47")
                .returning(CONTACT.ID).fetchSingle(CONTACT.ID);
        owner.update(CONTACT).set(CONTACT.ID_CARD_NUMBER, "T22000129").set(CONTACT.DATE_OF_BIRTH, LocalDate.of(1980, 1, 2))
                .where(CONTACT.ID.eq(contact)).execute();
        owner.insertInto(BANK_ACCOUNT).set(BANK_ACCOUNT.TENANT_ID, tenant).set(BANK_ACCOUNT.CONTACT_ID, contact)
                .set(BANK_ACCOUNT.IBAN, "DE02120300000000202051").execute();
        owner.insertInto(CONTACT_ADDRESS).set(CONTACT_ADDRESS.TENANT_ID, tenant)
                .set(CONTACT_ADDRESS.CONTACT_ID, contact).set(CONTACT_ADDRESS.TYPE, "CURRENT")
                .set(CONTACT_ADDRESS.STREET, "Gartenstraße").set(CONTACT_ADDRESS.HOUSE_NUMBER, "5")
                .set(CONTACT_ADDRESS.ZIP_CODE, "04107").set(CONTACT_ADDRESS.CITY, "Leipzig").execute();

        String history = body(get(admin, "/api/v1/audit-log/records/contact/" + contact));
        assertThat(history).doesNotContain("L01X00T47", "T22000129", "1980-01-02", "DE021203000000002020");
        assertThat((Object) JsonPath.read(history, "$[?(@.table == 'contact' && @.action == 'UPDATE')]"
                + ".changes[?(@.field == 'id_card_number')].newValue.masked")).asList().containsExactly("MASK");
        assertThat((Object) JsonPath.read(history, "$[?(@.table == 'bank_account')].changes[?(@.field == 'iban')]"
                + ".newValue.last4")).asList().containsExactly("2051");
        assertThat((Object) JsonPath.read(history, "$[?(@.table == 'contact_address')].changes[?(@.field == 'city')]"
                + ".newValue")).asList().containsExactly("Leipzig");
        // Jobs and migrations have no user.
        assertThat((Object) JsonPath.read(history, "$[0].userId")).isNull();
    }

    @Test
    void administratorsAndManagersReadTheLogOfTheirOrganization() {
        send("POST", manager, "/api/v1/properties", PROPERTY.formatted("Lindenhof", ""));
        // Decision 136 (replaces 84): managers read the log too; clerks, accountants and readers do not.
        assertThat(get(manager, "/api/v1/audit-log")).hasStatusOk();
        for (String role : new String[] {"CLERK", "ACCOUNTANT", "READONLY"}) {
            assertThat(get(database.createUser(tenant, role), "/api/v1/audit-log")).hasStatus(HttpStatus.FORBIDDEN);
        }
        assertThat(get(admin, "/api/v1/audit-log")).hasStatusOk().bodyJson().extractingPath("$.totalItems")
                .asNumber().isNotEqualTo(0);

        TestUser otherAdmin = database.createUser(database.createOrganization("Other " + UUID.randomUUID()), "ADMIN");
        assertThat(get(otherAdmin, "/api/v1/audit-log?table=property")).bodyJson().extractingPath("$.totalItems")
                .isEqualTo(0);
    }

    @Test
    void theApplicationCannotChangeOrDeleteEntries() {
        send("POST", manager, "/api/v1/properties", PROPERTY.formatted("Lindenhof", ""));

        assertThatThrownBy(() -> TenantContext.callWithTenant(tenant, () ->
                dsl.update(AUDIT_ENTRY).set(AUDIT_ENTRY.ACTION, "DELETE").execute()))
                .isInstanceOf(DataAccessException.class);
        assertThatThrownBy(() -> TenantContext.callWithTenant(tenant, () ->
                dsl.deleteFrom(AUDIT_ENTRY).execute()))
                .isInstanceOf(DataAccessException.class);
    }

    @Test
    void partitionsArePreparedAndOldOnesDropped() {
        DSLContext owner = database.asOwner();
        owner.execute("SELECT audit_create_partition(?::date)", BusinessDays.today().minusYears(11).withDayOfMonth(1));
        String old = "audit_entry_" + BusinessDays.today().minusYears(11).toString().substring(0, 7).replace("-", "");
        String next = "audit_entry_" + BusinessDays.today().plusMonths(2).toString().substring(0, 7).replace("-", "");
        assertThat(exists(owner, old)).isTrue();

        owner.execute("SELECT audit_maintain()");

        assertThat(exists(owner, old)).isFalse();
        assertThat(exists(owner, next)).isTrue();
    }

    @Test
    void everyStaffRoleSeesWhoCreatedAndLastChangedARecord() {
        database.asOwner().update(APP_USER).set(APP_USER.DISPLAY_NAME, "Mia Manager")
                .where(APP_USER.ID.eq(manager.userId())).execute();
        database.asOwner().update(APP_USER).set(APP_USER.DISPLAY_NAME, "Alice Admin")
                .where(APP_USER.ID.eq(admin.userId())).execute();
        long property = id(send("POST", manager, "/api/v1/properties", PROPERTY.formatted("Lindenhof", "")));
        assertThat(send("PUT", admin, "/api/v1/properties/" + property,
                PROPERTY.formatted("Lindenhof Nord", ", \"version\": 0"))).hasStatusOk();

        TestUser reader = database.createUser(tenant, "READONLY");
        assertThat(get(reader, "/api/v1/change-info/property/" + property)).hasStatusOk().bodyJson()
                .satisfies(json -> {
                    json.assertThat().extractingPath("$.created.actor").isEqualTo("USER");
                    json.assertThat().extractingPath("$.created.userName").isEqualTo("Mia Manager");
                    json.assertThat().extractingPath("$.lastChanged.userName").isEqualTo("Alice Admin");
                    // No values of the change, only who and when.
                    json.assertThat().doesNotHavePath("$.lastChanged.changes");
                });
        assertThat(get(reader, "/api/v1/change-info/bank_account/" + property)).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(get(reader, "/api/v1/change-info/contact/999999")).hasStatusOk().bodyJson()
                .extractingPath("$.created").isNull();
    }

    private static boolean exists(DSLContext owner, String table) {
        return owner.fetchValue("SELECT to_regclass(?) IS NOT NULL", table).equals(Boolean.TRUE);
    }

    private MvcTestResult get(TestUser user, String uri) {
        return mvc.get().uri(uri).header(HttpHeaders.AUTHORIZATION, "Bearer " + tokens.forSubject(user.subject()))
                .exchange();
    }

    private MvcTestResult send(String method, TestUser user, String uri, String json) {
        var request = mvc.method(org.springframework.http.HttpMethod.valueOf(method)).uri(uri)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokens.forSubject(user.subject()));
        if (json != null) {
            request = request.contentType(MediaType.APPLICATION_JSON).content(json);
        }
        return request.exchange();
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
