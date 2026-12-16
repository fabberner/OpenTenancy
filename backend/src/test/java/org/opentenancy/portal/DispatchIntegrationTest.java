package org.opentenancy.portal;

import static org.opentenancy.jooq.Tables.OUTGOING_EMAIL;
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
import org.jooq.Record1;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * Requirement 092: documents sent to the portals. Recipients are resolved when sending, each sees only their own
 * dispatch, the first opening is stored once, a withdrawn dispatch disappears, and the email notice names nothing.
 */
@IntegrationTest
class DispatchIntegrationTest {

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
    private String other;
    private long document;

    @BeforeEach
    void setUp() {
        a = new PortalFixture(mvc, database, tokens);
        b = new PortalFixture(mvc, database, tokens);
        jonas = a.portalLogin(a.jonas);
        mia = a.portalLogin(a.mia);
        other = b.portalLogin(b.jonas);
        // A property document that is not shared: only the dispatch makes it visible.
        document = a.staffDocument("/api/v1/properties/" + a.propertyId + "/documents", "Rundschreiben.pdf");
    }

    private static long dispatchId(MvcTestResult result) {
        assertThat(result).hasStatus(HttpStatus.CREATED);
        return ((Number) JsonPath.read(body(result), "$.dispatch.id")).longValue();
    }

    private long send(String recipients, String subject) {
        return dispatchId(a.post(a.manager, "/api/v1/dispatches", """
                {"subject": "%s", "note": "Bitte lesen", "tags": ["Information", "Wartung"],
                 "documentIds": [%d], "recipients": %s}
                """.formatted(subject, document, recipients)));
    }

    private String dispatch(long id) {
        return body(a.get(a.manager, "/api/v1/dispatches/" + id));
    }

    @Test
    void allTenantsOfThePropertySeeTheDispatchWithNoteAndTags() {
        assertThat(a.post(a.manager, "/api/v1/dispatches/recipients",
                "{\"tenantsOfPropertyId\": %d}".formatted(a.propertyId))).bodyJson()
                .extractingPath("$[*].name").asArray().containsExactly("Schulz, Jonas", "Wagner, Mia");

        long id = send("{\"tenantsOfPropertyId\": %d}".formatted(a.propertyId), "Wartung der Heizung");

        for (String login : List.of(jonas, mia)) {
            String list = body(a.get(login, "/api/v1/portal/dispatches"));
            assertThat(JsonPath.<List<String>>read(list, "$.items[*].subject")).containsExactly("Wartung der Heizung");
            assertThat(JsonPath.<String>read(list, "$.items[0].note")).isEqualTo("Bitte lesen");
            assertThat(JsonPath.<List<String>>read(list, "$.items[0].tags")).containsExactly("Information", "Wartung");
            assertThat(JsonPath.<List<String>>read(list, "$.items[0].documents[*].fileName"))
                    .containsExactly("Rundschreiben.pdf");
            assertThat(a.get(login, "/api/v1/portal/dispatches/summary")).bodyJson().extractingPath("$.unread")
                    .isEqualTo(1);
        }
        // The flag of the document is unchanged: it is not among the shared documents.
        assertThat(a.get(jonas, "/api/v1/portal/documents")).bodyJson().extractingPath("$.totalItems").isEqualTo(0);
        String details = dispatch(id);
        assertThat(JsonPath.<Integer>read(details, "$.dispatch.recipients")).isEqualTo(2);
        assertThat(JsonPath.<Integer>read(details, "$.dispatch.propertyId")).isEqualTo((int) a.propertyId);
        assertThat(JsonPath.<String>read(details, "$.dispatch.propertyName")).isEqualTo("Lindenhof");
    }

    @Test
    void aDispatchToOneTenantIsNotSeenByTheNeighbourOrAnotherOrganization() {
        long id = send("{\"contactIds\": [%d]}".formatted(a.mia), "Nur für Mia");

        assertThat(a.get(jonas, "/api/v1/portal/dispatches")).bodyJson().extractingPath("$.totalItems").isEqualTo(0);
        assertThat(b.get(other, "/api/v1/portal/dispatches")).bodyJson().extractingPath("$.totalItems").isEqualTo(0);
        assertThat(a.post(jonas, "/api/v1/portal/dispatches/" + id + "/read", "{}"))
                .hasStatus(HttpStatus.NOT_FOUND);
        assertThat(a.get(jonas, "/api/v1/portal/dispatches/" + id + "/documents/" + document + "/content"))
                .hasStatus(HttpStatus.NOT_FOUND);
        assertThat(b.get(other, "/api/v1/portal/dispatches/" + id + "/documents/" + document + "/content"))
                .hasStatus(HttpStatus.NOT_FOUND);
        // Staff of another organization neither see nor withdraw it.
        assertThat(b.get(b.manager, "/api/v1/dispatches/" + id)).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(b.get(b.manager, "/api/v1/dispatches")).bodyJson().extractingPath("$.totalItems").isEqualTo(0);
        // Mia downloads it; a document that is not part of the dispatch is not reachable through it.
        long otherDocument = a.staffDocument("/api/v1/properties/" + a.propertyId + "/documents", "Intern.pdf");
        assertThat(a.get(mia, "/api/v1/portal/dispatches/" + id + "/documents/" + otherDocument + "/content"))
                .hasStatus(HttpStatus.NOT_FOUND);
        MvcTestResult file = a.get(mia, "/api/v1/portal/dispatches/" + id + "/documents/" + document + "/content");
        assertThat(file).hasStatusOk();
        assertThat(new String(file.getResponse().getContentAsByteArray(), StandardCharsets.US_ASCII))
                .startsWith("%PDF");
    }

