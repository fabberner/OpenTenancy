package org.opentenancy.mail;

import static org.opentenancy.jooq.Tables.MAILBOX;
import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

import com.icegreen.greenmail.util.GreenMail;
import com.icegreen.greenmail.util.GreenMailUtil;
import com.icegreen.greenmail.util.ServerSetup;
import com.icegreen.greenmail.util.ServerSetupTest;
import com.jayway.jsonpath.JsonPath;
import org.opentenancy.IntegrationTest;
import org.opentenancy.TestDatabase;
import org.opentenancy.TestDatabase.TestUser;
import org.opentenancy.TestJwtConfiguration.TestTokens;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** Mailboxes against an IMAP and SMTP server (GreenMail; requirement 158). */
@IntegrationTest
class MailboxIntegrationTest {

    private static final String URI = "/api/v1/mailboxes";

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private TestDatabase database;

    @Autowired
    private TestTokens tokens;

    private GreenMail server;
    private TestUser admin;
    private TestUser clerk;
    private TestUser reader;

    @BeforeEach
    void serverAndOrganization() {
        server = new GreenMail(ServerSetup.dynamicPort(ServerSetupTest.SMTP_IMAP));
        server.start();
        server.setUser("info@hausverwaltung.example", "info", "app-password");
        long tenant = database.createOrganization("Mail " + UUID.randomUUID());
        admin = database.createUser(tenant, "ADMIN");
        clerk = database.createUser(tenant, "CLERK");
        reader = database.createUser(tenant, "READONLY");
    }

    @AfterEach
    void stop() {
        server.stop();
    }

    @Test
    void aSharedMailboxIsReadLiveAndItsPasswordNeverLeaves() {
        // Without registered apps the dialog offers no sign-in with Microsoft or Google (requirement 161).
        assertThat(body(get(admin, URI + "/oauth/providers"))).isEqualTo("[]");
        MvcTestResult created = post(admin, URI, settings(true, "app-password"));
        assertThat(created).hasStatus(HttpStatus.CREATED);
        String body = body(created);
        assertThat(body).doesNotContain("app-password");
        assertThat(JsonPath.<Boolean>read(body, "$.signInStored")).isTrue();
        long id = ((Number) JsonPath.read(body, "$.id")).longValue();
        assertThat(database.asOwner().select(MAILBOX.SECRET).from(MAILBOX).where(MAILBOX.ID.eq(id))
                .fetchOne(MAILBOX.SECRET)).startsWith("v1:").doesNotContain("app-password");

        GreenMailUtil.sendTextEmail("info@hausverwaltung.example", "jonas@example.com", "Heizung kalt",
                "Die Heizung im 2. OG ist kalt.", server.getSmtp().getServerSetup());

        assertThat(body(get(clerk, URI + "/" + id + "/folders"))).contains("INBOX");
        String page = body(get(clerk, URI + "/" + id + "/messages?folder=INBOX"));
        assertThat(JsonPath.<Integer>read(page, "$.totalItems")).isEqualTo(1);
        assertThat(JsonPath.<String>read(page, "$.items[0].subject")).isEqualTo("Heizung kalt");
        assertThat(JsonPath.<Boolean>read(page, "$.items[0].seen")).isFalse();
        long uid = ((Number) JsonPath.read(page, "$.items[0].uid")).longValue();

        String message = body(get(clerk, URI + "/" + id + "/messages/" + uid + "?folder=INBOX"));
        assertThat(JsonPath.<String>read(message, "$.text")).contains("Heizung im 2. OG");
        assertThat(JsonPath.<String>read(message, "$.fromAddress")).isEqualTo("jonas@example.com");
        assertThat(JsonPath.<Boolean>read(body(get(clerk, URI + "/" + id + "/messages?folder=INBOX")),
                "$.items[0].seen")).isTrue();

        // Readers do not see the shared mailbox; it is not theirs.
        assertThat(JsonPath.<List<Object>>read(body(get(reader, URI)), "$")).isEmpty();
        assertThat(get(reader, URI + "/" + id + "/messages")).hasStatus(HttpStatus.NOT_FOUND);
        // Clerks read but do not manage it.
        assertThat(JsonPath.<Boolean>read(body(get(clerk, URI)), "$[0].manageable")).isFalse();
        assertThat(post(clerk, URI + "?unused", settings(true, "x"))).hasStatus(HttpStatus.FORBIDDEN);
    }

