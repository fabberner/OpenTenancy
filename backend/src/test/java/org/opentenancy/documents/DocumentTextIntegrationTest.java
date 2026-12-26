package org.opentenancy.documents;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import org.opentenancy.IntegrationTest;
import org.opentenancy.TestDatabase;
import org.opentenancy.TestDatabase.TestUser;
import org.opentenancy.TestJwtConfiguration.TestTokens;
import org.opentenancy.shared.pdf.PdfRenderer;
import org.opentenancy.shared.tenant.TenantContext;
import javax.imageio.ImageIO;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.jooq.DSLContext;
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
 * The text of documents and the full-text search (requirement 167, decisions 440–445). This test installation has no
 * text recognition (requirement 168), so scans keep what their text layer has.
 */
@IntegrationTest
class DocumentTextIntegrationTest {

    private static final String INVOICE = """
            <html><body style="font-family: 'Liberation Sans'"><h1>Hausmeisterservice Schmidt GmbH</h1>
            <p>Rechnung HS-2026-117</p>
            <p>Wasserschaden im Keller der Wohnanlage festgestellt und Trocknung veranlasst.</p>
            <p>Gesamtbetrag 357,00 EUR</p></body></html>""";

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private TestDatabase database;

    @Autowired
    private TestTokens tokens;

    @Autowired
    private PdfRenderer pdfs;

    @Autowired
    private DocumentTextJob job;
    @Autowired
    private DocumentTextRepository texts;

    private DSLContext owner;
    private long tenant;
    private TestUser manager;
    private TestUser reader;
    private TestUser admin;
    private long property;
    private long contact;

    @BeforeEach
    void data() {
        owner = database.asOwner();
        tenant = database.createOrganization("Text " + UUID.randomUUID());
        manager = database.createUser(tenant, "MANAGER");
        reader = database.createUser(tenant, "READONLY");
        admin = database.createUser(tenant, "ADMIN");
        property = owner.fetchSingle("INSERT INTO property (tenant_id, name, street, house_number, zip_code, city) "
                + "VALUES (?, 'Wohnanlage Lindenhof', 'Lindenstraße', '12', '10969', 'Berlin') RETURNING id", tenant)
                .into(Long.class);
        contact = owner.fetchSingle("INSERT INTO contact (tenant_id, kind, first_name, last_name) "
                + "VALUES (?, 'PERSON', 'Jonas', 'Schulz') RETURNING id", tenant).into(Long.class);
    }

    @Test
    void readsTheTextLayerAndFindsTheDocumentByItsText() {
        long invoice = upload("/api/v1/properties/" + property + "/documents", "Scan_0042.pdf",
                pdfs.pdf(INVOICE), "BILL");
        assertThat(JsonPath.<String>read(body(get(manager, "/api/v1/documents/" + invoice)), "$.textStatus"))
                .isEqualTo("PENDING");

        job.run();

        String text = body(get(manager, "/api/v1/documents/" + invoice + "/text"));
        assertThat(JsonPath.<String>read(text, "$.status")).isEqualTo("DONE");
        assertThat(JsonPath.<String>read(text, "$.source")).isEqualTo("TEXT_LAYER");
        assertThat(JsonPath.<String>read(text, "$.content")).contains("Wasserschaden im Keller");
        assertThat(JsonPath.<Integer>read(text, "$.pages")).isEqualTo(1);

        // Stems ("Wasserschäden" → "Wasserschaden"), the start of a word while typing, an invoice number.
        for (String q : List.of("Wasserschaden", "wasserschäden", "Keller Trocknung", "trockn", "HS-2026-117")) {
            String result = search(manager, q);
            assertThat(JsonPath.<List<Integer>>read(result, "$[?(@.kind == 'DOCUMENT')].hits[0].id")).as(q)
                    .containsExactly((int) invoice);
        }
        String passage = JsonPath.<List<String>>read(search(manager, "Keller"),
                "$[?(@.kind == 'DOCUMENT')].hits[0].passage").getFirst();
        assertThat(passage).contains(DocumentFullText.MARK_START + "Keller" + DocumentFullText.MARK_END)
                .doesNotContain("\n");
        // A hit by name has no passage; the document list finds the text as well.
        assertThat(JsonPath.<List<Object>>read(search(manager, "Scan_0042"),
                "$[?(@.kind == 'DOCUMENT')].hits[0].passage")).containsOnlyNulls();
        assertThat(JsonPath.<List<Integer>>read(body(get(manager, "/api/v1/documents?q=Trocknung")),
                "$.items[*].document.id")).containsExactly((int) invoice);
        assertThat(JsonPath.<List<Object>>read(search(manager, "Gartenpflege"), "$[?(@.kind == 'DOCUMENT')]"))
                .isEmpty();
    }

