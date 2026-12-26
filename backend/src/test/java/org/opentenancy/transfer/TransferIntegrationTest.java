package org.opentenancy.transfer;

import static org.opentenancy.jooq.Tables.BUILDING;
import static org.opentenancy.jooq.Tables.CONTACT;
import static org.opentenancy.jooq.Tables.COST_TYPE;
import static org.opentenancy.jooq.Tables.DATA_TRANSFER;
import static org.opentenancy.jooq.Tables.DOCUMENT;
import static org.opentenancy.jooq.Tables.LEASE;
import static org.opentenancy.jooq.Tables.LEASE_PARTY;
import static org.opentenancy.jooq.Tables.LEASE_UNIT;
import static org.opentenancy.jooq.Tables.LISTING;
import static org.opentenancy.jooq.Tables.PROPERTY;
import static org.opentenancy.jooq.Tables.TASK;
import static org.opentenancy.jooq.Tables.UNIT;
import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

import com.jayway.jsonpath.JsonPath;
import org.opentenancy.IntegrationTest;
import org.opentenancy.TestDatabase;
import org.opentenancy.TestDatabase.TestUser;
import org.opentenancy.TestJwtConfiguration.TestTokens;
import org.opentenancy.documents.DocumentFiles;
import org.opentenancy.shared.tenant.TenantContext;
import org.jooq.Field;
import org.jooq.Table;
import org.jooq.TableField;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** Full export and import (requirement 155, ADR-048): one organization out, into an empty one, the same data. */
@IntegrationTest
class TransferIntegrationTest {

    private static final byte[] PDF = "%PDF-1.7\ntransfer\n%%EOF".getBytes(StandardCharsets.US_ASCII);
    private static final String BOM = "﻿";

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private TestDatabase database;

    @Autowired
    private TestTokens tokens;

    @Autowired
    private TransferRunner runner;

    @Autowired
    private DocumentFiles storage;

    @Autowired
    private TransferTables tables;

    private long source;
    private TestUser admin;
    private TestUser clerk;
    private long target;
    private TestUser targetAdmin;

    @BeforeEach
    void organizationWithAPropertyALeaseAndADocument() {
        source = database.createOrganization("Export " + UUID.randomUUID());
        admin = database.createUser(source, "ADMIN");
        clerk = database.createUser(source, "CLERK");
        long property = id(post(admin, "/api/v1/properties", """
                {"name": "Lindenhof", "address": {"street": "Lindenstraße", "houseNumber": "12",
                 "zipCode": "10969", "city": "Berlin"}}
                """));
        long building = ((Number) JsonPath.read(body(get(admin, "/api/v1/properties/" + property)),
                "$.buildings[0].id")).longValue();
        long unit = id(post(admin, "/api/v1/properties/" + property + "/units", """
                {"type": "APARTMENT", "name": "WE 01", "buildingId": %d, "areaSqm": 60}
                """.formatted(building)));
        long tenant = id(post(admin, "/api/v1/contacts", """
                {"kind": "PERSON", "salutation": "MR", "firstName": "Jonas", "lastName": "Schulz",
                 "email": "jonas@example.com"}
                """));
        assertThat(post(admin, "/api/v1/leases", """
                {"propertyId": %d, "unitIds": [%d], "usage": "RESIDENTIAL", "startDate": "2026-01-01",
                 "noticePeriodMonths": 3, "rentType": "STANDARD",
                 "parties": [{"contactId": %d, "role": "TENANT"}],
                 "rentComponents": [{"type": "BASE_RENT", "amount": 700.00},
                                    {"type": "UTILITY_PREPAYMENT", "amount": 150.00}],
                 "deposit": {"type": "CASH", "amount": 2100.00}, "numberOfPersons": 1, "activate": true}
                """.formatted(property, unit, tenant))).hasStatus(HttpStatus.CREATED);
        assertThat(mvc.post().uri("/api/v1/properties/" + property + "/documents")
                .header(HttpHeaders.AUTHORIZATION, bearer(admin)).multipart()
                .file(new MockMultipartFile("file", "Grundriss.pdf", MediaType.APPLICATION_OCTET_STREAM_VALUE, PDF))
                .param("category", "PLAN").exchange()).hasStatus(HttpStatus.CREATED);

        target = database.createOrganization("Import " + UUID.randomUUID());
        targetAdmin = database.createUser(target, "ADMIN");
    }