    @Test
    void aPersonalMailboxIsOnlyItsOwnersAndAWrongPasswordIsNamed() {
        MvcTestResult created = post(clerk, URI, settings(false, "wrong"));
        long id = ((Number) JsonPath.read(body(created), "$.id")).longValue();
        assertThat(JsonPath.<List<Object>>read(body(get(admin, URI)), "$")).isEmpty();
        assertThat(get(admin, URI + "/" + id + "/messages")).hasStatus(HttpStatus.NOT_FOUND);

        assertThat(JsonPath.<String>read(body(post(clerk, URI + "/" + id + "/check", null)), "$.lastProblem"))
                .isEqualTo("AUTHENTICATION");
        assertThat(post(clerk, URI + "/test", settings(false, "wrong"))).hasStatus(HttpStatus.CONFLICT)
                .bodyJson().extractingPath("$.code").isEqualTo("MAIL_AUTHENTICATION");
        assertThat(post(clerk, URI + "/test", settings(false, "app-password"))).hasStatus(HttpStatus.NO_CONTENT);
    }

    @Test
    void anEmailOfAKnownContactIsTakenIntoTheCorrespondenceOnce() {
        long id = ((Number) JsonPath.read(body(post(admin, URI, settings(true, "app-password"))), "$.id")).longValue();
        long jonas = ((Number) JsonPath.read(body(post(admin, "/api/v1/contacts", """
                {"kind": "PERSON", "firstName": "Jonas", "lastName": "Schulz", "email": "jonas@example.com"}
                """)), "$.id")).longValue();
        GreenMailUtil.sendAttachmentEmail("info@hausverwaltung.example", "jonas@example.com", "Wasserschaden",
                "Im Bad tropft es.", "%PDF-1.4\n%%EOF\n".getBytes(StandardCharsets.US_ASCII), "application/pdf",
                "foto.pdf", "Foto",
                server.getSmtp().getServerSetup());
        long uid = ((Number) JsonPath.read(body(get(clerk, URI + "/" + id + "/messages")), "$.items[0].uid"))
                .longValue();

        // The whole message as .eml; the note dialog reads it and proposes the sender's contact.
        MvcTestResult eml = get(clerk, URI + "/" + id + "/messages/" + uid + "/eml");
        assertThat(eml).hasStatus(HttpStatus.OK);
        byte[] raw = eml.getResponse().getContentAsByteArray();
        String proposal = body(upload(clerk, "/api/v1/notes/eml", raw));
        assertThat(JsonPath.<Integer>read(proposal, "$.contacts[0].link.contactId")).isEqualTo((int) jonas);
        assertThat(JsonPath.<Object>read(proposal, "$.existingNoteId")).isNull();

        long note = ((Number) JsonPath.read(body(post(clerk, "/api/v1/notes", """
                {"kind": "EMAIL", "direction": "IN", "subject": "Wasserschaden", "emailFrom": "jonas@example.com",
                 "links": [{"contactId": %d}]}
                """.formatted(jonas))), "$.id")).longValue();
        assertThat(upload(clerk, "/api/v1/notes/" + note + "/eml", raw)).hasStatus(HttpStatus.OK);
        assertThat(put(clerk, URI + "/" + id + "/messages/" + uid + "/taken-over")).hasStatus(HttpStatus.NO_CONTENT);

        // The list marks it; a second take-over names the note that keeps it.
        assertThat(JsonPath.<Boolean>read(body(get(clerk, URI + "/" + id + "/messages")), "$.items[0].takenOver"))
                .isTrue();
        assertThat(JsonPath.<Integer>read(body(upload(clerk, "/api/v1/notes/eml", raw)), "$.existingNoteId"))
                .isEqualTo((int) note);
        // The correspondence lists the email with its files (.eml and attachment).
        String emails = body(get(clerk, "/api/v1/correspondence/emails?direction=IN"));
        assertThat(JsonPath.<Integer>read(emails, "$.totalItems")).isEqualTo(1);
        assertThat(JsonPath.<String>read(emails, "$.items[0].subject")).isEqualTo("Wasserschaden");
        assertThat(JsonPath.<Integer>read(emails, "$.items[0].files")).isEqualTo(2);
        assertThat(JsonPath.<String>read(emails, "$.items[0].links[0].label")).contains("Schulz");
        // Readers neither take over nor mark.
        assertThat(put(reader, URI + "/" + id + "/messages/" + uid + "/taken-over"))
                .hasStatus(HttpStatus.FORBIDDEN);
    }

