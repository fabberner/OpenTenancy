package org.opentenancy.paperless;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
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
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * Sending documents from OpenTenancy to Paperless-ngx (requirement 169, decisions 449–452) against a stand-in: what is
 * sent, what is skipped, duplicates, failures, the bulk export of administrators and who may do what.
 */
@IntegrationTest
// The test runs the job itself.
@TestPropertySource(properties = "app.paperless.export-cron=-")
class PaperlessExportIntegrationTest {

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private TestDatabase database;

    @Autowired
    private TestTokens tokens;

    @Autowired
    private PaperlessExportJob job;

    private FakePaperless paperless;
    private long tenant;
    private TestUser admin;
    private TestUser clerk;
    private String propertyName;
    private long property;
    private long contact;
    private long numberField;
    private long amountField;

    @BeforeEach
    void organization() {
        paperless = new FakePaperless();
        paperless.tag("opentenancy");
        paperless.correspondent("Hausmeisterservice Schmidt GmbH");
        numberField = paperless.customField("Rechnungsnummer", "string");
        amountField = paperless.customField("Betrag", "monetary");
        tenant = database.createOrganization("Export " + UUID.randomUUID());
        admin = database.createUser(tenant, "ADMIN");
        clerk = database.createUser(tenant, "CLERK");
        assertThat(put(admin, "/api/v1/paperless/connection", """
                {"baseUrl": "%s", "token": "%s", "inboxTag": "opentenancy", "filedTag": "opentenancy-übernommen",
                 "ignoredTag": "opentenancy-ignoriert", "invoiceNumberField": "Rechnungsnummer",
                 "amountField": "Betrag"}
                """.formatted(paperless.url(), FakePaperless.TOKEN))).hasStatusOk();
        propertyName = "Lindenhof " + UUID.randomUUID().toString().substring(0, 8);
        property = id(post(admin, "/api/v1/properties", """
                {"name": "%s", "address": {"street": "Lindenstraße", "houseNumber": "12", "zipCode": "10969",
                 "city": "Berlin"}}
                """.formatted(propertyName)));
        contact = id(post(admin, "/api/v1/contacts", """
                {"kind": "COMPANY", "companyName": "Hausmeisterservice Schmidt GmbH"}
                """));
    }

    @AfterEach
    void stop() {
        paperless.close();
    }

    @Test
    void sendsDocumentsWithTitleDateTagsAndTheFieldsOfBills() {
        long letter = upload(clerk, "/api/v1/properties/" + property + "/documents", "Aushang.pdf", "LETTER",
                "Aushang Treppenhausreinigung");
        long bill = billDocument("HS-2026-117", "357.00");

        String preview = body(post(clerk, "/api/v1/paperless/exports/preview",
                "{\"documentIds\": [" + letter + ", " + bill + "]}"));
        assertThat(JsonPath.<Integer>read(preview, "$.toSend")).isEqualTo(2);
        assertThat(JsonPath.<Integer>read(preview, "$.personalData")).isZero();

        String created = body(post(clerk, "/api/v1/paperless/exports", "{\"documentIds\": [" + letter + ", " + bill
                + "]}"));
        long export = ((Number) JsonPath.read(created, "$.id")).longValue();
        assertThat(JsonPath.<Integer>read(created, "$.open")).isEqualTo(2);
        job.run();

        assertThat(paperless.uploads).hasSize(2);
        FakePaperless.Upload sentLetter = paperless.uploads.getFirst();
        assertThat(sentLetter.field("title")).isEqualTo("Aushang Treppenhausreinigung");
        assertThat(sentLetter.field("created")).matches("\\d{4}-\\d{2}-\\d{2}");
        assertThat(sentLetter.fileName()).isEqualTo("Aushang.pdf");
        assertThat(sentLetter.tags()).contains(paperless.tagId("opentenancy-export"),
                paperless.tagId("opentenancy-übernommen"), paperless.tagId(propertyName));
        // The bill: its vendor is a correspondent of the same name; invoice number and amount as custom fields.
        FakePaperless.Upload sentBill = paperless.uploads.get(1);
        assertThat(sentBill.field("correspondent")).isNotNull();
        long billInPaperless = documentInPaperless(bill);
        assertThat(paperless.documents.get(billInPaperless).customFields())
                .containsEntry(numberField, "HS-2026-117").containsEntry(amountField, "EUR357.00");
        assertThat(documentInPaperless(letter)).isNotEqualTo(billInPaperless);

        String progress = body(get(clerk, "/api/v1/paperless/exports/" + export));
        assertThat(JsonPath.<Integer>read(progress, "$.sent")).isEqualTo(2);
        assertThat(JsonPath.<Object>read(progress, "$.finishedAt")).isNotNull();

        // Sent documents are not sent again.
        String again = body(post(clerk, "/api/v1/paperless/exports/preview", "{\"documentIds\": [" + letter + "]}"));
        assertThat(JsonPath.<Integer>read(again, "$.skipped.IN_PAPERLESS")).isEqualTo(1);
    }

