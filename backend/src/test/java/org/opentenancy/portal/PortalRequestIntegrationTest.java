package org.opentenancy.portal;

import static org.opentenancy.jooq.Tables.OUTGOING_EMAIL;
import static org.opentenancy.jooq.Tables.TASK;
import static org.opentenancy.portal.PortalFixture.body;
import static org.opentenancy.portal.PortalFixture.id;
import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.util.List;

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
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * Requests from the portal (requirement 059, decisions 168-172): Jonas sends an "other request", the management asks,
 * Jonas answers, the management decides; isolation, limits, attachments, permissions and notifications.
 */
@IntegrationTest
class PortalRequestIntegrationTest {

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private TestDatabase database;

    @Autowired
    private TestTokens tokens;

    private PortalFixture a;
    private PortalFixture b;
    private String jonas;
    private String mia;
    private TestUser clerk;
    private TestUser reader;

    @BeforeEach
    void setUp() {
        a = new PortalFixture(mvc, database, tokens);
        b = new PortalFixture(mvc, database, tokens);
        jonas = a.portalLogin(a.jonas);
        mia = a.portalLogin(a.mia);
        clerk = database.createUser(a.tenant, "CLERK");
        reader = database.createUser(a.tenant, "READONLY");
    }

    private long submit(String login, String text) {
        return id(a.post(login, "/api/v1/portal/requests", """
                {"type": "OTHER", "leaseId": %d, "payload": {"text": "%s"}}
                """.formatted(a.leaseJonas, text)));
    }

    private int version(long id) {
        return JsonPath.read(body(a.get(a.manager, "/api/v1/requests/" + id)), "$.version");
    }

    @Test
    void aRequestIsAskedAnsweredAndDecided() {
        assertThat(JsonPath.<List<String>>read(body(a.get(jonas, "/api/v1/portal/request-types")), "$"))
                .contains("OTHER");
        long id = submit(jonas, "Bitte den Briefkasten neu beschriften.");

        // The review task refers to the request.
        Long task = database.asOwner().select(TASK.ID).from(TASK).where(TASK.PORTAL_REQUEST_ID.eq(id))
                .fetchOne(TASK.ID);
        assertThat(task).isNotNull();
        List<Integer> open = JsonPath.read(body(a.get(a.manager, "/api/v1/requests?open=true")), "$.items[*].id");
        assertThat(open).containsExactly((int) id);
        assertThat(JsonPath.<Integer>read(body(a.get(a.manager, "/api/v1/requests/count")), "$.open")).isEqualTo(1);

        assertThat(JsonPath.<String>read(body(a.post(clerk, "/api/v1/requests/" + id + "/review", "{}")),
                "$.status")).isEqualTo("IN_REVIEW");
        assertThat(a.post(clerk, "/api/v1/requests/" + id + "/messages",
                "{\"text\": \"Interne Notiz: Schild bestellen\", \"internal\": true}")).hasStatusOk();
        String asked = body(a.post(clerk, "/api/v1/requests/" + id + "/messages",
                "{\"text\": \"Welcher Name soll darauf?\", \"question\": true}"));
        assertThat(JsonPath.<String>read(asked, "$.status")).isEqualTo("WAITING_FOR_REQUESTER");

        String portal = body(a.get(jonas, "/api/v1/portal/requests/" + id));
        assertThat(JsonPath.<String>read(portal, "$.status")).isEqualTo("WAITING_FOR_REQUESTER");
        assertThat(portal).contains("Welcher Name soll darauf?").doesNotContain("Interne Notiz");
        assertThat(JsonPath.<List<Object>>read(portal, "$.messages[*].authorName")).containsOnlyNulls();
        // Staff see who wrote (for the profile picture), the portal does not (decision 342).
        assertThat(JsonPath.<List<Object>>read(portal, "$.messages[*].authorUserId")).containsOnlyNulls();
        assertThat(JsonPath.<List<Object>>read(asked, "$.messages[?(@.question == true)].authorUserId"))
                .containsExactly((int) clerk.userId());

        String answered = body(a.post(jonas, "/api/v1/portal/requests/" + id + "/messages",
                "{\"text\": \"Schulz / Wagner\"}"));
        assertThat(JsonPath.<String>read(answered, "$.status")).isEqualTo("IN_REVIEW");

        assertThat(a.post(clerk, "/api/v1/requests/" + id + "/decision",
                "{\"approve\": false, \"version\": %d}".formatted(version(id))))
                .hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(a.post(clerk, "/api/v1/requests/" + id + "/decision",
                "{\"approve\": true, \"answer\": \"Erledigt.\", \"version\": %d}".formatted(version(id) - 1)))
                .hasStatus(HttpStatus.CONFLICT);
        String decided = body(a.post(clerk, "/api/v1/requests/" + id + "/decision",
                "{\"approve\": true, \"answer\": \"Erledigt.\", \"version\": %d}".formatted(version(id))));
        assertThat(JsonPath.<String>read(decided, "$.status")).isEqualTo("APPROVED");
        assertThat(database.asOwner().select(TASK.STATUS).from(TASK).where(TASK.ID.eq(task)).fetchOne(TASK.STATUS))
                .isEqualTo("DONE");
        assertThat(JsonPath.<String>read(body(a.get(jonas, "/api/v1/portal/requests/" + id)), "$.answer"))
                .isEqualTo("Erledigt.");
        assertThat(a.post(jonas, "/api/v1/portal/requests/" + id + "/messages", "{\"text\": \"Danke\"}"))
                .hasStatus(HttpStatus.CONFLICT);

        // Emails name no content, only the link (decision 95).
        List<String> emails = database.asOwner().select(OUTGOING_EMAIL.TEXT).from(OUTGOING_EMAIL)
                .where(OUTGOING_EMAIL.TENANT_ID.eq(a.tenant), OUTGOING_EMAIL.SOURCE.eq("PORTAL"))
                .fetch(OUTGOING_EMAIL.TEXT);
        assertThat(emails).hasSize(2).allSatisfy(text -> assertThat(text)
                .contains("/portal/requests/" + id).doesNotContain("Welcher Name").doesNotContain("Erledigt"));
    }

