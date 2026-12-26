package org.opentenancy.portal;

import static org.opentenancy.jooq.Tables.DOCUMENT;
import static org.opentenancy.jooq.Tables.LETTER;
import static org.opentenancy.jooq.Tables.OUTGOING_EMAIL;
import static org.opentenancy.portal.PortalFixture.body;
import static org.opentenancy.portal.PortalFixture.id;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.OffsetDateTime;
import java.util.List;

import com.jayway.jsonpath.JsonPath;
import org.opentenancy.IntegrationTest;
import org.opentenancy.TestDatabase;
import org.opentenancy.TestDatabase.TestUser;
import org.opentenancy.TestJwtConfiguration.TestTokens;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * Who sees links, access codes, files and IBANs: a personal link or code stands for its recipient, so only roles that
 * may send it see it; files of contacts and notes only roles that may see personal data.
 */
@IntegrationTest
class AccessVisibilityIntegrationTest {

    private static final String IBAN = "DE89370400440532013000";

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private TestDatabase database;

    @Autowired
    private TestTokens tokens;

    private PortalFixture a;
    private TestUser reader;
    private TestUser accountant;

    @BeforeEach
    void setUp() {
        a = new PortalFixture(mvc, database, tokens);
        reader = database.createUser(a.tenant, "READONLY");
        accountant = database.createUser(a.tenant, "ACCOUNTANT");
    }

    private long emailOf(String source) {
        return database.asOwner().select(OUTGOING_EMAIL.ID).from(OUTGOING_EMAIL)
                .where(OUTGOING_EMAIL.TENANT_ID.eq(a.tenant), OUTGOING_EMAIL.SOURCE.eq(source))
                .orderBy(OUTGOING_EMAIL.ID.desc()).limit(1).fetchSingle(OUTGOING_EMAIL.ID);
    }

    private String emailText(TestUser user, String source) {
        return JsonPath.read(body(a.get(user, "/api/v1/emails/" + emailOf(source))), "$.text");
    }

    private MvcTestResult confirmation(TestUser user, long document, String target, long recipient) {
        return a.post(user, "/api/v1/confirmations", """
                {"kind": "DOCUMENT", "documentId": %d, %s, "recipientContactIds": [%d]}
                """.formatted(document, target, recipient));
    }

    @Test
    void aConfirmationLinkIsShownOnlyToSendersAndEndsWithTheRequest() {
        // A lease contract (category CONTRACT) could not be sent for confirmation.
        long document = a.staffDocument("/api/v1/leases/" + a.leaseJonas + "/documents", "Protokoll.pdf");
        database.asOwner().update(DOCUMENT).set(DOCUMENT.CATEGORY, "PROTOCOL").where(DOCUMENT.ID.eq(document))
                .execute();
        MvcTestResult sent = confirmation(a.manager, document, "\"leaseId\": " + a.leaseJonas, a.jonas);
        assertThat(sent).hasStatus(HttpStatus.CREATED);
        String link = JsonPath.read(body(sent), "$.recipients[0].link");
        String list = "/api/v1/confirmations?leaseId=" + a.leaseJonas;

        assertThat(a.get(accountant, list)).bodyJson().extractingPath("$[0].recipients[0].link").isEqualTo(link);
        assertThat(a.get(reader, list)).hasStatusOk().bodyJson().extractingPath("$[0].recipients[0].link").isNull();
        assertThat(emailText(a.manager, "CONFIRMATION")).contains(link);
        assertThat(emailText(reader, "CONFIRMATION")).isEmpty();

        String file = "/api/v1/public/confirmations/" + link.substring(link.lastIndexOf('/') + 1) + "/document";
        assertThat(mvc.get().uri(file).exchange()).hasStatusOk();
        int request = JsonPath.read(body(sent), "$.id");
        assertThat(a.post(a.manager, "/api/v1/confirmations/" + request + "/withdraw", "{}"))
                .hasStatus(HttpStatus.NO_CONTENT);
        assertThat(mvc.get().uri(file).exchange()).hasStatus(HttpStatus.NOT_FOUND);
    }

    @Test
    void aContactDocumentIsSentOnlyByUsersWhoMaySeeIt() {
        long document = a.staffDocument("/api/v1/contacts/" + a.jonas + "/documents", "Ausweis.pdf");

        assertThat(confirmation(accountant, document, "\"contactId\": " + a.jonas, a.jonas))
                .hasStatus(HttpStatus.NOT_FOUND);
        assertThat(confirmation(a.manager, document, "\"contactId\": " + a.jonas, a.jonas))
                .hasStatus(HttpStatus.CREATED);
    }

