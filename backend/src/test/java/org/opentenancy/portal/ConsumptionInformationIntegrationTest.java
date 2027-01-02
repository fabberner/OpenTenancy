package org.opentenancy.portal;

import static org.opentenancy.jooq.Tables.CONSUMPTION_INFORMATION;
import static org.opentenancy.jooq.Tables.NOTIFICATION;
import static org.opentenancy.jooq.Tables.OUTGOING_EMAIL;
import static org.opentenancy.portal.PortalFixture.body;
import static org.opentenancy.portal.PortalFixture.id;
import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.List;

import com.jayway.jsonpath.JsonPath;
import org.opentenancy.IntegrationTest;
import org.opentenancy.TestDatabase;
import org.opentenancy.TestDatabase.TestUser;
import org.opentenancy.TestJwtConfiguration.TestTokens;
import org.opentenancy.metering.BvedStub;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.opentenancy.shared.jobs.NightlyJob;
import org.opentenancy.shared.jobs.NightlyJobs;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * Monthly consumption information (requirement 183, decisions 522–525): fetched from a stub of the bved web service
 * 1.2.1 with Basic and OAuth2, imported from a file, mapped, sent by portal, email or letter and shown in the portal.
 */
@IntegrationTest
class ConsumptionInformationIntegrationTest {

    /** The previous month, the information month. Per test, not static, because of runs across midnight. */
    private final YearMonth month = YearMonth.now(ZoneId.of("Europe/Berlin")).minusMonths(1);

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private TestDatabase database;

    @Autowired
    private TestTokens tokens;

    @Autowired
    private NightlyJobs nightly;

    @Autowired
    private List<NightlyJob> jobs;

    private PortalFixture fixture;
    private TestUser admin;
    private BvedStub stub;
    private long paul;

    @BeforeEach
    void setUp() throws Exception {
        fixture = new PortalFixture(mvc, database, tokens);
        admin = database.createUser(fixture.tenant, "ADMIN");
        paul = id(fixture.post(fixture.manager, "/api/v1/contacts", """
                {"kind": "PERSON", "salutation": "MR", "firstName": "Paul", "lastName": "Becker",
                 "email": "paul@example.com"}
                """));
        fixture.lease(paul, fixture.flat3, month.minusYears(2).atDay(1), null);
        // Hand example of MonthlyInformationTest: 412.5 kWh, previous month 275, previous year 450, average 500.
        stub = new BvedStub()
                .period(month.toString(), "2026-12-02T03:00:00Z", residential("412.5", "500", "3.2"))
                .period(month.minusMonths(1).toString(), "2026-11-02T03:00:00Z", residential("275", "300", "3.0"))
                .period(month.minusYears(1).toString(), "2025-12-02T03:00:00Z", residential("450", "520", "3.1"));
    }

    @AfterEach
    void stop() {
        stub.close();
    }

    private static String residential(String heating, String benchmark, String water) {
        return """
                [{"reference": {"mscnumber": "0003", "pmnumber": "WE 03"},
                  "consumptions": [
                    {"service": "HEATING", "unitofmeasure": "KWH", "amount": %s, "converted": false,
                     "estimated": false, "errors": false, "remarkcodes": []},
                    {"service": "COLD_WATER", "unitofmeasure": "M3", "amount": %s, "converted": false,
                     "estimated": false, "errors": false}],
                  "benchmarks": [{"service": "HEATING", "unitofmeasure": "KWH", "amount": %s}]},
                 {"reference": {"mscnumber": "0099"},
                  "consumptions": [{"service": "HEATING", "unitofmeasure": "KWH", "converted": false,
                     "estimated": false, "errors": true, "remarkcodes": ["NO_RADIO_EQUIPMENT"]}]}]
                """.formatted(heating, water, benchmark);
    }