    @Test
    void approvingCreatesFollowUpTasksThatKeepTheRequestInProgress() {
        long id = submit(jonas, "Die Klingel im Erdgeschoss ist defekt und muss ersetzt werden.");
        String listed = body(a.get(a.manager, "/api/v1/requests?open=true"));
        assertThat(JsonPath.<List<String>>read(listed, "$.items[*].preview"))
                .containsExactly("Die Klingel im Erdgeschoss ist defekt und muss ersetzt werden.");

        String decided = body(a.post(a.manager, "/api/v1/requests/" + id + "/decision", """
                {"approve": true, "version": %d, "followUps": [
                  {"title": "Elektriker beauftragen", "dueDate": "2030-01-15"},
                  {"title": "Mieter über den Termin informieren", "assigneeId": %d}]}
                """.formatted(version(id), clerk.userId())));
        assertThat(JsonPath.<String>read(decided, "$.status")).isEqualTo("APPROVED");
        assertThat(JsonPath.<List<String>>read(decided, "$.followUps[*].title"))
                .containsExactly("Elektriker beauftragen", "Mieter über den Termin informieren");
        assertThat(JsonPath.<List<Boolean>>read(decided, "$.followUps[*].done")).containsExactly(false, false);
        assertThat(JsonPath.<Integer>read(decided, "$.followUps[1].assigneeId")).isEqualTo((int) clerk.userId());
        // The review task is closed; the follow-ups are ordinary open tasks linked to the request.
        assertThat(database.asOwner().select(TASK.STATUS).from(TASK)
                .where(TASK.PORTAL_REQUEST_ID.eq(id), TASK.KIND.eq("PORTAL_REQUEST")).fetchOne(TASK.STATUS))
                .isEqualTo("DONE");
        assertThat(JsonPath.<List<Integer>>read(body(a.get(a.manager, "/api/v1/requests?open=false")),
                "$.items[?(@.id == %d)].openTasks".formatted(id))).containsExactly(2);

        for (int task : JsonPath.<List<Integer>>read(decided, "$.followUps[*].id")) {
            int taskVersion = JsonPath.read(body(a.get(a.manager, "/api/v1/tasks/" + task)), "$.version");
            assertThat(a.post(a.manager, "/api/v1/tasks/" + task + "/completion",
                    "{\"version\": %d}".formatted(taskVersion))).hasStatusOk();
        }
        assertThat(JsonPath.<List<Integer>>read(body(a.get(a.manager, "/api/v1/requests?open=false")),
                "$.items[?(@.id == %d)].openTasks".formatted(id))).containsExactly(0);
        assertThat(JsonPath.<List<Boolean>>read(body(a.get(a.manager, "/api/v1/requests/" + id)),
                "$.followUps[*].done")).containsExactly(true, true);
        // The requester sees the decision, never the tasks.
        assertThat(body(a.get(jonas, "/api/v1/portal/requests/" + id))).doesNotContain("Elektriker");
    }

    @Test
    void followUpsNeedATitleAndAUserOfTheOrganization() {
        long id = submit(jonas, "Bitte prüfen");
        assertThat(a.post(a.manager, "/api/v1/requests/" + id + "/decision",
                "{\"approve\": true, \"version\": %d, \"followUps\": [{\"title\": \" \"}]}".formatted(version(id))))
                .hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(a.post(a.manager, "/api/v1/requests/" + id + "/decision", """
                {"approve": true, "version": %d, "followUps": [{"title": "x", "assigneeId": %d}]}
                """.formatted(version(id), b.manager.userId()))).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(JsonPath.<String>read(body(a.get(a.manager, "/api/v1/requests/" + id)), "$.status"))
                .isNotEqualTo("APPROVED");
    }

