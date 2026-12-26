package org.opentenancy.workbook;

import static org.opentenancy.jooq.Tables.BUILDING;
import static org.opentenancy.jooq.Tables.CONTACT;
import static org.opentenancy.jooq.Tables.LEASE;
import static org.opentenancy.jooq.Tables.MANAGED_BANK_ACCOUNT;
import static org.opentenancy.jooq.Tables.MANAGED_BANK_ACCOUNT_PROPERTY;
import static org.opentenancy.jooq.Tables.METER;
import static org.opentenancy.jooq.Tables.METER_READING;
import static org.opentenancy.jooq.Tables.OWNERSHIP;
import static org.opentenancy.jooq.Tables.PROPERTY;
import static org.opentenancy.jooq.Tables.UNIT;
import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.SequencedMap;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import org.opentenancy.IntegrationTest;
import org.opentenancy.TestDatabase;
import org.opentenancy.TestDatabase.TestUser;
import org.opentenancy.TestJwtConfiguration.TestTokens;
import org.opentenancy.shared.importing.ImportTable;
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

/** The property workbook (requirement 156): template, check without saving, import of all sheets. */
@IntegrationTest
class WorkbookIntegrationTest {

    private static final String BASE = "/api/v1/properties/import/workbook";

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private TestDatabase database;

    @Autowired
    private TestTokens tokens;

    private long tenant;
    private TestUser clerk;
    private TestUser admin;
    private TestUser reader;

    @BeforeEach
    void organization() {
        tenant = database.createOrganization("Workbook " + UUID.randomUUID());
        clerk = database.createUser(tenant, "CLERK");
        admin = database.createUser(tenant, "ADMIN");
        reader = database.createUser(tenant, "READONLY");
    }

    @Test
    void theTemplateHasAllSheetsWithExampleRows() {
        MvcTestResult result = mvc.get().uri(BASE + "/template?language=de")
                .header(HttpHeaders.AUTHORIZATION, bearer(clerk)).exchange();
        assertThat(result).hasStatusOk();
        Map<String, ImportTable> sheets = ImportTable.readSheets(result.getResponse().getContentAsByteArray());
        assertThat(sheets.keySet()).containsExactly("Einheiten", "Eigentümer", "Mieter", "Mietverträge", "Zähler",
                "Bankkonten", "Anleitung");
        assertThat(sheets.get("Mietverträge").headers()).startsWith("Liegenschaft", "Einheiten", "Mieter");
        assertThat(sheets.get("Zähler").rows()).hasSize(1);
    }

    @Test
    void checkSavesNothingAndTheImportCreatesEverySheetExceptRowsWithProblems() {
        byte[] workbook = workbook();

        String checked = body(post(BASE + "/check", workbook, admin));
        assertThat(JsonPath.<Integer>read(checked, "$.properties")).isEqualTo(1);
        assertThat(JsonPath.<Integer>read(checked, "$.units")).isEqualTo(2);
        assertThat(JsonPath.<Integer>read(checked, "$.created.LEASES")).isEqualTo(1);
        assertThat(JsonPath.<List<String>>read(checked, "$.problems[*].code")).containsExactly("UnitExists");
        assertThat(JsonPath.<Integer>read(checked, "$.problems[0].row")).isEqualTo(3);
        assertThat(JsonPath.<String>read(checked, "$.problems[0].sheet")).isEqualTo("LEASES");
        assertThat(count(PROPERTY)).isZero();
        assertThat(count(CONTACT)).isZero();

        String imported = body(post(BASE, workbook, admin));
        assertThat(JsonPath.<Map<String, Integer>>read(imported, "$.created"))
                .containsEntry("OWNERS", 1).containsEntry("TENANTS", 2).containsEntry("LEASES", 1)
                .containsEntry("METERS", 1).containsEntry("ACCOUNTS", 1);
        assertThat(count(PROPERTY)).isEqualTo(1);
        assertThat(count(BUILDING)).isEqualTo(1);
        assertThat(count(UNIT)).isEqualTo(2);
        // The owner and two tenants; the owner given twice by email is created once.
        assertThat(count(CONTACT)).isEqualTo(3);
        assertThat(count(OWNERSHIP)).isEqualTo(1);
        assertThat(count(LEASE)).isEqualTo(1);
        assertThat(count(METER)).isEqualTo(1);
        assertThat(count(METER_READING)).isEqualTo(1);
        assertThat(count(MANAGED_BANK_ACCOUNT)).isEqualTo(1);
        // Activated, as a lease saved with "activate".
        assertThat(database.asOwner().select(LEASE.ACTIVATED_AT).from(LEASE).where(LEASE.TENANT_ID.eq(tenant))
                .fetchOne(LEASE.ACTIVATED_AT)).isNotNull();
    }

