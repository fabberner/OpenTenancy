package org.opentenancy.portal;

import static org.opentenancy.jooq.Tables.DOCUMENT;
import static org.opentenancy.jooq.Tables.OUTGOING_EMAIL;
import static org.opentenancy.jooq.Tables.PORTAL_ACCOUNT;
import static org.opentenancy.portal.PortalFixture.body;
import static org.opentenancy.portal.PortalFixture.id;
import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.List;

import com.jayway.jsonpath.JsonPath;
import org.opentenancy.IntegrationTest;
import org.opentenancy.TestDatabase;
import org.opentenancy.TestJwtConfiguration.TestTokens;
import org.opentenancy.shared.time.BusinessDays;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * Meter readings by tenants (requirement 060, decisions 179-183): Jonas reports the cold water meter of WE 01 with a
 * photo, the plausibility check warns about a high consumption, the management approves with a correction; reading
 * requests notify the tenants and show the progress per unit; plausible reports are approved in bulk.
 */
@IntegrationTest
class TenantMeterReadingIntegrationTest {

    /** A 1×1 PNG. */
    private static final byte[] PNG = Base64.getDecoder().decode(
            "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg==");

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private TestDatabase database;

    @Autowired
    private TestTokens tokens;

    private PortalFixture a;
    private String jonas;
    private String mia;
    private long water;
    private long serviceMeter;
    private long miaMeter;
    private final LocalDate today = BusinessDays.today();

    @BeforeEach
    void setUp() {
        a = new PortalFixture(mvc, database, tokens);
        jonas = a.portalLogin(a.jonas);
        mia = a.portalLogin(a.mia);
        // Mia has no email in the fixture; notifications go to the email of her login.
        database.asOwner().update(PORTAL_ACCOUNT).set(PORTAL_ACCOUNT.LOGIN_EMAIL, "mia@example.com")
                .where(PORTAL_ACCOUNT.CONTACT_ID.eq(a.mia)).execute();
        water = meter(a.flat1, "KW-0815", false);
        serviceMeter = meter(a.flat1, "HKV-1", true);
        miaMeter = meter(a.flat2, "KW-0816", false);
        // 950.000 m³ a year before the last reading, 1,000.000 m³ ten days before the lease start.
        reading(water, a.start.minusDays(375), "950.000");
        reading(water, a.start.minusDays(10), "1000.000");
    }

    private long meter(long unit, String officialId, boolean readByService) {
        return id(a.post(a.manager, "/api/v1/properties/" + a.propertyId + "/meters", """
                {"unitId": %d, "officialId": "%s", "type": "COLD_WATER", "measurementUnit": "M3",
                 "readByService": %s}
                """.formatted(unit, officialId, readByService)));
    }

    private void reading(long meter, LocalDate date, String value) {
        assertThat(a.post(a.manager, "/api/v1/meters/" + meter + "/readings", """
                {"readingDate": "%s", "value": %s, "reason": "REGULAR"}
                """.formatted(date, value))).hasStatus(HttpStatus.CREATED);
    }

    /** A value with {@code perDay} m³ a day since the last reading. */
    private String value(String perDay) {
        long days = ChronoUnit.DAYS.between(a.start.minusDays(10), today);
        return new BigDecimal("1000.000").add(new BigDecimal(perDay).multiply(BigDecimal.valueOf(days)))
                .setScale(3, RoundingMode.HALF_UP).toPlainString();
    }

    private MvcTestResult report(String login, long lease, String data, int photos) {
        var request = mvc.post().uri("/api/v1/portal/meter-readings")
                .header(HttpHeaders.AUTHORIZATION, a.bearer(login)).multipart();
        for (int i = 0; i < photos; i++) {
            request = request.file(new MockMultipartFile("photos", "zaehler.png", "image/png", PNG));
        }
        return request.param("leaseId", String.valueOf(lease)).param("data", data).exchange();
    }

    private String readings(long meter, String value, boolean confirmed, Long readingRequest) {
        return """
                {"readingRequestId": %s, "readings": [{"meterId": %d, "readingDate": "%s", "value": "%s",
                 "confirmed": %s}]}
                """.formatted(readingRequest, meter, today, value, confirmed);
    }