    @Test
    void anExportIsImportedIntoAnEmptyOrganizationWithTheSameData() throws Exception {
        long export = id(post(admin, "/api/v1/transfers/exports", null));
        runner.run();
        String listed = body(get(admin, "/api/v1/transfers"));
        assertThat(JsonPath.<String>read(listed, "$.transfers[0].status")).isEqualTo("DONE");
        assertThat(JsonPath.<Integer>read(listed, "$.transfers[0].counts.property")).isEqualTo(1);
        assertThat(JsonPath.<Boolean>read(listed, "$.transfers[0].downloadable")).isTrue();
        assertThat(JsonPath.<Boolean>read(listed, "$.importPossible")).isFalse();

        MvcTestResult download = get(admin, "/api/v1/transfers/" + export + "/content");
        assertThat(download).hasStatusOk();
        byte[] zip = download.getResponse().getContentAsByteArray();
        Map<String, byte[]> entries = entries(zip);
        assertThat(entries).containsKeys("manifest.json", "README.txt", "csv/property.csv", "data/lease.json",
                "documents/Lindenhof/PLAN/" + documentId(source) + "-Grundriss.pdf");
        // CSV for Excel: byte order mark, semicolons, the names of the columns.
        String csv = new String(entries.get("csv/property.csv"), StandardCharsets.UTF_8);
        assertThat(csv).startsWith(BOM + "id;tenant_id;").contains(";Lindenhof;");

        // Import into the empty organization.
        assertThat(JsonPath.<Boolean>read(body(get(targetAdmin, "/api/v1/transfers")), "$.importPossible")).isTrue();
        MvcTestResult requested = mvc.post().uri("/api/v1/transfers/imports")
                .header(HttpHeaders.AUTHORIZATION, bearer(targetAdmin)).contentType("application/zip").content(zip)
                .exchange();
        assertThat(requested).hasStatus(HttpStatus.ACCEPTED).bodyJson().extractingPath("$.counts.lease")
                .isEqualTo(1);
        runner.run();
        String imported = body(get(targetAdmin, "/api/v1/transfers"));
        assertThat(JsonPath.<String>read(imported, "$.transfers[0].status")).isEqualTo("DONE");
        // Requirement 210: nothing is missing, so there are no remarks beside the rows.
        assertThat(JsonPath.<Map<String, Integer>>read(imported, "$.transfers[0].counts").keySet())
                .noneMatch(key -> key.contains("."));

        for (Table<?> table : new Table<?>[] {PROPERTY, BUILDING, UNIT, CONTACT, LEASE, LEASE_UNIT, LEASE_PARTY,
                DOCUMENT}) {
            assertThat(count(table, target)).as(table.getName()).isEqualTo(count(table, source));
        }
        // The default cost types of the new organization were matched, not duplicated.
        assertThat(count(COST_TYPE, target)).isEqualTo(count(COST_TYPE, source));
        // References point into the new organization; the file is there.
        Long leaseUnit = database.asOwner().select(UNIT.TENANT_ID).from(LEASE_UNIT).join(UNIT)
                .on(UNIT.ID.eq(LEASE_UNIT.UNIT_ID)).where(LEASE_UNIT.TENANT_ID.eq(target)).fetchOne(UNIT.TENANT_ID);
        assertThat(leaseUnit).isEqualTo(target);
        long document = documentId(target);
        MvcTestResult file = get(targetAdmin, "/api/v1/documents/" + document + "/content");
        assertThat(file).hasStatusOk();
        assertThat(file.getResponse().getContentAsByteArray()).isEqualTo(PDF);

        // A second import is refused: the organization has data now.
        assertThat(mvc.post().uri("/api/v1/transfers/imports").header(HttpHeaders.AUTHORIZATION,
                bearer(targetAdmin)).contentType("application/zip").content(zip).exchange())
                .hasStatus(HttpStatus.CONFLICT).bodyJson().extractingPath("$.code").isEqualTo("TRANSFER_NOT_EMPTY");
    }

