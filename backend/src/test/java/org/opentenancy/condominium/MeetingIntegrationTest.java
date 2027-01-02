package org.opentenancy.condominium;

import static org.opentenancy.jooq.Tables.CHARGE;
import static org.opentenancy.jooq.Tables.OUTGOING_EMAIL;
import static org.opentenancy.jooq.Tables.RESOLUTION;
import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.TextStyle;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import org.opentenancy.IntegrationTest;
import org.opentenancy.TestDatabase;
import org.opentenancy.TestDatabase.TestUser;
import org.opentenancy.TestJwtConfiguration.TestTokens;
import org.opentenancy.templates.DocumentType;
import org.opentenancy.templates.GoldenText;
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
 * WEG owners' meetings, resolution register and written resolutions (requirement 031) with the reference vote of
 * {@code phase-6.md}: owners A (W1, 300), B (W2 and W3, 250 each), C (W4, 200); "renew the roof": A yes, B no, C yes
 * – accepted by head principle (2 : 1), rejected by share principle (500 : 500).
 */
@IntegrationTest
class MeetingIntegrationTest {

    // Per test, not static: a run across midnight would compare with the date of yesterday.
    private final LocalDate today = LocalDate.now(ZoneId.of("Europe/Berlin"));

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private TestDatabase database;

    @Autowired
    private TestTokens tokens;

    private long tenant;
    private String organization;
    private TestUser manager;
    private TestUser clerk;
    private TestUser accountant;
    private long[] units;
    private long ownerA;
    private long ownerB;
    private long ownerC;
    private long community;
    private long property;

    @BeforeEach
    void setUp() {
        organization = "WEG meetings " + UUID.randomUUID();
        tenant = database.createOrganization(organization);
        manager = database.createUser(tenant, "MANAGER");
        clerk = database.createUser(tenant, "CLERK");
        accountant = database.createUser(tenant, "ACCOUNTANT");
        property = id(post(manager, "/api/v1/properties", """
                {"name": "Ahornweg 5", "address": {"street": "Ahornweg", "houseNumber": "5",
                 "zipCode": "10115", "city": "Berlin"}}
                """));
        long building = ((Number) JsonPath.read(body(get(manager, "/api/v1/properties/" + property)),
                "$.buildings[0].id")).longValue();
        ownerA = contact("Ahorn", "olivia@example.com");
        ownerB = contact("Brandt", null);
        ownerC = contact("Conrad", "carla@example.com");
        int[] shares = {300, 250, 250, 200};
        long[] owners = {ownerA, ownerB, ownerB, ownerC};
        units = new long[4];
        for (int i = 0; i < 4; i++) {
            units[i] = id(post(manager, "/api/v1/properties/" + property + "/units", """
                    {"type": "APARTMENT", "name": "W%d", "buildingId": %d, "areaSqm": 70}
                    """.formatted(i + 1, building)));
            id(post(manager, "/api/v1/properties/" + property + "/allocation-values",
                    "{\"unitId\": %d, \"value\": %d}".formatted(units[i], shares[i])));
            id(post(manager, "/api/v1/properties/" + property + "/ownerships", """
                    {"ownerContactId": %d, "unitId": %d, "shareNumerator": 1, "shareDenominator": 1}
                    """.formatted(owners[i], units[i])));
        }
        community = id(post(clerk, "/api/v1/properties/" + property + "/community", """
                {"name": "WEG Ahornweg 5", "totalShares": 1000, "votingPrinciple": "HEAD",
                 "managementStart": "%d-01-01"}
                """.formatted(today.getYear())));
    }

