package org.opentenancy.communication;

import static org.opentenancy.jooq.Tables.CONTACT_NOTE;
import static org.opentenancy.jooq.Tables.DOCUMENT;
import static org.opentenancy.jooq.Tables.LETTER;
import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import org.opentenancy.IntegrationTest;
import org.opentenancy.TestDatabase;
import org.opentenancy.TestDatabase.TestUser;
import org.opentenancy.TestJwtConfiguration.TestTokens;
import org.opentenancy.shared.time.BusinessDays;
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
 * Requirement 093: notes at properties, units, contacts and leases, `.eml` upload, the communication timeline, the
 * deletion with the contact (decision 277) and the permissions (PERSONAL_DATA_READ, never the portals).
 */
@IntegrationTest
class NoteIntegrationTest {

    private static final String EML = """
            From: Jonas Schulz <jonas@example.com>
            To: info@example.com
            Subject: Heizung kalt
            Date: Mon, 30 Nov 2026 08:15:00 +0100
            MIME-Version: 1.0
            Content-Type: multipart/mixed; boundary="b"

            --b
            Content-Type: text/plain; charset=UTF-8

            Die Heizung ist kalt.
            --b
            Content-Type: application/pdf; name="Foto.pdf"
            Content-Disposition: attachment; filename="Foto.pdf"
            Content-Transfer-Encoding: base64

            JVBERi0xLjQK
            --b
            Content-Type: application/octet-stream
            Content-Disposition: attachment; filename="tool.exe"
            Content-Transfer-Encoding: base64

            TVo=
            --b--
            """.replace("\n", "\r\n");

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private TestDatabase database;

    @Autowired
    private TestTokens tokens;

    private long tenant;
    private TestUser manager;
    private long property;
    private long unit;
    private long jonas;
    private long lease;

    @BeforeEach
    void setUp() {
        tenant = database.createOrganization("Notes " + UUID.randomUUID());
        manager = database.createUser(tenant, "MANAGER");
        property = id(post(manager, "/api/v1/properties", """
                {"name": "Lindenhof", "address": {"street": "Lindenstraße", "houseNumber": "12",
                 "zipCode": "10969", "city": "Berlin"}}
                """));
        long building = ((Number) JsonPath.read(body(get(manager, "/api/v1/properties/" + property)),
                "$.buildings[0].id")).longValue();
        unit = id(post(manager, "/api/v1/properties/" + property + "/units", """
                {"type": "APARTMENT", "name": "WE 01", "buildingId": %d, "areaSqm": 60}
                """.formatted(building)));
        jonas = contact("Jonas", "Schulz", "jonas@example.com");
        lease = id(post(manager, "/api/v1/leases", """
                {"propertyId": %d, "unitIds": [%d], "usage": "RESIDENTIAL", "startDate": "%s",
                 "noticePeriodMonths": 3, "rentType": "STANDARD",
                 "parties": [{"contactId": %d, "role": "TENANT"}],
                 "rentComponents": [{"type": "BASE_RENT", "amount": 700.00}],
                 "numberOfPersons": 1, "activate": true}
                """.formatted(property, unit, BusinessDays.today().withDayOfMonth(1), jonas)));
    }