    @Test
    void skipsPicturesAndDocumentsFromPaperlessAndWarnsAboutPersonalData() {
        long fromPaperless = upload(clerk, "/api/v1/properties/" + property + "/documents", "Bescheid.pdf", "OTHER",
                null);
        database.asOwner().execute("UPDATE document SET paperless_document_id = 4711 WHERE id = ?", fromPaperless);
        long proof = upload(clerk, "/api/v1/contacts/" + contact + "/documents", "Ausweis.pdf", "PROOF", null);
        long lease = upload(clerk, "/api/v1/properties/" + property + "/documents", "Vertrag.pdf", "CONTRACT", null);

        String preview = body(post(clerk, "/api/v1/paperless/exports/preview",
                "{\"documentIds\": [" + fromPaperless + ", " + proof + ", " + lease + "]}"));
        assertThat(JsonPath.<Integer>read(preview, "$.total")).isEqualTo(3);
        assertThat(JsonPath.<Integer>read(preview, "$.toSend")).isEqualTo(2);
        assertThat(JsonPath.<Integer>read(preview, "$.personalData")).isEqualTo(2);
        assertThat(JsonPath.<Integer>read(preview, "$.skipped.IN_PAPERLESS")).isEqualTo(1);

        // A warning, not a block (decision 452).
        post(clerk, "/api/v1/paperless/exports", "{\"documentIds\": [" + fromPaperless + ", " + proof + ", "
                + lease + "]}");
        job.run();
        assertThat(paperless.uploads).extracting(FakePaperless.Upload::fileName)
                .containsExactly("Ausweis.pdf", "Vertrag.pdf");
    }

    @Test
    void aDocumentPaperlessHasAlreadyIsTakenOver() {
        byte[] content = "%PDF-1.4\n% already in paperless\n%%EOF\n".getBytes(StandardCharsets.US_ASCII);
        long existing = paperless.document("Scan", "2026-11-01", null, null, List.of(), Map.of(), content).id();
        long document = upload(clerk, "/api/v1/properties/" + property + "/documents", "Scan.pdf", "LETTER", null,
                content);

        post(clerk, "/api/v1/paperless/exports", "{\"documentIds\": [" + document + "]}");
        job.run();

        assertThat(documentInPaperless(document)).isEqualTo(existing);
    }

    @Test
    void failuresAreRetriedAndCanBeTriedAgain() {
        long letter = upload(clerk, "/api/v1/properties/" + property + "/documents", "Brief.pdf", "LETTER", null);
        paperless.consumeAtOnce = false;
        long export = ((Number) JsonPath.read(body(post(clerk, "/api/v1/paperless/exports",
                "{\"documentIds\": [" + letter + "]}")), "$.id")).longValue();

        // Paperless gives up on the file three times.
        for (int attempt = 0; attempt < 3; attempt++) {
            Thread thread = new Thread(job::run);
            thread.start();
            awaitUpload(attempt + 1);
            String task = paperless.tasks.keySet().stream().reduce((_, b) -> b).orElseThrow();
            paperless.tasks.put(task, new Object[] {"FAILURE", null, "Unsupported file."});
            join(thread);
        }
        String failed = body(get(clerk, "/api/v1/paperless/exports/" + export));
        assertThat(JsonPath.<Integer>read(failed, "$.failed")).isEqualTo(1);
        assertThat(JsonPath.<List<String>>read(failed, "$.failures[*].problem")).containsExactly("NOT_CONSUMED");

        paperless.consumeAtOnce = true;
        assertThat(post(clerk, "/api/v1/paperless/exports/" + export + "/retry", null)).hasStatusOk();
        job.run();
        assertThat(JsonPath.<Integer>read(body(get(clerk, "/api/v1/paperless/exports/" + export)), "$.sent"))
                .isEqualTo(1);
    }