    @Test
    void meetingWithReferenceVoteEntersTheRegisterAndAppliesTheLevy() {
        TestUser reader = database.createUser(tenant, "READONLY");
        assertThat(post(reader, "/api/v1/communities/" + community + "/meetings", meetingJson(10)))
                .hasStatus(HttpStatus.FORBIDDEN);
        long meeting = meetingId(post(clerk, "/api/v1/communities/" + community + "/meetings", meetingJson(10)));
        String agenda = body(put(clerk, "/api/v1/meetings/" + meeting + "/agenda", """
                {"version": 0, "items": [
                  {"title": "Dach erneuern", "proposal": "Das Dach wird erneuert; Sonderumlage 3.000 €.",
                   "kind": "RESOLUTION", "majority": "SIMPLE",
                   "specialLevy": {"purpose": "Dach", "amount": 3000.00, "allocationKey": "CO_OWNERSHIP_SHARE",
                                   "dueDate": "%s"}},
                  {"title": "Bericht der Verwaltung", "kind": "INFORMATION", "majority": "SIMPLE"},
                  {"title": "Hausordnung", "proposal": "Die Hausordnung wird geändert.", "kind": "RESOLUTION",
                   "majority": "SIMPLE"}]}
                """.formatted(today.plusDays(40))));
        List<Number> items = JsonPath.read(agenda, "$.items[*].id");
        assertThat(items).hasSize(3);

        // Ten days ahead is below the three weeks of § 24 (4) WEG: a warning, sending is still possible.
        String invited = body(post(clerk, "/api/v1/meetings/" + meeting + "/invitation", ""));
        assertThat(JsonPath.<Boolean>read(invited, "$.meeting.lateInvitation")).isTrue();
        assertThat(JsonPath.<String>read(invited, "$.meeting.meeting.status")).isEqualTo("INVITED");
        assertThat(JsonPath.<List<String>>read(invited, "$.byPost")).containsExactly("Brandt, Owner");
        // Requirement 217, L38: the texts of invitation, minutes and register stay as they are.
        long invitation = ((Number) JsonPath.read(invited, "$.meeting.meeting.invitationDocumentId")).longValue();
        golden(DocumentType.MEETING_INVITATION, get(manager, "/api/v1/documents/" + invitation + "/content"));

        assertThat(put(clerk, "/api/v1/meetings/" + meeting + "/attendance", """
                {"attendance": [{"unitId": %d, "mode": "PRESENT"}, {"unitId": %d, "mode": "PROXY",
                  "proxyHolder": "Herr Vertreter"}, {"unitId": %d, "mode": "PROXY", "proxyHolder": "Herr Vertreter"},
                  {"unitId": %d, "mode": "ONLINE"}]}
                """.formatted(units[0], units[1], units[2], units[3]))).hasStatusOk();
        // Someone who does not own the unit cannot vote for it.
        assertThat(put(clerk, "/api/v1/agenda-items/" + items.get(0) + "/votes", """
                {"votes": [{"unitId": %d, "contactId": %d, "choice": "YES"}]}
                """.formatted(units[0], ownerB))).hasStatus(HttpStatus.BAD_REQUEST);
        String voted = body(put(clerk, "/api/v1/agenda-items/" + items.get(0) + "/votes", """
                {"votes": [{"unitId": %d, "contactId": %d, "choice": "YES"},
                           {"unitId": %d, "contactId": %d, "choice": "NO"},
                           {"unitId": %d, "contactId": %d, "choice": "NO"},
                           {"unitId": %d, "contactId": %d, "choice": "YES"}]}
                """.formatted(units[0], ownerA, units[1], ownerB, units[2], ownerB, units[3], ownerC)));
        assertThat(number(voted, "$.items[0].result.yes")).isEqualTo(2.0);
        assertThat(number(voted, "$.items[0].result.no")).isEqualTo(1.0);
        assertThat(JsonPath.<Boolean>read(voted, "$.items[0].result.accepted")).isTrue();
        assertThat(number(voted, "$.representedShares")).isEqualTo(1000.0);
        // Totals: more votes than the three owners represented are an error.
        assertThat(JsonPath.<List<String>>read(body(put(clerk, "/api/v1/agenda-items/" + items.get(2) + "/votes",
                "{\"totals\": {\"yes\": 2, \"no\": 2, \"abstain\": 0}}")), "$.items[2].result.errors"))
                .containsExactly("TOO_MANY_VOTES");
        assertThat(post(clerk, "/api/v1/meetings/" + meeting + "/closing", closing(2)))
                .hasStatus(HttpStatus.CONFLICT).bodyJson().extractingPath("$.code").isEqualTo("MEETING_VOTES_INVALID");
        put(clerk, "/api/v1/agenda-items/" + items.get(2) + "/votes",
                "{\"totals\": {\"yes\": 1, \"no\": 2, \"abstain\": 0}}");

        String closed = body(post(clerk, "/api/v1/meetings/" + meeting + "/closing", closing(2)));
        assertThat(JsonPath.<String>read(closed, "$.meeting.status")).isEqualTo("HELD");
        assertThat(JsonPath.<Object>read(closed, "$.meeting.minutesDocumentId")).isNotNull();
        assertThat(JsonPath.<List<Integer>>read(closed, "$.items[*].resolution.number")).containsExactly(1, 2);
        assertThat(put(clerk, "/api/v1/meetings/" + meeting + "/attendance", "{\"attendance\": []}"))
                .hasStatus(HttpStatus.CONFLICT).bodyJson().extractingPath("$.code").isEqualTo("MEETING_CLOSED");
        MvcTestResult minutes = get(manager, "/api/v1/meetings/" + meeting + "/minutes-pdf");
        assertThat(minutes).hasStatusOk().hasContentType(MediaType.APPLICATION_PDF);
        golden(DocumentType.MEETING_MINUTES, minutes);
        // The minutes are signed outside the program and uploaded as scan.
        MockMultipartFile scan = new MockMultipartFile("file", "Protokoll-unterschrieben.pdf", "application/pdf",
                "%PDF-1.4 signed".getBytes(StandardCharsets.UTF_8));
        assertThat(mvc.post().uri("/api/v1/meetings/" + meeting + "/signed-minutes").multipart().file(scan)
                .header(HttpHeaders.AUTHORIZATION, bearer(clerk)).exchange()).hasStatusOk().bodyJson()
                .extractingPath("$.meeting.signedMinutesDocumentId").isNotNull();

        String register = body(get(reader, "/api/v1/communities/" + community + "/resolutions"));
        assertThat(JsonPath.<List<String>>read(register, "$[*].result")).containsExactly("REJECTED", "ACCEPTED");
        assertThat(JsonPath.<List<Boolean>>read(register, "$[*].applicable")).containsExactly(false, true);
        long roof = ((Number) JsonPath.read(register, "$[1].id")).longValue();
        long rules = ((Number) JsonPath.read(register, "$[0].id")).longValue();

        // Applying the accepted resolution charges the special levy, exactly once.
        assertThat(post(clerk, "/api/v1/resolutions/" + roof + "/application", "{}"))
                .hasStatus(HttpStatus.FORBIDDEN);
        assertThat(post(accountant, "/api/v1/resolutions/" + roof + "/application", "{}")).hasStatusOk()
                .bodyJson().extractingPath("$.appliedAt").isNotNull();
        assertThat(database.asOwner().select(CHARGE.AMOUNT).from(CHARGE)
                .where(CHARGE.TENANT_ID.eq(tenant), CHARGE.TYPE.eq("SPECIAL_LEVY")).orderBy(CHARGE.AMOUNT.desc())
                .fetch(CHARGE.AMOUNT)).extracting(BigDecimal::doubleValue).containsExactly(900.0, 750.0, 750.0,
                        600.0);
        assertThat(post(accountant, "/api/v1/resolutions/" + roof + "/application", "{}"))
                .hasStatus(HttpStatus.CONFLICT).bodyJson().extractingPath("$.code")
                .isEqualTo("RESOLUTION_NOT_APPLICABLE");
        assertThat(post(accountant, "/api/v1/resolutions/" + rules + "/application", "{}"))
                .hasStatus(HttpStatus.CONFLICT);

        // Entries are annotated, never deleted; court decisions continue the numbering.
        assertThat(post(clerk, "/api/v1/resolutions/" + rules + "/annotations", """
                {"date": "%s", "kind": "CHALLENGED", "text": "Anfechtungsklage AG Berlin"}
                """.formatted(today))).hasStatusOk().bodyJson().extractingPath("$.annotations[0].kind")
                .isEqualTo("CHALLENGED");
        assertThat(post(clerk, "/api/v1/communities/" + community + "/resolutions", """
                {"decidedOn": "%s", "title": "Urteil", "wording": "Beschluss Nr. 2 ist ungültig.",
                 "result": "ACCEPTED"}
                """.formatted(today))).hasStatus(HttpStatus.CREATED).bodyJson().extractingPath("$.number")
                .isEqualTo(3);
        assertThat(JsonPath.<List<Integer>>read(body(get(manager, "/api/v1/communities/" + community
                + "/resolutions?search=dach")), "$[*].number")).containsExactly(1);
        MvcTestResult registerPdf = get(manager, "/api/v1/communities/" + community + "/resolutions-pdf");
        assertThat(registerPdf).hasStatusOk();
        golden(DocumentType.RESOLUTION_REGISTER, registerPdf);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> database.asOwner().deleteFrom(RESOLUTION)
                .where(RESOLUTION.TENANT_ID.eq(tenant)).execute()).hasMessageContaining("never deleted");

