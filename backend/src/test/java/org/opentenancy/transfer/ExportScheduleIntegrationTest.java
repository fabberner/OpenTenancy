package org.opentenancy.transfer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.opentenancy.jooq.Tables.DATA_TRANSFER;
import static org.opentenancy.jooq.Tables.EXPORT_SCHEDULE;
import static org.opentenancy.jooq.Tables.NOTIFICATION;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.opentenancy.IntegrationTest;
import org.opentenancy.TestDatabase;
import org.opentenancy.TestDatabase.TestUser;
import org.opentenancy.TestJwtConfiguration.TestTokens;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** The automatic export into a folder (requirement 206, ADR-063): settings, runs, files kept, password, failures. */
@IntegrationTest
class ExportScheduleIntegrationTest {

    private static final byte[] PDF = "%PDF-1.7\nexport\n%%EOF".getBytes(StandardCharsets.US_ASCII);
    private static final String PASSWORD = "Geheim-2026!";

    @TempDir
    private static Path parent;

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private TestDatabase database;

    @Autowired
    private TestTokens tokens;

    @Autowired
    private TransferRunner runner;

    private Path folder;
    private long organization;
    private TestUser admin;
    private TestUser clerk;

    @DynamicPropertySource
    static void exportFolder(DynamicPropertyRegistry registry) {
        registry.add("app.export.directory", () -> parent.resolve("export").toString());
        registry.add("app.export.label", () -> "/mnt/cloud/export");
    }

    @BeforeEach
    void organizationWithADocumentAndAnEmptyFolder() throws IOException {
        folder = parent.resolve("export");
        Files.createDirectories(folder);
        // The runner works for all organizations: exports other tests left waiting must not land in this one.
        runner.run();
        for (String file : files()) {
            Files.delete(folder.resolve(file));
        }
        organization = database.createOrganization("Automatic " + UUID.randomUUID());
        admin = database.createUser(organization, "ADMIN");
        clerk = database.createUser(organization, "CLERK");
        long property = id(send("POST", admin, "/api/v1/properties", """
                {"name": "Lindenhof", "address": {"street": "Lindenstraße", "houseNumber": "12",
                 "zipCode": "10969", "city": "Berlin"}}
                """));
        assertThat(mvc.post().uri("/api/v1/properties/" + property + "/documents")
                .header(HttpHeaders.AUTHORIZATION, bearer(admin)).multipart()
                .file(new MockMultipartFile("file", "Grundriss.pdf", MediaType.APPLICATION_OCTET_STREAM_VALUE, PDF))
                .param("category", "PLAN").exchange()).hasStatus(HttpStatus.CREATED);
    }

    @Test
    void switchingOnWritesTheFirstExportAndTheScheduleTheNext() throws IOException {
        assertThat(get(admin, "/api/v1/transfers/schedule")).hasStatusOk().bodyJson()
                .isLenientlyEqualTo("""
                        {"enabled": false, "frequency": "WEEKLY", "includeDocuments": true, "keep": 4,
                         "passwordSet": false, "passwordPossible": true, "folder": "READY",
                         "folderPath": "/mnt/cloud/export"}
                        """);

        MvcTestResult saved = save(settings("WEEKLY", true, 4, null, null));
        assertThat(saved).hasStatusOk().bodyJson().extractingPath("$.nextRun").isNotNull();
        runner.run();

        assertThat(files()).singleElement().asString().matches("opentenancy-export-\\d{4}-\\d\\d-\\d\\d-\\d{6}\\.zip");
        assertThat(lastTransfer("status")).isEqualTo("DONE");
        assertThat(lastTransfer("kind")).isEqualTo("AUTOMATIC");
        assertThat(lastTransfer("fileName")).isEqualTo(files().getFirst());
        assertThat(entries(folder.resolve(files().getFirst()))).contains("manifest.json", "csv/property.csv")
                .anyMatch(name -> name.startsWith("documents/Lindenhof/PLAN/"))
                // Neither the schedule nor its password leaves the installation.
                .noneMatch(name -> name.contains("export_schedule"));

        // Nothing is due right after it; a week later the next one is.
        runner.run();
        assertThat(files()).hasSize(1);
        weekLater();
        runner.run();
        assertThat(files()).hasSize(2);
        assertThat(database.asOwner().select(DATA_TRANSFER.STARTED_BY).from(DATA_TRANSFER)
                .where(DATA_TRANSFER.TENANT_ID.eq(organization)).orderBy(DATA_TRANSFER.ID)
                .fetch(DATA_TRANSFER.STARTED_BY)).containsExactly(admin.userId(), null);
    }