    @Test
    void notesArePinnedPerObjectAndShownOnTheCard() {
        // Requirement 125: a note of the property and the unit, pinned at the property only.
        long both = note("Heizung Haus", "[{\"propertyId\": %d}, {\"unitId\": %d}]".formatted(property, unit));
        long older = note("Treppenhaus", "[{\"propertyId\": %d}]".formatted(property));
        long unitOnly = note("Fenster", "[{\"unitId\": %d}]".formatted(unit));

        assertThat(put(manager, "/api/v1/notes/" + older + "/pin?propertyId=" + property, "{}"))
                .hasStatus(HttpStatus.NO_CONTENT);
        String card = body(get(manager, "/api/v1/notes/card?propertyId=" + property));
        // Pinned first, then the newest not pinned.
        assertThat(JsonPath.<List<String>>read(card, "$[*].subject")).containsExactly("Treppenhaus", "Heizung Haus");
        assertThat(JsonPath.<String>read(card, "$[0].pinnedAt")).isNotBlank();
        assertThat(JsonPath.<List<String>>read(body(get(manager, "/api/v1/notes/card?unitId=" + unit)),
                "$[*].subject")).containsExactly("Fenster", "Heizung Haus");

        // The timeline says where a note is pinned; notes of the units carry no flag at the property.
        String timeline = body(get(manager, "/api/v1/timeline?types=NOTE&propertyId=" + property));
        assertThat(JsonPath.<List<Boolean>>read(timeline, "$.items[?(@.id == " + older + ")].pinned"))
                .containsExactly(true);
        assertThat(JsonPath.<List<Boolean>>read(timeline, "$.items[?(@.id == " + both + ")].pinned"))
                .containsExactly(false);
        assertThat(JsonPath.<List<Object>>read(timeline, "$.items[?(@.id == " + unitOnly + ")].pinned"))
                .containsExactly((Object) null);
        assertThat(JsonPath.<List<Integer>>read(body(get(manager, "/api/v1/properties")),
                "$.items[?(@.id == " + property + ")].pinnedNotes")).containsExactly(1);

        // A note of the unit cannot be pinned at the property.
        assertThat(put(manager, "/api/v1/notes/" + unitOnly + "/pin?propertyId=" + property, "{}"))
                .hasStatus(HttpStatus.NOT_FOUND);
        // At most five pinned notes per object.
        for (int i = 0; i < 4; i++) {
            long extra = note("Notiz " + i, "[{\"propertyId\": %d}]".formatted(property));
            assertThat(put(manager, "/api/v1/notes/" + extra + "/pin?propertyId=" + property, "{}"))
                    .hasStatus(HttpStatus.NO_CONTENT);
        }
        assertThat(put(manager, "/api/v1/notes/" + both + "/pin?propertyId=" + property, "{}"))
                .hasStatus(HttpStatus.CONFLICT).bodyJson().extractingPath("$.code").isEqualTo("NOTE_PIN_LIMIT");
        assertThat(delete(manager, "/api/v1/notes/" + older + "/pin?propertyId=" + property))
                .hasStatus(HttpStatus.NO_CONTENT);
        assertThat(put(manager, "/api/v1/notes/" + both + "/pin?propertyId=" + property, "{}"))
                .hasStatus(HttpStatus.NO_CONTENT);

        // Without access to personal data there is no card.
        TestUser accountant = database.createUser(tenant, "ACCOUNTANT");
        assertThat(get(accountant, "/api/v1/notes/card?propertyId=" + property)).hasStatus(HttpStatus.FORBIDDEN);
    }

    @Test
    void theListsShowTheNotePinnedLastOnlyWithAccessToPersonalData() {
        // Requirement 221: subject and start of the text, at most 150 characters, cut at a word.
        String longText = "Der Schlüssel liegt beim Nachbarn im Erdgeschoss links. ".repeat(5).strip();
        long key = id(post(manager, "/api/v1/notes", """
                {"kind": "OTHER", "subject": "Schlüssel", "body": "%s", "links": [{"contactId": %d}]}
                """.formatted(longText, jonas)));
        assertThat(put(manager, "/api/v1/notes/" + key + "/pin?contactId=" + jonas, "{}"))
                .hasStatus(HttpStatus.NO_CONTENT);
        String pinned = pinnedNote("/api/v1/contacts?q=Schulz", jonas);
        assertThat(pinned).startsWith("Schlüssel – Der Schlüssel liegt beim Nachbarn").endsWith("…")
                .hasSizeLessThanOrEqualTo(150);
        assertThat(pinned.substring(0, pinned.length() - 1)).doesNotEndWith(" ");
        assertThat(longText).contains(pinned.substring("Schlüssel – ".length(), pinned.length() - 1) + " ");

        // The note pinned last wins, as on the notes card.
        long older = note("Treppenhaus", "[{\"propertyId\": %d}]".formatted(property));
        long newer = note("Heizung", "[{\"propertyId\": %d}]".formatted(property));
        assertThat(put(manager, "/api/v1/notes/" + newer + "/pin?propertyId=" + property, "{}"))
                .hasStatus(HttpStatus.NO_CONTENT);
        assertThat(put(manager, "/api/v1/notes/" + older + "/pin?propertyId=" + property, "{}"))
                .hasStatus(HttpStatus.NO_CONTENT);
        assertThat(pinnedNote("/api/v1/properties", property)).isEqualTo("Treppenhaus – Mieter ruft an");

        // Accountants and readers see the count only.
        for (String role : List.of("ACCOUNTANT", "READONLY")) {
            TestUser user = database.createUser(tenant, role);
            String properties = body(get(user, "/api/v1/properties"));
            assertThat(JsonPath.<List<Integer>>read(properties, "$.items[?(@.id == " + property + ")].pinnedNotes"))
                    .containsExactly(2);
            assertThat(JsonPath.<List<Object>>read(properties, "$.items[?(@.id == " + property + ")].pinnedNote"))
                    .containsExactly((Object) null);
            String contacts = body(get(user, "/api/v1/contacts?q=Schulz"));
            assertThat(JsonPath.<List<Integer>>read(contacts, "$.items[?(@.id == " + jonas + ")].pinnedNotes"))
                    .containsExactly(1);
            assertThat(JsonPath.<List<Object>>read(contacts, "$.items[?(@.id == " + jonas + ")].pinnedNote"))
                    .containsExactly((Object) null);
        }
    }

