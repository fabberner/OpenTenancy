package org.opentenancy.paperless;

import static org.opentenancy.jooq.Tables.NOTIFICATION;
import static org.opentenancy.jooq.Tables.OPERATING_PROBLEM;
import static org.opentenancy.jooq.Tables.PAPERLESS_CONNECTION;
import static org.opentenancy.jooq.Tables.PAPERLESS_INBOX_STATE;
import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import org.opentenancy.IntegrationTest;
import org.opentenancy.TestDatabase;
import org.opentenancy.TestDatabase.TestUser;
import org.opentenancy.TestJwtConfiguration.TestTokens;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** The document inbox from Paperless-ngx against a stand-in (requirement 164). */
@IntegrationTest
class PaperlessInboxIntegrationTest {

    private static final String URI = "/api/v1/paperless/documents";

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private TestDatabase database;

    @Autowired
    private TestTokens tokens;

    @Autowired
    private PaperlessInboxJob job;

    private FakePaperless paperless;
    private long tenant;
    private TestUser admin;
    private TestUser clerk;
    private TestUser accountant;
    private TestUser reader;
    private long inboxTag;
    private long schmidt;
    private long invoiceType;
    private long property;
    private long contact;

    @BeforeEach
    void organization() {
        paperless = new FakePaperless();
        inboxTag = paperless.tag("opentenancy");
        schmidt = paperless.correspondent("Hausmeister Schmidt");
        invoiceType = paperless.documentType("Rechnung");
        String name = "Lindenhof " + UUID.randomUUID().toString().substring(0, 8);
        long propertyTag = paperless.tag(name);
        tenant = database.createOrganization("Inbox " + UUID.randomUUID());
        admin = database.createUser(tenant, "ADMIN");
        clerk = database.createUser(tenant, "CLERK");
        accountant = database.createUser(tenant, "ACCOUNTANT");
        reader = database.createUser(tenant, "READONLY");
        assertThat(put(admin, "/api/v1/paperless/connection", """
                {"baseUrl": "%s", "token": "%s", "inboxTag": "opentenancy", "filedTag": "opentenancy-übernommen",
                 "ignoredTag": "opentenancy-ignoriert", "invoiceNumberField": "Rechnungsnummer",
                 "amountField": "Betrag"}
                """.formatted(paperless.url(), FakePaperless.TOKEN))).hasStatusOk();
        property = id(post(admin, "/api/v1/properties", """
                {"name": "%s", "address": {"street": "Lindenstraße", "houseNumber": "12", "zipCode": "10969",
                 "city": "Berlin"}}
                """.formatted(name)));
        contact = id(post(admin, "/api/v1/contacts", """
                {"kind": "COMPANY", "companyName": "Hausmeisterservice Schmidt GmbH"}
                """));
        paperless.document("Rechnung November", "2026-11-28", schmidt, invoiceType, List.of(inboxTag, propertyTag),
                Map.of(), FakePaperless.pdf("invoice november"));
        paperless.document("Brief", "2026-11-29", null, null, List.of(inboxTag), Map.of(),
                FakePaperless.pdf("letter"));
        paperless.document("Privat", "2026-11-30", null, null, List.of(), Map.of(), FakePaperless.pdf("private"));
    }

    @AfterEach
    void stop() {
        paperless.close();
    }

    @Test
    void aLetterIsFiledWithATicketMadeFromIt() {
        // Requirement 170: the ticket dialog saves the ticket, then the document is filed with it.
        long letter = paperless.documents.values().stream().filter(d -> d.title().equals("Brief")).findFirst()
                .orElseThrow().id();
        long ticket = id(post(clerk, "/api/v1/tickets", """
                {"propertyId": %d, "title": "Brief", "priority": "NORMAL", "reportedAt": "2026-12-05"}
                """.formatted(property)));

        String filed = body(post(clerk, "/api/v1/paperless/documents/" + letter + "/filing", """
                {"ticketId": %d, "category": "LETTER"}
                """.formatted(ticket)));
        long documentId = ((Number) JsonPath.read(filed, "$.documentId")).longValue();

        assertThat(JsonPath.<List<Integer>>read(body(get(clerk, "/api/v1/tickets/" + ticket + "/documents")),
                "$.items[*].id")).containsExactly((int) documentId);
        assertThat(paperless.documents.get(letter).tags()).doesNotContain(inboxTag);
    }

    @Test
    void documentsOutsideTheInboxAreNotReachable() {
        long secret = paperless.documents.values().stream().filter(d -> d.title().equals("Privat")).findFirst()
                .orElseThrow().id();

        assertCode(get(clerk, URI + "/" + secret + "/file"), "PAPERLESS_NOT_FOUND");
        assertCode(get(clerk, URI + "/" + secret + "/thumbnail"), "PAPERLESS_NOT_FOUND");
        assertCode(post(clerk, URI + "/" + secret + "/filing", """
                {"propertyId": %d, "category": "LETTER"}
                """.formatted(property)), "PAPERLESS_NOT_FOUND");
    }

