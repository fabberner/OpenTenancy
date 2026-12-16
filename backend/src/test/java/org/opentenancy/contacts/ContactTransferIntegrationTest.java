package org.opentenancy.contacts;

import org.opentenancy.shared.importing.ImportTable;
import static org.opentenancy.jooq.Tables.CONTACT_ADDRESS;
import static org.opentenancy.jooq.Tables.CONTACT_EXPORT;
import static org.assertj.core.api.Assertions.assertThat;

import java.io.UnsupportedEncodingException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import org.opentenancy.IntegrationTest;
import org.opentenancy.TestDatabase;
import org.opentenancy.TestDatabase.TestUser;
import org.opentenancy.TestJwtConfiguration.TestTokens;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MockMvcTester.MockMvcRequestBuilder;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** Contact types, import and export (requirement 045, decisions 133-135). */
@IntegrationTest
class ContactTransferIntegrationTest {

    private static final String CONTACTS = "/api/v1/contacts";

    /** A file with German titles: a valid row, an invalid email, a duplicate of an existing contact and of row 2. */
    private static final String CSV = """
            Anrede;Vorname;Nachname;Firma;E-Mail;Mobil;Straße;Hausnummer;PLZ;Ort;Geburtsdatum;Dienstleister;Gewerk
            Frau;Erika;Musterfrau;;erika@example.com;0171 7654321;Gartenstraße;5;04107;Leipzig;17.05.1980;;
            Herr;Max;Kaputt;;max@kaputt;;;;;;;;
            ;;;Elektro Weber KG;info@weber.example;;;;;;;ja;Elektro
            ;Erika;Doppelt;;ERIKA@example.com;;;;;;;;
            """;

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private TestDatabase database;

    @Autowired
    private TestTokens tokens;

    private long tenant;
    private TestUser manager;
    private TestUser clerk;
    private TestUser accountant;

    @BeforeEach
    void createOrganization() {
        tenant = database.createOrganization("Transfer " + UUID.randomUUID());
        manager = database.createUser(tenant, "MANAGER");
        clerk = database.createUser(tenant, "CLERK");
        accountant = database.createUser(tenant, "ACCOUNTANT");
        assertThat(post(manager, CONTACTS, """
                {"kind": "COMPANY", "companyName": "Elektro Weber KG", "email": "buero@weber.example"}
                """).exchange()).hasStatus(HttpStatus.CREATED);
    }

    @Test
    void proposesTheMappingFromGermanAndEnglishTitles() {
        var body = assertThat(upload(clerk, "/import/columns", file(CSV, StandardCharsets.UTF_8), List.of(),
                List.of())).hasStatusOk().bodyJson();
        body.extractingPath("$.proposal.SALUTATION").isEqualTo(0);
        body.extractingPath("$.proposal.LAST_NAME").isEqualTo(2);
        body.extractingPath("$.proposal.COMPANY_NAME").isEqualTo(3);
        body.extractingPath("$.proposal.ZIP_CODE").isEqualTo(8);
        body.extractingPath("$.proposal.TRADE").isEqualTo(12);
        body.extractingPath("$.rowCount").isEqualTo(4);

        var english = assertThat(upload(clerk, "/import/columns",
                file("First name,Last name,Email\nAnna,Alt,anna@example.com\n", StandardCharsets.UTF_8), List.of(),
                List.of())).hasStatusOk().bodyJson();
        english.extractingPath("$.proposal.FIRST_NAME").isEqualTo(0);
        english.extractingPath("$.proposal.EMAIL").isEqualTo(2);
    }