    @Test
    void contactDocumentsAreFoundByTheirTextOnlyWithPersonalData() {
        upload("/api/v1/contacts/" + contact + "/documents", "auskunft.pdf",
                pdfs.pdf("<html><body style=\"font-family: 'Liberation Sans'\">"
                        + "<p>Bonitätsauskunft ohne Negativmerkmale</p></body></html>"), "PROOF");
        job.run();

        assertThat(JsonPath.<List<String>>read(search(manager, "Bonitätsauskunft"), "$[*].kind")).contains("DOCUMENT");
        assertThat(JsonPath.<List<String>>read(search(reader, "Bonitätsauskunft"), "$[*].kind"))
                .doesNotContain("DOCUMENT");
        assertThat(JsonPath.<List<String>>read(search(reader, "auskunft.pdf"), "$[*].kind"))
                .doesNotContain("DOCUMENT");
    }

    @Test
    void skipsPicturesAndKeepsScansWithoutTextRecognition() throws IOException {
        long picture = upload("/api/v1/properties/" + property + "/documents", "Keller.png", png(), "PICTURE");
        long scan = upload("/api/v1/properties/" + property + "/documents", "Scan.pdf", blankPdf(), "LETTER");
        job.run();

        assertThat(JsonPath.<String>read(body(get(manager, "/api/v1/documents/" + picture + "/text")), "$.status"))
                .isEqualTo("SKIPPED");
        String text = body(get(manager, "/api/v1/documents/" + scan + "/text"));
        assertThat(JsonPath.<String>read(text, "$.status")).isEqualTo("DONE");
        assertThat(JsonPath.<Object>read(text, "$.content")).isNull();
    }

    @Test
    void unreadableFilesFailAndCanBeTriedAgain() {
        long broken = upload("/api/v1/properties/" + property + "/documents", "kaputt.pdf",
                "%PDF-1.7\nnot really a pdf\n%%EOF".getBytes(StandardCharsets.US_ASCII), "OTHER");
        job.run();

        String text = body(get(manager, "/api/v1/documents/" + broken + "/text"));
        assertThat(JsonPath.<String>read(text, "$.status")).isEqualTo("FAILED");
        assertThat(JsonPath.<String>read(text, "$.problem")).isEqualTo("UNREADABLE");

        assertThat(post(reader, "/api/v1/documents/" + broken + "/text/retry")).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(post(manager, "/api/v1/documents/" + broken + "/text/retry")).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(JsonPath.<String>read(body(get(manager, "/api/v1/documents/" + broken + "/text")), "$.status"))
                .isEqualTo("PENDING");
        assertThat(post(manager, "/api/v1/documents/" + broken + "/text/retry")).hasStatus(HttpStatus.CONFLICT);
    }

    @Test
    void documentsWithoutTextRowGetOneAndAdministratorsSeeTheProgress() {
        // E.g. documents of an import (requirement 151), stored without the document service.
        long imported = owner.fetchSingle("INSERT INTO document (tenant_id, property_id, file_name, mime_type, "
                + "size_bytes, sha256, storage_key, category) VALUES (?, ?, 'import.docx', "
                + "'application/vnd.openxmlformats-officedocument.wordprocessingml.document', 1, repeat('0', 64), "
                + "gen_random_uuid()::text, 'OTHER') RETURNING id", tenant, property).into(Long.class);
        upload("/api/v1/properties/" + property + "/documents", "Rechnung.pdf", pdfs.pdf(INVOICE), "BILL");

        String before = body(get(admin, "/api/v1/documents/text-progress"));
        assertThat(JsonPath.<Integer>read(before, "$.working")).isEqualTo(1);
        assertThat(JsonPath.<Boolean>read(before, "$.ocrAvailable")).isFalse();
        job.run();

        assertThat(JsonPath.<String>read(body(get(manager, "/api/v1/documents/" + imported + "/text")), "$.status"))
                .isEqualTo("SKIPPED");
        String after = body(get(admin, "/api/v1/documents/text-progress"));
        assertThat(JsonPath.<Integer>read(after, "$.total")).isEqualTo(2);
        assertThat(JsonPath.<Integer>read(after, "$.done")).isEqualTo(1);
        assertThat(JsonPath.<Integer>read(after, "$.skipped")).isEqualTo(1);
        assertThat(get(manager, "/api/v1/documents/text-progress")).hasStatus(HttpStatus.FORBIDDEN);
    }