    @Test
    void aClerkFilesADocumentWithTheSuggestedPropertyAndTheTagsAreSwitched() {
        String page = body(get(clerk, URI));
        assertThat(JsonPath.<Integer>read(page, "$.totalItems")).isEqualTo(2);
        assertThat(JsonPath.<String>read(page, "$.items[1].title")).isEqualTo("Rechnung November");
        assertThat(JsonPath.<String>read(page, "$.items[1].correspondent")).isEqualTo("Hausmeister Schmidt");
        assertThat(JsonPath.<String>read(page, "$.items[1].documentType")).isEqualTo("Rechnung");
        assertThat(JsonPath.<String>read(page, "$.items[1].created")).isEqualTo("2026-11-28");
        assertThat(((Number) JsonPath.read(page, "$.items[1].suggestion.propertyId")).longValue()).isEqualTo(property);
        long invoice = ((Number) JsonPath.read(page, "$.items[1].id")).longValue();
        assertThat(body(get(clerk, URI + "/count"))).contains("\"count\":2");
        assertThat(get(clerk, URI + "/" + invoice + "/file")).hasStatusOk().hasContentType("application/pdf");

        String filed = body(post(clerk, URI + "/" + invoice + "/filing", """
                {"propertyId": %d, "category": "BILL"}
                """.formatted(property)));
        assertThat(JsonPath.<Boolean>read(filed, "$.tagsUpdated")).isTrue();
        long documentId = ((Number) JsonPath.read(filed, "$.documentId")).longValue();
        String document = body(get(clerk, "/api/v1/documents/" + documentId));
        assertThat(((Number) JsonPath.read(document, "$.paperlessDocumentId")).longValue()).isEqualTo(invoice);
        assertThat(JsonPath.<String>read(document, "$.description")).isEqualTo("Rechnung November");
        assertThat(JsonPath.<String>read(document, "$.category")).isEqualTo("BILL");
        assertThat(paperless.documents.get(invoice).tags()).doesNotContain(inboxTag)
                .contains(paperless.tagId("opentenancy-übernommen"));
        assertThat(JsonPath.<Integer>read(body(get(clerk, URI)), "$.totalItems")).isEqualTo(1);

        // Tagged again by hand: the inbox says so, and filing again needs a confirmation.
        paperless.documents.get(invoice).tags().add(inboxTag);
        String again = body(get(clerk, URI));
        assertThat(JsonPath.<String>read(again, "$.items[1].filing.outcome")).isEqualTo("FILED");
        assertCode(post(clerk, URI + "/" + invoice + "/filing", """
                {"propertyId": %d, "category": "BILL"}
                """.formatted(property)), "PAPERLESS_ALREADY_FILED");

        // The same file once more (another Paperless document) is noticed as well.
        long copy = paperless.document("Rechnung Kopie", "2026-11-28", null, null, List.of(inboxTag), Map.of(),
                FakePaperless.pdf("invoice november")).id();
        assertCode(post(clerk, URI + "/" + copy + "/filing", """
                {"propertyId": %d, "category": "BILL"}
                """.formatted(property)), "PAPERLESS_SAME_CONTENT");
        assertThat(post(clerk, URI + "/" + copy + "/filing", """
                {"propertyId": %d, "category": "BILL", "confirmed": true}
                """.formatted(property))).hasStatusOk();
    }

    @Test
    void correspondentAndDocumentTypeAreLearnedFromAFiling() {
        long first = paperless.document("Rechnung Oktober", "2026-10-28", schmidt, invoiceType, List.of(inboxTag),
                Map.of(), FakePaperless.pdf("invoice october")).id();
        assertThat(post(clerk, URI + "/" + first + "/filing", """
                {"contactId": %d, "category": "BILL", "description": "Hausmeister Oktober"}
                """.formatted(contact))).hasStatusOk();

        String page = body(get(clerk, URI));
        // The November invoice of the same correspondent and type now suggests contact and category.
        List<Number> contacts = JsonPath.read(page,
                "$.items[?(@.title == 'Rechnung November')].suggestion.contactId");
        assertThat(contacts.getFirst().longValue()).isEqualTo(contact);
        assertThat(JsonPath.<List<String>>read(page,
                "$.items[?(@.title == 'Rechnung November')].suggestion.category")).containsExactly("BILL");
        assertThat(JsonPath.<List<String>>read(page,
                "$.items[?(@.title == 'Rechnung November')].suggestion.contactName"))
                .containsExactly("Hausmeisterservice Schmidt GmbH");
    }

