package org.opentenancy.documents;

import static org.assertj.core.api.Assertions.assertThat;
import static org.opentenancy.jooq.Tables.OPERATING_PROBLEM;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicReference;

import com.jayway.jsonpath.JsonPath;
import com.sun.net.httpserver.HttpServer;
import org.opentenancy.IntegrationTest;
import org.opentenancy.TestDatabase;
import org.opentenancy.TestDatabase.TestUser;
import org.opentenancy.TestJwtConfiguration.TestTokens;
import javax.imageio.ImageIO;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * Text recognition of scans and photos (requirement 168, decisions 446–447) against a small stand-in of the OCR
 * container: it answers with what the test queues and records what it received.
 */
@IntegrationTest
class DocumentOcrIntegrationTest {

    /** An answer of the stand-in: HTTP status and JSON body. */
    private record Answer(int status, String body) {
    }

    /** What the stand-in received: content type and query. */
    private record Request(String contentType, String query, int size) {
    }

    private static final ConcurrentLinkedQueue<Answer> ANSWERS = new ConcurrentLinkedQueue<>();
    private static final List<Request> REQUESTS = new CopyOnWriteArrayList<>();
    private static final HttpServer OCR = start();

    @DynamicPropertySource
    static void ocrUrl(DynamicPropertyRegistry registry) {
        registry.add("app.ocr.url", () -> "http://127.0.0.1:" + OCR.getAddress().getPort() + "/");
        // The test runs the jobs itself; the schedule must not take the queued answers.
        registry.add("app.document-text.cron", () -> "-");
        registry.add("app.document-ocr.cron", () -> "-");
    }

    @AfterAll
    static void stop() {
        OCR.stop(0);
    }

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private TestDatabase database;

    @Autowired
    private TestTokens tokens;

    @Autowired
    private DocumentTextJob textJob;

    @Autowired
    private DocumentOcrJob ocrJob;

    @Autowired
    private DocumentTextService texts;

    private TestUser manager;
    private TestUser admin;
    private long property;

    @BeforeEach
    void data() {
        ANSWERS.clear();
        REQUESTS.clear();
        long tenant = database.createOrganization("OCR " + UUID.randomUUID());
        manager = database.createUser(tenant, "MANAGER");
        admin = database.createUser(tenant, "ADMIN");
        property = database.asOwner().fetchSingle("INSERT INTO property (tenant_id, name, street, house_number, "
                + "zip_code, city) VALUES (?, 'Wohnanlage Lindenhof', 'Lindenstraße', '12', '10969', 'Berlin') "
                + "RETURNING id", tenant).into(Long.class);
    }

    @Test
    void recognizesScansAndPhotosAndFindsThemByTheirText() throws IOException {
        long scan = upload("Scan.pdf", blankPdf(2), "LETTER");
        long photo = upload("Brief.png", png(), "LETTER");
        textJob.run();
        assertThat(status(scan)).isEqualTo("OCR_PENDING");
        assertThat(status(photo)).isEqualTo("OCR_PENDING");
        assertThat(JsonPath.<String>read(body(get(manager, "/api/v1/documents/" + scan)), "$.textStatus"))
                .isEqualTo("OCR_PENDING");

        ANSWERS.add(new Answer(200, "{\"text\": \"Ankündigung der Mieterhöhung\\fSeite zwei\", \"pages\": 2}"));
        ANSWERS.add(new Answer(200, "{\"text\": \"Bitte Rauchmelder prüfen\", \"pages\": 1}"));
        ocrJob.run();

        assertThat(REQUESTS).extracting(Request::contentType).containsExactly("application/pdf", "image/png");
        assertThat(REQUESTS).extracting(Request::query).containsOnly("maxPages=100");
        String text = body(get(manager, "/api/v1/documents/" + scan + "/text"));
        assertThat(JsonPath.<String>read(text, "$.status")).isEqualTo("DONE");
        assertThat(JsonPath.<String>read(text, "$.source")).isEqualTo("OCR");
        assertThat(JsonPath.<Integer>read(text, "$.pages")).isEqualTo(2);
        assertThat(JsonPath.<List<Integer>>read(search("Mieterhöhung"), "$[?(@.kind == 'DOCUMENT')].hits[0].id"))
                .containsExactly((int) scan);
        assertThat(JsonPath.<List<Integer>>read(search("Rauchmelder"), "$[?(@.kind == 'DOCUMENT')].hits[0].id"))
                .containsExactly((int) photo);
        assertThat(JsonPath.<Boolean>read(body(get(admin, "/api/v1/documents/text-progress")), "$.ocrAvailable"))
                .isTrue();
    }