    @Test
    void basicAccessFetchesMapsSendsByEmailAndShowsThePortal() {
        long service = id(fixture.post(admin, "/api/v1/metering-services", """
                {"name": "Messdienst Nord", "authType": "BASIC", "baseUrl": "%s", "username": "%s",
                 "secret": "%s"}
                """.formatted(stub.baseUrl(), BvedStub.USER, BvedStub.PASSWORD)));
        assertThat(fixture.get(admin, "/api/v1/metering-services")).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$[0].secretStored").isEqualTo(true);
            json.assertThat().extractingPath("$[0].authType").isEqualTo("BASIC");
        });
        assertThat(body(fixture.get(admin, "/api/v1/metering-services"))).doesNotContain(BvedStub.PASSWORD);
        assertThat(fixture.post(fixture.manager, "/api/v1/metering-services/" + service + "/test", "{}"))
                .hasStatusOk().bodyJson().extractingPath("$.billingUnits").isEqualTo(1);

        assertThat(fixture.post(fixture.manager, "/api/v1/metering-services/" + service + "/fetch", "{}"))
                .hasStatusOk().bodyJson().satisfies(json -> {
                    json.assertThat().extractingPath("$.billingUnits").isEqualTo(1);
                    json.assertThat().extractingPath("$.values").isEqualTo(9);
                    json.assertThat().extractingPath("$.unmapped").isEqualTo(1);
                });
        // The billing unit was assigned by our number (the property's name), WE 03 by its number.
        String units = body(fixture.get(fixture.manager, "/api/v1/metering-services/" + service + "/billing-units"));
        assertThat((Integer) JsonPath.read(units, "$[0].propertyId")).isEqualTo((int) fixture.propertyId);
        assertThat(JsonPath.<List<Integer>>read(units, "$[0].residentialUnits[?(@.mscNumber == '0003')].unitId"))
                .containsExactly((int) fixture.flat3);
        assertThat(JsonPath.<List<List<String>>>read(units,
                "$[0].residentialUnits[?(@.mscNumber == '0099')].remarkCodes")).containsExactly(
                        List.of("NO_RADIO_EQUIPMENT"));
        // Unchanged periods are not fetched again.
        int requests = stub.periodRequests();
        assertThat(fixture.post(fixture.manager, "/api/v1/metering-services/" + service + "/fetch", "{}"))
                .bodyJson().extractingPath("$.values").isEqualTo(0);
        assertThat(stub.periodRequests()).isEqualTo(requests);

        assertThat(fixture.get(fixture.manager, "/api/v1/units/" + fixture.flat3 + "/consumption")).bodyJson()
                .extractingPath("$.months").asArray().hasSize(6);

        // Paul has no portal account but an email address: the information goes by email with its PDF.
        assertThat(fixture.post(fixture.manager, "/api/v1/consumption-information/generate?month=" + month, "{}"))
                .hasStatusOk().bodyJson().extractingPath("$.email").isEqualTo(1);
        assertThat(database.asOwner().fetchCount(OUTGOING_EMAIL, OUTGOING_EMAIL.TENANT_ID.eq(fixture.tenant),
                OUTGOING_EMAIL.SOURCE.eq("CONSUMPTION"))).isEqualTo(1);
        // Generating again creates nothing.
        assertThat(fixture.post(fixture.manager, "/api/v1/consumption-information/generate?month=" + month, "{}"))
                .bodyJson().extractingPath("$.email").isEqualTo(0);

        String login = fixture.portalLogin(paul);
        String months = body(fixture.get(login, "/api/v1/portal/consumption"));
        assertThat((String) JsonPath.read(months, "$[0].period")).isEqualTo(month.toString());
        assertThat((String) JsonPath.read(months, "$[0].unitName")).isEqualTo("WE 03");
        assertThat((Integer) JsonPath.read(months, "$[0].lines[0].changeToPreviousMonth")).isEqualTo(50);
        assertThat((Integer) JsonPath.read(months, "$[0].lines[0].changeToPreviousYear")).isEqualTo(-8);
        assertThat((Integer) JsonPath.read(months, "$[0].lines[0].changeToBenchmark")).isEqualTo(-18);
        assertThat((Integer) JsonPath.read(months, "$[0].documentId")).isNotNull();
        // Jonas' lease started this month: no month of his unit is his.
        assertThat(fixture.get(fixture.portalLogin(fixture.jonas), "/api/v1/portal/consumption")).bodyJson()
                .extractingPath("$").asArray().isEmpty();
    }

    @Test
    void portalUsersGetTheInformationAsSharedDocumentWithANotification() {
        long service = id(fixture.post(admin, "/api/v1/metering-services", """
                {"name": "Messdienst Nord", "authType": "BASIC", "baseUrl": "%s", "username": "%s",
                 "secret": "%s"}
                """.formatted(stub.baseUrl(), BvedStub.USER, BvedStub.PASSWORD)));
        assertThat(fixture.post(fixture.manager, "/api/v1/metering-services/" + service + "/fetch", "{}"))
                .hasStatusOk();
        String login = fixture.portalLogin(paul);

        assertThat(fixture.post(fixture.manager, "/api/v1/consumption-information/generate?month=" + month, "{}"))
                .hasStatusOk().bodyJson().satisfies(json -> {
                    json.assertThat().extractingPath("$.portal").isEqualTo(1);
                    json.assertThat().extractingPath("$.email").isEqualTo(0);
                });
        long document = ((Number) JsonPath.read(body(fixture.get(login, "/api/v1/portal/consumption")),
                "$[0].documentId")).longValue();
        assertThat(body(fixture.get(login, "/api/v1/portal/documents"))).contains("\"id\":" + document);
        assertThat(fixture.get(login, "/api/v1/portal/documents/" + document + "/content")).hasStatusOk();
        assertThat(body(fixture.get(login, "/api/v1/portal/notifications"))).contains("PORTAL_DOCUMENT");
        assertThat(fixture.get(fixture.manager, "/api/v1/units/" + fixture.flat3 + "/consumption")).bodyJson()
                .extractingPath("$.sent[0].channel").isEqualTo("PORTAL");
    }

    @Test
    void theStoredSecretGoesOnlyToTheAddressesItWasEnteredFor() {
        long service = id(fixture.post(admin, "/api/v1/metering-services", """
                {"name": "Messdienst West", "authType": "BASIC", "baseUrl": "%s", "username": "%s",
                 "secret": "%s"}
                """.formatted(stub.baseUrl(), BvedStub.USER, BvedStub.PASSWORD)));
        String change = """
                {"name": "Messdienst West", "authType": "BASIC", "baseUrl": "%s", "username": "%s",
                 "secret": "", "version": 0}
                """;

        assertThat(fixture.put(admin, "/api/v1/metering-services/" + service,
                change.formatted("https://other.example.com/eed", BvedStub.USER))).hasStatus(HttpStatus.BAD_REQUEST)
                .bodyJson().extractingPath("$.errors[0].field").isEqualTo("secret");
        assertThat(fixture.put(admin, "/api/v1/metering-services/" + service,
                change.formatted(stub.baseUrl(), "renamed"))).hasStatusOk();
    }

    @Test
    void oauthAccessUsesOneTokenAndWrongCredentialsAreNamed() {
        long service = id(fixture.post(admin, "/api/v1/metering-services", """
                {"name": "Messdienst Süd", "authType": "OAUTH2", "baseUrl": "%s", "tokenUrl": "%s",
                 "clientId": "%s", "secret": "%s"}
                """.formatted(stub.baseUrl(), stub.tokenUrl(), BvedStub.CLIENT_ID, BvedStub.CLIENT_SECRET)));
        assertThat(fixture.post(fixture.manager, "/api/v1/metering-services/" + service + "/test", "{}"))
                .hasStatusOk();
        assertThat(fixture.post(fixture.manager, "/api/v1/metering-services/" + service + "/fetch", "{}"))
                .hasStatusOk().bodyJson().extractingPath("$.values").isEqualTo(9);
        assertThat(stub.tokenRequests()).isEqualTo(1);

        // Managers may not change accesses; a wrong secret is refused and counted, the third failure notifies.
        String wrong = """
                {"name": "Messdienst Süd", "authType": "OAUTH2", "baseUrl": "%s", "tokenUrl": "%s",
                 "clientId": "%s", "secret": "wrong", "version": 0}
                """.formatted(stub.baseUrl(), stub.tokenUrl(), BvedStub.CLIENT_ID);
        assertThat(fixture.put(fixture.manager, "/api/v1/metering-services/" + service, wrong))
                .hasStatus(HttpStatus.FORBIDDEN);
        int version = JsonPath.read(body(fixture.get(admin, "/api/v1/metering-services")), "$[0].version");
        assertThat(fixture.put(admin, "/api/v1/metering-services/" + service,
                wrong.replace("\"version\": 0", "\"version\": " + version))).hasStatusOk();
        for (int i = 0; i < 3; i++) {
            assertThat(fixture.post(fixture.manager, "/api/v1/metering-services/" + service + "/fetch", "{}"))
                    .hasStatus(HttpStatus.CONFLICT).bodyJson().extractingPath("$.code")
                    .isEqualTo("METERING_AUTHENTICATION");
        }
        assertThat(fixture.get(admin, "/api/v1/metering-services")).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$[0].failures").isEqualTo(3);
            json.assertThat().extractingPath("$[0].lastProblem").isEqualTo("UNAUTHORIZED");
        });
        assertThat(body(fixture.get(admin, "/api/v1/notifications"))).contains("METERING_FAILED");
        // Only HTTPS addresses (the test installation allows HTTP for the stub).
        assertThat(fixture.post(admin, "/api/v1/metering-services", """
                {"name": "X", "authType": "BASIC", "baseUrl": "ftp://example.com", "username": "u", "secret": "s"}
                """)).hasStatus(HttpStatus.BAD_REQUEST);
    }

    @Test
    void aFileWithAProfileStoresTheSameDataAndLettersAreCollected() {
        // Mia has neither portal access nor email: her information is a letter.
        long flat4 = fixture.unit("WE 04");
        long leaseMia = fixture.lease(fixture.mia, flat4, month.minusYears(2).atDay(1), null);
        long service = id(fixture.post(admin, "/api/v1/metering-services",
                "{\"name\": \"Messdienst Datei\", \"authType\": \"FILE\"}"));
        String csv = """
                Liegenschaft;Nutzeinheit;Monat;Dienst;Verbrauch;Einheit;Durchschnitt
                4711;0004;%s;Heizung;412,5;kWh;500
                4711;0004;%s;Heizung;275;kWh;300
                4711;0004;%s;Heizung;450;kWh;520
                4711;0004;%s;Wärme;x;kWh;
                """.formatted(month, month.minusMonths(1), month.minusYears(1), month);
        byte[] file = csv.getBytes(StandardCharsets.UTF_8);
        assertThat(upload(fixture.manager, "/api/v1/metering-services/" + service + "/file-preview", file, ""))
                .hasStatusOk().bodyJson().extractingPath("$.headers").asArray().hasSize(7);
        MvcTestResult imported = upload(fixture.manager, "/api/v1/metering-services/" + service + "/file", file,
                "?billingUnit=Liegenschaft&residentialUnit=Nutzeinheit&month=Monat&service=Dienst"
                        + "&amount=Verbrauch&unit=Einheit&benchmark=Durchschnitt");
        assertThat(imported).hasStatusOk().bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.values").isEqualTo(3);
            json.assertThat().extractingPath("$.problems[0].row").isEqualTo(4);
            json.assertThat().extractingPath("$.problems[0].code").isEqualTo("AMOUNT");
            json.assertThat().extractingPath("$.unmapped").isEqualTo(1);
        });
        assertThat(fixture.get(admin, "/api/v1/metering-services")).bodyJson()
                .extractingPath("$[0].fileProfile.month").isEqualTo("Monat");

        // Without our numbers in the file the units are assigned by hand.
        String units = body(fixture.get(fixture.manager, "/api/v1/metering-services/" + service + "/billing-units"));
        long billingUnit = ((Number) JsonPath.read(units, "$[0].id")).longValue();
        long residential = ((Number) JsonPath.read(units, "$[0].residentialUnits[0].id")).longValue();
        assertThat(fixture.put(fixture.manager, "/api/v1/metering-residential-units/" + residential,
                "{\"unitId\": " + flat4 + ", \"version\": 0}")).hasStatus(HttpStatus.CONFLICT)
                .bodyJson().extractingPath("$.code").isEqualTo("METERING_NOT_MAPPED");
        assertThat(fixture.put(fixture.manager, "/api/v1/metering-billing-units/" + billingUnit,
                "{\"propertyId\": " + fixture.propertyId + ", \"version\": 0}")).hasStatusOk();
        assertThat(fixture.put(fixture.manager, "/api/v1/metering-residential-units/" + residential,
                "{\"unitId\": " + flat4 + ", \"version\": 0}")).hasStatusOk();
        assertThat(fixture.get(fixture.manager, "/api/v1/properties/" + fixture.propertyId + "/consumption"))
                .bodyJson().satisfies(json -> {
                    json.assertThat().extractingPath("$[?(@.unitName == 'WE 04')].mapped").asArray()
                            .containsExactly(true);
                    json.assertThat().extractingPath("$[?(@.unitName == 'WE 01')].mapped").asArray()
                            .containsExactly(false);
                });

        assertThat(fixture.post(fixture.manager, "/api/v1/consumption-information/generate?month=" + month, "{}"))
                .hasStatusOk().bodyJson().satisfies(json -> {
                    json.assertThat().extractingPath("$.email").isEqualTo(0);
                    json.assertThat().extractingPath("$.letter").isEqualTo(1);
                });
        assertThat(database.asOwner().fetchCount(CONSUMPTION_INFORMATION,
                CONSUMPTION_INFORMATION.LEASE_ID.eq(leaseMia), CONSUMPTION_INFORMATION.CHANNEL.eq("LETTER")))
                .isEqualTo(1);
        MvcTestResult letters = fixture.get(fixture.manager, "/api/v1/consumption-information/letters?month="
                + month);
        assertThat(letters).hasStatusOk();
        assertThat(new String(letters.getResponse().getContentAsByteArray(), 0, 5, StandardCharsets.US_ASCII))
                .isEqualTo("%PDF-");

        // Created by the nightly job, somebody has to be told that there is a letter to send (decision 599).
        database.asOwner().deleteFrom(CONSUMPTION_INFORMATION).where(CONSUMPTION_INFORMATION.LEASE_ID.eq(leaseMia))
                .execute();
        NightlyJob job = jobs.stream().filter(j -> j.name().equals("metering-consumption")).findFirst().orElseThrow();
        nightly.runNow(job);
        nightly.runNow(job);
        assertThat(database.asOwner().select(NOTIFICATION.PARAMS).from(NOTIFICATION)
                .where(NOTIFICATION.TENANT_ID.eq(admin.tenantId()), NOTIFICATION.KIND.eq("CONSUMPTION_BY_POST"),
                        NOTIFICATION.USER_ID.eq(admin.userId()))
                .fetch(n -> n.value1().data().replace(" ", ""))).containsExactly("{\"count\":\"1\"}");
    }

    private MvcTestResult upload(TestUser user, String uri, byte[] content, String query) {
        return mvc.post().uri(uri + query).header(HttpHeaders.AUTHORIZATION, fixture.bearer(user.subject()))
                .multipart().file(new MockMultipartFile("file", "verbrauch.csv", MediaType.TEXT_PLAIN_VALUE, content))
                .exchange();
    }
}
