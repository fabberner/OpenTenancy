package org.opentenancy.communication;

import static org.opentenancy.jooq.Tables.APP_USER;
import static org.opentenancy.jooq.Tables.MAILBOX;
import static org.opentenancy.jooq.Tables.OPERATING_PROBLEM;
import static org.opentenancy.jooq.Tables.ORGANIZATION;
import static org.opentenancy.jooq.Tables.OUTGOING_EMAIL;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import com.icegreen.greenmail.util.GreenMail;
import com.icegreen.greenmail.util.ServerSetup;
import com.icegreen.greenmail.util.ServerSetupTest;
import com.jayway.jsonpath.JsonPath;
import org.opentenancy.IntegrationTest;
import org.opentenancy.TestDatabase;
import org.opentenancy.TestDatabase.TestUser;
import org.opentenancy.TestJwtConfiguration.TestTokens;
import org.opentenancy.shared.tenant.TenantContext;
import jakarta.mail.Address;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * The emails of the application through a shared mailbox (requirement 218, decisions 624–626): the mailbox's SMTP at
 * GreenMail instead of the installation's server, except for the emails of the installation itself.
 */
@IntegrationTest
class SystemSenderIntegrationTest {

    private static final String MAILBOXES = "/api/v1/mailboxes";

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private TestDatabase database;

    @Autowired
    private TestTokens tokens;

    @Autowired
    private EmailJob job;

    @Autowired
    private EmailDispatch dispatch;

    /** The installation's mail server. */
    @Autowired
    private GreenMail installation;

    /** The server of the shared mailbox. */
    private GreenMail server;
    private long tenant;
    private TestUser admin;
    private TestUser clerk;

    @BeforeEach
    void serverAndOrganization() throws Exception {
        installation.purgeEmailFromAllMailboxes();
        server = new GreenMail(ServerSetup.dynamicPort(ServerSetupTest.SMTP_IMAP));
        server.start();
        server.setUser("info@hausverwaltung.example", "info", "app-password");
        tenant = database.createOrganization("System sender " + UUID.randomUUID());
        database.asOwner().update(ORGANIZATION).set(ORGANIZATION.SENDER_NAME, "Hausverwaltung Berg")
                .set(ORGANIZATION.REPLY_TO_EMAIL, "post@hausverwaltung.example")
                .where(ORGANIZATION.ID.eq(tenant)).execute();
        admin = database.createUser(tenant, "ADMIN");
        clerk = database.createUser(tenant, "CLERK");
    }

    @AfterEach
    void stop() {
        server.stop();
    }

    @Test
    void theEmailsOfTheOrganizationLeaveThroughTheChosenSharedMailbox() throws Exception {
        long mailbox = mailbox(true, "app-password", admin);
        assertThat(JsonPath.<Object>read(body(get(admin, "/api/v1/organization/email")), "$.systemMailbox")).isNull();
        assertThat(put(admin, MAILBOXES + "/system-sender", "{\"mailboxId\": " + mailbox + "}"))
                .hasStatus(HttpStatus.NO_CONTENT);
        String settings = body(get(admin, "/api/v1/organization/email"));
        assertThat(JsonPath.<Integer>read(settings, "$.systemMailbox.id")).isEqualTo((int) mailbox);
        assertThat(JsonPath.<String>read(settings, "$.systemMailbox.address")).isEqualTo("info@hausverwaltung.example");
        assertThat(JsonPath.<Boolean>read(body(get(admin, MAILBOXES)), "$[0].systemSender")).isTrue();

        String mia = "mia-" + UUID.randomUUID() + "@example.org";
        queue(EmailSource.PORTAL, mia, "Ihr Zugang");
        String operator = "operator-" + UUID.randomUUID() + "@example.org";
        queue(EmailSource.INSTALLATION, operator, "Sicherung fehlgeschlagen");
        job.run();

        // Through the mailbox, from its address with the organization's name and reply-to.
        MimeMessage sent = received(server, mia);
        assertThat(sent).isNotNull();
        InternetAddress from = (InternetAddress) sent.getFrom()[0];
        assertThat(from.getAddress()).isEqualTo("info@hausverwaltung.example");
        assertThat(from.getPersonal()).isEqualTo("Hausverwaltung Berg");
        assertThat(((InternetAddress) sent.getReplyTo()[0]).getAddress()).isEqualTo("post@hausverwaltung.example");
        assertThat(received(installation, mia)).isNull();
        // No copy in "Sent" (decision 626).
        assertThat(body(get(admin, MAILBOXES + "/" + mailbox + "/folders"))).doesNotContain("Sent");
        // The installation's own emails keep the installation's server.
        assertThat(received(installation, operator)).isNotNull();
        assertThat(received(server, operator)).isNull();

        // The test email of the settings takes the same way.
        String address = "admin-" + UUID.randomUUID() + "@example.org";
        database.asOwner().update(APP_USER).set(APP_USER.EMAIL, address).where(APP_USER.ID.eq(admin.userId()))
                .execute();
        assertThat(JsonPath.<Boolean>read(body(post(admin, "/api/v1/organization/email-test", null)), "$.sent"))
                .isTrue();
        assertThat(received(server, address)).isNotNull();
        assertThat(received(installation, address)).isNull();

        // Back to the installation's server.
        assertThat(put(admin, MAILBOXES + "/system-sender", "{\"mailboxId\": null}"))
                .hasStatus(HttpStatus.NO_CONTENT);
        String later = "later-" + UUID.randomUUID() + "@example.org";
        queue(EmailSource.PORTAL, later, "Später");
        job.run();
        assertThat(received(installation, later)).isNotNull();
    }