    @Test
    void aDocumentIsSentThroughTheMailboxKeptInSentAndInTheCorrespondence() throws Exception {
        long id = ((Number) JsonPath.read(body(post(admin, URI, settings(true, "app-password"))), "$.id")).longValue();
        server.setUser("jonas@example.com", "jonas", "secret");
        long jonas = ((Number) JsonPath.read(body(post(admin, "/api/v1/contacts", """
                {"kind": "PERSON", "firstName": "Jonas", "lastName": "Schulz", "email": "jonas@example.com"}
                """)), "$.id")).longValue();
        assertThat(JsonPath.<String>read(body(get(clerk, "/api/v1/correspondence/recipients?contactId=" + jonas)),
                "$[0].address")).isEqualTo("jonas@example.com");
        MvcTestResult uploaded = mvc.post().uri("/api/v1/contacts/" + jonas + "/documents")
                .header(HttpHeaders.AUTHORIZATION, bearer(admin)).multipart()
                .file(new MockMultipartFile("file", "brief.pdf", "application/pdf",
                        "%PDF-1.4\n%%EOF\n".getBytes(StandardCharsets.US_ASCII)))
                .param("category", "LETTER").exchange();
        long document = ((Number) JsonPath.read(body(uploaded), "$.id")).longValue();

        MvcTestResult sent = post(clerk, URI + "/" + id + "/send", """
                {"to": ["jonas@example.com"], "subject": "Ihr Brief", "text": "Guten Tag, anbei der Brief.",
                 "documentIds": [%d], "places": [{"contactId": %d}]}
                """.formatted(document, jonas));
        assertThat(sent).hasStatus(HttpStatus.OK);
        long note = ((Number) JsonPath.read(body(sent), "$.noteId")).longValue();

        // Received with the attachment; a copy in the mailbox's sent folder.
        assertThat(server.waitForIncomingEmail(5000, 1)).isTrue();
        jakarta.mail.internet.MimeMessage received = null;
        for (var message : server.getReceivedMessages()) {
            if (GreenMailUtil.getAddressList(message.getAllRecipients()).contains("jonas@example.com")) {
                received = message;
            }
        }
        assertThat(received).isNotNull();
        assertThat(received.getSubject()).isEqualTo("Ihr Brief");
        assertThat(GreenMailUtil.getBody(received)).contains("brief.pdf");
        assertThat(body(get(clerk, URI + "/" + id + "/folders"))).contains("Sent");
        assertThat(JsonPath.<Integer>read(body(get(clerk, URI + "/" + id + "/messages?folder=Sent")),
                "$.totalItems")).isEqualTo(1);

        // Kept as outgoing email with the .eml only (the attachment is a document already).
        String emails = body(get(clerk, "/api/v1/correspondence/emails?direction=OUT"));
        assertThat(JsonPath.<Integer>read(emails, "$.items[0].id")).isEqualTo((int) note);
        assertThat(JsonPath.<Integer>read(emails, "$.items[0].files")).isEqualTo(1);

        // Too large or not allowed: refused before sending.
        assertThat(post(reader, URI + "/" + id + "/send", """
                {"to": ["jonas@example.com"], "subject": "x"}
                """)).hasStatus(HttpStatus.FORBIDDEN);
    }