    private String pinnedNote(String list, long id) {
        List<String> notes = JsonPath.read(body(get(manager, list)), "$.items[?(@.id == " + id + ")].pinnedNote");
        assertThat(notes).hasSize(1);
        return notes.getFirst();
    }

    private long contact(String first, String last, String email) {
        return id(post(manager, "/api/v1/contacts", """
                {"kind": "PERSON", "firstName": "%s", "lastName": "%s", "email": %s}
                """.formatted(first, last, email == null ? "null" : "\"" + email + "\"")));
    }

    private long note(String subject, String links) {
        return id(post(manager, "/api/v1/notes", """
                {"kind": "CALL", "direction": "IN", "subject": "%s", "body": "Mieter ruft an", "links": %s}
                """.formatted(subject, links)));
    }

    private List<String> timeline(String query) {
        return JsonPath.read(body(get(manager, "/api/v1/timeline?" + query)), "$.items[*].subject");
    }

    @Test
    void aNoteAppearsAtEveryObjectItConcernsAndAboveThem() {
        note("Heizung kalt", "[{\"contactId\": %d}, {\"leaseId\": %d}, {\"propertyId\": %d}]"
                .formatted(jonas, lease, property));
        note("Nur Haus", "[{\"propertyId\": %d}]".formatted(property));

        assertThat(timeline("contactId=" + jonas)).containsExactly("Heizung kalt");
        assertThat(timeline("leaseId=" + lease)).containsExactly("Heizung kalt");
        assertThat(timeline("unitId=" + unit)).containsExactly("Heizung kalt");
        assertThat(timeline("propertyId=" + property)).containsExactlyInAnyOrder("Heizung kalt", "Nur Haus");
        assertThat(timeline("propertyId=" + property + "&q=haus")).containsExactly("Nur Haus");

        String details = body(get(manager, "/api/v1/notes/" + JsonPath.read(body(get(manager,
                "/api/v1/timeline?contactId=" + jonas)), "$.items[0].id")));
        assertThat(JsonPath.<List<String>>read(details, "$.links[*].label"))
                .containsExactly("Schulz, Jonas", JsonPath.read(body(get(manager, "/api/v1/leases/" + lease)),
                        "$.reference"), "Lindenhof");
    }

    @Test
    void theTimelineMergesNotesLettersAndDispatchesNewestFirst() {
        database.asOwner().insertInto(LETTER)
                .set(LETTER.TENANT_ID, tenant)
                .set(LETTER.LEASE_ID, lease)
                .set(LETTER.SUBJECT, "Mieterhöhung")
                .set(LETTER.BODY, "Text")
                .set(LETTER.CHANNEL, "POST")
                .execute();
        long id = id(post(manager, "/api/v1/notes", """
                {"kind": "MEETING", "direction": "IN", "occurredAt": "2020-01-01T10:00:00Z", "subject": "Alt",
                 "links": [{"leaseId": %d}]}
                """.formatted(lease)));

        String page = body(get(manager, "/api/v1/timeline?leaseId=" + lease));
        assertThat(JsonPath.<List<String>>read(page, "$.items[*].type")).containsExactly("LETTER", "NOTE");
        assertThat(JsonPath.<List<String>>read(page, "$.items[*].subject")).containsExactly("Mieterhöhung", "Alt");
        // A meeting has no direction.
        assertThat(JsonPath.<String>read(page, "$.items[1].direction")).isNull();
        assertThat(JsonPath.<Integer>read(page, "$.items[1].id")).isEqualTo((int) id);
        assertThat(timeline("leaseId=" + lease + "&types=NOTE")).containsExactly("Alt");
        assertThat(timeline("contactId=" + jonas)).containsExactly("Mieterhöhung", "Alt");
        assertThat(timeline("contactId=" + jonas + "&direct=true")).isEmpty();
    }

