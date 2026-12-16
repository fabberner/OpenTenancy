package org.opentenancy.audit;

import static org.opentenancy.jooq.Tables.APP_USER;
import static org.opentenancy.jooq.Tables.CONTACT;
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
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** Undo of a change from the history (requirement 124, ADR-044, decisions 355 and 364). */
@IntegrationTest
class AuditUndoIntegrationTest {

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

    private long tenant;
    private TestUser admin;
    private TestUser manager;

    @BeforeEach
    void organization() {
        tenant = database.createOrganization("Undo " + UUID.randomUUID());
        admin = database.createUser(tenant, "ADMIN");
        manager = database.createUser(tenant, "MANAGER");
    }

    @Test
    void anAdministratorUndoesARenameOnce() {
        // Hand-checked: "Lindenhof" renamed to "Lindenhof Nord" by the manager, undone by the administrator.
        long property = id(send(HttpMethod.POST, manager, "/api/v1/properties", PROPERTY.formatted("Lindenhof", "")));
        assertThat(send(HttpMethod.PUT, manager, "/api/v1/properties/" + property,
                PROPERTY.formatted("Lindenhof Nord", ", \"version\": 0"))).hasStatusOk();
        String history = body(get(admin, "/api/v1/audit-log/records/property/" + property));
        long rename = entryId(history, "UPDATE");
        assertThat(JsonPath.<List<Object>>read(history, "$[0].undoableFields")).containsExactly("name");

        // Property managers read the history but may not undo (decision 364).
        assertThat(send(HttpMethod.POST, manager, "/api/v1/audit-log/entries/" + rename + "/undo", null))
                .hasStatus(HttpStatus.FORBIDDEN);
        assertThat(send(HttpMethod.POST, admin, "/api/v1/audit-log/entries/" + rename + "/undo", null))
                .hasStatus(HttpStatus.NO_CONTENT);

        assertThat(get(admin, "/api/v1/properties/" + property)).bodyJson().extractingPath("$.name")
                .isEqualTo("Lindenhof");
        String after = body(get(admin, "/api/v1/audit-log/records/property/" + property));
        assertThat((String) JsonPath.read(after, "$[0].action")).isEqualTo("UNDO");
        assertThat((String) JsonPath.read(after, "$[0].changes[0].newValue")).isEqualTo("Lindenhof");
        assertThat((Integer) JsonPath.read(after, "$[0].userId")).isEqualTo((int) admin.userId());

        // Requirement 132: the entry says it was undone, offers no undo, and a second undo says why it is refused.
        long undoEntry = entryId(after, "UNDO");
        assertThat((Integer) JsonPath.read(after, "$[0].undoesEntryId")).isEqualTo((int) rename);
        String renameNow = "$[?(@.id == " + rename + ")]";
        assertThat(JsonPath.<List<Object>>read(after, renameNow + ".undoneByEntryId")).containsExactly((int) undoEntry);
        assertThat(JsonPath.<List<Object>>read(after, renameNow + ".undoneAt")).hasSize(1).doesNotContainNull();
        assertThat(JsonPath.<List<List<Object>>>read(after, renameNow + ".undoableFields").getFirst()).isEmpty();
        assertThat(send(HttpMethod.POST, admin, "/api/v1/audit-log/entries/" + rename + "/undo", null))
                .hasStatus(HttpStatus.CONFLICT).bodyJson().extractingPath("$.code").isEqualTo("AUDIT_ALREADY_UNDONE");

        // Undoing the undo applies the rename again; the rename stands again and can be undone once more.
        assertThat(send(HttpMethod.POST, admin, "/api/v1/audit-log/entries/" + undoEntry + "/undo", null))
                .hasStatus(HttpStatus.NO_CONTENT);
        assertThat(get(admin, "/api/v1/properties/" + property)).bodyJson().extractingPath("$.name")
                .isEqualTo("Lindenhof Nord");
        String redone = body(get(admin, "/api/v1/audit-log/records/property/" + property));
        assertThat(JsonPath.<List<Object>>read(redone, renameNow + ".undoneAt")).containsExactly((Object) null);
        assertThat(send(HttpMethod.POST, admin, "/api/v1/audit-log/entries/" + rename + "/undo", null))
                .hasStatus(HttpStatus.NO_CONTENT);
    }