    /** Ids without a foreign key point to the new rows; what the file does not contain is left out. */
    @Test
    void idsWithoutForeignKeyAreMappedAndListingsAreNotPublished() throws Exception {
        long picture = documentId(source);
        long unit = database.asOwner().select(UNIT.ID).from(UNIT).where(UNIT.TENANT_ID.eq(source)).fetchSingle(UNIT.ID);
        long lease = database.asOwner().select(LEASE.ID).from(LEASE).where(LEASE.TENANT_ID.eq(source))
                .fetchSingle(LEASE.ID);
        OffsetDateTime now = OffsetDateTime.now();
        database.asOwner().insertInto(LISTING).set(LISTING.TENANT_ID, source).set(LISTING.UNIT_ID, unit)
                .set(LISTING.STATUS, "PUBLISHED").set(LISTING.PUBLIC_TOKEN_HASH, UUID.randomUUID().toString()
                        .replace("-", "").repeat(2))
                .set(LISTING.TITLE, "Schöne Wohnung").set(LISTING.AVAILABLE_FROM, LocalDate.of(2027, 1, 1))
                .set(LISTING.BASE_RENT, new BigDecimal("700.00"))
                .set(LISTING.PICTURE_IDS, new Long[] {picture, picture + 1_000_000})
                .set(LISTING.CREATED_AT, now).set(LISTING.UPDATED_AT, now).execute();
        for (String key : List.of("LEASE_END:" + lease + ":2027-01-31", "LEASE_END:999999999:2027-01-31")) {
            database.asOwner().insertInto(TASK).set(TASK.TENANT_ID, source).set(TASK.TYPE, "DEADLINE")
                    .set(TASK.DUE_DATE, LocalDate.of(2027, 1, 31)).set(TASK.SOURCE, "GENERATED")
                    .set(TASK.KIND, "LEASE_END").set(TASK.SUBJECT, "L").set(TASK.SOURCE_KEY, key)
                    .set(TASK.CREATED_AT, now).set(TASK.UPDATED_AT, now).execute();
        }
        long export = id(post(admin, "/api/v1/transfers/exports", null));
        runner.run();
        assertThat(upload(get(admin, "/api/v1/transfers/" + export + "/content").getResponse()
                .getContentAsByteArray())).hasStatus(HttpStatus.ACCEPTED);
        runner.run();

        var listing = database.asOwner().selectFrom(LISTING).where(LISTING.TENANT_ID.eq(target)).fetchSingle();
        assertThat(listing.getPictureIds()).containsExactly(documentId(target));
        assertThat(listing.getStatus()).isEqualTo("DRAFT");
        assertThat(listing.getPublicTokenHash()).isNull();
        long newLease = database.asOwner().select(LEASE.ID).from(LEASE).where(LEASE.TENANT_ID.eq(target))
                .fetchSingle(LEASE.ID);
        assertThat(database.asOwner().select(TASK.SOURCE_KEY).from(TASK).where(TASK.TENANT_ID.eq(target),
                TASK.SOURCE_KEY.startsWith("LEASE_END")).fetch(TASK.SOURCE_KEY)).containsExactlyInAnyOrder(
                "LEASE_END:" + newLease + ":2027-01-31", "LEASE_END:-999999999:2027-01-31");
    }

    /** A new column with ids needs a foreign key or an entry in {@link PlainReferences}. */
    @Test
    void everyNumberThatCouldBeAnIdIsDeclared() {
        List<String> undeclared = new ArrayList<>();
        for (TransferTables.TransferTable table : tables.imported()) {
            List<String> references = table.references().stream().map(r -> r.field().getName()).toList();
            for (Field<?> field : table.table().fields()) {
                String column = table.name() + "." + field.getName();
                if ((field.getType() == Long.class || field.getType() == Long[].class)
                        && !references.contains(field.getName())
                        && !TransferTables.MANAGED_COLUMNS.contains(field.getName())
                        && !PlainReferences.NO_REFERENCE.contains(column)
                        && !PlainReferences.declared(table.name(), field)) {
                    undeclared.add(column);
                }
            }
        }
        assertThat(undeclared).isEmpty();
    }

    @Test
    void filesOfAnotherOrganizationAreNeitherReadNorDeleted() {
        String key = database.asOwner().select(DOCUMENT.STORAGE_KEY).from(DOCUMENT)
                .where(DOCUMENT.TENANT_ID.eq(source)).fetchSingle(DOCUMENT.STORAGE_KEY);

        assertThat(TenantContext.callWithTenant(target, () -> {
            storage.delete(key);
            return storage.open(key);
        })).isEmpty();
        assertThat(TenantContext.callWithTenant(source, () -> storage.open(key))).isPresent();
    }