    @Test
    void anEmailFileFillsTheNoteAndIsStoredWithItsAttachments() {
        String proposal = body(upload("/api/v1/notes/eml"));
        assertThat(JsonPath.<String>read(proposal, "$.subject")).isEqualTo("Heizung kalt");
        assertThat(JsonPath.<String>read(proposal, "$.fromAddress")).isEqualTo("jonas@example.com");
        assertThat(JsonPath.<String>read(proposal, "$.text")).isEqualTo("Die Heizung ist kalt.");
        assertThat(JsonPath.<List<String>>read(proposal, "$.attachments")).containsExactly("Foto.pdf", "tool.exe");
        assertThat(JsonPath.<List<String>>read(proposal, "$.unsupported")).containsExactly("tool.exe");
        assertThat(JsonPath.<List<Integer>>read(proposal, "$.contacts[*].link.contactId"))
                .containsExactly((int) jonas);
        assertThat(database.asOwner().fetchCount(CONTACT_NOTE, CONTACT_NOTE.TENANT_ID.eq(tenant))).isZero();

        long id = id(post(manager, "/api/v1/notes", """
                {"kind": "EMAIL", "direction": "IN", "subject": "Heizung kalt", "emailFrom": "jonas@example.com",
                 "links": [{"contactId": %d}]}
                """.formatted(jonas)));
        MvcTestResult stored = upload("/api/v1/notes/" + id + "/eml");
        assertThat(stored).hasStatusOk().bodyJson().extractingPath("$.unsupported").asArray()
                .containsExactly("tool.exe");
        String note = body(get(manager, "/api/v1/notes/" + id));
        assertThat(JsonPath.<List<String>>read(note, "$.files[*].fileName"))
                .containsExactly("heizung.eml", "Foto.pdf");
        assertThat(JsonPath.<String>read(note, "$.emailFrom")).isEqualTo("jonas@example.com");

        // The files of a note at a lease are as personal as the note.
        long atLease = id(post(manager, "/api/v1/notes", """
                {"kind": "EMAIL", "direction": "IN", "subject": "Heizung kalt", "links": [{"leaseId": %d}]}
                """.formatted(lease)));
        assertThat(upload("/api/v1/notes/" + atLease + "/eml")).hasStatusOk();
        int file = JsonPath.read(body(get(manager, "/api/v1/notes/" + atLease)), "$.files[0].documentId");
        TestUser accountant = database.createUser(tenant, "ACCOUNTANT");
        assertThat(get(manager, "/api/v1/documents/" + file + "/content")).hasStatusOk();
        assertThat(get(accountant, "/api/v1/documents/" + file + "/content")).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(get(accountant, "/api/v1/documents/" + file + "/text")).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(get(accountant, "/api/v1/leases/" + lease + "/documents")).bodyJson()
                .extractingPath("$.totalItems").isEqualTo(0);
        assertThat(body(get(accountant, "/api/v1/documents"))).doesNotContain("heizung.eml");
        assertThat(body(get(accountant, "/api/v1/search?q=heizung.eml"))).doesNotContain("heizung.eml\"");
        assertThat(delete(manager, "/api/v1/notes/" + atLease + "?version=0")).hasStatus(HttpStatus.NO_CONTENT);

        // Deleting the note deletes its files.
        assertThat(delete(manager, "/api/v1/notes/" + id + "?version=0")).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(database.asOwner().fetchCount(DOCUMENT, DOCUMENT.TENANT_ID.eq(tenant),
                DOCUMENT.CATEGORY.eq("CORRESPONDENCE"))).isZero();
    }