    @Test
    void onlyTheNewestExportsStayAndOtherFilesAreNeverTouched() throws IOException {
        Files.writeString(folder.resolve("opentenancy-export-2020-01-01-050000.zip"), "of another installation");
        save(settings("DAILY", false, 2, null, null));
        runner.run();
        String first = lastTransfer("fileName");
        for (int i = 0; i < 2; i++) {
            assertThat(send("POST", admin, "/api/v1/transfers/schedule/run", null)).hasStatus(HttpStatus.ACCEPTED);
            runner.run();
        }

        assertThat(files()).hasSize(3).contains("opentenancy-export-2020-01-01-050000.zip").doesNotContain(first);
    }

    @Test
    void withoutDocumentsOnlyTheDataIsWritten() throws IOException {
        save(settings("DAILY", false, 1, null, null));
        runner.run();

        assertThat(entries(folder.resolve(files().getFirst()))).contains("csv/document.csv")
                .noneMatch(name -> name.startsWith("documents/"));
    }

    @Test
    void aProtectedExportIsImportedWithItsPassword() throws IOException {
        assertThat(save(settings("DAILY", true, 1, PASSWORD, null))).hasStatusOk().bodyJson()
                .extractingPath("$.passwordSet").isEqualTo(true);
        runner.run();
        Path file = folder.resolve(files().getFirst());
        assertThat(EncryptedZip.matches(file)).isTrue();
        // Never returned and never stored as it is.
        assertThat(body(get(admin, "/api/v1/transfers/schedule"))).doesNotContain(PASSWORD);
        assertThat(database.asOwner().select(EXPORT_SCHEDULE.PASSWORD_SECRET).from(EXPORT_SCHEDULE)
                .where(EXPORT_SCHEDULE.TENANT_ID.eq(organization)).fetchOne(EXPORT_SCHEDULE.PASSWORD_SECRET))
                .startsWith("v1:").doesNotContain(PASSWORD);

        long target = database.createOrganization("Import " + UUID.randomUUID());
        TestUser targetAdmin = database.createUser(target, "ADMIN");
        byte[] zip = Files.readAllBytes(file);
        for (String wrong : new String[] {null, "Geheim-2027!"}) {
            assertThat(importFile(targetAdmin, zip, wrong)).hasStatus(HttpStatus.CONFLICT).bodyJson()
                    .extractingPath("$.code").isEqualTo("TRANSFER_PASSWORD");
        }
        assertThat(importFile(targetAdmin, zip, PASSWORD)).hasStatus(HttpStatus.ACCEPTED);
        runner.run();
        assertThat(get(targetAdmin, "/api/v1/transfers")).bodyJson().extractingPath("$.transfers[0].counts.document")
                .isEqualTo(1);

        // An empty password keeps the stored one; it goes only when asked to.
        assertThat(save(settings("DAILY", true, 1, "", 0))).bodyJson().extractingPath("$.passwordSet").isEqualTo(true);
        assertThat(send("PUT", admin, "/api/v1/transfers/schedule", """
                {"enabled": true, "frequency": "DAILY", "includeDocuments": true, "keep": 1, "removePassword": true,
                 "version": 1}
                """)).hasStatusOk().bodyJson().extractingPath("$.passwordSet").isEqualTo(false);
    }

    @Test
    void aFailedRunNotifiesTheAdministratorsAndIsTriedAgain() throws IOException {
        save(settings("MONTHLY", true, 4, null, null));
        runner.run();
        assertThat(files()).hasSize(1);
        Files.delete(folder.resolve(files().getFirst()));
        // The drive is not connected when the next export is due.
        Files.delete(folder);
        monthsLater();
        runner.run();

        assertThat(lastTransfer("status")).isEqualTo("FAILED");
        assertThat(lastTransfer("problem")).isEqualTo("EXPORT_FOLDER_UNAVAILABLE");
        assertThat(database.asOwner().select(NOTIFICATION.USER_ID).from(NOTIFICATION)
                .where(NOTIFICATION.TENANT_ID.eq(organization), NOTIFICATION.KIND.eq("EXPORT_FAILED"))
                .fetch(NOTIFICATION.USER_ID)).containsExactly(admin.userId());
        // Requirement 210: the overview shows it until an export works, without a second notification.
        assertThat(get(admin, "/api/v1/operating-problems")).bodyJson().extractingPath("$[*].problem").asArray()
                .containsExactly("EXPORT");
        assertThat(get(admin, "/api/v1/notifications")).bodyJson().extractingPath("$.totalItems").isEqualTo(1);
        // The settings can still be changed; only switching on needs the folder.
        assertThat(save(settings("MONTHLY", true, 3, null, 0))).hasStatusOk().bodyJson()
                .extractingPath("$.folder").isEqualTo("MISSING");
        assertThat(send("POST", admin, "/api/v1/transfers/schedule/run", null)).hasStatus(HttpStatus.CONFLICT)
                .bodyJson().extractingPath("$.code").isEqualTo("EXPORT_FOLDER_UNAVAILABLE");

        // Connected again the next day.
        Files.createDirectories(folder);
        shift(2);
        runner.run();
        assertThat(lastTransfer("status")).isEqualTo("DONE");
        assertThat(files()).hasSize(1);
        assertThat(get(admin, "/api/v1/operating-problems")).bodyJson().extractingPath("$").asArray().isEmpty();
    }