    @Test
    void theEarlierChangeCanBeUndoneAfterTheLaterOne() {
        // Reported on 2026-12-02 (requirement 132): A renames, B renames again; undo B, then undo A.
        long property = id(send(HttpMethod.POST, manager, "/api/v1/properties", PROPERTY.formatted("Eichenhof", "")));
        assertThat(send(HttpMethod.PUT, manager, "/api/v1/properties/" + property,
                PROPERTY.formatted("Eichenhof A", ", \"version\": 0"))).hasStatusOk();
        assertThat(send(HttpMethod.PUT, manager, "/api/v1/properties/" + property,
                PROPERTY.formatted("Eichenhof B", ", \"version\": 1"))).hasStatusOk();
        String history = body(get(admin, "/api/v1/audit-log/records/property/" + property));
        List<Number> updates = JsonPath.read(history, "$[?(@.action == 'UPDATE')].id");
        long later = updates.get(0).longValue();
        long earlier = updates.get(1).longValue();

        // The earlier one first: refused, naming the field and the later entry.
        var refused = send(HttpMethod.POST, admin, "/api/v1/audit-log/entries/" + earlier + "/undo", null);
        assertThat(refused).hasStatus(HttpStatus.CONFLICT).bodyJson().extractingPath("$.field").isEqualTo("name");
        assertThat(refused).bodyJson().extractingPath("$.laterEntryId").isEqualTo((int) later);

        assertThat(send(HttpMethod.POST, admin, "/api/v1/audit-log/entries/" + later + "/undo", null))
                .hasStatus(HttpStatus.NO_CONTENT);
        assertThat(send(HttpMethod.POST, admin, "/api/v1/audit-log/entries/" + earlier + "/undo", null))
                .hasStatus(HttpStatus.NO_CONTENT);
        assertThat(get(admin, "/api/v1/properties/" + property)).bodyJson().extractingPath("$.name")
                .isEqualTo("Eichenhof");
    }

    @Test
    void creationsMaskedFieldsAndOtherOrganizationsCannotBeUndone() {
        long property = id(send(HttpMethod.POST, manager, "/api/v1/properties", PROPERTY.formatted("Ahornweg", "")));
        String history = body(get(admin, "/api/v1/audit-log/records/property/" + property));
        long creation = entryId(history, "INSERT");
        assertThat(send(HttpMethod.POST, admin, "/api/v1/audit-log/entries/" + creation + "/undo", null))
                .hasStatus(HttpStatus.CONFLICT).bodyJson().extractingPath("$.code").isEqualTo("AUDIT_NOT_UNDOABLE");

        DSLContext owner = database.asOwner();
        long contact = owner.insertInto(CONTACT).set(CONTACT.TENANT_ID, tenant).set(CONTACT.KIND, "PERSON")
                .set(CONTACT.LAST_NAME, "Schulz").returning(CONTACT.ID).fetchSingle(CONTACT.ID);
        owner.update(CONTACT).set(CONTACT.ID_CARD_NUMBER, "T22000129").where(CONTACT.ID.eq(contact)).execute();
        String contactHistory = body(get(admin, "/api/v1/audit-log/records/contact/" + contact));
        assertThat(JsonPath.<List<Object>>read(contactHistory, "$[0].undoableFields")).isEmpty();
        long masked = entryId(contactHistory, "UPDATE");
        assertThat(send(HttpMethod.POST, admin, "/api/v1/audit-log/entries/" + masked + "/undo", null))
                .hasStatus(HttpStatus.CONFLICT);

        long other = database.createOrganization("Other " + UUID.randomUUID());
        TestUser stranger = database.createUser(other, "ADMIN");
        assertThat(send(HttpMethod.POST, stranger, "/api/v1/audit-log/entries/" + creation + "/undo", null))
                .hasStatus(HttpStatus.NOT_FOUND);
    }

    @Test
    void referencesAreNamed() {
        long property = id(send(HttpMethod.POST, manager, "/api/v1/properties", PROPERTY.formatted("Birkenhof", "")));
        assertThat(send(HttpMethod.PUT, manager, "/api/v1/properties/" + property,
                PROPERTY.formatted("Birkenhof", ", \"responsibleUserId\": " + admin.userId() + ", \"version\": 0")))
                .hasStatusOk();
        String history = body(get(admin, "/api/v1/audit-log/records/property/" + property));
        String name = database.asOwner().select(APP_USER.DISPLAY_NAME).from(APP_USER)
                .where(APP_USER.ID.eq(admin.userId())).fetchSingle(APP_USER.DISPLAY_NAME);
        assertThat(JsonPath.<List<Object>>read(history,
                "$[0].changes[?(@.field == 'responsible_user_id')].newLabel")).containsExactly(name);
    }

    private static long entryId(String history, String action) {
        List<Number> ids = JsonPath.read(history, "$[?(@.action == '" + action + "')].id");
        return ids.getFirst().longValue();
    }

    private MvcTestResult get(TestUser user, String uri) {
        return mvc.get().uri(uri).header(HttpHeaders.AUTHORIZATION, "Bearer " + tokens.forSubject(user.subject()))
                .exchange();
    }

    private MvcTestResult send(HttpMethod method, TestUser user, String uri, String json) {
        var request = mvc.method(method).uri(uri)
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