    @Test
    void theEmailsOfTheCorrespondenceAreFilteredByContactAndPeriod() {
        // Requirement 218, decision 619: the contact's own emails and those of its leases; days of Berlin.
        long mia = contact("Mia", "Berg", "mia@example.com");
        email("An Jonas", "2026-02-28T23:30:00Z", "{\"contactId\": %d}".formatted(jonas));
        email("Zum Mietvertrag", "2026-03-15T12:00:00Z", "{\"leaseId\": %d}".formatted(lease));
        email("An Mia", "2026-02-28T23:45:00Z", "{\"contactId\": %d}".formatted(mia));

        assertThat(emails("contactId=" + jonas)).containsExactly("Zum Mietvertrag", "An Jonas");
        assertThat(emails("contactId=" + mia)).containsExactly("An Mia");
        assertThat(emails("from=2026-03-01&to=2026-03-01")).containsExactly("An Mia", "An Jonas");
        assertThat(emails("to=2026-02-28")).isEmpty();
        assertThat(emails("contactId=" + jonas + "&from=2026-03-02")).containsExactly("Zum Mietvertrag");
        assertThat(emails("propertyId=" + property + "&to=2026-03-01")).isEmpty();
    }

    private void email(String subject, String occurredAt, String link) {
        post(manager, "/api/v1/notes", """
                {"kind": "EMAIL", "direction": "IN", "occurredAt": "%s", "subject": "%s", "links": [%s]}
                """.formatted(occurredAt, subject, link));
    }

    private List<String> emails(String query) {
        return JsonPath.read(body(get(manager, "/api/v1/correspondence/emails?" + query)), "$.items[*].subject");
    }

    @Test
    void aFileThatIsNoEmailIsRefused() {
        MvcTestResult result = mvc.post().uri("/api/v1/notes/eml").header(HttpHeaders.AUTHORIZATION, bearer(manager))
                .multipart().file(new MockMultipartFile("file", "x.eml", "message/rfc822",
                        "%PDF-1.4".getBytes(StandardCharsets.US_ASCII))).exchange();
        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(body(result)).contains("EmailUnreadable").doesNotContain("PDF");
    }

    @Test
    void notesOfADeletedContactGoWithItUnlessTheyConcernOtherObjects() {
        long anna = contact("Anna", "Anrufer", null);
        note("Nur Anna", "[{\"contactId\": %d}]".formatted(anna));
        note("Anna und Haus", "[{\"contactId\": %d}, {\"propertyId\": %d}]".formatted(anna, property));
        assertThat(get(manager, "/api/v1/contacts/" + anna + "/notes/summary")).bodyJson()
                .extractingPath("$.total").isEqualTo(2);
        List<Integer> shared = JsonPath.read(body(get(manager, "/api/v1/contacts/" + anna + "/notes/summary")),
                "$.sharedNoteIds");
        assertThat(shared).hasSize(1);

        int version = JsonPath.read(body(get(manager, "/api/v1/contacts/" + anna)), "$.version");
        assertThat(delete(manager, "/api/v1/contacts/" + anna + "?version=" + version))
                .hasStatus(HttpStatus.NO_CONTENT);

        assertThat(timeline("propertyId=" + property)).containsExactly("Anna und Haus");
        assertThat(database.asOwner().select(CONTACT_NOTE.SUBJECT).from(CONTACT_NOTE)
                .where(CONTACT_NOTE.TENANT_ID.eq(tenant)).fetch(CONTACT_NOTE.SUBJECT))
                .containsExactly("Anna und Haus");
    }

    @Test
    void theSharedNotesCanBeDeletedAfterTheContact() {
        long anna = contact("Anna", "Anrufer", null);
        note("Anna und Haus", "[{\"contactId\": %d}, {\"propertyId\": %d}]".formatted(anna, property));
        note("Nur Haus", "[{\"propertyId\": %d}]".formatted(property));
        List<Integer> shared = JsonPath.read(body(get(manager, "/api/v1/contacts/" + anna + "/notes/summary")),
                "$.sharedNoteIds");

        int version = JsonPath.read(body(get(manager, "/api/v1/contacts/" + anna)), "$.version");
        assertThat(delete(manager, "/api/v1/contacts/" + anna + "?version=" + version))
                .hasStatus(HttpStatus.NO_CONTENT);
        for (int id : shared) {
            int noteVersion = JsonPath.read(body(get(manager, "/api/v1/notes/" + id)), "$.version");
            assertThat(delete(manager, "/api/v1/notes/" + id + "?version=" + noteVersion))
                    .hasStatus(HttpStatus.NO_CONTENT);
        }

        assertThat(timeline("propertyId=" + property)).containsExactly("Nur Haus");
    }