    @Test
    void checksRowsAndImportsValidRowsAndChosenDuplicates() {
        List<String> mapping = mapping();
        var check = assertThat(upload(clerk, "/import/check", file(CSV, StandardCharsets.UTF_8), mapping,
                List.of())).hasStatusOk().bodyJson();
        check.extractingPath("$.valid").isEqualTo(1);
        check.extractingPath("$.invalid").isEqualTo(1);
        check.extractingPath("$.duplicates").isEqualTo(2);
        check.extractingPath("$.rows[0].status").isEqualTo("VALID");
        check.extractingPath("$.rows[0].name").isEqualTo("Musterfrau, Erika");
        check.extractingPath("$.rows[1].status").isEqualTo("INVALID");
        check.extractingPath("$.rows[1].errors[0].field").isEqualTo("email");
        check.extractingPath("$.rows[1].values[2]").isEqualTo("Kaputt");
        check.extractingPath("$.rows[2].status").isEqualTo("DUPLICATE");
        check.extractingPath("$.rows[2].duplicateName").isEqualTo("Elektro Weber KG");
        check.extractingPath("$.rows[3].status").isEqualTo("DUPLICATE");
        check.extractingPath("$.rows[3].duplicateRow").isEqualTo(2);
        check.extractingPath("$.rows[0].values").isNull();

        var result = assertThat(upload(clerk, "/import", file(CSV, StandardCharsets.UTF_8), mapping, List.of(5)))
                .hasStatusOk().bodyJson();
        result.extractingPath("$.created").isEqualTo(2);
        result.extractingPath("$.skipped").isEqualTo(1);
        result.extractingPath("$.invalid").isEqualTo(1);

        long erika = idOfName("Musterfrau");
        var contact = assertThat(get(manager, CONTACTS + "/" + erika)).bodyJson();
        contact.extractingPath("$.phoneMobile").isEqualTo("+49 171 7654321");
        contact.extractingPath("$.salutation").isEqualTo("MS");
        contact.extractingPath("$.personalDetails.dateOfBirth").isEqualTo("1980-05-17");
        contact.extractingPath("$.addresses[0].address.city").isEqualTo("Leipzig");
        contact.extractingPath("$.addresses[0].type").isEqualTo("CURRENT");
        assertThat(get(manager, CONTACTS + "?q=Doppelt")).bodyJson().extractingPath("$.totalItems").isEqualTo(1);
        assertThat(database.asOwner().fetchCount(CONTACT_ADDRESS, CONTACT_ADDRESS.TENANT_ID.eq(tenant)))
                .isEqualTo(1);
    }

    @Test
    void readsWindows1252AndExcelFiles() {
        String text = "Nachname;Ort;Straße;Hausnummer;PLZ\nMüller;Köln;Weg;1;50667\n";
        var csv = assertThat(upload(clerk, "/import/check", file(text, Charset.forName("windows-1252")),
                List.of("LAST_NAME:0", "CITY:1", "STREET:2", "HOUSE_NUMBER:3", "ZIP_CODE:4"), List.of()))
                .hasStatusOk().bodyJson();
        csv.extractingPath("$.rows[0].name").isEqualTo("Müller");
        csv.extractingPath("$.valid").isEqualTo(1);

        byte[] excel = new ImportTable(List.of("Nachname", "PLZ", "Geburtsdatum"),
                List.of(List.of("Schulz", "01067", "29358"))).toExcel("Kontakte");
        var xlsx = assertThat(upload(clerk, "/import", new MockMultipartFile("file", "contacts.xlsx",
                "application/octet-stream", excel), List.of("LAST_NAME:0", "DATE_OF_BIRTH:2"), List.of()))
                .hasStatusOk().bodyJson();
        xlsx.extractingPath("$.created").isEqualTo(1);
        // Excel serial number 29358 = 17 May 1980.
        assertThat(get(manager, CONTACTS + "/" + idOfName("Schulz"))).bodyJson()
                .extractingPath("$.personalDetails.dateOfBirth").isEqualTo("1980-05-17");
    }

    @Test
    void rejectsTooManyRowsUnreadableFilesAndMissingNameColumns() {
        StringBuilder big = new StringBuilder("Nachname\n");
        for (int i = 0; i <= ImportTable.MAX_ROWS; i++) {
            big.append("Name").append(i).append('\n');
        }
        assertThat(upload(clerk, "/import/columns", file(big.toString(), StandardCharsets.UTF_8), List.of(),
                List.of())).hasStatus(HttpStatus.BAD_REQUEST).bodyJson().extractingPath("$.errors[0].code")
                .isEqualTo("TooManyRows");
        assertThat(upload(clerk, "/import/columns", file("Nachname\n", StandardCharsets.UTF_8), List.of(),
                List.of())).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(upload(clerk, "/import/check", file(CSV, StandardCharsets.UTF_8), List.of("EMAIL:4"),
                List.of())).hasStatus(HttpStatus.BAD_REQUEST).bodyJson().extractingPath("$.errors[0].code")
                .isEqualTo("NameColumnRequired");
        assertThat(upload(clerk, "/import/check", file(CSV, StandardCharsets.UTF_8), List.of("LAST_NAME:99"),
                List.of())).hasStatus(HttpStatus.BAD_REQUEST);
    }