    @Test
    void waitsWithoutCountingWhileTheContainerDoesNotAnswer() throws IOException {
        long scan = upload("Scan.pdf", blankPdf(1), "LETTER");
        textJob.run();

        ANSWERS.add(new Answer(503, "{\"code\": \"STARTING\"}"));
        ocrJob.run();
        assertThat(status(scan)).isEqualTo("OCR_PENDING");
        assertThat(database.asOwner().fetchSingle("SELECT attempts FROM document_text WHERE document_id = ?", scan)
                .into(Integer.class)).isZero();
        assertThat(JsonPath.<String>read(body(get(admin, "/api/v1/documents/text-progress")),
                "$.ocrUnreachableSince")).isNotNull();
        assertThat(problems()).isZero();

        // After an hour administrators see it on the overview until it answers again (decision 597).
        @SuppressWarnings("unchecked")
        AtomicReference<Instant> since = (AtomicReference<Instant>) ReflectionTestUtils.getField(texts,
                "ocrUnreachableSince");
        since.set(Instant.now().minus(Duration.ofHours(2)));
        ANSWERS.add(new Answer(503, "{\"code\": \"STARTING\"}"));
        ocrJob.run();
        assertThat(problems()).isEqualTo(1);

        ANSWERS.add(new Answer(200, "{\"text\": \"Nebenkostenabrechnung 2025\", \"pages\": 1}"));
        ocrJob.run();
        assertThat(status(scan)).isEqualTo("DONE");
        assertThat(JsonPath.<Object>read(body(get(admin, "/api/v1/documents/text-progress")),
                "$.ocrUnreachableSince")).isNull();
        assertThat(problems()).isZero();
    }

    private int problems() {
        return database.asOwner().fetchCount(OPERATING_PROBLEM, OPERATING_PROBLEM.TENANT_ID.eq(admin.tenantId()),
                OPERATING_PROBLEM.CODE.eq("TEXT_RECOGNITION"));
    }

    @Test
    void failsAfterThreeAttemptsAndCanBeTriedAgain() throws IOException {
        long scan = upload("Geschützt.pdf", blankPdf(1), "LETTER");
        textJob.run();

        for (int attempt = 1; attempt <= 3; attempt++) {
            ANSWERS.add(new Answer(422, "{\"code\": \"ENCRYPTED\"}"));
            ocrJob.run();
        }
        String text = body(get(manager, "/api/v1/documents/" + scan + "/text"));
        assertThat(JsonPath.<String>read(text, "$.status")).isEqualTo("FAILED");
        assertThat(JsonPath.<String>read(text, "$.problem")).isEqualTo("OCR_ENCRYPTED");
        assertThat(REQUESTS).hasSize(3);

        assertThat(post(manager, "/api/v1/documents/" + scan + "/text/retry")).hasStatus(HttpStatus.NO_CONTENT);
        textJob.run();
        assertThat(status(scan)).isEqualTo("OCR_PENDING");
    }

    private String status(long documentId) {
        return JsonPath.read(body(get(manager, "/api/v1/documents/" + documentId + "/text")), "$.status");
    }

    private long upload(String name, byte[] content, String category) {
        MvcTestResult result = mvc.post().uri("/api/v1/properties/" + property + "/documents")
                .header(HttpHeaders.AUTHORIZATION, bearer(manager)).multipart()
                .file(new MockMultipartFile("file", name, MediaType.APPLICATION_OCTET_STREAM_VALUE, content))
                .param("category", category).exchange();
        assertThat(result).hasStatus(HttpStatus.CREATED);
        return ((Number) JsonPath.read(body(result), "$.id")).longValue();
    }

    private String search(String q) {
        MvcTestResult result = get(manager, "/api/v1/search?q=" + q);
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

    private static HttpServer start() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/ocr", exchange -> {
                byte[] received = exchange.getRequestBody().readAllBytes();
                REQUESTS.add(new Request(exchange.getRequestHeaders().getFirst("Content-Type"),
                        exchange.getRequestURI().getQuery(), received.length));
                Answer answer = ANSWERS.poll();
                if (answer == null) {
                    answer = new Answer(500, "{\"code\": \"FAILED\"}");
                }
                byte[] bytes = answer.body().getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(answer.status(), bytes.length);
                exchange.getResponseBody().write(bytes);
                exchange.close();
            });
            server.start();
            return server;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static byte[] blankPdf(int pages) throws IOException {
        try (PDDocument document = new PDDocument()) {
            for (int i = 0; i < pages; i++) {
                document.addPage(new PDPage());
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            document.save(out);
            return out.toByteArray();
        }
    }

    private static byte[] png() throws IOException {
        BufferedImage image = new BufferedImage(40, 30, BufferedImage.TYPE_INT_RGB);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(image, "png", out);
        return out.toByteArray();
    }
}