    @Test
    void theFirstOpeningIsStoredOnce() {
        long id = send("{\"leaseIds\": [%d]}".formatted(a.leaseJonas), "Ihr Vertrag");
        String before = dispatch(id);
        assertThat(JsonPath.<String>read(before, "$.recipients[0].readAt")).isNull();
        assertThat(JsonPath.<Integer>read(before, "$.recipients[0].leaseId")).isEqualTo((int) a.leaseJonas);

        assertThat(a.post(jonas, "/api/v1/portal/dispatches/" + id + "/read", "{}"))
                .hasStatus(HttpStatus.NO_CONTENT);
        String readAt = JsonPath.read(dispatch(id), "$.recipients[0].readAt");
        assertThat(readAt).isNotNull();
        assertThat(a.get(jonas, "/api/v1/portal/dispatches/" + id + "/documents/" + document + "/content"))
                .hasStatusOk();
        assertThat(JsonPath.<String>read(dispatch(id), "$.recipients[0].readAt")).isEqualTo(readAt);
        assertThat(JsonPath.<Integer>read(dispatch(id), "$.dispatch.readers")).isEqualTo(1);
        assertThat(a.get(jonas, "/api/v1/portal/dispatches/summary")).bodyJson().extractingPath("$.unread")
                .isEqualTo(0);
        assertThat(a.get(a.manager, "/api/v1/dispatches?unread=true")).bodyJson().extractingPath("$.totalItems")
                .isEqualTo(0);
    }

    @Test
    void aWithdrawnDispatchDisappearsAndStaysListed() {
        long id = send("{\"contactIds\": [%d]}".formatted(a.jonas), "Versehentlich");
        int version = JsonPath.read(dispatch(id), "$.dispatch.version");

        assertThat(a.post(a.manager, "/api/v1/dispatches/" + id + "/withdraw",
                "{\"version\": %d}".formatted(version + 1))).hasStatus(HttpStatus.CONFLICT);
        assertThat(a.post(a.manager, "/api/v1/dispatches/" + id + "/withdraw",
                "{\"version\": %d}".formatted(version))).hasStatusOk().bodyJson()
                .extractingPath("$.dispatch.status").isEqualTo("WITHDRAWN");
        assertThat(a.post(a.manager, "/api/v1/dispatches/" + id + "/withdraw",
                "{\"version\": %d}".formatted(version + 1))).hasStatus(HttpStatus.CONFLICT).bodyJson()
                .extractingPath("$.code").isEqualTo("DISPATCH_WITHDRAWN");

        assertThat(a.get(jonas, "/api/v1/portal/dispatches")).bodyJson().extractingPath("$.totalItems").isEqualTo(0);
        assertThat(a.get(jonas, "/api/v1/portal/dispatches/" + id + "/documents/" + document + "/content"))
                .hasStatus(HttpStatus.NOT_FOUND);
        assertThat(a.get(a.manager, "/api/v1/dispatches?status=WITHDRAWN")).bodyJson()
                .extractingPath("$.items[*].id").asArray().containsExactly((int) id);
        assertThat(a.get(a.manager, "/api/v1/dispatches?status=ACTIVE")).bodyJson()
                .extractingPath("$.totalItems").isEqualTo(0);
    }

    @Test
    void ownersOfThePropertyAreRecipientsAndTheNoticeNamesNothing() {
        long owner = id(a.post(a.manager, "/api/v1/contacts", """
                {"kind": "PERSON", "firstName": "Olga", "lastName": "Owner", "email": "olga@example.com"}
                """));
        id(a.post(a.manager, "/api/v1/properties/" + a.propertyId + "/ownerships", """
                {"ownerContactId": %d, "unitId": %d, "shareNumerator": 1, "shareDenominator": 1}
                """.formatted(owner, a.flat3)));
        String olga = a.portalLogin(owner);

        long id = send("{\"ownersOfPropertyId\": %d}".formatted(a.propertyId), "Geheimer Betreff");

        assertThat(a.get(olga, "/api/v1/portal/dispatches")).bodyJson().extractingPath("$.totalItems").isEqualTo(1);
        assertThat(a.get(jonas, "/api/v1/portal/dispatches")).bodyJson().extractingPath("$.totalItems").isEqualTo(0);
        List<String> mails = database.asOwner().select(OUTGOING_EMAIL.SUBJECT.concat(OUTGOING_EMAIL.TEXT))
                .from(OUTGOING_EMAIL)
                .where(OUTGOING_EMAIL.TENANT_ID.eq(a.tenant), OUTGOING_EMAIL.SOURCE.eq("PORTAL"),
                        OUTGOING_EMAIL.SOURCE_ID.eq(id))
                .fetch(Record1::value1);
        assertThat(mails).hasSize(1).allSatisfy(text -> assertThat(text).doesNotContain("Geheimer Betreff")
                .doesNotContain("Bitte lesen").doesNotContain("Rundschreiben"));
        assertThat(JsonPath.<String>read(dispatch(id), "$.recipients[0].notifiedAt")).isNotNull();
    }