    @Test
    void exportsTheFilteredListWithSensitiveDataOnlyOnRequestAndRecordsTheExport() throws Exception {
        assertThat(post(manager, CONTACTS, """
                {"kind": "PERSON", "lastName": "Formel", "firstName": "Fritz", "phoneMobile": "0171 1234567",
                 "description": "=HYPERLINK(\\"http://x\\")",
                 "personalDetails": {"dateOfBirth": "1970-01-02", "nationality": "AT"}}
                """).exchange()).hasStatus(HttpStatus.CREATED);

        MvcTestResult plain = get(manager, CONTACTS + "/export?format=CSV&language=de&q=Formel").exchange();
        assertThat(plain).hasStatusOk();
        assertThat(plain.getResponse().getHeader(HttpHeaders.CONTENT_DISPOSITION)).contains("contacts-")
                .contains(".csv");
        String csv = new String(plain.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8);
        assertThat(csv).startsWith("﻿Art;Anrede;Titel;Vorname;Nachname").doesNotContain("Geburtsdatum")
                .doesNotContain("1970-01-02").contains("Formel").contains("'+49 171 1234567")
                .contains("'=HYPERLINK");

        String sensitive = new String(get(manager, CONTACTS + "/export?sensitive=true&q=Formel").exchange()
                .getResponse().getContentAsByteArray(), StandardCharsets.UTF_8);
        assertThat(sensitive).contains("Date of birth").contains("1970-01-02").contains("AT");

        MvcTestResult excel = get(manager, CONTACTS + "/export?format=XLSX").exchange();
        assertThat(excel).hasStatusOk();
        assertThat(ImportTable.read(excel.getResponse().getContentAsByteArray()).rows()).hasSize(2);

        assertThat(database.asOwner().select(CONTACT_EXPORT.CONTACT_COUNT, CONTACT_EXPORT.SENSITIVE)
                .from(CONTACT_EXPORT).where(CONTACT_EXPORT.TENANT_ID.eq(tenant)).orderBy(CONTACT_EXPORT.ID)
                .fetch(r -> r.value1() + ":" + r.value2())).containsExactly("1:false", "1:true", "2:false");
    }

    @Test
    void onlyPermittedRolesImportAndExport() {
        assertThat(get(clerk, CONTACTS + "/export").exchange()).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(upload(accountant, "/import/columns", file(CSV, StandardCharsets.UTF_8), List.of(), List.of()))
                .hasStatus(HttpStatus.FORBIDDEN);
        TestUser reader = database.createUser(tenant, "READONLY");
        assertThat(get(reader, CONTACTS + "/export").exchange()).hasStatus(HttpStatus.FORBIDDEN);
    }