    @Test
    void aFileIsImportedWithTheTypeOfItsContentAndActiveContentOnlyAsDownload() throws Exception {
        long export = id(post(admin, "/api/v1/transfers/exports", null));
        runner.run();
        byte[] zip = get(admin, "/api/v1/transfers/" + export + "/content").getResponse().getContentAsByteArray();
        // A manipulated export (requirement 188, decision 545): the plan is an HTML page that claims to be a picture.
        String file = "documents/Lindenhof/PLAN/" + documentId(source) + "-Grundriss.pdf";
        Map<String, byte[]> entries = entries(zip);
        entries.put(file, "<html><script>alert(1)</script></html>".getBytes(StandardCharsets.UTF_8));
        entries.put("data/document.json", new String(entries.get("data/document.json"), StandardCharsets.UTF_8)
                .replace("\"application/pdf\"", "\"text/html\"").getBytes(StandardCharsets.UTF_8));

        assertThat(mvc.post().uri("/api/v1/transfers/imports").header(HttpHeaders.AUTHORIZATION,
                bearer(targetAdmin)).contentType("application/zip").content(zip(entries)).exchange())
                .hasStatus(HttpStatus.ACCEPTED);
        runner.run();
        assertThat(get(targetAdmin, "/api/v1/transfers")).bodyJson()
                .extractingPath("$.transfers[0].counts['document.downloadOnly']").isEqualTo(1);
        long document = documentId(target);
        assertThat(database.asOwner().select(DOCUMENT.MIME_TYPE).from(DOCUMENT).where(DOCUMENT.ID.eq(document))
                .fetchOne(DOCUMENT.MIME_TYPE)).isEqualTo("application/octet-stream");
        MvcTestResult file1 = get(targetAdmin, "/api/v1/documents/" + document + "/content");
        assertThat(file1).hasStatusOk();
        assertThat(file1.getResponse().getHeader("Content-Disposition")).startsWith("attachment");
        assertThat(file1.getResponse().getHeader("Content-Security-Policy")).contains("sandbox");
    }