    @Test
    void anAccessCodeIsShownOnlyToUsersWhoInviteToThePortal() {
        int template = JsonPath.<List<Integer>>read(body(a.get(a.manager, "/api/v1/letter-templates")),
                "$[?(@.code == 'TENANT_LETTER')].id").getFirst();
        String letter = """
                {"draft": {"subject": "Ihr Zugang {{portal.accessCode}}", "body": "Code: {{portal.accessCode}}",
                 "templateId": %d, "leaseId": %d}, "channel": "EMAIL"}
                """.formatted(template, a.leaseJonas);
        assertThat(a.post(accountant, "/api/v1/letters", letter)).hasStatus(HttpStatus.FORBIDDEN);
        MvcTestResult written = a.post(a.manager, "/api/v1/letters", letter);
        assertThat(written).hasStatus(HttpStatus.CREATED);
        int id = JsonPath.read(body(written), "$.letter.id");
        int document = JsonPath.read(body(written), "$.letter.documentId");
        String code = "PM-[0-9A-Z]{4}-[0-9A-Z]{4}";

        assertThat(emailText(a.manager, "LETTER")).containsPattern(code);
        for (TestUser other : List.of(accountant, reader)) {
            assertThat(a.get(other, "/api/v1/letters/" + id)).hasStatusOk().bodyJson().extractingPath("$.subject")
                    .isEqualTo("Ihr Zugang PM-••••-••••");
            assertThat(body(a.get(other, "/api/v1/letters"))).doesNotContainPattern(code);
            assertThat(body(a.get(other, "/api/v1/emails"))).doesNotContainPattern(code);
            assertThat(emailText(other, "LETTER")).doesNotContainPattern(code);
            assertThat(a.get(other, "/api/v1/letters/pdf?ids=" + id)).hasStatus(HttpStatus.NOT_FOUND);
            assertThat(a.get(other, "/api/v1/documents/" + document + "/content")).hasStatus(HttpStatus.NOT_FOUND);
            assertThat(a.get(other, "/api/v1/leases/" + a.leaseJonas + "/documents")).bodyJson()
                    .extractingPath("$.totalItems").isEqualTo(0);
            assertThat(body(a.get(other, "/api/v1/documents"))).doesNotContainPattern(code);
            assertThat(body(a.get(other, "/api/v1/search?q=Zugang"))).doesNotContainPattern(code);
        }
        assertThat(a.get(a.manager, "/api/v1/letters/pdf?ids=" + id)).hasStatusOk();
        assertThat(database.asOwner().fetchCount(LETTER, LETTER.TENANT_ID.eq(a.tenant))).isEqualTo(1);
    }

    @Test
    void theLinkOfAnOrderIsShownOnlyToUsersWhoOrderAndEndsWithTheContractor() {
        long first = contractor("Sanitär Krüger GmbH");
        long second = contractor("Rohr Frei GmbH");
        long ticket = id(a.post(a.manager, "/api/v1/tickets", """
                {"propertyId": %d, "title": "Rohrbruch", "priority": "NORMAL", "reportedAt": "2026-01-05"}
                """.formatted(a.propertyId)));
        order(ticket, first);
        String link = JsonPath.read(body(a.post(a.manager, "/api/v1/tickets/" + ticket + "/contractor-link", "{}")),
                "$.link");
        String staff = "/api/v1/tickets/" + ticket + "/contractor-order";
        String page = "/api/v1/public/orders/" + link.substring(link.lastIndexOf('/') + 1);

        assertThat(a.get(accountant, staff)).bodyJson().extractingPath("$.link").isEqualTo(link);
        assertThat(a.get(reader, staff)).hasStatusOk().bodyJson().extractingPath("$.link").isNull();
        assertThat(emailText(reader, "CONTRACTOR")).isEmpty();
        assertThat(mvc.get().uri(page).exchange()).hasStatusOk();

        order(ticket, second);
        assertThat(mvc.get().uri(page).exchange()).hasStatus(HttpStatus.NOT_FOUND);
    }

    private long contractor(String name) {
        return id(a.post(a.manager, "/api/v1/contacts", """
                {"kind": "COMPANY", "companyName": "%s", "email": "auftrag@example.com", "serviceProvider": true}
                """.formatted(name)));
    }