    @Test
    void aTenantReportsAndTheManagementApprovesWithACorrection() {
        List<Integer> meters = JsonPath.read(body(a.get(jonas, "/api/v1/portal/meters")), "$[*].meterId");
        assertThat(meters).containsExactly((int) water).doesNotContain((int) serviceMeter, (int) miaMeter);

        // About 7.3 times the usual 0.137 m³ a day.
        String high = value("1.000");
        String check = body(a.post(jonas, "/api/v1/portal/meters/check", """
                {"leaseId": %d, "meterId": %d, "readingDate": "%s", "value": %s}
                """.formatted(a.leaseJonas, water, today, high)));
        assertThat(JsonPath.<String>read(check, "$.level")).isEqualTo("HIGH");
        String lower = body(a.post(jonas, "/api/v1/portal/meters/check", """
                {"leaseId": %d, "meterId": %d, "readingDate": "%s", "value": 999}
                """.formatted(a.leaseJonas, water, today)));
        assertThat(JsonPath.<List<String>>read(lower, "$.errors")).containsExactly("LowerThanLastReading");
        assertThat(a.post(mia, "/api/v1/portal/meters/check", """
                {"leaseId": %d, "meterId": %d, "readingDate": "%s", "value": 1001}
                """.formatted(a.leaseJonas, water, today))).hasStatus(HttpStatus.NOT_FOUND);

        assertThat(report(jonas, a.leaseJonas, readings(water, high, false, null), 1))
                .hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(report(jonas, a.leaseJonas, readings(water, high, true, null), 0))
                .hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(report(jonas, a.leaseJonas, readings(miaMeter, "5", true, null), 1))
                .hasStatus(HttpStatus.BAD_REQUEST);
        long request = id(report(jonas, a.leaseJonas, readings(water, high, true, null), 1));
        assertThat(report(jonas, a.leaseJonas, readings(water, high, true, null), 1))
                .hasStatus(HttpStatus.CONFLICT);

        String review = body(a.get(a.manager, "/api/v1/requests/" + request));
        assertThat(JsonPath.<String>read(review, "$.type")).isEqualTo("METER_READING");
        assertThat(JsonPath.<String>read(review, "$.payload.readings[0].level")).isEqualTo("HIGH");
        Number photo = JsonPath.read(review, "$.payload.readings[0].photoDocumentId");
        int version = JsonPath.read(review, "$.version");

        // A corrected value needs a note the tenant sees.
        String corrected = value("0.140");
        assertThat(a.post(a.manager, "/api/v1/requests/" + request + "/decision", """
                {"approve": true, "version": %d, "decision": {"readings": [{"meterId": %d, "value": "%s"}]}}
                """.formatted(version, water, corrected))).hasStatus(HttpStatus.BAD_REQUEST);
        String decided = body(a.post(a.manager, "/api/v1/requests/" + request + "/decision", """
                {"approve": true, "answer": "Ziffer auf dem Foto korrigiert.", "version": %d,
                 "decision": {"readings": [{"meterId": %d, "value": "%s", "note": "Foto: %s"}]}}
                """.formatted(version, water, corrected, corrected)));
        assertThat(JsonPath.<String>read(decided, "$.resultType")).isEqualTo("METER_READINGS");

        String stored = body(a.get(a.manager, "/api/v1/meters/" + water + "/readings"));
        assertThat(JsonPath.<String>read(stored, "$[0].readerType")).isEqualTo("TENANT_PORTAL");
        assertThat(((Number) JsonPath.read(stored, "$[0].value")).doubleValue())
                .isEqualTo(Double.parseDouble(corrected));
        assertThat(((Number) JsonPath.read(stored, "$[0].documentId")).longValue()).isEqualTo(photo.longValue());
        assertThat(((Number) JsonPath.read(stored, "$[0].portalRequestId")).longValue()).isEqualTo(request);
        // The photo moved to the gallery of the unit, without location data (re-encoded).
        var document = database.asOwner().selectFrom(DOCUMENT).where(DOCUMENT.ID.eq(photo.longValue())).fetchSingle();
        assertThat(document.getPortalRequestId()).isNull();
        assertThat(document.getUnitId()).isEqualTo(a.flat1);
        assertThat(document.getPictureType()).isEqualTo("METER");
        assertThat(document.getMimeType()).isEqualTo("image/jpeg");
    }