    @Test
    void theCheckAndTheImportNameTheExistingContactsTheyUse() {
        // Requirement 222 (L50, decision 640): same email, else same name; listed with sheet and row.
        long mia = contact("""
                {"kind": "PERSON", "firstName": "Mia", "lastName": "Wagner", "email": "mia@example.com"}
                """);
        long anna = contact("""
                {"kind": "PERSON", "firstName": "Anna", "lastName": "Ahorn"}
                """);
        byte[] workbook = workbook();

        String checked = body(post(BASE + "/check", workbook));
        List<Map<String, Object>> expected = List.of(
                Map.of("sheet", "OWNERS", "row", 2, "contactId", (int) anna, "name", "Ahorn, Anna"),
                Map.of("sheet", "TENANTS", "row", 3, "contactId", (int) mia, "name", "Wagner, Mia"));
        // Jonas is created by the tenants sheet, so the lease naming him is not listed.
        assertThat(JsonPath.<List<Map<String, Object>>>read(checked, "$.reused")).isEqualTo(expected);
        assertThat(count(CONTACT)).isEqualTo(2);

        String imported = body(post(BASE, workbook));
        assertThat(JsonPath.<List<Map<String, Object>>>read(imported, "$.reused")).isEqualTo(expected);
        assertThat(count(CONTACT)).isEqualTo(3);
    }

    @Test
    void aLeaseNamingAnExistingTenantIsListed() {
        long kim = contact("""
                {"kind": "PERSON", "firstName": "Kim", "lastName": "Beispiel", "email": "kim@example.com"}
                """);
        SequencedMap<String, ImportTable> sheets = new LinkedHashMap<>();
        sheets.put("Einheiten", new ImportTable(
                List.of("Liegenschaft", "Straße", "Hausnummer", "PLZ", "Ort", "Einheit", "Art", "Fläche"),
                List.<List<String>>of(List.of("Lindenhof", "Lindenstraße", "12", "10969", "Berlin", "WE 01",
                        "Wohnung", "60"))));
        sheets.put("Mietverträge", new ImportTable(
                List.of("Liegenschaft", "Einheiten", "Mieter", "Beginn", "Kaltmiete"),
                List.<List<String>>of(List.of("Lindenhof", "WE 01", "kim@example.com", "01.01.2026", "700,00"))));
        String checked = body(post(BASE + "/check", ImportTable.toExcel(sheets)));
        assertThat(JsonPath.<List<Map<String, Object>>>read(checked, "$.reused")).isEqualTo(List.of(
                Map.of("sheet", "LEASES", "row", 2, "contactId", (int) kim, "name", "Beispiel, Kim")));
    }

    private long contact(String json) {
        MvcTestResult result = mvc.post().uri("/api/v1/contacts").header(HttpHeaders.AUTHORIZATION, bearer(clerk))
                .contentType(MediaType.APPLICATION_JSON).content(json.getBytes(StandardCharsets.UTF_8)).exchange();
        assertThat(result).hasStatus(HttpStatus.CREATED);
        return ((Number) JsonPath.read(new String(result.getResponse().getContentAsByteArray(),
                StandardCharsets.UTF_8), "$.id")).longValue();
    }

    @Test
    void bankAccountsNeedTheAccountingSettings() {
        String imported = body(post(BASE, workbook()));

        assertThat(JsonPath.<List<String>>read(imported, "$.problems[?(@.sheet == 'ACCOUNTS')].code"))
                .containsExactly("Forbidden");
        assertThat(JsonPath.<Map<String, Integer>>read(imported, "$.created")).containsEntry("LEASES", 1)
                .doesNotContainKey("ACCOUNTS");
        assertThat(count(MANAGED_BANK_ACCOUNT)).isZero();
    }

