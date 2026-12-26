package org.opentenancy.portal;

import static org.opentenancy.jooq.Tables.CONFIRMATION_REQUEST;
import static org.opentenancy.jooq.Tables.DOCUMENT;
import static org.opentenancy.jooq.Tables.LEASE_CONTRACT;
import static org.opentenancy.jooq.Tables.OUTGOING_EMAIL;
import static org.opentenancy.portal.PortalFixture.body;
import static org.opentenancy.portal.PortalFixture.id;
import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;

import com.jayway.jsonpath.JsonPath;
import org.opentenancy.IntegrationTest;
import org.opentenancy.TestDatabase;
import org.opentenancy.TestJwtConfiguration.TestTokens;
import org.opentenancy.shared.time.BusinessDays;
import org.apache.pdfbox.Loader;
import org.jooq.JSONB;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * Confirmation by link (requirement 185, decisions 531–535): the proof page with the SHA-256 of the original, declines
 * with reason, consent to a rent increase by all tenants, the online SEPA mandate, withdraw and resend, a changed
 * document and the portal list.
 */
@IntegrationTest
class ConfirmationLinkIntegrationTest {

    private static final String IBAN = "DE89 3704 0044 0532 0130 00";
    private static final String SIGNATURE = "data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlE"
            + "QVR42mNkYPhfDwAChwGA60e6kgAAAABJRU5ErkJggg==";

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private TestDatabase database;

    @Autowired
    private TestTokens tokens;

    private PortalFixture a;

    @BeforeEach
    void setUp() {
        a = new PortalFixture(mvc, database, tokens);
    }

    private static byte[] pdf() throws IOException {
        try (PDDocument document = new PDDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            document.addPage(new PDPage());
            document.save(out);
            return out.toByteArray();
        }
    }

    private long leaseDocument(long lease, String fileName, byte[] content) {
        return document("/api/v1/leases/" + lease + "/documents", fileName, content, "PROTOCOL");
    }

    private long document(String uri, String fileName, byte[] content, String category) {
        return id(mvc.post().uri(uri)
                .header(HttpHeaders.AUTHORIZATION, a.bearer(a.manager.subject()))
                .multipart().file(new MockMultipartFile("file", fileName, "application/pdf", content))
                .param("category", category).exchange());
    }

    private static String token(MvcTestResult sent, int recipient) {
        String link = JsonPath.read(body(sent), "$.recipients[" + recipient + "].link");
        return link.substring(link.lastIndexOf('/') + 1);
    }

    private MvcTestResult open(String uri) {
        return mvc.get().uri(uri).header(HttpHeaders.USER_AGENT,
                "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/131.0 Mobile Safari/537.36").exchange();
    }

    private MvcTestResult publicPost(String uri, String json) {
        return mvc.post().uri(uri).contentType(MediaType.APPLICATION_JSON)
                .header(HttpHeaders.USER_AGENT,
                        "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/131.0 Mobile Safari/537.36")
                .with(request -> {
                    request.setRemoteAddr("198.51.100.77");
                    return request;
                })
                .content(json.getBytes(StandardCharsets.UTF_8)).exchange();
    }

    private byte[] content(long documentId) {
        return a.get(a.manager, "/api/v1/documents/" + documentId + "/content").getResponse().getContentAsByteArray();
    }

    private static String sha256(byte[] content) throws NoSuchAlgorithmException {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
    }