    @Test
    void ignoringTakesTheDocumentOutOfTheInbox() {
        long letter = paperless.documents.values().stream().filter(d -> d.title().equals("Brief")).findFirst()
                .orElseThrow().id();
        assertThat(JsonPath.<Boolean>read(body(post(clerk, URI + "/" + letter + "/ignore", null)), "$.tagsUpdated"))
                .isTrue();
        assertThat(paperless.documents.get(letter).tags()).containsExactly(paperless.tagId("opentenancy-ignoriert"));
        assertThat(JsonPath.<Integer>read(body(get(clerk, URI)), "$.totalItems")).isEqualTo(1);
    }

    @Test
    void whoMaySeeAndFile() {
        long letter = paperless.documents.values().stream().filter(d -> d.title().equals("Brief")).findFirst()
                .orElseThrow().id();
        assertThat(get(accountant, URI)).hasStatusOk();
        assertThat(post(accountant, URI + "/" + letter + "/filing", """
                {"propertyId": %d, "category": "LETTER"}
                """.formatted(property))).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(get(reader, URI)).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(post(clerk, URI + "/" + letter + "/filing", """
                {"propertyId": %d, "contactId": %d, "category": "LETTER"}
                """.formatted(property, contact))).hasStatus(HttpStatus.BAD_REQUEST);

        TestUser other = database.createUser(database.createOrganization("Ohne " + UUID.randomUUID()), "ADMIN");
        assertCode(get(other, URI), "PAPERLESS_NOT_CONNECTED");
        assertThat(body(get(other, URI + "/count"))).contains("\"count\":0");
    }

    @Test
    void theJobNotifiesOncePerNewDocuments() {
        job.run();
        assertThat(notifications()).isZero();

        paperless.document("Neu", "2026-12-01", null, null, List.of(inboxTag), Map.of(), FakePaperless.pdf("new"));
        job.run();
        // Admin and clerk (and the accountant) may see the inbox; the reader may not.
        assertThat(notifications()).isEqualTo(3);
        job.run();
        assertThat(notifications()).isEqualTo(3);
        assertThat(JsonPath.<String>read(body(get(clerk, "/api/v1/paperless/status")), "$.lastFetchAt")).isNotNull();
    }

    @Test
    void anHourWithoutPaperlessIsShownToAdministratorsUntilItAnswers() {
        job.run();
        paperless.close();
        job.run();
        assertThat(problems()).isZero();

        database.asOwner().update(PAPERLESS_INBOX_STATE)
                .set(PAPERLESS_INBOX_STATE.LAST_FETCH_AT, OffsetDateTime.now().minusHours(2))
                .where(PAPERLESS_INBOX_STATE.TENANT_ID.eq(tenant)).execute();
        job.run();
        assertThat(problems()).isEqualTo(1);

        database.asOwner().deleteFrom(PAPERLESS_CONNECTION).where(PAPERLESS_CONNECTION.TENANT_ID.eq(tenant))
                .execute();
        job.run();
        assertThat(problems()).isZero();
    }

    private int problems() {
        return database.asOwner().fetchCount(OPERATING_PROBLEM, OPERATING_PROBLEM.TENANT_ID.eq(tenant),
                OPERATING_PROBLEM.CODE.eq("PAPERLESS"));
    }

    private int notifications() {
        return database.asOwner().fetchCount(NOTIFICATION, NOTIFICATION.TENANT_ID.eq(tenant),
                NOTIFICATION.KIND.eq("DOCUMENT_INBOX_NEW"));
    }

    private void assertCode(MvcTestResult result, String code) {
        assertThat(result).hasStatus(HttpStatus.CONFLICT);
        assertThat(JsonPath.<String>read(body(result), "$.code")).isEqualTo(code);
    }

    private long id(MvcTestResult result) {
        assertThat(result).hasStatus(HttpStatus.CREATED);
        return ((Number) JsonPath.read(body(result), "$.id")).longValue();
    }

    private MvcTestResult get(TestUser user, String uri) {
        return mvc.get().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer(user)).exchange();
    }

    private MvcTestResult put(TestUser user, String uri, String json) {
        return mvc.put().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer(user))
                .contentType(MediaType.APPLICATION_JSON).content(json).exchange();
    }

    private MvcTestResult post(TestUser user, String uri, String json) {
        var request = mvc.post().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer(user));
        if (json != null) {
            request = request.contentType(MediaType.APPLICATION_JSON).content(json);
        }
        return request.exchange();
    }

    private String bearer(TestUser user) {
        return "Bearer " + tokens.forSubject(user.subject());
    }

    private static String body(MvcTestResult result) {
        try {
            return result.getResponse().getContentAsString(StandardCharsets.UTF_8);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