    @Test
    void recipientsWithoutAccountWaitAndSeeTheDispatchAfterRegistering() {
        long newTenant = id(a.post(a.manager, "/api/v1/contacts",
                "{\"kind\": \"PERSON\", \"firstName\": \"Nora\", \"lastName\": \"Neu\"}"));
        String preview = body(a.post(a.manager, "/api/v1/dispatches/recipients",
                "{\"contactIds\": [%d]}".formatted(newTenant)));
        assertThat(JsonPath.<Boolean>read(preview, "$[0].portalAccess")).isFalse();
        long id = send("{\"contactIds\": [%d]}".formatted(newTenant), "Willkommen");
        assertThat(JsonPath.<String>read(dispatch(id), "$.recipients[0].notifiedAt")).isNull();

        String nora = a.portalLogin(newTenant);
        assertThat(a.get(nora, "/api/v1/portal/dispatches")).bodyJson().extractingPath("$.totalItems").isEqualTo(1);
    }

    @Test
    void namesNeedPersonalDataAndSendingNeedsThePortalPermission() {
        long id = send("{\"contactIds\": [%d]}".formatted(a.jonas), "Info");
        TestUser accountant = database.createUser(a.tenant, "ACCOUNTANT");

        String details = body(a.get(accountant, "/api/v1/dispatches/" + id));
        assertThat(JsonPath.<List<Object>>read(details, "$.recipients")).isEmpty();
        assertThat(JsonPath.<Integer>read(details, "$.dispatch.recipients")).isEqualTo(1);
        assertThat(a.post(accountant, "/api/v1/dispatches", """
                {"subject": "x", "documentIds": [%d], "recipients": {"contactIds": [%d]}}
                """.formatted(document, a.jonas))).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(a.post(accountant, "/api/v1/dispatches/" + id + "/withdraw", "{\"version\": 0}"))
                .hasStatus(HttpStatus.FORBIDDEN);
        // Staff cannot use the portal API.
        assertThat(a.get(a.manager, "/api/v1/portal/dispatches")).hasStatus(HttpStatus.FORBIDDEN);
    }

    @Test
    void invalidDispatchesAreRejected() {
        assertThat(a.post(a.manager, "/api/v1/dispatches", """
                {"subject": " ", "documentIds": [%d], "recipients": {"contactIds": [%d]}}
                """.formatted(document, a.jonas))).hasStatus(HttpStatus.BAD_REQUEST);
        // A document of another organization.
        long foreign = b.staffDocument("/api/v1/properties/" + b.propertyId + "/documents", "B.pdf");
        assertThat(a.post(a.manager, "/api/v1/dispatches", """
                {"subject": "x", "documentIds": [%d], "recipients": {"contactIds": [%d]}}
                """.formatted(foreign, a.jonas))).hasStatus(HttpStatus.BAD_REQUEST);
        // Only a contact of another organization: no recipient.
        assertThat(a.post(a.manager, "/api/v1/dispatches", """
                {"subject": "x", "documentIds": [%d], "recipients": {"contactIds": [%d]}}
                """.formatted(document, b.jonas))).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(a.post(a.manager, "/api/v1/dispatches", """
                {"subject": "x", "tags": ["=cmd|' /C calc'!A0"], "documentIds": [%d],
                 "recipients": {"contactIds": [%d]}}
                """.formatted(document, a.jonas))).hasStatus(HttpStatus.BAD_REQUEST);
    }

    @Test
    void theListFiltersByTagAndProperty() {
        send("{\"tenantsOfPropertyId\": %d}".formatted(a.propertyId), "Heizung");
        dispatchId(a.post(a.manager, "/api/v1/dispatches", """
                {"subject": "Vertrag", "tags": ["Vertrag"], "documentIds": [%d],
                 "recipients": {"contactIds": [%d]}}
                """.formatted(document, a.mia)));

        assertThat(a.get(a.manager, "/api/v1/dispatches?tag=Vertrag")).bodyJson()
                .extractingPath("$.items[*].subject").asArray().containsExactly("Vertrag");
        assertThat(a.get(a.manager, "/api/v1/dispatches?propertyId=" + a.propertyId)).bodyJson()
                .extractingPath("$.items[*].subject").asArray().containsExactly("Heizung");
        assertThat(a.get(a.manager, "/api/v1/dispatches?q=heiz")).bodyJson()
                .extractingPath("$.items[*].subject").asArray().containsExactly("Heizung");
    }
}