    @Test
    void administratorsSendAllDocumentsMatchingTheFilters() {
        upload(clerk, "/api/v1/properties/" + property + "/documents", "Plan.pdf", "PLAN", null);
        upload(clerk, "/api/v1/properties/" + property + "/documents", "Brief.pdf", "LETTER", null);
        String filter = "{\"propertyId\": " + property + ", \"category\": \"PLAN\"}";

        assertThat(post(clerk, "/api/v1/paperless/bulk-exports/preview", filter)).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(JsonPath.<Integer>read(body(post(admin, "/api/v1/paperless/bulk-exports/preview", filter)),
                "$.toSend")).isEqualTo(1);
        assertThat(JsonPath.<Boolean>read(body(post(admin, "/api/v1/paperless/bulk-exports", filter)), "$.bulk"))
                .isTrue();
        job.run();
        assertThat(paperless.uploads).extracting(FakePaperless.Upload::fileName).containsExactly("Plan.pdf");
        assertThat(JsonPath.<Integer>read(body(get(clerk, "/api/v1/paperless/exports/current")), "$.sent"))
                .isEqualTo(1);
    }

    @Test
    void onlyUsersWhoMayChangeDocumentsSendThem() {
        long letter = upload(clerk, "/api/v1/properties/" + property + "/documents", "Brief.pdf", "LETTER", null);
        String request = "{\"documentIds\": [" + letter + "]}";
        for (String role : List.of("READONLY", "ACCOUNTANT")) {
            TestUser user = database.createUser(tenant, role);
            assertThat(post(user, "/api/v1/paperless/exports", request)).as(role).hasStatus(HttpStatus.FORBIDDEN);
        }
        TestUser stranger = database.createUser(database.createOrganization("Other " + UUID.randomUUID()), "ADMIN");
        assertThat(post(stranger, "/api/v1/paperless/exports", request)).hasStatus(HttpStatus.CONFLICT);
    }

    @Test
    void theInboxLeavesOutDocumentsSentFromOpenTenancy() {
        long inbox = paperless.tagId("opentenancy");
        long exported = paperless.tag("opentenancy-export");
        paperless.document("Neu", "2026-12-01", null, null, List.of(inbox), Map.of(), FakePaperless.pdf("new"));
        paperless.document("Aus OpenTenancy", "2026-12-02", null, null, List.of(inbox, exported), Map.of(),
                FakePaperless.pdf("old"));

        String page = body(get(clerk, "/api/v1/paperless/documents"));
        assertThat(JsonPath.<List<String>>read(page, "$.items[*].title")).containsExactly("Neu");
    }

    /** A bill of the contact with a document attached, as the bill dialog stores it. */
    private long billDocument(String invoiceNumber, String amount) {
        List<Number> types = JsonPath.read(body(get(admin, "/api/v1/cost-types")),
                "$[?(@.code == 'BETRKV_14_CARETAKER')].id");
        long bill = id(post(admin, "/api/v1/bills", """
                {"propertyId": %d, "vendorContactId": %d, "costTypeId": %d, "invoiceNumber": "%s",
                 "invoiceDate": "2026-11-28", "grossAmount": %s, "apportionableAmount": %s}
                """.formatted(property, contact, types.getFirst().longValue(), invoiceNumber, amount, amount)));
        MvcTestResult attached = mvc.post().uri("/api/v1/bills/" + bill + "/document")
                .header(HttpHeaders.AUTHORIZATION, bearer(admin)).multipart()
                .file(new MockMultipartFile("file", "Rechnung.pdf", "application/pdf",
                        ("%PDF-1.4\n% bill " + invoiceNumber + "\n%%EOF\n").getBytes(StandardCharsets.US_ASCII)))
                .exchange();
        assertThat(attached).hasStatusOk();
        return ((Number) JsonPath.read(body(attached), "$.documentId")).longValue();
    }

    private long documentInPaperless(long documentId) {
        return ((Number) JsonPath.read(body(get(clerk, "/api/v1/documents/" + documentId)), "$.paperlessDocumentId"))
                .longValue();
    }

    private void awaitUpload(int count) {
        long until = System.currentTimeMillis() + 10_000;
        while (paperless.uploads.size() < count && System.currentTimeMillis() < until) {
            Thread.onSpinWait();
        }
        assertThat(paperless.uploads).hasSize(count);
    }

    private static void join(Thread thread) {
        try {
            thread.join(30_000);
        } catch (InterruptedException _) {
            Thread.currentThread().interrupt();
        }
    }

    private long upload(TestUser user, String uri, String name, String category, String description) {
        return upload(user, uri, name, category, description,
                ("%PDF-1.4\n% " + name + " " + UUID.randomUUID() + "\n%%EOF\n").getBytes(StandardCharsets.US_ASCII));
    }

    private long upload(TestUser user, String uri, String name, String category, String description,
            byte[] content) {
        var request = mvc.post().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer(user)).multipart()
                .file(new MockMultipartFile("file", name, MediaType.APPLICATION_OCTET_STREAM_VALUE, content))
                .param("category", category);
        if (description != null) {
            request = request.param("description", description);
        }
        return id(request.exchange());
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