    @Test
    void aRefusedSignInIsAFailedAttemptWithTheMailboxInTheProblemAndNoFallback() {
        long mailbox = mailbox(true, "wrong", admin);
        put(admin, MAILBOXES + "/system-sender", "{\"mailboxId\": " + mailbox + "}");
        String mia = "mia-" + UUID.randomUUID() + "@example.org";
        long email = queue(EmailSource.LETTER, mia, "Ihr Schreiben");
        // Two attempts failed already: the third makes it "not delivered" and opens the problem.
        database.asOwner().update(OUTGOING_EMAIL).set(OUTGOING_EMAIL.ATTEMPTS, 2)
                .set(OUTGOING_EMAIL.NEXT_ATTEMPT_AT, OffsetDateTime.now().minusMinutes(1))
                .where(OUTGOING_EMAIL.ID.eq(email)).execute();
        job.run();

        var row = database.asOwner().selectFrom(OUTGOING_EMAIL).where(OUTGOING_EMAIL.ID.eq(email)).fetchSingle();
        assertThat(row.getAttempts()).isEqualTo(3);
        assertThat(row.getStatus()).isEqualTo("QUEUED");
        assertThat(received(installation, mia)).isNull();
        assertThat(database.asOwner().select(MAILBOX.LAST_PROBLEM).from(MAILBOX).where(MAILBOX.ID.eq(mailbox))
                .fetchSingle(MAILBOX.LAST_PROBLEM)).isEqualTo("AUTHENTICATION");
        assertThat(database.asOwner().select(OPERATING_PROBLEM.RECORD_ID).from(OPERATING_PROBLEM)
                .where(OPERATING_PROBLEM.TENANT_ID.eq(tenant), OPERATING_PROBLEM.CODE.eq("EMAIL"))
                .fetchSingle(OPERATING_PROBLEM.RECORD_ID)).isEqualTo(mailbox);
    }

    @Test
    void onlyAdministratorsChooseOneSharedMailboxAndRemovingItResetsTheChoice() {
        long shared = mailbox(true, "app-password", admin);
        long other = mailbox(true, "app-password", admin);
        long personal = mailbox(false, "app-password", clerk);

        assertThat(put(clerk, MAILBOXES + "/system-sender", "{\"mailboxId\": " + shared + "}"))
                .hasStatus(HttpStatus.FORBIDDEN);
        assertThat(put(admin, MAILBOXES + "/system-sender", "{\"mailboxId\": " + personal + "}"))
                .hasStatus(HttpStatus.BAD_REQUEST).bodyJson().extractingPath("$.errors[0].field")
                .isEqualTo("mailboxId");
        put(admin, MAILBOXES + "/system-sender", "{\"mailboxId\": " + shared + "}");
        put(admin, MAILBOXES + "/system-sender", "{\"mailboxId\": " + other + "}");
        assertThat(systemSenders()).containsExactly(other);

        // The database keeps it to one shared mailbox per organization.
        assertThatThrownBy(() -> database.asOwner().update(MAILBOX).set(MAILBOX.SYSTEM_SENDER, true)
                .where(MAILBOX.ID.eq(shared)).execute()).isInstanceOf(org.jooq.exception.DataAccessException.class);
        assertThatThrownBy(() -> database.asOwner().update(MAILBOX).set(MAILBOX.SYSTEM_SENDER, true)
                .where(MAILBOX.ID.eq(personal)).execute()).isInstanceOf(org.jooq.exception.DataAccessException.class);

        List<Integer> versions = JsonPath.read(body(get(admin, MAILBOXES)), "$[?(@.id == " + other + ")].version");
        assertThat(mvc.delete().uri(MAILBOXES + "/" + other + "?version=" + versions.getFirst())
                .header(HttpHeaders.AUTHORIZATION, bearer(admin)).exchange()).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(systemSenders()).isEmpty();
        assertThat(JsonPath.<Object>read(body(get(admin, "/api/v1/organization/email")), "$.systemMailbox")).isNull();
    }

    private List<Long> systemSenders() {
        return database.asOwner().select(MAILBOX.ID).from(MAILBOX)
                .where(MAILBOX.TENANT_ID.eq(tenant), MAILBOX.SYSTEM_SENDER.isTrue()).fetch(MAILBOX.ID);
    }

    private long queue(EmailSource source, String address, String subject) {
        return TenantContext.callWithTenant(tenant, () -> dispatch.toAddress(source, 1, address, subject,
                "Guten Tag.")).emailId();
    }

    private static MimeMessage received(GreenMail mail, String recipient) {
        return Arrays.stream(mail.getReceivedMessages()).filter(m -> {
            try {
                Address[] to = m.getAllRecipients();
                return to != null && Arrays.stream(to).anyMatch(a -> a.toString().contains(recipient));
            } catch (jakarta.mail.MessagingException e) {
                return false;
            }
        }).findFirst().orElse(null);
    }

    private long mailbox(boolean shared, String password, TestUser user) {
        return ((Number) JsonPath.read(body(post(user, MAILBOXES, """
                {"address": "info@hausverwaltung.example", "displayName": "Hausverwaltung", "shared": %s,
                 "imapHost": "127.0.0.1", "imapPort": %d, "imapSecurity": "NONE",
                 "smtpHost": "127.0.0.1", "smtpPort": %d, "smtpSecurity": "NONE",
                 "username": "info", "password": "%s"}
                """.formatted(shared, server.getImap().getPort(), server.getSmtp().getPort(), password))), "$.id"))
                .longValue();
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

    private MvcTestResult put(TestUser user, String uri, String json) {
        return mvc.put().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer(user))
                .contentType(MediaType.APPLICATION_JSON).content(json).exchange();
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
