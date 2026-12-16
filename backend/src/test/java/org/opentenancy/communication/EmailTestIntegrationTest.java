package org.opentenancy.communication;

import static org.opentenancy.jooq.Tables.APP_USER;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import java.util.UUID;

import com.icegreen.greenmail.util.GreenMail;
import org.opentenancy.IntegrationTest;
import org.opentenancy.TestDatabase;
import org.opentenancy.TestDatabase.TestUser;
import org.opentenancy.TestJwtConfiguration.TestTokens;
import jakarta.mail.Message;
import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** The test email of the organization settings (requirement 146). */
@IntegrationTest
class EmailTestIntegrationTest {

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private TestDatabase database;

    @Autowired
    private TestTokens tokens;

    @Autowired
    private GreenMail greenMail;

    private TestUser admin;
    private TestUser manager;

    @BeforeEach
    void organization() {
        long tenant = database.createOrganization("Email test " + UUID.randomUUID());
        admin = database.createUser(tenant, "ADMIN");
        manager = database.createUser(tenant, "MANAGER");
    }

    @Test
    void theAdministratorGetsTheTestEmailAtOnce() throws MessagingException {
        String address = "admin-" + UUID.randomUUID() + "@example.com";
        database.asOwner().update(APP_USER).set(APP_USER.EMAIL, address).where(APP_USER.ID.eq(admin.userId()))
                .execute();

        assertThat(get(admin, "/api/v1/organization/email")).hasStatusOk().bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.configured").isEqualTo(true);
            json.assertThat().extractingPath("$.from").isEqualTo("noreply@localhost");
        });
        assertThat(post(admin, "/api/v1/organization/email-test")).hasStatusOk().bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.sent").isEqualTo(true);
            json.assertThat().extractingPath("$.to").isEqualTo(address);
        });
        MimeMessage received = Arrays.stream(greenMail.getReceivedMessages()).filter(m -> {
            try {
                return address.equals(m.getRecipients(Message.RecipientType.TO)[0].toString());
            } catch (MessagingException _) {
                return false;
            }
        }).findFirst().orElseThrow();
        assertThat(received.getSubject()).isEqualTo("Test email from OpenTenancy");
    }

    @Test
    void onlyAdministratorsWithAnAddressMaySendIt() {
        assertThat(post(manager, "/api/v1/organization/email-test")).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(get(manager, "/api/v1/organization/email")).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(post(admin, "/api/v1/organization/email-test")).hasStatus(HttpStatus.CONFLICT);
    }

    private MvcTestResult get(TestUser user, String uri) {
        return mvc.get().uri(uri).header(HttpHeaders.AUTHORIZATION, "Bearer " + tokens.forSubject(user.subject()))
                .header(HttpHeaders.ACCEPT_LANGUAGE, "en").exchange();
    }

    private MvcTestResult post(TestUser user, String uri) {
        return mvc.post().uri(uri).header(HttpHeaders.AUTHORIZATION, "Bearer " + tokens.forSubject(user.subject()))
                .header(HttpHeaders.ACCEPT_LANGUAGE, "en").exchange();
    }
}