    @Test
    void filtersByServiceProviderAndOwner() {
        long plumber = id(post(manager, CONTACTS, """
                {"kind": "COMPANY", "companyName": "Rohr Frei GmbH", "serviceProvider": true,
                 "trades": ["Sanitär/Heizung"]}
                """).exchange());
        long owner = id(post(manager, CONTACTS, "{\"kind\": \"PERSON\", \"lastName\": \"Eigner\"}").exchange());
        long property = id(post(manager, "/api/v1/properties", """
                {"name": "Lindenhof", "address": {"street": "Lindenstraße", "houseNumber": "12",
                 "zipCode": "10969", "city": "Berlin"}}
                """).exchange());
        assertThat(post(manager, "/api/v1/properties/" + property + "/ownerships", """
                {"ownerContactId": %d, "shareNumerator": 1, "shareDenominator": 1}
                """.formatted(owner)).exchange()).hasStatus(HttpStatus.CREATED);

        assertThat(get(manager, CONTACTS + "/" + plumber)).bodyJson().extractingPath("$.trades")
                .asArray().containsExactly("Sanitär/Heizung");
        assertThat(get(manager, CONTACTS + "?types=SERVICE_PROVIDER")).bodyJson()
                .extractingPath("$.items[*].displayName").asArray().containsExactly("Rohr Frei GmbH");
        var owners = assertThat(get(manager, CONTACTS + "?types=OWNER&types=SERVICE_PROVIDER")).bodyJson();
        owners.extractingPath("$.items[*].displayName").asArray().containsExactly("Eigner", "Rohr Frei GmbH");
        owners.extractingPath("$.items[0].types").asArray().containsExactly("OWNER");
        assertThat(get(manager, CONTACTS + "?types=TENANT")).bodyJson().extractingPath("$.totalItems")
                .isEqualTo(0);
        // Trades are kept only for service providers.
        assertThat(post(manager, CONTACTS, """
                {"kind": "PERSON", "lastName": "Ohne", "trades": ["Maler"]}
                """).exchange()).bodyJson().extractingPath("$.trades").asArray().isEmpty();
    }

    @Test
    void theExportFollowsTheTradeFilter() {
        assertThat(post(manager, CONTACTS, """
                {"kind": "COMPANY", "companyName": "Rohr Frei GmbH", "serviceProvider": true, "trades": ["Sanitär"]}
                """).exchange()).hasStatus(HttpStatus.CREATED);
        assertThat(post(manager, CONTACTS, """
                {"kind": "COMPANY", "companyName": "Pinsel und Rolle", "serviceProvider": true, "trades": ["Maler"]}
                """).exchange()).hasStatus(HttpStatus.CREATED);

        assertThat(get(manager, CONTACTS + "?trade=Maler")).bodyJson().extractingPath("$.items[*].displayName")
                .asArray().containsExactly("Pinsel und Rolle");
        MvcTestResult export = get(manager, CONTACTS + "/export?format=CSV&trade=Maler").exchange();
        assertThat(export).hasStatusOk();
        String csv = new String(export.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8);
        assertThat(csv).contains("Pinsel und Rolle").doesNotContain("Rohr Frei");
    }

    private static List<String> mapping() {
        return List.of("SALUTATION:0", "FIRST_NAME:1", "LAST_NAME:2", "COMPANY_NAME:3", "EMAIL:4", "PHONE_MOBILE:5",
                "STREET:6", "HOUSE_NUMBER:7", "ZIP_CODE:8", "CITY:9", "DATE_OF_BIRTH:10", "SERVICE_PROVIDER:11",
                "TRADE:12");
    }

    private static MockMultipartFile file(String content, Charset charset) {
        return new MockMultipartFile("file", "contacts.csv", "text/csv", content.getBytes(charset));
    }

    private MvcTestResult upload(TestUser user, String path, MockMultipartFile file, List<String> mapping,
            List<Integer> duplicates) {
        var request = mvc.post().uri(CONTACTS + path).header(HttpHeaders.AUTHORIZATION, bearer(user)).multipart()
                .file(file);
        List<String> rows = new ArrayList<>();
        duplicates.forEach(d -> rows.add(String.valueOf(d)));
        if (!mapping.isEmpty()) {
            request = request.param("mapping", mapping.toArray(String[]::new));
        }
        if (!rows.isEmpty()) {
            request = request.param("importDuplicates", rows.toArray(String[]::new));
        }
        return request.exchange();
    }

    private long idOfName(String name) {
        return ((Number) JsonPath.read(body(get(manager, CONTACTS + "?q=" + name).exchange()), "$.items[0].id"))
                .longValue();
    }

    private MockMvcRequestBuilder get(TestUser user, String uri) {
        return mvc.get().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer(user));
    }

    private MockMvcRequestBuilder post(TestUser user, String uri, String json) {
        return mvc.post().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer(user))
                .contentType(MediaType.APPLICATION_JSON).content(json);
    }

    private String bearer(TestUser user) {
        return "Bearer " + tokens.forSubject(user.subject());
    }

    private static long id(MvcTestResult result) {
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
}