    @Test
    void anEmailIsMovedIntoAnotherFolderWithItsKeyword() throws Exception {
        long id = ((Number) JsonPath.read(body(post(admin, URI, settings(true, "app-password"))), "$.id")).longValue();
        var user = server.getManagers().getUserManager().getUser("info");
        server.getManagers().getImapHostManager().createMailbox(user, "Archiv");
        GreenMailUtil.sendTextEmail("info@hausverwaltung.example", "jonas@example.com", "Heizung kalt", "Kalt.",
                server.getSmtp().getServerSetup());
        long uid = ((Number) JsonPath.read(body(get(clerk, URI + "/" + id + "/messages")), "$.items[0].uid"))
                .longValue();
        put(clerk, URI + "/" + id + "/messages/" + uid + "/taken-over");

        // Requirement 218: only another folder of the mailbox.
        assertThat(post(clerk, URI + "/" + id + "/messages/" + uid + "/move?folder=INBOX",
                "{\"target\": \"Unbekannt\"}")).hasStatus(HttpStatus.BAD_REQUEST).bodyJson()
                .extractingPath("$.errors[0].field").isEqualTo("target");
        assertThat(post(clerk, URI + "/" + id + "/messages/" + uid + "/move?folder=INBOX",
                "{\"target\": \"INBOX\"}")).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(post(reader, URI + "/" + id + "/messages/" + uid + "/move?folder=INBOX",
                "{\"target\": \"Archiv\"}")).hasStatus(HttpStatus.NOT_FOUND);

        assertThat(post(clerk, URI + "/" + id + "/messages/" + uid + "/move?folder=INBOX",
                "{\"target\": \"Archiv\"}")).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(JsonPath.<Integer>read(body(get(clerk, URI + "/" + id + "/messages?folder=INBOX")),
                "$.totalItems")).isZero();
        String archive = body(get(clerk, URI + "/" + id + "/messages?folder=Archiv"));
        assertThat(JsonPath.<String>read(archive, "$.items[0].subject")).isEqualTo("Heizung kalt");
        assertThat(JsonPath.<Boolean>read(archive, "$.items[0].takenOver")).isTrue();
    }

    @Test
    void aPersonalMailboxIsMovedInOnlyByItsOwner() {
        long id = ((Number) JsonPath.read(body(post(clerk, URI, settings(false, "app-password"))), "$.id"))
                .longValue();
        GreenMailUtil.sendTextEmail("info@hausverwaltung.example", "jonas@example.com", "Privat", "Text.",
                server.getSmtp().getServerSetup());
        assertThat(post(admin, URI + "/" + id + "/messages/1/move?folder=INBOX", "{\"target\": \"Sent\"}"))
                .hasStatus(HttpStatus.NOT_FOUND);
    }