        TestUser stranger = database.createUser(database.createOrganization("Other " + UUID.randomUUID()), "ADMIN");
        assertThat(get(stranger, "/api/v1/meetings/" + meeting)).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(get(stranger, "/api/v1/communities/" + community + "/resolutions"))
                .hasStatus(HttpStatus.NOT_FOUND);
    }

    @Test
    void sharePrincipleRejectsTheReferenceVoteAndAnAppliedBudgetIsActivated() {
        assertThat(put(manager, "/api/v1/communities/" + community, """
                {"name": "WEG Ahornweg 5", "totalShares": 1000, "votingPrinciple": "SHARE", "version": 0}
                """)).hasStatusOk();
        long budget = id(post(clerk, "/api/v1/communities/" + community + "/budgets",
                "{\"year\": " + today.getYear() + "}"));
        put(clerk, "/api/v1/budgets/" + budget + "/lines", """
                {"version": 0, "lines": [{"kind": "FEE", "amount": 1200.00, "allocationKey": "UNITS"}]}
                """);
        long meeting = meetingId(post(clerk, "/api/v1/communities/" + community + "/meetings", meetingJson(30)));
        String agenda = body(put(clerk, "/api/v1/meetings/" + meeting + "/agenda", """
                {"version": 0, "items": [
                  {"title": "Dach erneuern", "kind": "RESOLUTION", "majority": "SIMPLE"},
                  {"title": "Wirtschaftsplan", "kind": "RESOLUTION", "majority": "SIMPLE", "budgetId": %d}]}
                """.formatted(budget)));
        assertThat(JsonPath.<Boolean>read(agenda, "$.lateInvitation")).isFalse();
        List<Number> items = JsonPath.read(agenda, "$.items[*].id");
        put(clerk, "/api/v1/meetings/" + meeting + "/attendance", """
                {"attendance": [{"unitId": %d, "mode": "PRESENT"}, {"unitId": %d, "mode": "PRESENT"},
                  {"unitId": %d, "mode": "PRESENT"}, {"unitId": %d, "mode": "PRESENT"}]}
                """.formatted(units[0], units[1], units[2], units[3]));
        String roof = """
                {"votes": [{"unitId": %d, "contactId": %d, "choice": "YES"},
                           {"unitId": %d, "contactId": %d, "choice": "NO"},
                           {"unitId": %d, "contactId": %d, "choice": "NO"},
                           {"unitId": %d, "contactId": %d, "choice": "YES"}]}
                """.formatted(units[0], ownerA, units[1], ownerB, units[2], ownerB, units[3], ownerC);
        String voted = body(put(clerk, "/api/v1/agenda-items/" + items.get(0) + "/votes", roof));
        // Share principle: yes 300 + 200 = 500, no 500: a tie, rejected.
        assertThat(number(voted, "$.items[0].result.yes")).isEqualTo(500.0);
        assertThat(JsonPath.<Boolean>read(voted, "$.items[0].result.accepted")).isFalse();
        assertThat(put(clerk, "/api/v1/agenda-items/" + items.get(1) + "/votes",
                "{\"totals\": {\"yes\": 1000, \"no\": 0, \"abstain\": 0}}")).hasStatusOk();
        int version = JsonPath.read(body(get(clerk, "/api/v1/meetings/" + meeting)), "$.meeting.version");
        String closed = body(post(clerk, "/api/v1/meetings/" + meeting + "/closing", closing(version)));
        long budgetResolution = ((Number) JsonPath.read(closed, "$.items[1].resolution.id")).longValue();

        assertThat(post(accountant, "/api/v1/resolutions/" + budgetResolution + "/application", """
                {"activeFrom": "%d-01"}
                """.formatted(today.getYear()))).hasStatusOk();
        String details = body(get(manager, "/api/v1/budgets/" + budget));
        assertThat(JsonPath.<String>read(details, "$.budget.status")).isEqualTo("ACTIVE");
        assertThat(JsonPath.<String>read(details, "$.budget.resolutionReference")).startsWith("Beschluss Nr. 2");
    }

    @Test
    void aUnitWithARecipientOfLettersIsInvitedThroughTheRecipientOnly() {
        // Requirement 215, decision 610: W1 is owned by A, Dietz and Engel; Dietz receives letters for W1. A is
        // not invited; Engel also owns W4 (no recipient) and is invited through it.
        long dietz = contact("Dietz", "dietz@example.com");
        long engel = contact("Engel", null);
        coOwner(dietz, units[0], true);
        coOwner(engel, units[0], false);
        coOwner(engel, units[3], false);
        long meeting = meetingId(post(clerk, "/api/v1/communities/" + community + "/meetings", meetingJson(30)));
        assertThat(put(clerk, "/api/v1/meetings/" + meeting + "/agenda", """
                {"version": 0, "items": [{"title": "Bericht der Verwaltung", "kind": "INFORMATION",
                  "majority": "SIMPLE"}]}
                """)).hasStatusOk();

        String invited = body(post(clerk, "/api/v1/meetings/" + meeting + "/invitation", ""));

        assertThat(JsonPath.<List<String>>read(invited, "$.byPost"))
                .containsExactlyInAnyOrder("Brandt, Owner", "Engel, Owner");
        assertThat(database.asOwner().select(OUTGOING_EMAIL.CONTACT_ID).from(OUTGOING_EMAIL)
                .where(OUTGOING_EMAIL.TENANT_ID.eq(tenant), OUTGOING_EMAIL.SOURCE.eq("MEETING"))
                .fetch(OUTGOING_EMAIL.CONTACT_ID)).containsExactlyInAnyOrder(dietz, ownerC);
    }

    private void coOwner(long contact, long unit, boolean letterRecipient) {
        id(post(manager, "/api/v1/properties/" + property + "/ownerships", """
                {"ownerContactId": %d, "unitId": %d, "shareNumerator": 1, "shareDenominator": 2,
                 "letterRecipient": %s}
                """.formatted(contact, unit, letterRecipient)));
    }

    @Test
    void writtenResolutionNeedsAllOwnersUnlessAMajorityIsAllowed() {
        String created = body(post(clerk, "/api/v1/communities/" + community + "/written-resolutions", """
                {"title": "Fahrradständer", "proposal": "Im Hof wird ein Fahrradständer aufgestellt."}
                """));
        long written = ((Number) JsonPath.read(created, "$.id")).longValue();
        assertThat(JsonPath.<List<String>>read(body(post(clerk, "/api/v1/written-resolutions/" + written
                + "/sending", "")), "$.byPost")).containsExactly("Brandt, Owner");
        consent(written, ownerA, true);
        consent(written, ownerB, true);
        // C has not consented: unanimity fails, the proposal is rejected and still enters the register.
        String closed = body(post(clerk, "/api/v1/written-resolutions/" + written + "/closing",
                "{\"version\": " + writtenVersion(written) + "}"));
        assertThat(JsonPath.<String>read(closed, "$.resolution.result")).isEqualTo("REJECTED");
        assertThat(JsonPath.<Integer>read(closed, "$.resolution.number")).isEqualTo(1);
        assertThat(put(clerk, "/api/v1/written-resolutions/" + written + "/consents/" + ownerC, """
                {"consent": true, "receivedOn": "%s"}
                """.formatted(today))).hasStatus(HttpStatus.CONFLICT);

        long majority = ((Number) JsonPath.read(body(post(clerk, "/api/v1/communities/" + community
                + "/written-resolutions", """
                {"title": "Gartenpflege", "proposal": "Ein Gärtner wird beauftragt.", "majorityAllowed": true}
                """)), "$.id")).longValue();
        consent(majority, ownerA, true);
        consent(majority, ownerB, false);
        consent(majority, ownerC, true);
        String accepted = body(post(clerk, "/api/v1/written-resolutions/" + majority + "/closing",
                "{\"version\": " + writtenVersion(majority) + "}"));
        assertThat(JsonPath.<String>read(accepted, "$.resolution.result")).isEqualTo("ACCEPTED");
        assertThat(JsonPath.<Integer>read(accepted, "$.resolution.number")).isEqualTo(2);

        // The advisory board consists of owners.
        assertThat(post(clerk, "/api/v1/communities/" + community + "/advisory-board", """
                {"contactId": %d, "chair": true, "validFrom": "%s"}
                """.formatted(ownerA, today))).hasStatusOk().bodyJson().extractingPath("$[0].chair").isEqualTo(true);
        long stranger = contact("Fremd", null);
        assertThat(post(clerk, "/api/v1/communities/" + community + "/advisory-board", """
                {"contactId": %d, "chair": false, "validFrom": "%s"}
                """.formatted(stranger, today))).hasStatus(HttpStatus.BAD_REQUEST);
    }

    private int writtenVersion(long id) {
        return JsonPath.read(body(get(clerk, "/api/v1/written-resolutions/" + id)), "$.version");
    }

    private static double number(String json, String path) {
        return ((Number) JsonPath.read(json, path)).doubleValue();
    }

    private void consent(long written, long contact, boolean consent) {
        assertThat(put(clerk, "/api/v1/written-resolutions/" + written + "/consents/" + contact, """
                {"consent": %s, "receivedOn": "%s"}
                """.formatted(consent, today))).hasStatusOk();
    }

    /** Compares the PDF with its golden text; the dates depend on today (requirement 217, L38). */
    private void golden(DocumentType type, MvcTestResult pdf) {
        assertThat(pdf).hasStatusOk();
        LocalDate meetingDay = today.plusDays(10);
        GoldenText.assertMatches(type, "de", pdf.getResponse().getContentAsByteArray(), GoldenText.values(
                Map.of("organization", organization,
                        "weekday", meetingDay.getDayOfWeek().getDisplayName(TextStyle.FULL, Locale.GERMANY)),
                GoldenText.dates("today", today), GoldenText.dates("meeting", meetingDay),
                GoldenText.dates("levyDue", today.plusDays(40))));
    }

    private String meetingJson(int daysAhead) {
        OffsetDateTime at = today.plusDays(daysAhead).atTime(18, 0).atZone(ZoneId.of("Europe/Berlin"))
                .toOffsetDateTime().withOffsetSameInstant(ZoneOffset.UTC);
        return """
                {"kind": "ORDINARY", "startsAt": "%s", "place": "Gemeindesaal, Ahornweg 7", "online": false}
                """.formatted(at);
    }

    private static String closing(int version) {
        return """
                {"chairName": "Mia Manager", "minutesWriter": "Mia Manager", "version": %d}
                """.formatted(version);
    }

    private long contact(String lastName, String email) {
        return id(post(manager, "/api/v1/contacts", """
                {"kind": "PERSON", "firstName": "Owner", "lastName": "%s"%s}
                """.formatted(lastName, email == null ? "" : ", \"email\": \"" + email + "\"")));
    }

    private long meetingId(MvcTestResult result) {
        assertThat(result).hasStatus(HttpStatus.CREATED);
        return ((Number) JsonPath.read(body(result), "$.meeting.id")).longValue();
    }

    private MvcTestResult get(TestUser user, String uri) {
        return mvc.get().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer(user)).exchange();
    }

    private MvcTestResult post(TestUser user, String uri, String json) {
        return mvc.post().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer(user))
                .contentType(MediaType.APPLICATION_JSON).content(json.getBytes(StandardCharsets.UTF_8)).exchange();
    }

    private MvcTestResult put(TestUser user, String uri, String json) {
        return mvc.put().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer(user))
                .contentType(MediaType.APPLICATION_JSON).content(json.getBytes(StandardCharsets.UTF_8)).exchange();
    }

    private String bearer(TestUser user) {
        return "Bearer " + tokens.forSubject(user.subject());
    }

    private static long id(MvcTestResult result) {
        assertThat(result).hasStatus(HttpStatus.CREATED);
        return ((Number) JsonPath.read(body(result), "$.id")).longValue();
    }

    private static String body(MvcTestResult result) {
        return new String(result.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8);
    }
}