    private void order(long ticket, long contractor) {
        int version = JsonPath.read(body(a.get(a.manager, "/api/v1/tickets/" + ticket)), "$.version");
        assertThat(a.post(a.manager, "/api/v1/tickets/" + ticket + "/order",
                "{\"vendorContactId\": %d, \"version\": %d}".formatted(contractor, version))).hasStatusOk();
    }

    @Test
    void readersSeeOnlyTheEndOfAnIban() {
        id(a.post(a.manager, "/api/v1/contacts/" + a.jonas + "/bank-accounts", "{\"iban\": \"" + IBAN + "\"}"));

        assertThat(a.get(accountant, "/api/v1/contacts/" + a.jonas)).bodyJson()
                .extractingPath("$.bankAccounts[0].iban").isEqualTo(IBAN);
        assertThat(a.get(reader, "/api/v1/contacts/" + a.jonas)).bodyJson()
                .extractingPath("$.bankAccounts[0].iban").isEqualTo("…3000");
        assertThat(a.get(reader, "/api/v1/leases/" + a.leaseJonas + "/deposit/account")).bodyJson()
                .extractingPath("$.tenantIbans").asArray().containsExactly("…3000");
    }

    @Test
    void formerTenantsSeeOnlyWhatWasSharedBeforeTheyLeft() {
        long contact = id(a.post(a.manager, "/api/v1/contacts",
                "{\"kind\": \"PERSON\", \"firstName\": \"Fritz\", \"lastName\": \"Früher\"}"));
        a.lease(contact, a.flat3, a.start.minusYears(1), a.start.minusMonths(1));
        String former = a.portalLogin(contact);
        String current = a.portalLogin(a.jonas);
        long before = a.staffDocument("/api/v1/properties/" + a.propertyId + "/documents", "Alt.pdf");
        long after = a.staffDocument("/api/v1/properties/" + a.propertyId + "/documents", "Neu.pdf");
        a.share(before);
        a.share(after);
        database.asOwner().update(DOCUMENT).set(DOCUMENT.SHARED_AT, OffsetDateTime.now().minusMonths(6))
                .where(DOCUMENT.ID.eq(before)).execute();

        assertThat(names(current)).containsExactlyInAnyOrder("Alt.pdf", "Neu.pdf");
        assertThat(names(former)).containsExactly("Alt.pdf");
        assertThat(a.get(former, "/api/v1/portal/documents/" + before + "/content")).hasStatusOk();
        assertThat(a.get(former, "/api/v1/portal/documents/" + after + "/content")).hasStatus(HttpStatus.NOT_FOUND);
    }

    @Test
    void ownersSeeDocumentsOfTheirUnitFromTheirFirstDayOn() {
        long contact = id(a.post(a.manager, "/api/v1/contacts",
                "{\"kind\": \"PERSON\", \"firstName\": \"Nora\", \"lastName\": \"Neu\"}"));
        id(a.post(a.manager, "/api/v1/properties/" + a.propertyId + "/ownerships", """
                {"ownerContactId": %d, "unitId": %d, "shareNumerator": 1, "shareDenominator": 1, "validFrom": "%s"}
                """.formatted(contact, a.flat1, a.start)));
        String owner = a.portalLogin(contact);
        String unit = "/api/v1/properties/" + a.propertyId + "/documents?unitId=" + a.flat1;
        long previous = a.staffDocument(unit, "Vorgänger.pdf");
        long own = a.staffDocument(unit, "Eigenes.pdf");
        for (long document : List.of(previous, own)) {
            int version = JsonPath.read(body(a.get(a.manager, "/api/v1/documents/" + document)), "$.version");
            assertThat(a.put(a.manager, "/api/v1/documents/" + document + "/portal-visibility",
                    "{\"audience\": \"OWNERS\", \"version\": %d}".formatted(version))).hasStatusOk();
        }
        database.asOwner().update(DOCUMENT).set(DOCUMENT.SHARED_AT, OffsetDateTime.now().minusMonths(6))
                .where(DOCUMENT.ID.eq(previous)).execute();

        assertThat(names(owner)).containsExactly("Eigenes.pdf");
        assertThat(a.get(owner, "/api/v1/portal/documents/" + previous + "/content"))
                .hasStatus(HttpStatus.NOT_FOUND);
    }

    private List<String> names(String login) {
        return JsonPath.read(body(a.get(login, "/api/v1/portal/documents")), "$.items[*].fileName");
    }
}