    @Test
    void otherOrganizationsNeitherReadNorFindTheText() {
        long invoice = upload("/api/v1/properties/" + property + "/documents", "Rechnung.pdf", pdfs.pdf(INVOICE),
                "BILL");
        job.run();
        TestUser stranger = database.createUser(database.createOrganization("Other " + UUID.randomUUID()), "ADMIN");

        assertThat(get(stranger, "/api/v1/documents/" + invoice + "/text")).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(JsonPath.<List<Object>>read(search(stranger, "Wasserschaden"), "$")).isEmpty();
    }

    @Test
    void searchesTheTextOfManyDocumentsQuickly() {
        // Requirement 167: 20,000 documents with text; the target is 300 ms, asserted with headroom.
        manyDocuments();
        search(manager, "Heizungsablesung Treppenhaus");
        long started = System.nanoTime();
        String result = search(manager, "Heizungsablesung Treppenhaus");
        long millis = (System.nanoTime() - started) / 1_000_000;
        System.out.println("Full-text search over 20,000 documents: " + millis + " ms");
        assertThat(JsonPath.<List<Integer>>read(result, "$[?(@.kind == 'DOCUMENT')].total")).containsExactly(20000);
        assertThat(JsonPath.<List<String>>read(result, "$[?(@.kind == 'DOCUMENT')].hits[0].passage").getFirst())
                .contains(DocumentFullText.MARK_START + "Heizungsablesung" + DocumentFullText.MARK_END);
        assertThat(millis).isLessThan(1000);
    }

    @Test
    void missingRowsOfManyDocumentsAreFoundQuicklyAfterSmallOrganizations() {
        manyDocuments();
        long small = database.createOrganization("Small " + UUID.randomUUID());
        // The job asks for one organization after the other; PostgreSQL then keeps one plan for the statement.
        for (int i = 0; i < 15; i++) {
            TenantContext.callWithTenant(small, texts::createMissing);
        }
        long started = System.nanoTime();
        int created = TenantContext.callWithTenant(tenant, texts::createMissing);
        long millis = (System.nanoTime() - started) / 1_000_000;

        assertThat(created).isZero();
        // About 50 ms; with the plan of the small organization more than 10 s.
        assertThat(millis).isLessThan(3000);
    }

    /** 20,000 documents with text in the organization of the test. */
    private void manyDocuments() {
        owner.execute("INSERT INTO document (tenant_id, property_id, file_name, mime_type, size_bytes, sha256, "
                + "storage_key, category) SELECT ?, ?, 'Brief ' || g || '.pdf', 'application/pdf', 1, "
                + "repeat('0', 64), gen_random_uuid()::text, 'LETTER' FROM generate_series(1, 20000) g",
                tenant, property);
        owner.execute("INSERT INTO document_text (document_id, tenant_id, status, source, content, created_at, "
                + "updated_at) SELECT id, tenant_id, 'DONE', 'TEXT_LAYER', 'Sehr geehrte Damen und Herren, die '"
                + " || 'Heizungsablesung ' || id || ' findet im Treppenhaus statt. Mit freundlichen Grüßen, die '"
                + " || 'Hausverwaltung. ' || repeat('Weitere Hinweise zur Hausordnung und Mülltrennung. ', 40), "
                + "now(), now() FROM document WHERE tenant_id = ? AND file_name LIKE 'Brief %'", tenant);
        owner.execute("ANALYZE document; ANALYZE document_text");
    }

    private long upload(String uri, String name, byte[] content, String category) {
        MvcTestResult result = mvc.post().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer(manager)).multipart()
                .file(new MockMultipartFile("file", name, MediaType.APPLICATION_OCTET_STREAM_VALUE, content))
                .param("category", category).exchange();
        assertThat(result).hasStatus(HttpStatus.CREATED);
        return ((Number) JsonPath.read(body(result), "$.id")).longValue();
    }

    private String search(TestUser user, String q) {
        MvcTestResult result = get(user, "/api/v1/search?q=" + q);
        assertThat(result).hasStatusOk();
        return body(result);
    }

    private MvcTestResult get(TestUser user, String uri) {
        return mvc.get().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer(user)).exchange();
    }

    private MvcTestResult post(TestUser user, String uri) {
        return mvc.post().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer(user)).exchange();
    }

    private String bearer(TestUser user) {
        return "Bearer " + tokens.forSubject(user.subject());
    }

    private static String body(MvcTestResult result) {
        try {
            return result.getResponse().getContentAsString(StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static byte[] png() throws IOException {
        BufferedImage image = new BufferedImage(40, 30, BufferedImage.TYPE_INT_RGB);
        image.getGraphics().setColor(Color.GRAY);
        image.getGraphics().fillRect(0, 0, 40, 30);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(image, "png", out);
        return out.toByteArray();
    }

    private static byte[] blankPdf() throws IOException {
        try (PDDocument document = new PDDocument()) {
            document.addPage(new PDPage());
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            document.save(out);
            return out.toByteArray();
        }
    }
}
