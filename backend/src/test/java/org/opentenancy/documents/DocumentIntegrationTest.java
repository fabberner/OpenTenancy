package org.opentenancy.documents;

import static org.opentenancy.jooq.Tables.BILL;
import static org.opentenancy.jooq.Tables.COST_TYPE;
import static org.opentenancy.jooq.Tables.DOCUMENT;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.UnsupportedEncodingException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import org.opentenancy.IntegrationTest;
import org.opentenancy.TestDatabase;
import org.opentenancy.TestDatabase.TestUser;
import org.opentenancy.TestJwtConfiguration.TestTokens;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.jooq.impl.DSL;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MockMvcTester.MockMvcRequestBuilder;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;

/** Documents of properties, units and contacts via the REST API (requirement 005). */
@IntegrationTest
class DocumentIntegrationTest {

    private static final String PROPERTIES = "/api/v1/properties";
    private static final String CONTACTS = "/api/v1/contacts";
    private static final String DOCUMENTS = "/api/v1/documents";
    private static final byte[] PDF = "%PDF-1.7\nhello document\n%%EOF".getBytes(StandardCharsets.US_ASCII);
    private static final String PDF_SHA256 = sha256(PDF);
    // Per test, not static: a run across midnight would compare with the date of yesterday.
    private final LocalDate today = LocalDate.now(ZoneId.of("Europe/Berlin"));

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private TestDatabase database;

    @Autowired
    private TestTokens tokens;

    @Autowired
    private DocumentStorage storage;

    private long tenant;
    private TestUser manager;
    private TestUser accountant;
    private long propertyId;
    private long unitId;
    private long contactId;

    @BeforeEach
    void createPropertyWithUnitAndContact() {
        tenant = database.createOrganization("Documents " + UUID.randomUUID());
        manager = database.createUser(tenant, "MANAGER");
        accountant = database.createUser(tenant, "ACCOUNTANT");
        propertyId = createProperty("Lindenhof");
        long building = ((Number) JsonPath.read(body(get(PROPERTIES + "/" + propertyId).exchange()),
                "$.buildings[0].id")).longValue();
        unitId = idOf(postJson(PROPERTIES + "/" + propertyId + "/units", """
                {"type": "APARTMENT", "name": "WE 01", "buildingId": %d, "areaSqm": 70}
                """.formatted(building)));
        contactId = idOf(postJson(CONTACTS, "{\"kind\": \"PERSON\", \"firstName\": \"Anna\", \"lastName\": \"Alt\"}"));
    }

