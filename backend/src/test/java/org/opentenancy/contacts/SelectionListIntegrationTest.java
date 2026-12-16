package org.opentenancy.contacts;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;

import org.opentenancy.IntegrationTest;
import org.opentenancy.TestDatabase;
import org.opentenancy.TestDatabase.TestUser;
import org.opentenancy.TestJwtConfiguration.TestTokens;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** Selection lists of the contact form (decision 130). */
@IntegrationTest
class SelectionListIntegrationTest {

    private static final String URI = "/api/v1/selection-lists";

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private TestDatabase database;

    @Autowired
    private TestTokens tokens;

    private TestUser manager;
    private TestUser clerk;
    private TestUser otherManager;

    @BeforeEach
    void createOrganizations() {
        long tenant = database.createOrganization("Lists " + UUID.randomUUID());
        manager = database.createUser(tenant, "MANAGER");
        clerk = database.createUser(tenant, "CLERK");
        otherManager = database.createUser(database.createOrganization("Other " + UUID.randomUUID()), "MANAGER");
    }

    @Test
    void organizationsStartWithTheDefaults() {
        var body = assertThat(get(clerk)).hasStatusOk().bodyJson();

        body.extractingPath("$.lists[0].list").isEqualTo("SALUTATION");
        body.extractingPath("$.lists[0].entries").asArray().containsExactly("MR", "MS", "DIVERSE", "NONE");
        body.extractingPath("$.lists[0].version").isNull();
        body.extractingPath("$.lists[1].entries").asArray().containsExactly("Dr.", "Prof.", "Prof. Dr.", "Dipl.-Ing.");
        body.extractingPath("$.lists[2].entries").asArray().containsExactly("DE", "AT", "CH");
        body.extractingPath("$.countryCodes").asArray().contains("DE", "FR", "TR", "UA").hasSizeGreaterThan(240);
    }

    @Test
    void managersChangeAListWithOptimisticLocking() {
        assertThat(put(manager, "ACADEMIC_TITLE", "{\"entries\": [\" Dr. med. \", \"Dipl.-Kfm. (FH)\"]}"))
                .hasStatusOk().bodyJson().satisfies(json -> {
                    json.assertThat().extractingPath("$.entries").asArray().containsExactly("Dr. med.",
                            "Dipl.-Kfm. (FH)");
                    json.assertThat().extractingPath("$.version").isEqualTo(0);
                });
        // A second first save and a stale version are conflicts.
        assertThat(put(manager, "ACADEMIC_TITLE", "{\"entries\": [\"Dr.\"]}")).hasStatus(HttpStatus.CONFLICT);
        assertThat(put(manager, "ACADEMIC_TITLE", "{\"entries\": [\"Dr.\"], \"version\": 5}"))
                .hasStatus(HttpStatus.CONFLICT);
        assertThat(put(manager, "ACADEMIC_TITLE", "{\"entries\": [\"Dr.\"], \"version\": 0}")).hasStatusOk()
                .bodyJson().extractingPath("$.version").isEqualTo(1);

        assertThat(get(clerk)).bodyJson().extractingPath("$.lists[1].entries").asArray().containsExactly("Dr.");
        // Other organizations keep their own lists.
        assertThat(get(otherManager)).bodyJson().extractingPath("$.lists[1].entries").asArray().hasSize(4);
    }

    @Test
    void clerksMayNotChangeLists() {
        assertThat(put(clerk, "COUNTRY", "{\"entries\": [\"DE\"]}")).hasStatus(HttpStatus.FORBIDDEN);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "SALUTATION     | {\"entries\": [\"MR\", \"SIR\"]}    | InvalidEntry",
            "COUNTRY        | {\"entries\": [\"DE\", \"XX\"]}     | InvalidEntry",
            "COUNTRY        | {\"entries\": [\"de\"]}             | InvalidEntry",
            "ACADEMIC_TITLE | {\"entries\": [\"Dr.\", \"<b>\"]}   | InvalidEntry",
            "ACADEMIC_TITLE | {\"entries\": [\"Dr.\", \"Dr.\"]}   | DuplicateEntry",
            "ACADEMIC_TITLE | {\"entries\": []}                   | Size"})
    void checksTheEntries(String list, String json, String code) {
        assertThat(put(manager, list, json)).hasStatus(HttpStatus.BAD_REQUEST).bodyJson()
                .extractingPath("$.errors[0].code").isEqualTo(code);
    }

    @Test
    void contactsCanHaveTheSalutationDiverse() {
        assertThat(mvc.post().uri("/api/v1/contacts").header(HttpHeaders.AUTHORIZATION, bearer(manager))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"kind\": \"PERSON\", \"salutation\": \"DIVERSE\", \"lastName\": \"Weber\"}"))
                .hasStatus(HttpStatus.CREATED).bodyJson().extractingPath("$.salutation").isEqualTo("DIVERSE");
    }

    private MvcTestResult get(TestUser user) {
        return mvc.get().uri(URI).header(HttpHeaders.AUTHORIZATION, bearer(user)).exchange();
    }

    private MvcTestResult put(TestUser user, String list, String json) {
        return mvc.put().uri(URI + "/" + list).header(HttpHeaders.AUTHORIZATION, bearer(user))
                .contentType(MediaType.APPLICATION_JSON).content(json).exchange();
    }

    private String bearer(TestUser user) {
        return "Bearer " + tokens.forSubject(user.subject());
    }
}
