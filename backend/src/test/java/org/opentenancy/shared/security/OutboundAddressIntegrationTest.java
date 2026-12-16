package org.opentenancy.shared.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;

import org.opentenancy.IntegrationTest;
import org.opentenancy.TestDatabase;
import org.opentenancy.TestDatabase.TestUser;
import org.opentenancy.TestJwtConfiguration.TestTokens;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * With the check of the self-hosting package switched on, administrators cannot point Paperless-ngx, a mailbox or a
 * metering company at the installation itself (requirement 188, decision 548).
 */
@IntegrationTest
@TestPropertySource(properties = "app.outbound.check=true")
class OutboundAddressIntegrationTest {

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private TestDatabase database;

    @Autowired
    private TestTokens tokens;

    @Test
    void serversInsideTheInstallationAreRefusedWithAMessage() {
        TestUser admin = database.createUser(database.createOrganization("Outbound " + UUID.randomUUID()), "ADMIN");

        assertRefused(post(admin, "/api/v1/paperless/connection/test", """
                {"baseUrl": "http://127.0.0.1:8000", "token": "secret", "inboxTag": "Inbox", "filedTag": "Filed",
                 "ignoredTag": "Ignored", "invoiceNumberField": "Invoice", "amountField": "Amount"}"""));
        assertRefused(post(admin, "/api/v1/mailboxes/test", """
                {"address": "office@example.org", "imapHost": "localhost", "imapPort": 993, "imapSecurity": "SSL",
                 "smtpHost": "smtp.example.org", "smtpPort": 587, "smtpSecurity": "STARTTLS",
                 "username": "office@example.org", "password": "secret"}"""));
        assertRefused(post(admin, "/api/v1/metering-services", """
                {"name": "Messdienst", "authType": "BASIC", "baseUrl": "https://169.254.169.254/latest",
                 "username": "user", "secret": "secret"}"""));
    }

    @Test
    void connectionTestsOfMailboxesAreLimitedPerUser() {
        TestUser reader = database.createUser(database.createOrganization("Mail tests " + UUID.randomUUID()),
                "READONLY");
        String mailbox = """
                {"address": "me@example.org", "imapHost": "localhost", "imapPort": 993, "imapSecurity": "SSL",
                 "smtpHost": "localhost", "smtpPort": 587, "smtpSecurity": "STARTTLS",
                 "username": "me@example.org", "password": "secret"}""";
        for (int i = 0; i < 10; i++) {
            assertRefused(post(reader, "/api/v1/mailboxes/test", mailbox));
        }
        assertThat(post(reader, "/api/v1/mailboxes/test", mailbox)).hasStatus(HttpStatus.TOO_MANY_REQUESTS)
                .bodyJson().extractingPath("$.code").isEqualTo("TOO_MANY_REQUESTS");
    }

    private static void assertRefused(MvcTestResult result) {
        assertThat(result).hasStatus(HttpStatus.CONFLICT).bodyJson().extractingPath("$.code")
                .isEqualTo("ADDRESS_NOT_ALLOWED");
    }

    private MvcTestResult post(TestUser user, String uri, String json) {
        return mvc.post().uri(uri).header(HttpHeaders.AUTHORIZATION, "Bearer " + tokens.forSubject(user.subject()))
                .contentType(MediaType.APPLICATION_JSON).content(json).exchange();
    }
}