    @Test
    void storesDocumentsOfThePropertyAndItsUnitsAndDeliversTheFile() {
        long whole = idOf(upload(propertyDocuments(), file("Grundriss EG.pdf", PDF), "PLAN", null));
        long ofUnit = idOf(upload(propertyDocuments(), file("C:\\Scans\\Übergabe WE 01.pdf", PDF), "CONTRACT",
                unitId));

        var all = assertThat(get(propertyDocuments() + "?sort=fileName")).hasStatusOk().bodyJson();
        all.extractingPath("$.totalItems").isEqualTo(2);
        all.extractingPath("$.items[*].fileName").asArray().containsExactly("Grundriss EG.pdf", "Übergabe WE 01.pdf");
        all.extractingPath("$.items[1].unitName").isEqualTo("WE 01");
        all.extractingPath("$.items[1].mimeType").isEqualTo("application/pdf");
        all.extractingPath("$.items[1].sizeBytes").isEqualTo(PDF.length);
        assertThat(get(propertyDocuments() + "?includeUnits=false")).bodyJson()
                .extractingPath("$.items[*].id").asArray().containsExactly((int) whole);
        assertThat(get(propertyDocuments() + "?category=CONTRACT")).bodyJson()
                .extractingPath("$.items[*].id").asArray().containsExactly((int) ofUnit);

        MvcTestResult download = get(DOCUMENTS + "/" + ofUnit + "/content").exchange();
        assertThat(download).hasStatusOk().hasContentType("application/pdf");
        assertThat(download.getResponse().getContentAsByteArray()).isEqualTo(PDF);
        assertThat(download.getResponse().getHeader(HttpHeaders.CONTENT_DISPOSITION)).startsWith("attachment;");
        assertThat(download.getResponse().getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
        assertThat(database.asOwner().select(DOCUMENT.SHA256, DOCUMENT.STORAGE_KEY).from(DOCUMENT)
                .where(DOCUMENT.ID.eq(ofUnit)).fetchSingle())
                .satisfies(row -> {
                    assertThat(row.value1()).isEqualTo(PDF_SHA256);
                    assertThat(row.value2()).startsWith(tenant + "/").doesNotContain("Übergabe");
                });
    }

    @Test
    void aDocumentNamesTheRecordedBillItBelongsTo() {
        long scan = idOf(upload(propertyDocuments(), file("Rechnung Hausmeister.pdf", pdf("caretaker")), "BILL",
                null));
        // The link is what counts, not the file: a PDF stands in for the XML original.
        long original = idOf(upload(propertyDocuments(), file("xrechnung-original.pdf", pdf("original")), "BILL",
                null));
        long view = idOf(upload(propertyDocuments(), file("xrechnung.pdf", pdf("view")), "BILL", null));
        long other = idOf(upload(propertyDocuments(), file("Plan.pdf", pdf("plan")), "PLAN", null));
        long caretaker = bill("4711", LocalDate.of(2026, 3, 12), scan, null);
        long eInvoice = bill(null, LocalDate.of(2026, 4, 1), view, original);

        assertThat(get(DOCUMENTS + "/" + scan)).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.bill.id").isEqualTo((int) caretaker);
            json.assertThat().extractingPath("$.bill.invoiceNumber").isEqualTo("4711");
            json.assertThat().extractingPath("$.bill.invoiceDate").isEqualTo("2026-03-12");
        });
        // The e-invoice original and its readable view both belong to the bill.
        assertThat(get(DOCUMENTS + "/" + original)).bodyJson().extractingPath("$.bill.id").isEqualTo((int) eInvoice);
        assertThat(get(DOCUMENTS + "/" + view)).bodyJson().extractingPath("$.bill.id").isEqualTo((int) eInvoice);
        assertThat(get(DOCUMENTS + "/" + other)).bodyJson().extractingPath("$.bill").isNull();
        // Also in the lists.
        assertThat(get(propertyDocuments() + "?sort=fileName")).bodyJson()
                .extractingPath("$.items[?(@.id == %d)].bill.invoiceNumber".formatted(scan)).asArray()
                .containsExactly("4711");
        assertThat(get(DOCUMENTS + "?propertyId=" + propertyId)).bodyJson()
                .extractingPath("$.items[?(@.document.id == %d)].document.bill.id".formatted(scan)).asArray()
                .containsExactly((int) caretaker);

        // A voided bill was wrong: its document may be recorded again.
        assertThat(mvc.post().uri("/api/v1/bills/" + caretaker + "/void")
                .header(HttpHeaders.AUTHORIZATION, bearer(accountant)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"version\": 0}")).hasStatusOk();
        assertThat(get(DOCUMENTS + "/" + scan)).bodyJson().extractingPath("$.bill").isNull();