    @Test
    void anAccountServingAllPropertiesIsNotNarrowedToOne() {
        assertThat(mvc.post().uri("/api/v1/bank-accounts").header(HttpHeaders.AUTHORIZATION, bearer(admin))
                .contentType(MediaType.APPLICATION_JSON).content("""
                        {"name": "Alle Mieten", "iban": "DE02120300000000202051", "propertyIds": []}
                        """).exchange()).hasStatus(HttpStatus.CREATED);

        assertThat(JsonPath.<Map<String, Integer>>read(body(post(BASE, workbook(), admin)), "$.created"))
                .containsEntry("ACCOUNTS", 1);

        assertThat(count(MANAGED_BANK_ACCOUNT)).isEqualTo(1);
        assertThat(count(MANAGED_BANK_ACCOUNT_PROPERTY)).isZero();
    }

    @Test
    void readersMayNotImport() {
        assertThat(post(BASE + "/check", workbook(), reader)).hasStatus(HttpStatus.FORBIDDEN);
    }

    private static byte[] workbook() {
        SequencedMap<String, ImportTable> sheets = new LinkedHashMap<>();
        sheets.put("Einheiten", new ImportTable(
                List.of("Liegenschaft", "Straße", "Hausnummer", "PLZ", "Ort", "Einheit", "Art", "Fläche"),
                List.of(List.of("Lindenhof", "Lindenstraße", "12", "10969", "Berlin", "WE 01", "Wohnung", "60"),
                        List.of("Lindenhof", "Lindenstraße", "12", "10969", "Berlin", "WE 02", "Wohnung", "75"))));
        sheets.put("Eigentümer", new ImportTable(
                List.of("Liegenschaft", "Einheit", "Vorname", "Nachname", "E-Mail", "Anteil"),
                List.of(List.of("Lindenhof", "", "Anna", "Ahorn", "anna@example.com", "1/1"))));
        sheets.put("Mieter", new ImportTable(List.of("Anrede", "Vorname", "Nachname", "E-Mail"),
                List.of(List.of("Herr", "Jonas", "Schulz", "jonas@example.com"),
                        List.of("Frau", "Mia", "Wagner", "mia@example.com"))));
        sheets.put("Mietverträge", new ImportTable(
                List.of("Liegenschaft", "Einheiten", "Mieter", "Beginn", "Kaltmiete", "Nebenkosten-Vorauszahlung",
                        "Kaution", "Personen"),
                List.of(List.of("Lindenhof", "WE 01", "jonas@example.com", "01.01.2026", "700,00", "150,00",
                                "2100,00", "1"),
                        List.of("Lindenhof", "WE 09", "Wagner, Mia", "01.02.2026", "800,00", "", "", "1"))));
        sheets.put("Zähler", new ImportTable(List.of("Liegenschaft", "Einheit", "Zählernummer", "Art",
                "Letzter Stand", "Ablesedatum"),
                List.of(List.of("Lindenhof", "WE 01", "KW-1", "Kaltwasser", "12,5", "31.12.2025"))));
        sheets.put("Bankkonten", new ImportTable(List.of("Liegenschaft", "Bezeichnung", "IBAN"),
                List.of(List.of("Lindenhof", "Mietkonto", "DE02 1203 0000 0000 2020 51"))));
        return ImportTable.toExcel(sheets);
    }

    private int count(Table<?> table) {
        @SuppressWarnings("unchecked")
        TableField<?, Long> field = (TableField<?, Long>) table.field("tenant_id");
        return database.asOwner().fetchCount(table, field.eq(tenant));
    }

    private MvcTestResult post(String uri, byte[] file) {
        return post(uri, file, clerk);
    }

    private MvcTestResult post(String uri, byte[] file, TestUser user) {
        return mvc.post().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer(user)).multipart()
                .file(new MockMultipartFile("file", "Liegenschaft.xlsx", MediaType.APPLICATION_OCTET_STREAM_VALUE,
                        file)).exchange();
    }

    private String bearer(TestUser user) {
        return "Bearer " + tokens.forSubject(user.subject());
    }

    private static String body(MvcTestResult result) {
        assertThat(result).hasStatusOk();
        try {
            return result.getResponse().getContentAsString(StandardCharsets.UTF_8);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