    /**
     * Requirement 220 (L29) with the reference example: 50.000 m³ in 365 days (0.136986 a day) before; the tenant
     * reports 0.193370 a day (factor about 1.41, usual); a correction to 0.417127 a day (factor about 3.05) needs a
     * confirmation, a correction to 0.165746 a day (factor about 1.21) does not.
     */
    /** A few characters can stand for a number with millions of digits; it must be refused before anything adds it. */
    @Test
    void refusesNumbersOutOfRange() {
        assertThat(a.post(jonas, "/api/v1/portal/meters/check", """
                {"leaseId": %d, "meterId": %d, "readingDate": "%s", "value": 1E+999999}
                """.formatted(a.leaseJonas, water, today))).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(report(jonas, a.leaseJonas, readings(water, "1E+999999", true, null), 1))
                .hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(report(jonas, a.leaseJonas, readings(water, "123456789012", true, null), 1))
                .hasStatus(HttpStatus.BAD_REQUEST);
    }

    @Test
    void aCorrectionThatBecomesUnusualNeedsAConfirmation() {
        long request = id(report(jonas, a.leaseJonas, readings(water, value("0.193370"), false, null), 1));
        int version = JsonPath.read(body(a.get(a.manager, "/api/v1/requests/" + request)), "$.version");
        String unusual = value("0.417127");

        assertThat(decide(request, version, unusual, false)).hasStatus(HttpStatus.BAD_REQUEST).bodyJson()
                .satisfies(json -> {
                    json.assertThat().extractingPath("$.errors[0].field").isEqualTo("decision.readings[0].value");
                    json.assertThat().extractingPath("$.errors[0].code").isEqualTo("UnusualConsumption");
                });
        assertThat(decide(request, version, unusual, true)).hasStatusOk();

        String stored = body(a.get(a.manager, "/api/v1/meters/" + water + "/readings"));
        assertThat(((Number) JsonPath.read(stored, "$[0].value")).doubleValue()).isEqualTo(Double.parseDouble(unusual));
        assertThat(JsonPath.<String>read(stored, "$[0].comment")).isEqualTo("Photo: " + unusual);
    }

    @Test
    void aUsualCorrectionNeedsNoConfirmation() {
        long request = id(report(jonas, a.leaseJonas, readings(water, value("0.193370"), false, null), 1));
        int version = JsonPath.read(body(a.get(a.manager, "/api/v1/requests/" + request)), "$.version");
        String usual = value("0.165746");

        assertThat(decide(request, version, usual, false)).hasStatusOk();
        String stored = body(a.get(a.manager, "/api/v1/meters/" + water + "/readings"));
        assertThat(((Number) JsonPath.read(stored, "$[0].value")).doubleValue()).isEqualTo(Double.parseDouble(usual));
    }

    @Test
    void aReadingOfAMeterReplacedAfterTheReportIsStoredForTheOldMeter() {
        long request = id(report(jonas, a.leaseJonas, readings(water, value("0.137"), false, null), 1));
        assertThat(a.post(a.manager, "/api/v1/properties/" + a.propertyId + "/meters/" + water + "/replacement", """
                {"date": "%s", "finalValue": 5000, "officialId": "KW-0817", "startValue": 0, "version": 0}
                """.formatted(today.plusDays(5)))).hasStatusOk();
        int version = JsonPath.read(body(a.get(a.manager, "/api/v1/requests/" + request)), "$.version");

        assertThat(a.post(a.manager, "/api/v1/requests/" + request + "/decision",
                "{\"approve\": true, \"version\": %d}".formatted(version))).hasStatusOk();
        String stored = body(a.get(a.manager, "/api/v1/meters/" + water + "/readings"));
        assertThat(JsonPath.<String>read(stored, "$[1].readingDate")).isEqualTo(today.toString());
        assertThat(JsonPath.<String>read(stored, "$[1].readerType")).isEqualTo("TENANT_PORTAL");
    }