    @Test
    void aHandoverProtocolIsConfirmedWithAProofPage() throws Exception {
        byte[] original = pdf();
        long document = leaseDocument(a.leaseJonas, "Übergabeprotokoll Einzug.pdf", original);
        String portal = a.portalLogin(a.jonas);

        MvcTestResult sent = a.post(a.manager, "/api/v1/confirmations", """
                {"kind": "HANDOVER", "documentId": %d, "leaseId": %d, "recipientContactIds": [%d],
                 "message": "Danke für die Übergabe."}
                """.formatted(document, a.leaseJonas, a.jonas));
        assertThat(sent).hasStatus(HttpStatus.CREATED).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.title").isEqualTo("Übergabeprotokoll Einzug");
            json.assertThat().extractingPath("$.recipients[0].status").isEqualTo("SENT");
            json.assertThat().extractingPath("$.recipients[0].emailed").isEqualTo(true);
        });
        assertThat(database.asOwner().fetchCount(OUTGOING_EMAIL, OUTGOING_EMAIL.TENANT_ID.eq(a.tenant),
                OUTGOING_EMAIL.SOURCE.eq("CONFIRMATION"))).isEqualTo(1);
        String token = token(sent, 0);
        String page = "/api/v1/public/confirmations/" + token;

        // The portal lists it with the page of the link.
        assertThat(a.get(portal, "/api/v1/portal/confirmations")).hasStatusOk().bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$[0].kind").isEqualTo("HANDOVER");
            json.assertThat().extractingPath("$[0].path").isEqualTo("/confirm/" + token);
        });
        // Another portal user does not see it.
        assertThat(a.get(a.portalLogin(a.mia), "/api/v1/portal/confirmations")).hasStatusOk().bodyJson()
                .isEqualTo("[]");

        assertThat(open(page)).hasStatusOk().bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.kind").isEqualTo("HANDOVER");
            json.assertThat().extractingPath("$.recipientName").isEqualTo("Schulz, Jonas");
            json.assertThat().extractingPath("$.message").isEqualTo("Danke für die Übergabe.");
            json.assertThat().extractingPath("$.actionsAllowed").isEqualTo(true);
            json.assertThat().extractingPath("$.status").isEqualTo("OPENED");
            json.assertThat().extractingPath("$.statement").asString().contains("Übergabeprotokoll Einzug");
        });
        assertThat(open(page + "/document")).hasStatusOk().hasContentType(MediaType.APPLICATION_PDF);
        assertThat(open("/api/v1/public/confirmations/" + "x".repeat(43))).hasStatus(HttpStatus.NOT_FOUND);

        assertThat(publicPost(page + "/confirm", "{\"typedName\": \"Jonas Schulz\", \"accepted\": false}"))
                .hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(publicPost(page + "/confirm", """
                {"typedName": "Jonas Schulz", "accepted": true, "signature": "%s"}
                """.formatted(SIGNATURE))).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(publicPost(page + "/confirm", "{\"typedName\": \"Jonas Schulz\", \"accepted\": true}"))
                .hasStatus(HttpStatus.CONFLICT).bodyJson().extractingPath("$.code").isEqualTo("CONFIRMATION_CLOSED");

        String list = body(a.get(a.manager, "/api/v1/confirmations?leaseId=" + a.leaseJonas));
        assertThat((String) JsonPath.read(list, "$[0].recipients[0].status")).isEqualTo("CONFIRMED");
        assertThat((String) JsonPath.read(list, "$[0].recipients[0].typedName")).isEqualTo("Jonas Schulz");
        long result = ((Number) JsonPath.read(list, "$[0].recipients[0].resultDocumentId")).longValue();
        assertThat(a.get(portal, "/api/v1/portal/confirmations")).bodyJson().isEqualTo("[]");

        // The confirmed PDF: the unchanged original plus the proof page with hash, name, shortened address, device.
        try (PDDocument confirmed = Loader.loadPDF(content(result))) {
            assertThat(confirmed.getNumberOfPages()).isEqualTo(2);
            String proof = new PDFTextStripper().getText(confirmed);
            assertThat(proof).contains(sha256(original)).contains("Jonas Schulz").contains("198.51.100.0/24")
                    .contains("Chrome / Android").contains("Übergabeprotokoll Einzug").doesNotContain("198.51.100.77");
        }
        assertThat(a.get(a.manager, "/api/v1/documents/" + result)).bodyJson()
                .extractingPath("$.category").isEqualTo("CONFIRMATION");
    }

    @Test
    void declinesWithdrawsResendsAndAChangedDocument() throws Exception {
        long document = leaseDocument(a.leaseJonas, "Hausordnung.pdf", pdf());
        MvcTestResult sent = a.post(a.manager, "/api/v1/confirmations", """
                {"kind": "DOCUMENT", "documentId": %d, "leaseId": %d, "recipientContactIds": [%d]}
                """.formatted(document, a.leaseJonas, a.jonas));
        String page = "/api/v1/public/confirmations/" + token(sent, 0);
        assertThat(publicPost(page + "/decline", "{\"reason\": \" \"}")).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(publicPost(page + "/decline", "{\"reason\": \"Seite 2 fehlt.\"}"))
                .hasStatus(HttpStatus.NO_CONTENT);
        String list = body(a.get(a.manager, "/api/v1/confirmations?leaseId=" + a.leaseJonas));
        assertThat((String) JsonPath.read(list, "$[0].recipients[0].status")).isEqualTo("DECLINED");
        assertThat((String) JsonPath.read(list, "$[0].recipients[0].declineReason")).isEqualTo("Seite 2 fehlt.");

        // Resend: a new link, the old one only shows the answer of the past.
        long recipient = ((Number) JsonPath.read(list, "$[0].recipients[0].id")).longValue();
        assertThat(a.post(a.manager, "/api/v1/confirmation-recipients/" + recipient + "/resend", "{}"))
                .hasStatus(HttpStatus.NO_CONTENT);
        assertThat(open(page)).hasStatus(HttpStatus.NOT_FOUND);
        list = body(a.get(a.manager, "/api/v1/confirmations?leaseId=" + a.leaseJonas));
        assertThat((String) JsonPath.read(list, "$[0].recipients[0].status")).isEqualTo("SENT");
        String link = JsonPath.read(list, "$[0].recipients[0].link");
        String renewed = "/api/v1/public/confirmations/" + link.substring(link.lastIndexOf('/') + 1);

        // A changed document invalidates the open link.
        database.asOwner().update(CONFIRMATION_REQUEST).set(CONFIRMATION_REQUEST.DOCUMENT_HASH, "0".repeat(64))
                .where(CONFIRMATION_REQUEST.DOCUMENT_ID.eq(document)).execute();
        assertThat(open(renewed)).hasStatusOk().bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.actionsAllowed").isEqualTo(false);
            json.assertThat().extractingPath("$.closed").isEqualTo("CHANGED");
        });
        assertThat(publicPost(renewed + "/confirm", "{\"typedName\": \"Jonas Schulz\", \"accepted\": true}"))
                .hasStatus(HttpStatus.CONFLICT);

        // Withdrawn: no more answers.
        long request = ((Number) JsonPath.read(list, "$[0].id")).longValue();
        assertThat(a.post(a.manager, "/api/v1/confirmations/" + request + "/withdraw", "{}"))
                .hasStatus(HttpStatus.NO_CONTENT);
        assertThat(open(renewed)).bodyJson().extractingPath("$.closed").isEqualTo("WITHDRAWN");

        // Documents of other records and recipients outside the lease are refused.
        long other = a.staffDocument("/api/v1/leases/" + a.leaseMia + "/documents", "Fremd.pdf");
        assertThat(a.post(a.manager, "/api/v1/confirmations", """
                {"kind": "DOCUMENT", "documentId": %d, "leaseId": %d, "recipientContactIds": [%d]}
                """.formatted(other, a.leaseJonas, a.jonas))).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(a.post(a.manager, "/api/v1/confirmations", """
                {"kind": "DOCUMENT", "documentId": %d, "leaseId": %d, "recipientContactIds": [%d]}
                """.formatted(document, a.leaseJonas, a.mia))).hasStatus(HttpStatus.BAD_REQUEST);
    }

    @Test
    void theRentIncreaseTakesEffectWhenAllTenantsConsented() throws Exception {
        long lena = id(a.post(a.manager, "/api/v1/contacts", """
                {"kind": "PERSON", "salutation": "MS", "firstName": "Lena", "lastName": "Becker",
                 "email": "lena@example.com"}
                """));
        long tom = id(a.post(a.manager, "/api/v1/contacts", """
                {"kind": "PERSON", "salutation": "MR", "firstName": "Tom", "lastName": "Becker"}
                """));
        long lease = id(a.post(a.manager, "/api/v1/leases", """
                {"propertyId": %d, "unitIds": [%d], "usage": "RESIDENTIAL", "startDate": "%s",
                 "noticePeriodMonths": 3, "rentType": "STANDARD",
                 "parties": [{"contactId": %d, "role": "TENANT"}, {"contactId": %d, "role": "TENANT"}],
                 "rentComponents": [{"type": "BASE_RENT", "amount": 700.00}],
                 "numberOfPersons": 2, "activate": true}
                """.formatted(a.propertyId, a.flat3, BusinessDays.today().minusYears(3).withDayOfMonth(1), lena, tom)));
        long increase = id(a.post(a.manager, "/api/v1/leases/" + lease + "/rent-increases", """
                {"kind": "COMPARATIVE_RENT", "newBaseRent": 750.00, "justification": "Mietspiegel 2026"}
                """));
        assertThat(a.post(a.manager, "/api/v1/leases/" + lease + "/rent-increases/" + increase + "/declare",
                "{\"receivedDate\": \"%s\", \"version\": 0}".formatted(BusinessDays.today()))).hasStatusOk();
        long letter = leaseDocument(lease, "Mieterhöhungsverlangen.pdf", pdf());

        MvcTestResult sent = a.post(a.manager, "/api/v1/confirmations", """
                {"kind": "RENT_INCREASE", "documentId": %d, "leaseId": %d, "subjectId": %d,
                 "recipientContactIds": [%d, %d]}
                """.formatted(letter, lease, increase, lena, tom));
        assertThat(sent).hasStatus(HttpStatus.CREATED).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.recipients[0].emailed").isEqualTo(true);
            // Tom has no email: staff copy his link.
            json.assertThat().extractingPath("$.recipients[1].emailed").isEqualTo(false);
            json.assertThat().extractingPath("$.recipients[1].link").isNotNull();
        });
        String lenaPage = "/api/v1/public/confirmations/" + token(sent, 0);
        String tomPage = "/api/v1/public/confirmations/" + token(sent, 1);
        assertThat(open(lenaPage)).bodyJson().extractingPath("$.statement").asString().contains("750,00");

        String confirm = "{\"typedName\": \"%s\", \"accepted\": true}";
        assertThat(publicPost(lenaPage + "/confirm", confirm.formatted("Lena Becker")))
                .hasStatus(HttpStatus.NO_CONTENT);
        assertThat(a.get(a.manager, "/api/v1/leases/" + lease + "/rent-increases")).bodyJson()
                .extractingPath("$[0].status").isEqualTo("DECLARED");
        assertThat(publicPost(tomPage + "/confirm", confirm.formatted("Tom Becker")))
                .hasStatus(HttpStatus.NO_CONTENT);
        assertThat(a.get(a.manager, "/api/v1/leases/" + lease + "/rent-increases")).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$[0].status").isEqualTo("EFFECTIVE");
            json.assertThat().extractingPath("$[0].consentDate").isEqualTo(BusinessDays.today().toString());
        });
    }

    @Test
    void aLeaseContractIsNotSentForConfirmation() throws Exception {
        String leaseDocuments = "/api/v1/leases/" + a.leaseJonas + "/documents";
        long uploaded = document(leaseDocuments, "Mietvertrag.pdf", pdf(), "CONTRACT");
        assertLeaseContract(send("DOCUMENT", uploaded));
        assertLeaseContract(send("HOUSE_RULES", uploaded));

        // The contracts of the lease contract wizard count in any category.
        long generated = document(leaseDocuments, "Mietvertrag-generiert.pdf", pdf(), "OTHER");
        long signed = document(leaseDocuments, "Mietvertrag-unterschrieben.pdf", pdf(), "OTHER");
        database.asOwner().insertInto(LEASE_CONTRACT)
                .set(LEASE_CONTRACT.TENANT_ID, a.tenant)
                .set(LEASE_CONTRACT.LEASE_ID, a.leaseJonas)
                .set(LEASE_CONTRACT.DOCUMENT_ID, generated)
                .set(LEASE_CONTRACT.SIGNED_DOCUMENT_ID, signed)
                .set(LEASE_CONTRACT.JURISDICTION, "DE")
                .set(LEASE_CONTRACT.LANGUAGE, "de")
                .set(LEASE_CONTRACT.CLAUSES, JSONB.valueOf("[]"))
                .set(LEASE_CONTRACT.CONDITION, JSONB.valueOf("{}"))
                .set(LEASE_CONTRACT.ATTACHMENTS, JSONB.valueOf("[]"))
                .execute();
        assertLeaseContract(send("DOCUMENT", generated));
        assertLeaseContract(send("DOCUMENT", signed));

        // A contract of a contact (a contractor's agreement) and a handover protocol stay allowed.
        long agreement = document("/api/v1/contacts/" + a.jonas + "/documents", "Vereinbarung.pdf", pdf(),
                "CONTRACT");
        assertThat(a.post(a.manager, "/api/v1/confirmations", """
                {"kind": "DOCUMENT", "documentId": %d, "contactId": %d, "recipientContactIds": [%d]}
                """.formatted(agreement, a.jonas, a.jonas))).hasStatus(HttpStatus.CREATED);
        long protocol = leaseDocument(a.leaseJonas, "Uebergabe.pdf", pdf());
        assertThat(send("HANDOVER", protocol)).hasStatus(HttpStatus.CREATED);

        // A request sent before the change is not sent again.
        database.asOwner().update(DOCUMENT).set(DOCUMENT.CATEGORY, "CONTRACT").where(DOCUMENT.ID.eq(protocol))
                .execute();
        String list = body(a.get(a.manager, "/api/v1/confirmations?leaseId=" + a.leaseJonas));
        long recipient = JsonPath.<List<Number>>read(list, "$[?(@.documentId == %d)].recipients[0].id"
                .formatted(protocol)).getFirst().longValue();
        assertLeaseContract(a.post(a.manager, "/api/v1/confirmation-recipients/" + recipient + "/resend", "{}"));
    }

    private MvcTestResult send(String kind, long documentId) {
        return a.post(a.manager, "/api/v1/confirmations", """
                {"kind": "%s", "documentId": %d, "leaseId": %d, "recipientContactIds": [%d]}
                """.formatted(kind, documentId, a.leaseJonas, a.jonas));
    }

    private static void assertLeaseContract(MvcTestResult result) {
        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.errors[0].field").isEqualTo("documentId");
            json.assertThat().extractingPath("$.errors[0].code").isEqualTo("LeaseContract");
        });
    }

    @Test
    void aSepaMandateIsGivenOnline() {
        long mandate = id(a.post(a.manager, "/api/v1/sepa-mandates", """
                {"leaseId": %d, "debtorName": "Jonas Schulz", "iban": "%s"}
                """.formatted(a.leaseJonas, IBAN)));
        assertThat(a.post(a.manager, "/api/v1/confirmations", """
                {"kind": "SEPA_MANDATE", "leaseId": %d, "subjectId": %d, "recipientContactIds": [%d, %d]}
                """.formatted(a.leaseJonas, mandate, a.jonas, a.mia))).hasStatus(HttpStatus.BAD_REQUEST);
        // One recipient only: the account holder.
        MvcTestResult sent = a.post(a.manager, "/api/v1/confirmations", """
                {"kind": "SEPA_MANDATE", "leaseId": %d, "subjectId": %d, "recipientContactIds": [%d]}
                """.formatted(a.leaseJonas, mandate, a.jonas));
        assertThat(sent).hasStatus(HttpStatus.CREATED);
        // The form is a CONTRACT document of the lease, yet a SEPA mandate is sent again (decision 628).
        long sepaRecipient = ((Number) JsonPath.read(body(sent), "$.recipients[0].id")).longValue();
        assertThat(a.post(a.manager, "/api/v1/confirmation-recipients/" + sepaRecipient + "/resend", "{}"))
                .hasStatus(HttpStatus.NO_CONTENT);
        sent = a.get(a.manager, "/api/v1/confirmations?leaseId=" + a.leaseJonas);
        String page = "/api/v1/public/confirmations/" + JsonPath.<String>read(body(sent), "$[0].recipients[0].link")
                .replaceAll(".*/", "");
        assertThat(open(page)).hasStatusOk().bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.kind").isEqualTo("SEPA_MANDATE");
            json.assertThat().extractingPath("$.mandate.debtorName").isEqualTo("Jonas Schulz");
            json.assertThat().extractingPath("$.mandate.reference").asString().endsWith("-01");
        });
        assertThat(open(page + "/document")).hasStatusOk().hasContentType(MediaType.APPLICATION_PDF);
        assertThat(publicPost(page + "/confirm", """
                {"typedName": "Jonas Schulz", "accepted": true, "accountHolder": "Jonas Schulz", "iban": "DE00 1234"}
                """)).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(publicPost(page + "/confirm", """
                {"typedName": "Jonas Schulz", "accepted": true, "accountHolder": "Jonas und Pia Schulz",
                 "iban": "DE02 1203 0000 0000 2020 51"}
                """)).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(a.get(a.manager, "/api/v1/leases/" + a.leaseJonas + "/sepa-mandates")).bodyJson()
                .satisfies(json -> {
                    json.assertThat().extractingPath("$[0].status").isEqualTo("ACTIVE");
                    json.assertThat().extractingPath("$[0].signedOn").isEqualTo(BusinessDays.today().toString());
                    json.assertThat().extractingPath("$[0].debtorName").isEqualTo("Jonas und Pia Schulz");
                    json.assertThat().extractingPath("$[0].iban").isEqualTo("DE02120300000000202051");
                    json.assertThat().extractingPath("$[0].documentId").isNotNull();
                });
        // An active mandate is not sent again.
        assertThat(a.post(a.manager, "/api/v1/confirmations", """
                {"kind": "SEPA_MANDATE", "leaseId": %d, "subjectId": %d, "recipientContactIds": [%d]}
                """.formatted(a.leaseJonas, mandate, a.jonas))).hasStatus(HttpStatus.BAD_REQUEST);
    }
}