    @Test
    void anEmailIsForwardedWithItsAttachmentsAndKeptInSentAndTheCorrespondence() throws Exception {
        long id = ((Number) JsonPath.read(body(post(admin, URI, settings(true, "app-password"))), "$.id")).longValue();
        server.setUser("verwalter@example.com", "verwalter", "secret");
        post(admin, "/api/v1/contacts", """
                {"kind": "PERSON", "firstName": "Vera", "lastName": "Walter", "email": "verwalter@example.com"}
                """);
        GreenMailUtil.sendAttachmentEmail("info@hausverwaltung.example", "jonas@example.com", "Wasserschaden",
                "Im Bad tropft es.", "%PDF-1.4\n%%EOF\n".getBytes(StandardCharsets.US_ASCII), "application/pdf",
                "foto.pdf", "Foto", server.getSmtp().getServerSetup());
        long uid = ((Number) JsonPath.read(body(get(clerk, URI + "/" + id + "/messages")), "$.items[0].uid"))
                .longValue();

        MvcTestResult sent = post(clerk, URI + "/" + id + "/send", """
                {"to": ["verwalter@example.com"], "subject": "Fwd: Wasserschaden", "text": "Zur Kenntnis.",
                 "forward": {"folder": "INBOX", "uid": %d, "attachments": [0]}}
                """.formatted(uid));
        assertThat(sent).hasStatus(HttpStatus.OK);
        assertThat(server.waitForIncomingEmail(5000, 2)).isTrue();
        jakarta.mail.internet.MimeMessage received = null;
        for (var message : server.getReceivedMessages()) {
            if (GreenMailUtil.getAddressList(message.getAllRecipients()).contains("verwalter@example.com")) {
                received = message;
            }
        }
        assertThat(received).isNotNull();
        assertThat(received.getSubject()).isEqualTo("Fwd: Wasserschaden");
        assertThat(received.getHeader("In-Reply-To")).isNull();
        var parts = (jakarta.mail.internet.MimeMultipart) received.getContent();
        assertThat(parts.getCount()).isEqualTo(2);
        assertThat(parts.getBodyPart(1).getFileName()).isEqualTo("foto.pdf");
        assertThat(new String(parts.getBodyPart(1).getInputStream().readAllBytes(), StandardCharsets.US_ASCII))
                .startsWith("%PDF-1.4");
        // In Sent, and in the correspondence at the contact with the recipient's address.
        assertThat(JsonPath.<Integer>read(body(get(clerk, URI + "/" + id + "/messages?folder=Sent")),
                "$.totalItems")).isEqualTo(1);
        String emails = body(get(clerk, "/api/v1/correspondence/emails?direction=OUT"));
        assertThat(JsonPath.<String>read(emails, "$.items[0].subject")).isEqualTo("Fwd: Wasserschaden");
        assertThat(JsonPath.<String>read(emails, "$.items[0].links[0].label")).contains("Walter");

        // A message that is gone.
        assertThat(post(clerk, URI + "/" + id + "/send", """
                {"to": ["verwalter@example.com"], "subject": "Fwd: Weg", "forward": {"uid": 999, "attachments": [0]}}
                """)).hasStatus(HttpStatus.NOT_FOUND).bodyJson().extractingPath("$.code")
                .isEqualTo("MAIL_MESSAGE_GONE");
    }

    @Test
    void theStoredPasswordGoesOnlyToTheServersItWasEnteredFor() {
        MvcTestResult created = post(clerk, URI, settings(false, "app-password"));
        long id = ((Number) JsonPath.read(body(created), "$.id")).longValue();
        int version = JsonPath.read(body(created), "$.version");

        String otherPort = settings(false, "").replace("\"smtpPort\": " + server.getSmtp().getPort(),
                "\"smtpPort\": 2525").replace("}", ", \"version\": " + version + "}");
        assertThat(putJson(clerk, URI + "/" + id, otherPort)).hasStatus(HttpStatus.CONFLICT).bodyJson()
                .extractingPath("$.code").isEqualTo("MAILBOX_PASSWORD_REQUIRED");
        String sameServers = settings(false, "").replace("}", ", \"version\": " + version + "}");
        assertThat(putJson(clerk, URI + "/" + id, sameServers)).hasStatus(HttpStatus.OK);
    }

    private MvcTestResult putJson(TestUser user, String uri, String json) {
        return mvc.put().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer(user))
                .contentType(MediaType.APPLICATION_JSON).content(json).exchange();
    }

    private MvcTestResult upload(TestUser user, String uri, byte[] eml) {
        return mvc.post().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer(user)).multipart()
                .file(new MockMultipartFile("file", "email.eml", "message/rfc822", eml)).exchange();
    }

    private MvcTestResult put(TestUser user, String uri) {
        return mvc.put().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer(user)).exchange();
    }

    private String settings(boolean shared, String password) {
        return """
                {"address": "info@hausverwaltung.example", "displayName": "Hausverwaltung", "shared": %s,
                 "imapHost": "127.0.0.1", "imapPort": %d, "imapSecurity": "NONE",
                 "smtpHost": "127.0.0.1", "smtpPort": %d, "smtpSecurity": "NONE",
                 "username": "info", "password": "%s"}
                """.formatted(shared, server.getImap().getPort(), server.getSmtp().getPort(), password);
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

    private String bearer(TestUser user) {
        return "Bearer " + tokens.forSubject(user.subject());
    }

    private static String body(MvcTestResult result) {
        try {
            return result.getResponse().getContentAsString(StandardCharsets.UTF_8);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