    @Test
    void theRequesterWithdrawsAnOpenRequest() {
        long id = submit(jonas, "Hat sich erledigt");
        int version = JsonPath.read(body(a.get(jonas, "/api/v1/portal/requests/" + id)), "$.version");
        assertThat(JsonPath.<String>read(body(a.post(jonas, "/api/v1/portal/requests/" + id + "/withdrawal",
                "{\"version\": %d}".formatted(version))), "$.status")).isEqualTo("WITHDRAWN");
        assertThat(a.post(a.manager, "/api/v1/requests/" + id + "/decision",
                "{\"approve\": true, \"version\": %d}".formatted(version(id)))).hasStatus(HttpStatus.CONFLICT);
        assertThat(database.asOwner().select(TASK.STATUS).from(TASK).where(TASK.PORTAL_REQUEST_ID.eq(id))
                .fetchOne(TASK.STATUS)).isEqualTo("DONE");
    }

    @Test
    void requestsAreIsolatedByRequesterOrganizationAndRole() {
        long id = submit(jonas, "Nur für mich");
        assertThat(a.get(mia, "/api/v1/portal/requests/" + id)).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(JsonPath.<List<Object>>read(body(a.get(mia, "/api/v1/portal/requests")), "$")).isEmpty();
        assertThat(b.get(b.manager, "/api/v1/requests/" + id)).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(b.get(b.portalLogin(b.jonas), "/api/v1/portal/requests/" + id)).hasStatus(HttpStatus.NOT_FOUND);
        // Mia cannot send a request about Jonas's lease.
        assertThat(a.post(mia, "/api/v1/portal/requests", """
                {"type": "OTHER", "leaseId": %d, "payload": {"text": "x"}}
                """.formatted(a.leaseJonas))).hasStatus(HttpStatus.NOT_FOUND);
        // Portal logins never reach the staff endpoints, staff never the portal ones.
        assertThat(a.get(jonas, "/api/v1/requests/" + id)).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(a.get(a.manager, "/api/v1/portal/requests/" + id)).hasStatus(HttpStatus.FORBIDDEN);
        // Every staff role reads requests; only deciders write.
        assertThat(a.get(reader, "/api/v1/requests/" + id)).hasStatusOk();
        assertThat(a.post(reader, "/api/v1/requests/" + id + "/messages", "{\"text\": \"x\"}"))
                .hasStatus(HttpStatus.FORBIDDEN);
        assertThat(a.post(reader, "/api/v1/requests/" + id + "/decision",
                "{\"approve\": true, \"version\": 0}")).hasStatus(HttpStatus.FORBIDDEN);
    }

    @Test
    void attachmentsBelongToTheRequestOnly() {
        long id = submit(jonas, "Mit Anhang");
        long document = id(mvc.post().uri("/api/v1/portal/requests/" + id + "/attachments")
                .header(HttpHeaders.AUTHORIZATION, a.bearer(jonas))
                .multipart()
                .file(new MockMultipartFile("file", "nachweis.pdf", "application/pdf",
                        "%PDF-1.4 request".getBytes(StandardCharsets.US_ASCII)))
                .exchange());
        String path = "/api/v1/portal/requests/" + id + "/attachments/" + document;
        assertThat(a.get(jonas, path)).hasStatusOk();
        assertThat(a.get(mia, path)).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(a.get(a.manager, "/api/v1/requests/" + id + "/attachments/" + document)).hasStatusOk();
        assertThat(JsonPath.<List<String>>read(body(a.get(a.manager, "/api/v1/requests/" + id)),
                "$.attachments[*].fileName")).containsExactly("nachweis.pdf");
        // Not in the document list of the organization.
        assertThat(body(a.get(a.manager, "/api/v1/documents"))).doesNotContain("nachweis.pdf");
        // Another request's document is not reachable through this request.
        long other = submit(jonas, "Ohne Anhang");
        assertThat(a.get(jonas, "/api/v1/portal/requests/" + other + "/attachments/" + document))
                .hasStatus(HttpStatus.NOT_FOUND);
    }

    @Test
    void atMostTenRequestsPerDay() {
        for (int i = 0; i < PortalRequestService.MAX_PER_DAY; i++) {
            submit(jonas, "Anfrage " + i);
        }
        MvcTestResult eleventh = a.post(jonas, "/api/v1/portal/requests", """
                {"type": "OTHER", "payload": {"text": "zu viel"}}
                """);
        assertThat(eleventh).hasStatus(HttpStatus.CONFLICT);
        assertThat(body(eleventh)).contains("PORTAL_LIMIT");
    }

    @Test
    void theFormerMessageToTheManagementBecomesAnOtherRequest() {
        assertThat(a.post(jonas, "/api/v1/portal/profile/requests", """
                {"text": "Neue Bankverbindung folgt per Post."}
                """)).hasStatus(HttpStatus.ACCEPTED);
        String list = body(a.get(a.manager, "/api/v1/requests?contactId=" + a.jonas));
        assertThat(JsonPath.<List<String>>read(list, "$.items[*].type")).containsExactly("OTHER");
        assertThat(JsonPath.<Integer>read(list, "$.items[0].leaseId")).isEqualTo((int) a.leaseJonas);
    }

    @Test
    void aBlankTextIsRefused() {
        assertThat(a.post(jonas, "/api/v1/portal/requests", """
                {"type": "OTHER", "payload": {"text": "  "}}
                """)).hasStatus(HttpStatus.BAD_REQUEST);
    }
}