    /** Requirement 210: a file missing in the storage is named in the export, and the import tells what it left out. */
    @Test
    void whatIsMissingIsCountedAndNamed() throws Exception {
        long document = documentId(source);
        String key = database.asOwner().select(DOCUMENT.STORAGE_KEY).from(DOCUMENT).where(DOCUMENT.ID.eq(document))
                .fetchSingle(DOCUMENT.STORAGE_KEY);
        TenantContext.callWithTenant(source, () -> {
            storage.delete(key);
            return null;
        });
        long export = id(post(admin, "/api/v1/transfers/exports", null));
        runner.run();
        assertThat(get(admin, "/api/v1/transfers")).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.transfers[0].status").isEqualTo("DONE");
            json.assertThat().extractingPath("$.transfers[0].counts['document.missing']").isEqualTo(1);
        });
        assertThat(get(admin, "/api/v1/operating-problems")).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$[0].problem").isEqualTo("DOCUMENT_FILES");
            json.assertThat().extractingPath("$[0].failed").isEqualTo(1);
        });
        byte[] zip = get(admin, "/api/v1/transfers/" + export + "/content").getResponse().getContentAsByteArray();
        Map<String, byte[]> entries = entries(zip);
        assertThat(new String(entries.get("missing-documents.csv"), StandardCharsets.UTF_8))
                .contains(document + ";Lindenhof;PLAN;Grundriss.pdf");
        assertThat(new String(entries.get("manifest.json"), StandardCharsets.UTF_8)).doesNotContain("missing");

        // A lease whose property is not in the file cannot be taken over, nor can anything that belongs to it.
        entries.put("data/property.json", "[]".getBytes(StandardCharsets.UTF_8));
        assertThat(upload(zip(entries))).hasStatus(HttpStatus.ACCEPTED);
        runner.run();
        assertThat(get(targetAdmin, "/api/v1/transfers")).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.transfers[0].status").isEqualTo("DONE");
            json.assertThat().extractingPath("$.transfers[0].counts['document.skipped']").isEqualTo(1);
            json.assertThat().extractingPath("$.transfers[0].counts['lease.skipped']").isEqualTo(1);
            json.assertThat().extractingPath("$.transfers[0].counts.contact").isEqualTo(1);
        });
    }

    /** Requirement 210: whoever started the transfer is told, and the uploaded file is not kept. */
    @Test
    void aFailedImportTellsWhoStartedItAndKeepsNoFile() throws Exception {
        id(post(admin, "/api/v1/transfers/exports", null));
        runner.run();
        long export = ((Number) JsonPath.read(body(get(admin, "/api/v1/transfers")), "$.transfers[0].id")).longValue();
        Map<String, byte[]> entries = entries(get(admin, "/api/v1/transfers/" + export + "/content").getResponse()
                .getContentAsByteArray());
        entries.put("data/contact.json", "{broken".getBytes(StandardCharsets.UTF_8));
        assertThat(upload(zip(entries))).hasStatus(HttpStatus.ACCEPTED);
        String key = database.asOwner().select(DATA_TRANSFER.STORAGE_KEY).from(DATA_TRANSFER)
                .where(DATA_TRANSFER.TENANT_ID.eq(target)).fetchSingle(DATA_TRANSFER.STORAGE_KEY);
        assertThat(stored(key)).isPresent();
        TestUser other = database.createUser(target, "ADMIN");
        runner.run();

        assertThat(get(targetAdmin, "/api/v1/transfers")).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.transfers[0].status").isEqualTo("FAILED");
            json.assertThat().extractingPath("$.importPossible").isEqualTo(true);
        });
        assertThat(stored(key)).isEmpty();
        assertThat(get(targetAdmin, "/api/v1/notifications")).bodyJson()
                .extractingPath("$.items[*].kind").asArray().containsExactly("TRANSFER_FAILED");
        assertThat(get(other, "/api/v1/notifications")).bodyJson().extractingPath("$.totalItems").isEqualTo(0);
    }

    /** Decision 594: the application ended twice while the transfer ran. */
    @Test
    void anInterruptedTransferStartsOnceMoreAndIsThenGivenUp() {
        long export = id(post(admin, "/api/v1/transfers/exports", null));
        interrupted(export, 1);
        runner.run();
        assertThat(get(admin, "/api/v1/transfers")).bodyJson().extractingPath("$.transfers[0].status")
                .isEqualTo("DONE");

        interrupted(export, 2);
        runner.run();
        assertThat(get(admin, "/api/v1/transfers")).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.transfers[0].status").isEqualTo("FAILED");
            json.assertThat().extractingPath("$.transfers[0].problem").isEqualTo("TRANSFER_INTERRUPTED");
        });
    }

    private Optional<InputStream> stored(String key) {
        return TenantContext.callWithTenant(target, () -> storage.open(key));
    }

    private void interrupted(long transfer, int attempts) {
        database.asOwner().update(DATA_TRANSFER).set(DATA_TRANSFER.STATUS, "RUNNING")
                .set(DATA_TRANSFER.ATTEMPTS, attempts).where(DATA_TRANSFER.ID.eq(transfer)).execute();
    }

    private MvcTestResult upload(byte[] zip) {
        return mvc.post().uri("/api/v1/transfers/imports").header(HttpHeaders.AUTHORIZATION, bearer(targetAdmin))
                .contentType("application/zip").content(zip).exchange();
    }

    @Test
    void onlyAdministratorsAndOnlyExports() {
        assertThat(post(clerk, "/api/v1/transfers/exports", null)).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(mvc.post().uri("/api/v1/transfers/imports").header(HttpHeaders.AUTHORIZATION,
                bearer(targetAdmin)).contentType("application/zip").content("no zip".getBytes(StandardCharsets.UTF_8))
                .exchange()).hasStatus(HttpStatus.CONFLICT).bodyJson().extractingPath("$.code")
                .isEqualTo("TRANSFER_INVALID");
        // Another organization's export is not found.
        long export = id(post(admin, "/api/v1/transfers/exports", null));
        runner.run();
        assertThat(get(targetAdmin, "/api/v1/transfers/" + export + "/content")).hasStatus(HttpStatus.NOT_FOUND);
    }

    private long documentId(long tenantId) {
        return database.asOwner().select(DOCUMENT.ID).from(DOCUMENT).where(DOCUMENT.TENANT_ID.eq(tenantId))
                .fetchSingle(DOCUMENT.ID);
    }

    private int count(Table<?> table, long tenantId) {
        @SuppressWarnings("unchecked")
        TableField<?, Long> tenant = (TableField<?, Long>) table.field("tenant_id");
        return database.asOwner().fetchCount(table, tenant.eq(tenantId));
    }

    private static Map<String, byte[]> entries(byte[] zip) throws Exception {
        Map<String, byte[]> entries = new HashMap<>();
        try (ZipInputStream in = new ZipInputStream(new ByteArrayInputStream(zip))) {
            for (ZipEntry entry = in.getNextEntry(); entry != null; entry = in.getNextEntry()) {
                entries.put(entry.getName(), in.readAllBytes());
            }
        }
        return entries;
    }

    private static byte[] zip(Map<String, byte[]> entries) throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream out = new ZipOutputStream(bytes)) {
            for (Map.Entry<String, byte[]> entry : entries.entrySet()) {
                out.putNextEntry(new ZipEntry(entry.getKey()));
                out.write(entry.getValue());
                out.closeEntry();
            }
        }
        return bytes.toByteArray();
    }

    private String bearer(TestUser user) {
        return "Bearer " + tokens.forSubject(user.subject());
    }

    private MvcTestResult get(TestUser user, String uri) {
        return mvc.get().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer(user)).exchange();
    }

    private MvcTestResult post(TestUser user, String uri, String json) {
        var request = mvc.post().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer(user));
        if (json != null) {
            request = request.contentType(MediaType.APPLICATION_JSON).content(json);
        }
        return request.exchange();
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