    @Test
    void notesNeedPersonalDataAndOtherOrganizationsSeeNothing() {
        long id = note("Heizung kalt", "[{\"contactId\": %d}]".formatted(jonas));
        TestUser accountant = database.createUser(tenant, "ACCOUNTANT");
        TestUser reader = database.createUser(tenant, "READONLY");
        TestUser clerk = database.createUser(tenant, "CLERK");

        assertThat(get(accountant, "/api/v1/timeline?contactId=" + jonas)).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(get(reader, "/api/v1/notes/" + id)).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(post(accountant, "/api/v1/notes", """
                {"kind": "OTHER", "subject": "x", "links": [{"contactId": %d}]}
                """.formatted(jonas))).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(post(clerk, "/api/v1/notes", """
                {"kind": "OTHER", "subject": "Notiz", "links": [{"contactId": %d}]}
                """.formatted(jonas))).hasStatus(HttpStatus.CREATED);

        long otherTenant = database.createOrganization("Other " + UUID.randomUUID());
        TestUser other = database.createUser(otherTenant, "MANAGER");
        assertThat(get(other, "/api/v1/notes/" + id)).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(get(other, "/api/v1/timeline?contactId=" + jonas)).bodyJson()
                .extractingPath("$.totalItems").isEqualTo(0);
        assertThat(post(other, "/api/v1/notes", """
                {"kind": "OTHER", "subject": "x", "links": [{"contactId": %d}]}
                """.formatted(jonas))).hasStatus(HttpStatus.BAD_REQUEST);
    }

    @Test
    void invalidNotesAreRejected() {
        assertThat(post(manager, "/api/v1/notes", """
                {"kind": "CALL", "subject": " ", "links": [{"contactId": %d}]}
                """.formatted(jonas))).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(post(manager, "/api/v1/notes", "{\"kind\": \"CALL\", \"subject\": \"x\", \"links\": []}"))
                .hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(post(manager, "/api/v1/notes", """
                {"kind": "CALL", "subject": "x", "links": [{"contactId": %d, "leaseId": %d}]}
                """.formatted(jonas, lease))).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(get(manager, "/api/v1/timeline?contactId=" + jonas + "&leaseId=" + lease))
                .hasStatus(HttpStatus.BAD_REQUEST);
        long id = note("Version", "[{\"contactId\": %d}]".formatted(jonas));
        assertThat(put(manager, "/api/v1/notes/" + id, """
                {"kind": "CALL", "subject": "Neu", "links": [{"contactId": %d}], "version": 5}
                """.formatted(jonas))).hasStatus(HttpStatus.CONFLICT);
        assertThat(put(manager, "/api/v1/notes/" + id, """
                {"kind": "OTHER", "direction": "IN", "subject": "Neu", "links": [{"propertyId": %d}], "version": 0}
                """.formatted(property))).hasStatusOk().bodyJson().extractingPath("$.direction").isNull();
        assertThat(timeline("contactId=" + jonas)).isEmpty();
    }

    private MvcTestResult upload(String uri) {
        return mvc.post().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer(manager)).multipart()
                .file(new MockMultipartFile("file", "heizung.eml", "message/rfc822",
                        EML.getBytes(StandardCharsets.UTF_8)))
                .exchange();
    }

    private MvcTestResult get(TestUser user, String uri) {
        return mvc.get().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer(user)).exchange();
    }

    private MvcTestResult post(TestUser user, String uri, String json) {
        return mvc.post().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer(user))
                .contentType(MediaType.APPLICATION_JSON).content(json).exchange();
    }

    private MvcTestResult put(TestUser user, String uri, String json) {
        return mvc.put().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer(user))
                .contentType(MediaType.APPLICATION_JSON).content(json).exchange();
    }

    private MvcTestResult delete(TestUser user, String uri) {
        return mvc.delete().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer(user)).exchange();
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
