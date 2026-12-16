package org.opentenancy.property;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import org.opentenancy.IntegrationTest;
import org.opentenancy.TestDatabase;
import org.opentenancy.TestDatabase.TestUser;
import org.opentenancy.TestJwtConfiguration.TestTokens;
import org.opentenancy.shared.importing.ImportTable;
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
 * Requirement 096: properties, buildings and units from CSV and Excel; existing records are skipped, new buildings
 * and units are added to existing properties, invalid rows are listed with field and reason, one transaction.
 */
@IntegrationTest
class PropertyImportIntegrationTest {

    private static final String HEADER = "Objekt;Straße;Hausnummer;PLZ;Ort;Gebäude;Wohnung;Art;Lage;Wohnfläche;"
            + "Zimmer;Baujahr\n";

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private TestDatabase database;

    @Autowired
    private TestTokens tokens;

    private long tenant;
    private TestUser manager;

    @BeforeEach
    void setUp() {
        tenant = database.createOrganization("Import " + UUID.randomUUID());
        manager = database.createUser(tenant, "MANAGER");
    }

    private MvcTestResult send(TestUser user, String uri, byte[] content, String name, List<String> mapping) {
        var request = mvc.post().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer(user)).multipart()
                .file(new MockMultipartFile("file", name, "application/octet-stream", content));
        for (String m : mapping) {
            request = request.param("mapping", m);
        }
        return request.exchange();
    }

    /** The proposal of the columns as mapping parameters. */
    private List<String> mapping(byte[] content, String name) {
        String body = body(send(manager, "/api/v1/properties/import/columns", content, name, List.of()));
        Map<String, Integer> proposal = JsonPath.read(body, "$.proposal");
        return proposal.entrySet().stream().map(e -> e.getKey() + ":" + e.getValue()).toList();
    }

    private static byte[] csv(String rows) {
        return (HEADER + rows).getBytes(StandardCharsets.UTF_8);
    }

    @Test
    void germanColumnsAreMappedAndTwoPropertiesWithBuildingsAndUnitsAreCreated() {
        byte[] file = csv("""
                Lindenhof;Lindenstraße;12;10969;Berlin;Haus A;WE 01;Wohnung;EG;72,5;2,5;1998
                Lindenhof;Lindenstraße;12;10969;Berlin;Haus A;WE 02;Wohnung;1. OG;64;2;1998
                Lindenhof;Lindenstraße;12;10969;Berlin;Haus B;WE 03;Wohnung;EG;80;3;2001
                Lindenhof;Lindenstraße;12;10969;Berlin;Haus B;TG 01;Stellplatz;;;;2001
                Gartenhaus;Gartenweg;3;04109;Leipzig;;Laden 1;Gewerbe;EG;120;;
                """);
        List<String> mapping = mapping(file, "objekte.csv");
        assertThat(mapping).contains("PROPERTY_NAME:0", "STREET:1", "UNIT_NAME:6", "UNIT_TYPE:7", "AREA:9",
                "ROOMS:10", "YEAR_OF_CONSTRUCTION:11");

        String check = body(send(manager, "/api/v1/properties/import/check", file, "objekte.csv", mapping));
        assertThat(JsonPath.<Integer>read(check, "$.newProperties")).isEqualTo(2);
        assertThat(JsonPath.<Integer>read(check, "$.newBuildings")).isEqualTo(3);
        assertThat(JsonPath.<Integer>read(check, "$.newUnits")).isEqualTo(5);
        assertThat(JsonPath.<Integer>read(check, "$.invalid")).isZero();

        String result = body(send(manager, "/api/v1/properties/import", file, "objekte.csv", mapping));
        assertThat(JsonPath.<Integer>read(result, "$.properties")).isEqualTo(2);
        assertThat(JsonPath.<Integer>read(result, "$.buildings")).isEqualTo(3);
        assertThat(JsonPath.<Integer>read(result, "$.units")).isEqualTo(5);

        long lindenhof = propertyId("Lindenhof");
        String property = body(get(manager, "/api/v1/properties/" + lindenhof));
        assertThat(JsonPath.<List<String>>read(property, "$.buildings[*].name")).containsExactly("Haus A", "Haus B");
        assertThat(JsonPath.<List<Integer>>read(property, "$.buildings[*].yearOfConstruction"))
                .containsExactly(1998, 2001);
        String units = body(get(manager, "/api/v1/properties/" + lindenhof + "/units"));
        assertThat(JsonPath.<List<String>>read(units, "$[*].name")).containsExactlyInAnyOrder("WE 01", "WE 02",
                "WE 03", "TG 01");
        assertThat(JsonPath.<List<Double>>read(units, "$[?(@.name == 'WE 01')].areaSqm")).containsExactly(72.5);
        assertThat(JsonPath.<List<Double>>read(units, "$[?(@.name == 'WE 01')].numberOfRooms")).containsExactly(2.5);
        // Without a building column the first building is named like the property.
        assertThat(JsonPath.<List<String>>read(body(get(manager, "/api/v1/properties/" + propertyId("Gartenhaus"))),
                "$.buildings[*].name")).containsExactly("Gartenhaus");
    }

    @Test
    void existingRecordsAreSkippedAndNewUnitsAddedToThem() {
        byte[] first = csv("Lindenhof;Lindenstraße;12;10969;Berlin;Haus A;WE 01;Wohnung;EG;72;2;1998\n");
        List<String> mapping = mapping(first, "a.csv");
        assertThat(send(manager, "/api/v1/properties/import", first, "a.csv", mapping)).hasStatusOk();
        long lindenhof = propertyId("Lindenhof");
        int version = JsonPath.read(body(get(manager, "/api/v1/properties/" + lindenhof)), "$.version");

        // Same name with another address, and the same address under another name: both the existing property.
        byte[] second = csv("""
                Lindenhof;Lindenstraße;12;10969;Berlin;Haus A;WE 01;Wohnung;EG;99;4;1998
                LINDENHOF;Lindenstraße;12;10969;Berlin;Haus A;WE 02;Wohnung;1. OG;64;2;1998
                Wohnanlage Linde;Lindenstraße;12;10969;Berlin;Haus C;WE 05;Wohnung;DG;50;2;2010
                """);
        String check = body(send(manager, "/api/v1/properties/import/check", second, "b.csv", mapping));
        assertThat(JsonPath.<List<String>>read(check, "$.rows[*].status")).containsExactly("EXISTING", "NEW", "NEW");
        assertThat(JsonPath.<Integer>read(check, "$.newProperties")).isZero();
        assertThat(JsonPath.<Integer>read(check, "$.newBuildings")).isEqualTo(1);

        String result = body(send(manager, "/api/v1/properties/import", second, "b.csv", mapping));
        assertThat(JsonPath.<Integer>read(result, "$.units")).isEqualTo(2);
        assertThat(JsonPath.<Integer>read(result, "$.skipped")).isEqualTo(1);
        String units = body(get(manager, "/api/v1/properties/" + lindenhof + "/units"));
        assertThat(JsonPath.<List<String>>read(units, "$[*].name")).containsExactlyInAnyOrder("WE 01", "WE 02",
                "WE 05");
        // The existing unit and property are not changed.
        assertThat(JsonPath.<List<Double>>read(units, "$[?(@.name == 'WE 01')].areaSqm")).containsExactly(72.0);
        assertThat(JsonPath.<Integer>read(body(get(manager, "/api/v1/properties/" + lindenhof)), "$.version"))
                .isEqualTo(version);
    }

    @Test
    void invalidRowsAreListedWithFieldAndReason() {
        byte[] file = csv("""
                Lindenhof;Lindenstraße;12;10969;Berlin;Haus A;WE 01;Wohnung;EG;;2;1998
                Lindenhof;Lindenstraße;12;10969;Berlin;Haus A;WE 02;Wohnung;EG;60;2,3;1998
                Lindenhof;Lindenstraße;14;10969;Berlin;Haus A;WE 03;Wohnung;EG;60;2;1998
                Lindenhof;Lindenstraße;12;10969;Berlin;Haus A;WE 02;Wohnung;EG;60;2;1998
                Neubau;Weg;1;123;Berlin;;WE 01;Schloss;;;;
                """);
        List<String> mapping = mapping(file, "x.csv");
        String check = body(send(manager, "/api/v1/properties/import/check", file, "x.csv", mapping));

        assertThat(JsonPath.<List<String>>read(check, "$.rows[*].status")).containsExactly("INVALID", "INVALID",
                "INVALID", "INVALID", "INVALID");
        assertThat(JsonPath.<List<String>>read(check, "$.rows[0].errors[*].field")).containsExactly("AREA");
        assertThat(JsonPath.<List<String>>read(check, "$.rows[1].errors[*].field")).containsExactly("ROOMS");
        assertThat(JsonPath.<List<String>>read(check, "$.rows[2].errors[*].code")).containsExactly("PropertyDiffers");
        assertThat(JsonPath.<List<Integer>>read(check, "$.rows[2].errors[*].row")).containsExactly(2);
        assertThat(JsonPath.<List<String>>read(check, "$.rows[3].errors[*].code")).containsExactly("DuplicateUnit");
        assertThat(JsonPath.<List<String>>read(check, "$.rows[4].errors[*].field"))
                .contains("UNIT_TYPE", "ZIP_CODE");
        assertThat(JsonPath.<List<String>>read(check, "$.rows[0].values")).contains("Lindenhof");

        // Nothing is created from invalid rows.
        String result = body(send(manager, "/api/v1/properties/import", file, "x.csv", mapping));
        assertThat(JsonPath.<Integer>read(result, "$.units")).isZero();
        assertThat(get(manager, "/api/v1/properties")).bodyJson().extractingPath("$.totalItems").isEqualTo(0);
    }

    @Test
    void theTemplateRoundTripsAndExcelAndWindowsCsvAreRead() {
        MvcTestResult template = get(manager, "/api/v1/properties/import/template?format=XLSX&language=de");
        assertThat(template).hasStatusOk();
        byte[] excel = template.getResponse().getContentAsByteArray();
        List<String> mapping = mapping(excel, "Vorlage.xlsx");
        assertThat(mapping).hasSize(PropertyImportField.values().length);
        String result = body(send(manager, "/api/v1/properties/import", excel, "Vorlage.xlsx", mapping));
        assertThat(JsonPath.<Integer>read(result, "$.properties")).isEqualTo(1);
        assertThat(JsonPath.<Integer>read(result, "$.units")).isEqualTo(3);

        byte[] windows = (HEADER + "Gärtnerei;Mühlweg;5;79100;Freiburg;;Büro 1;Gewerbe;EG;40;;\n")
                .getBytes(Charset.forName("windows-1252"));
        List<String> windowsMapping = mapping(windows, "alt.csv");
        assertThat(body(send(manager, "/api/v1/properties/import/check", windows, "alt.csv", windowsMapping)))
                .contains("Gärtnerei").contains("\"newUnits\":1");
    }

    @Test
    void tooManyRowsMissingColumnsAndPermissionsAreRefused() {
        StringBuilder rows = new StringBuilder(HEADER);
        for (int i = 0; i <= ImportTable.MAX_ROWS; i++) {
            rows.append("A;B;1;10115;Berlin;;WE ").append(i).append(";Wohnung;;50;;\n");
        }
        assertThat(send(manager, "/api/v1/properties/import/columns",
                rows.toString().getBytes(StandardCharsets.UTF_8), "big.csv", List.of()))
                .hasStatus(HttpStatus.BAD_REQUEST);
        byte[] file = csv("Lindenhof;Lindenstraße;12;10969;Berlin;Haus A;WE 01;Wohnung;EG;72;2;1998\n");
        assertThat(send(manager, "/api/v1/properties/import/check", file, "a.csv", List.of("PROPERTY_NAME:0")))
                .hasStatus(HttpStatus.BAD_REQUEST);
        TestUser accountant = database.createUser(tenant, "ACCOUNTANT");
        assertThat(send(accountant, "/api/v1/properties/import", file, "a.csv", mapping(file, "a.csv")))
                .hasStatus(HttpStatus.FORBIDDEN);
        assertThat(get(accountant, "/api/v1/properties/import/template")).hasStatus(HttpStatus.FORBIDDEN);
    }

    private long propertyId(String name) {
        return ((Number) JsonPath.read(body(get(manager, "/api/v1/properties?q=" + name)), "$.items[0].id"))
                .longValue();
    }

    private MvcTestResult get(TestUser user, String uri) {
        return mvc.get().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer(user)).accept(MediaType.ALL).exchange();
    }

    private String bearer(TestUser user) {
        return "Bearer " + tokens.forSubject(user.subject());
    }

    private static String body(MvcTestResult result) {
        assertThat(result.getResponse().getStatus()).isLessThan(300);
        return new String(result.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8);
    }
}