    @Test
    void settingsAreChecked() {
        assertThat(get(clerk, "/api/v1/transfers/schedule")).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(send("POST", clerk, "/api/v1/transfers/schedule/run", null)).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(save(settings("DAILY", true, 0, null, null))).hasStatus(HttpStatus.BAD_REQUEST);
        for (String password : List.of("short", "Schlüssel-2026", "with spaces 2026")) {
            assertThat(save(settings("DAILY", true, 1, password, null))).hasStatus(HttpStatus.BAD_REQUEST).bodyJson()
                    .extractingPath("$.errors[0].code").isEqualTo("ExportPassword");
        }
        assertThat(save(settings("DAILY", true, 1, null, null))).hasStatusOk();
        // Somebody else saved in the meantime.
        assertThat(save(settings("DAILY", true, 1, null, null))).hasStatus(HttpStatus.CONFLICT).bodyJson()
                .extractingPath("$.code").isEqualTo("CONCURRENT_MODIFICATION");
    }

    private static String settings(String frequency, boolean documents, int keep, String password, Integer version) {
        return """
                {"enabled": true, "frequency": "%s", "includeDocuments": %s, "keep": %d, "password": %s, "version": %s}
                """.formatted(frequency, documents, keep, password == null ? "null" : '"' + password + '"', version);
    }

    private MvcTestResult save(String settings) {
        return send("PUT", admin, "/api/v1/transfers/schedule", settings);
    }

    private void weekLater() {
        shift(8);
    }

    private void monthsLater() {
        shift(40);
    }

    /** Moves the schedule and its exports into the past; the trigger would set the times again. */
    private void shift(int days) {
        database.asOwner().transaction(tx -> {
            for (String table : List.of("export_schedule", "data_transfer")) {
                tx.dsl().execute("ALTER TABLE " + table + " DISABLE TRIGGER audit_fields");
                tx.dsl().execute("UPDATE " + table + " SET created_at = created_at - ? * interval '1 day', "
                        + "updated_at = updated_at - ? * interval '1 day' WHERE tenant_id = ?", days, days, organization);
                tx.dsl().execute("ALTER TABLE " + table + " ENABLE TRIGGER audit_fields");
            }
        });
    }

    private List<String> files() throws IOException {
        try (Stream<Path> files = Files.list(folder)) {
            return files.map(f -> f.getFileName().toString()).sorted().toList();
        }
    }

    private static List<String> entries(Path zip) throws IOException {
        try (java.util.zip.ZipFile file = new java.util.zip.ZipFile(zip.toFile())) {
            return file.stream().map(java.util.zip.ZipEntry::getName).toList();
        }
    }

    private String lastTransfer(String field) {
        return JsonPath.read(body(get(admin, "/api/v1/transfers")), "$.transfers[0]." + field);
    }

    private MvcTestResult importFile(TestUser user, byte[] zip, String password) {
        var request = mvc.post().uri("/api/v1/transfers/imports").header(HttpHeaders.AUTHORIZATION, bearer(user))
                .contentType("application/zip").content(zip);
        return (password == null ? request : request.header("X-Export-Password", password)).exchange();
    }

    private String bearer(TestUser user) {
        return "Bearer " + tokens.forSubject(user.subject());
    }

    private MvcTestResult get(TestUser user, String uri) {
        return mvc.get().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer(user)).exchange();
    }

    private MvcTestResult send(String method, TestUser user, String uri, String json) {
        var request = mvc.method(org.springframework.http.HttpMethod.valueOf(method)).uri(uri)
                .header(HttpHeaders.AUTHORIZATION, bearer(user));
        return (json == null ? request : request.contentType(MediaType.APPLICATION_JSON).content(json)).exchange();
    }

    private static String body(MvcTestResult result) {
        try {
            return result.getResponse().getContentAsString(StandardCharsets.UTF_8);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static long id(MvcTestResult result) {
        return ((Number) JsonPath.read(body(result), "$.id")).longValue();
    }
}