        // With two recorded bills the newest by invoice date counts.
        bill("4712", LocalDate.of(2026, 2, 1), scan, null);
        long newest = bill("4713", LocalDate.of(2026, 5, 1), scan, null);
        assertThat(get(DOCUMENTS + "/" + scan)).bodyJson().extractingPath("$.bill.id").isEqualTo((int) newest);
    }

    private static byte[] pdf(String text) {
        return ("%PDF-1.7\n" + text + "\n%%EOF").getBytes(StandardCharsets.US_ASCII);
    }

    private long bill(String number, LocalDate date, long documentId, Long eInvoiceDocumentId) {
        var owner = database.asOwner();
        long costType = owner.select(COST_TYPE.ID).from(COST_TYPE).where(COST_TYPE.TENANT_ID.eq(tenant))
                .limit(1).fetchSingle(COST_TYPE.ID);
        return owner.insertInto(BILL)
                .set(BILL.TENANT_ID, tenant)
                .set(BILL.PROPERTY_ID, propertyId)
                .set(BILL.COST_TYPE_ID, costType)
                .set(BILL.INVOICE_NUMBER, number)
                .set(BILL.INVOICE_DATE, date)
                .set(BILL.GROSS_AMOUNT, new BigDecimal("238.00"))
                .set(BILL.APPORTIONABLE_AMOUNT, BigDecimal.ZERO)
                .set(BILL.DOCUMENT_ID, documentId)
                .set(BILL.E_INVOICE_DOCUMENT_ID, eInvoiceDocumentId)
                .returning(BILL.ID).fetchSingle(BILL.ID);
    }

    @Test
    void rejectsDisallowedFilesAndUnitsOfOtherProperties() {
        assertValidationError(upload(propertyDocuments(), file("invoice.pdf", "MZ executable".getBytes(
                StandardCharsets.US_ASCII)), "BILL", null), "file", "FileType");
        assertValidationError(upload(propertyDocuments(), file("empty.pdf", new byte[0]), "BILL", null), "file",
                "FileSize");
        byte[] tooLarge = Arrays.copyOf(PDF, (int) DocumentService.MAX_SIZE_BYTES + 1);
        assertValidationError(upload(propertyDocuments(), file("large.pdf", tooLarge), "BILL", null), "file",
                "FileSize");
        long otherProperty = createProperty("Birkenweg");
        assertValidationError(upload(PROPERTIES + "/" + otherProperty + "/documents", file("a.pdf", PDF), "BILL",
                unitId), "unitId", "UnitOfProperty");
        assertThat(upload(propertyDocuments(), file("a.pdf", PDF), null, null)).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(database.asOwner().fetchCount(DOCUMENT, DOCUMENT.TENANT_ID.eq(tenant))).isZero();
    }

    @Test
    void contactDocumentsAreOnlyVisibleToAdminsAndManagers() {
        long document = idOf(upload(contactDocuments(), file("Personalausweis.pdf", PDF), "OTHER", null));

        assertThat(get(contactDocuments())).bodyJson().extractingPath("$.items[0].contactId").isEqualTo(
                (int) contactId);
        assertThat(as(accountant, contactDocuments())).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(as(accountant, DOCUMENTS + "/" + document)).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(as(accountant, DOCUMENTS + "/" + document + "/content")).hasStatus(HttpStatus.NOT_FOUND);

        long propertyDocument = idOf(upload(propertyDocuments(), file("Plan.pdf", PDF), "PLAN", null));
        assertThat(as(accountant, propertyDocuments())).hasStatusOk();
        assertThat(as(accountant, DOCUMENTS + "/" + propertyDocument + "/content")).hasStatusOk();
    }

    @Test
    void listsAllDocumentsWithWhatTheyBelongTo() {
        upload(propertyDocuments(), file("Grundriss.pdf", PDF), "PLAN", null);
        long ofUnit = idOf(mvc.post().uri(propertyDocuments()).header(HttpHeaders.AUTHORIZATION, bearer(manager))
                .multipart().file(file("Übergabe WE 01.pdf", PDF)).param("category", "CONTRACT")
                .param("unitId", Long.toString(unitId)).param("description", "Schlüsselübergabe").exchange());
        upload(contactDocuments(), file("Ausweis.pdf", PDF), "OTHER", null);
        long ticket = idOf(postJson("/api/v1/tickets", """
                {"propertyId": %d, "title": "Wasserschaden Bad", "priority": "NORMAL", "reportedAt": "%s"}
                """.formatted(propertyId, today)));
        long ofTicket = idOf(upload("/api/v1/tickets/" + ticket + "/documents", file("Angebot.pdf", PDF), "BILL",
                null));
        long otherProperty = createProperty("Birkenweg");
        upload(PROPERTIES + "/" + otherProperty + "/documents", file("Birke.pdf", PDF), "PLAN", null);

        var all = assertThat(get(DOCUMENTS + "?sort=fileName")).hasStatusOk().bodyJson();
        all.extractingPath("$.totalItems").isEqualTo(5);
        all.extractingPath("$.items[*].document.fileName").asArray()
                .containsExactly("Angebot.pdf", "Ausweis.pdf", "Birke.pdf", "Grundriss.pdf", "Übergabe WE 01.pdf");
        all.extractingPath("$.items[0].propertyName").isEqualTo("Lindenhof");
        all.extractingPath("$.items[0].ticketTitle").isEqualTo("Wasserschaden Bad");
        all.extractingPath("$.items[1].contactName").asString().contains("Alt");
        all.extractingPath("$.items[1].propertyId").isNull();
        all.extractingPath("$.items[4].document.unitName").isEqualTo("WE 01");

        assertThat(get(DOCUMENTS + "?propertyId=" + propertyId + "&sort=fileName")).bodyJson()
                .extractingPath("$.items[*].document.fileName").asArray()
                .containsExactly("Angebot.pdf", "Grundriss.pdf", "Übergabe WE 01.pdf");
        assertThat(get(DOCUMENTS + "?q=SCHLÜSSEL")).bodyJson().extractingPath("$.items[*].document.id").asArray()
                .containsExactly((int) ofUnit);
        assertThat(get(DOCUMENTS + "?category=BILL")).bodyJson().extractingPath("$.items[*].document.id").asArray()
                .containsExactly((int) ofTicket);
        // Upload day (requirement 043): uploaded today, in Europe/Berlin.
        assertThat(get(DOCUMENTS + "?from=" + today + "&to=" + today)).bodyJson()
                .extractingPath("$.totalItems").isEqualTo(5);
        assertThat(get(DOCUMENTS + "?to=" + today.minusDays(1))).bodyJson()
                .extractingPath("$.totalItems").isEqualTo(0);
        assertThat(get(DOCUMENTS + "?from=" + today.plusDays(1))).bodyJson()
                .extractingPath("$.totalItems").isEqualTo(0);
        // Contact documents can hold sensitive personal data (decision 10).
        var forAccountant = assertThat(as(accountant, DOCUMENTS)).hasStatusOk().bodyJson();
        forAccountant.extractingPath("$.totalItems").isEqualTo(4);
        forAccountant.extractingPath("$.items[*].contactName").asArray().containsOnlyNulls();
    }

    @Test
    void retainedDocumentsCannotBeDeletedAndTheirRetentionNotShortened() {
        long document = idOf(upload(propertyDocuments(), file("Rechnung.pdf", PDF), "BILL", null));
        LocalDate retention = today.plusYears(10);

        assertThat(putJson(DOCUMENTS + "/" + document, metadata("BILL", "Heizung", retention, 0))).hasStatusOk()
                .bodyJson().satisfies(json -> {
                    json.assertThat().extractingPath("$.retained").isEqualTo(true);
                    json.assertThat().extractingPath("$.description").isEqualTo("Heizung");
                });
        assertThat(delete(DOCUMENTS + "/" + document + "?version=1")).hasStatus(HttpStatus.CONFLICT).bodyJson()
                .extractingPath("$.code").isEqualTo("DOCUMENT_RETAINED");
        assertValidationError(putJson(DOCUMENTS + "/" + document, metadata("BILL", null, retention.minusDays(1), 1)),
                "retentionUntil", "RetentionNotShortened");
        assertValidationError(putJson(DOCUMENTS + "/" + document, metadata("BILL", null, null, 1)),
                "retentionUntil", "RetentionNotShortened");
        assertThat(putJson(DOCUMENTS + "/" + document, metadata("BILL", null, retention.plusYears(1), 1)))
                .hasStatusOk();
        assertThat(putJson(DOCUMENTS + "/" + document, metadata("BILL", null, retention.plusYears(1), 1)))
                .hasStatus(HttpStatus.CONFLICT);
    }

    @Test
    void deletingRemovesTheMetadataAndTheFile() {
        long document = idOf(upload(propertyDocuments(), file("Foto.pdf", PDF), "OTHER", null));
        String key = database.asOwner().select(DOCUMENT.STORAGE_KEY).from(DOCUMENT).where(DOCUMENT.ID.eq(document))
                .fetchSingle(DOCUMENT.STORAGE_KEY);

        assertThat(delete(DOCUMENTS + "/" + document + "?version=1")).hasStatus(HttpStatus.CONFLICT);
        assertThat(delete(DOCUMENTS + "/" + document + "?version=0")).hasStatus(HttpStatus.NO_CONTENT);

        assertThat(get(DOCUMENTS + "/" + document)).hasStatus(HttpStatus.NOT_FOUND);
        assertThatThrownBy(() -> storage.get(key).close()).isInstanceOf(NoSuchKeyException.class);
    }

    @Test
    void objectsWithDocumentsCannotBeDeleted() {
        long emptyProperty = createProperty("Ohne Einheiten");
        int propertyVersion = ((Number) JsonPath.read(body(get(PROPERTIES + "/" + emptyProperty).exchange()),
                "$.version")).intValue();
        idOf(upload(PROPERTIES + "/" + emptyProperty + "/documents", file("a.pdf", PDF), "OTHER", null));
        idOf(upload(propertyDocuments(), file("b.pdf", PDF), "OTHER", unitId));
        idOf(upload(contactDocuments(), file("c.pdf", PDF), "OTHER", null));

        assertConflict(delete(PROPERTIES + "/" + emptyProperty + "?version=" + propertyVersion), "HAS_DOCUMENTS");
        assertConflict(delete(PROPERTIES + "/" + propertyId + "/units/" + unitId + "?version=0"), "HAS_DOCUMENTS");
        assertConflict(delete(CONTACTS + "/" + contactId + "?version=0"), "HAS_DOCUMENTS");
    }

    @Test
    void archivedPropertiesAreReadOnly() {
        long document = idOf(upload(propertyDocuments(), file("a.pdf", PDF), "OTHER", null));
        int version = ((Number) JsonPath.read(body(get(PROPERTIES + "/" + propertyId).exchange()), "$.version"))
                .intValue();
        assertThat(postJson(PROPERTIES + "/" + propertyId + "/archive", "{\"version\": " + version + "}"))
                .hasStatusOk();

        assertConflict(upload(propertyDocuments(), file("b.pdf", PDF), "OTHER", null), "PROPERTY_ARCHIVED");
        assertConflict(delete(DOCUMENTS + "/" + document + "?version=0"), "PROPERTY_ARCHIVED");
        assertThat(get(propertyDocuments())).hasStatusOk();
    }

    @Test
    void documentsOfOtherOrganizationsAreNotFoundAndReadersCannotWrite() {
        long document = idOf(upload(propertyDocuments(), file("a.pdf", PDF), "OTHER", null));
        TestUser stranger = database.createUser(database.createOrganization("Other " + UUID.randomUUID()), "ADMIN");
        TestUser reader = database.createUser(tenant, "READONLY");

        assertThat(as(stranger, propertyDocuments())).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(as(stranger, contactDocuments())).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(as(stranger, DOCUMENTS + "/" + document + "/content")).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(mvc.delete().uri(DOCUMENTS + "/" + document + "?version=0")
                .header(HttpHeaders.AUTHORIZATION, bearer(stranger))).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(mvc.post().uri(propertyDocuments()).header(HttpHeaders.AUTHORIZATION, bearer(stranger))
                .multipart().file(file("x.pdf", PDF)).param("category", "OTHER")).hasStatus(HttpStatus.NOT_FOUND);

        assertThat(as(reader, propertyDocuments())).hasStatusOk();
        assertThat(mvc.post().uri(propertyDocuments()).header(HttpHeaders.AUTHORIZATION, bearer(reader))
                .multipart().file(file("x.pdf", PDF)).param("category", "OTHER")).hasStatus(HttpStatus.FORBIDDEN);
    }

    private long createProperty(String name) {
        return idOf(postJson(PROPERTIES, """
                {"name": "%s", "address": {"street": "Lindenstraße", "houseNumber": "12",
                 "zipCode": "10969", "city": "Berlin"}}
                """.formatted(name)));
    }

    @Test
    void storesNewTypesWithValidityAndWbsDetailsForPersonalDataReadersOnly() {
        // Requirement 047: an energy certificate with a validity.
        long energy = idOf(mvc.post().uri(propertyDocuments()).header(HttpHeaders.AUTHORIZATION, bearer(manager))
                .multipart().file(file("Energieausweis.pdf", PDF)).param("category", "ENERGY_CERTIFICATE")
                .param("validUntil", today.plusYears(10).toString()).exchange());
        assertThat(get(DOCUMENTS + "/" + energy)).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.category").isEqualTo("ENERGY_CERTIFICATE");
            json.assertThat().extractingPath("$.validUntil").isEqualTo(today.plusYears(10).toString());
        });

        // A WBS belongs to a person.
        assertValidationError(upload(propertyDocuments(), file("WBS.pdf", PDF), "HOUSING_ENTITLEMENT", null),
                "category", "HousingEntitlementForContact");
        long wbs = idOf(upload(contactDocuments(), file("WBS.pdf", PDF), "HOUSING_ENTITLEMENT", null));
        assertThat(get(DOCUMENTS + "/" + wbs + "/housing-entitlement")).hasStatus(HttpStatus.NOT_FOUND);

        String details = """
                {"issuingAuthority": "Bezirksamt Mitte", "issuedOn": "%s", "validUntil": "%s",
                 "householdSize": 2, "maxRooms": 2.5, "maxAreaSqm": 60, "type": "WBS 140"%s}
                """;
        assertThat(putJson(DOCUMENTS + "/" + wbs + "/housing-entitlement",
                details.formatted(today.minusMonths(1), today.plusMonths(11), ""))).hasStatusOk().bodyJson()
                .satisfies(json -> {
                    json.assertThat().extractingPath("$.contactId").isEqualTo((int) contactId);
                    json.assertThat().extractingPath("$.householdSize").isEqualTo(2);
                    json.assertThat().extractingPath("$.maxRooms").isEqualTo(2.5);
                    json.assertThat().extractingPath("$.version").isEqualTo(0);
                });
        // The validity of the WBS is the validity of the document.
        assertThat(get(DOCUMENTS + "/" + wbs)).bodyJson().extractingPath("$.validUntil")
                .isEqualTo(today.plusMonths(11).toString());
        // Changes need the version; a reversed period is rejected.
        assertThat(putJson(DOCUMENTS + "/" + wbs + "/housing-entitlement",
                details.formatted(today, today.plusMonths(11), ""))).hasStatus(HttpStatus.CONFLICT);
        assertValidationError(putJson(DOCUMENTS + "/" + wbs + "/housing-entitlement",
                details.formatted(today, today.minusDays(1), ", \"version\": 0")), "validUntil", "ValidPeriod");
        assertThat(putJson(DOCUMENTS + "/" + wbs + "/housing-entitlement",
                details.formatted(today, today.plusMonths(12), ", \"version\": 0"))).hasStatusOk();
        // Only an energy certificate's document can't carry WBS details.
        assertValidationError(putJson(DOCUMENTS + "/" + energy + "/housing-entitlement",
                details.formatted(today, today.plusMonths(12), "")), "category", "HousingEntitlementForContact");

        // Accountants may not read personal data (decision 139).
        assertThat(as(accountant, DOCUMENTS + "/" + wbs + "/housing-entitlement")).hasStatus(HttpStatus.FORBIDDEN);
        // The audit log masks the household size and the permitted size.
        assertThat(database.asOwner().select(DSL.field("changes::text", String.class)).from("audit_entry")
                .where(DSL.field("table_name").eq("housing_entitlement")).fetch(0, String.class))
                .allSatisfy(changes -> assertThat(changes).doesNotContain("WBS 140"))
                .anySatisfy(changes -> assertThat(changes).contains("\"household_size\": [null, {\"masked\": \"MASK\"}]"));
    }

    private String propertyDocuments() {
        return PROPERTIES + "/" + propertyId + "/documents";
    }

    private String contactDocuments() {
        return CONTACTS + "/" + contactId + "/documents";
    }

    private static MockMultipartFile file(String name, byte[] content) {
        return new MockMultipartFile("file", name, MediaType.APPLICATION_OCTET_STREAM_VALUE, content);
    }

    private MvcTestResult upload(String uri, MockMultipartFile file, String category, Long unit) {
        var request = mvc.post().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer(manager)).multipart().file(file);
        if (category != null) {
            request.param("category", category);
        }
        if (unit != null) {
            request.param("unitId", unit.toString());
        }
        return request.exchange();
    }

    private static String metadata(String category, String description, LocalDate retentionUntil, int version) {
        return """
                {"category": "%s", "description": %s, "retentionUntil": %s, "version": %d}
                """.formatted(category, description == null ? "null" : "\"" + description + "\"",
                retentionUntil == null ? "null" : "\"" + retentionUntil + "\"", version);
    }

    private static void assertValidationError(MvcTestResult result, String field, String code) {
        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.errors[0].field").isEqualTo(field);
            json.assertThat().extractingPath("$.errors[0].code").isEqualTo(code);
        });
    }

    private static void assertConflict(Object result, String code) {
        MvcTestResult exchanged = result instanceof MockMvcRequestBuilder builder ? builder.exchange()
                : (MvcTestResult) result;
        assertThat(exchanged).hasStatus(HttpStatus.CONFLICT).bodyJson().extractingPath("$.code").isEqualTo(code);
    }

    private MockMvcRequestBuilder get(String uri) {
        return mvc.get().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer(manager));
    }

    private MockMvcRequestBuilder as(TestUser user, String uri) {
        return mvc.get().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer(user));
    }

    private MockMvcRequestBuilder postJson(String uri, String json) {
        return mvc.post().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer(manager))
                .contentType(MediaType.APPLICATION_JSON).content(json);
    }

    private MvcTestResult putJson(String uri, String json) {
        return mvc.put().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer(manager))
                .contentType(MediaType.APPLICATION_JSON).content(json).exchange();
    }

    private MockMvcRequestBuilder delete(String uri) {
        return mvc.delete().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer(manager));
    }

    private String bearer(TestUser user) {
        return "Bearer " + tokens.forSubject(user.subject());
    }

    private long idOf(Object request) {
        MvcTestResult result = request instanceof MockMvcRequestBuilder builder ? builder.exchange()
                : (MvcTestResult) request;
        assertThat(result).hasStatus(HttpStatus.CREATED);
        return ((Number) JsonPath.read(body(result), "$.id")).longValue();
    }

    private static String body(MvcTestResult result) {
        try {
            return result.getResponse().getContentAsString();
        } catch (UnsupportedEncodingException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String sha256(byte[] content) {
        try {
            return java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256")
                    .digest(content));
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