    private MvcTestResult decide(long request, int version, String value, boolean confirmed) {
        return a.post(a.manager, "/api/v1/requests/" + request + "/decision", """
                {"approve": true, "answer": "Corrected from the photo.", "version": %d,
                 "decision": {"readings": [{"meterId": %d, "value": "%s", "note": "Photo: %s", "confirmed": %s}]}}
                """.formatted(version, water, value, value, confirmed));
    }

    @Test
    void readingRequestsNotifyTheTenantsAndShowTheProgress() {
        // Reading date and deadline lie in the past (a reminder comes only after the deadline); the leases of the
        // fixture start on the first of this month, so on the 1st and 2nd they start a few days earlier here.
        LocalDate readingDate = today.minusDays(2);
        database.asOwner().execute("UPDATE lease SET start_date = LEAST(start_date, DATE '" + readingDate
                + "') WHERE id IN (" + a.leaseJonas + ", " + a.leaseMia + ")");
        String created = body(a.post(a.manager, "/api/v1/properties/" + a.propertyId + "/reading-requests", """
                {"readingDate": "%s", "deadline": "%s", "reason": "REGULAR"}
                """.formatted(readingDate, today.minusDays(1))));
        long readingRequest = ((Number) JsonPath.read(created, "$.id")).longValue();
        // WE 01 and WE 02 have meters the tenants report; WE 03 has none.
        assertThat(JsonPath.<List<String>>read(created, "$.units[*].unitName")).containsExactly("WE 01", "WE 02");
        assertThat(JsonPath.<Integer>read(created, "$.missing")).isEqualTo(2);
        assertThat(emails()).hasSize(2).allSatisfy(text -> assertThat(text).contains("/portal/meter-readings"));
        assertThat(JsonPath.<List<Integer>>read(body(a.get(jonas, "/api/v1/portal/reading-requests")), "$[*].id"))
                .containsExactly((int) readingRequest);

        id(report(jonas, a.leaseJonas, readings(water, value("0.137"), false, readingRequest), 1));
        String progress = body(a.get(a.manager, "/api/v1/reading-requests/" + readingRequest));
        assertThat(JsonPath.<List<String>>read(progress, "$.units[*].progress"))
                .containsExactly("REPORTED", "MISSING");

        // One reminder, to the tenants still missing.
        int version = JsonPath.read(progress, "$.version");
        assertThat(a.post(a.manager, "/api/v1/reading-requests/" + readingRequest + "/reminder",
                "{\"version\": %d}".formatted(version))).hasStatusOk();
        assertThat(emails()).hasSize(3);
        assertThat(a.post(a.manager, "/api/v1/reading-requests/" + readingRequest + "/reminder",
                "{\"version\": %d}".formatted(version + 1))).hasStatus(HttpStatus.CONFLICT);

        assertThat(a.post(a.manager, "/api/v1/reading-requests/" + readingRequest + "/closing",
                "{\"version\": %d}".formatted(version + 1))).hasStatusOk();
        assertThat(JsonPath.<List<Object>>read(body(a.get(jonas, "/api/v1/portal/reading-requests")), "$"))
                .isEmpty();
    }

    @Test
    void plausibleReportsAreApprovedInBulk() {
        long plausible = id(report(jonas, a.leaseJonas, readings(water, value("0.137"), false, null), 1));
        // Mia's meter has no history: no factor, so no warning.
        long noHistory = id(report(mia, a.leaseMia, readings(miaMeter, "12.5", false, null), 1));
        String result = body(a.post(a.manager, "/api/v1/requests/bulk-approval",
                "{\"ids\": [%d, %d]}".formatted(plausible, noHistory)));
        assertThat(JsonPath.<Integer>read(result, "$.approved")).isEqualTo(2);
        assertThat(JsonPath.<String>read(body(a.get(a.manager, "/api/v1/requests/" + noHistory)), "$.status"))
                .isEqualTo("APPROVED");
    }

    private List<String> emails() {
        return database.asOwner().select(OUTGOING_EMAIL.TEXT).from(OUTGOING_EMAIL)
                .where(OUTGOING_EMAIL.TENANT_ID.eq(a.tenant), OUTGOING_EMAIL.SOURCE.eq("PORTAL"))
                .fetch(OUTGOING_EMAIL.TEXT);
    }
}
