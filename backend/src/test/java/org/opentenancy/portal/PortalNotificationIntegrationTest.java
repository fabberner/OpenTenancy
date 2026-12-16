package org.opentenancy.portal;

import static org.opentenancy.jooq.Tables.OUTGOING_EMAIL;
import static org.opentenancy.portal.PortalFixture.body;
import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.util.List;

import com.jayway.jsonpath.JsonPath;
import org.opentenancy.IntegrationTest;
import org.opentenancy.TestDatabase;
import org.opentenancy.TestJwtConfiguration.TestTokens;
import org.opentenancy.shared.tenant.TenantContext;
import org.jooq.Record2;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.transaction.support.TransactionTemplate;

/** The bell of the portal and the new email switches (requirement 145, decision 385). */
@IntegrationTest
class PortalNotificationIntegrationTest {

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private TestDatabase database;

    @Autowired
    private TestTokens tokens;

    @Autowired
    private PortalNotifications notifications;

    @Autowired
    private TransactionTemplate transactions;

    private PortalFixture a;
    private String jonas;
    private String mia;
    private long ticket;

    @BeforeEach
    void setUp() {
        a = new PortalFixture(mvc, database, tokens);
        jonas = a.portalLogin(a.jonas);
        mia = a.portalLogin(a.mia);
        MvcTestResult created = a.post(jonas, "/api/v1/portal/tickets", """
                {"leaseId": %d, "unitId": %d, "title": "Heizung kalt", "urgent": false}
                """.formatted(a.leaseJonas, a.flat1));
        ticket = ((Number) JsonPath.read(body(created), "$.ticket.id")).longValue();
    }

    @Test
    void aReplyRingsTheBellAndSendsAnEmailWithoutContent() {
        reply("Der Techniker kommt morgen.");

        assertThat(unread(jonas)).isEqualTo(1);
        String list = body(a.get(jonas, "/api/v1/portal/notifications"));
        assertThat(JsonPath.<List<String>>read(list, "$.items[*].kind")).containsExactly("PORTAL_REPLY");
        assertThat(JsonPath.<String>read(list, "$.items[0].recordTable")).isEqualTo("ticket");
        assertThat(emails()).singleElement().satisfies(email -> {
            // The correspondence language is the organization's: German.
            assertThat(email.value1()).startsWith("Neue Antwort im Portal");
            assertThat(email.value2()).contains("/portal/tickets/" + ticket).doesNotContain("Techniker");
        });

        // Others see nothing, in the same organization and another one; foreign ids are not found.
        assertThat(unread(mia)).isZero();
        PortalFixture b = new PortalFixture(mvc, database, tokens);
        String other = b.portalLogin(b.jonas);
        assertThat(unread(other)).isZero();
        int id = JsonPath.read(list, "$.items[0].id");
        assertThat(a.post(mia, "/api/v1/portal/notifications/" + id + "/read", "")).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(b.post(other, "/api/v1/portal/notifications/" + id + "/read", ""))
                .hasStatus(HttpStatus.NOT_FOUND);
        // Staff do not see portal notifications in their bell.
        assertThat(JsonPath.<List<String>>read(body(a.get(a.manager, "/api/v1/notifications")), "$.items[*].kind"))
                .containsExactly("TICKET_NEW");

        assertThat(a.post(jonas, "/api/v1/portal/notifications/" + id + "/read", ""))
                .hasStatus(HttpStatus.NO_CONTENT);
        assertThat(unread(jonas)).isZero();
    }

    @Test
    void switchedOffKindsStayInTheBellWithoutEmail() {
        String profile = body(a.get(jonas, "/api/v1/portal/profile"));
        assertThat(JsonPath.<Boolean>read(profile, "$.notifyReplies")).isTrue();
        assertThat(a.put(jonas, "/api/v1/portal/profile", """
                {"notifyDocuments": true, "notifyTickets": true, "notifyReplies": false, "notifyLetters": false,
                 "notifyReadings": true, "contactVersion": %d, "accountVersion": %d}
                """.formatted(JsonPath.<Integer>read(profile, "$.contactVersion"),
                JsonPath.<Integer>read(profile, "$.accountVersion")))).hasStatusOk();
        profile = body(a.get(jonas, "/api/v1/portal/profile"));
        assertThat(JsonPath.<Boolean>read(profile, "$.notifyReplies")).isFalse();
        assertThat(JsonPath.<Boolean>read(profile, "$.notifyLetters")).isFalse();

        reply("Der Techniker kommt morgen.");
        assertThat(unread(jonas)).isEqualTo(1);
        assertThat(emails()).isEmpty();

        // An old client without the new switches keeps them unchanged.
        assertThat(a.put(jonas, "/api/v1/portal/profile", """
                {"notifyDocuments": true, "notifyTickets": true,
                 "contactVersion": %d, "accountVersion": %d}
                """.formatted(JsonPath.<Integer>read(profile, "$.contactVersion"),
                JsonPath.<Integer>read(profile, "$.accountVersion")))).hasStatusOk();
        assertThat(JsonPath.<Boolean>read(body(a.get(jonas, "/api/v1/portal/profile")), "$.notifyReplies"))
                .isFalse();
    }

    @Test
    void aNewLetterHasItsOwnEmail() {
        long letter = PortalFixture.id(mvc.post().uri("/api/v1/leases/" + a.leaseJonas + "/documents")
                .header(HttpHeaders.AUTHORIZATION, a.bearer(a.manager.subject()))
                .multipart()
                .file(new MockMultipartFile("file", "Brief.pdf", "application/pdf",
                        "%PDF-1.4 letter".getBytes(StandardCharsets.US_ASCII)))
                .param("category", "LETTER")
                .exchange());
        a.share(letter);

        assertThat(JsonPath.<List<String>>read(body(a.get(jonas, "/api/v1/portal/notifications")),
                "$.items[*].kind")).contains("PORTAL_LETTER");
        assertThat(emails()).extracting(Record2::value1).singleElement().asString()
                .startsWith("Neuer Brief im Portal");
    }

    @Test
    void severalOccasionsOfOneActionGoInOneEmail() {
        TenantContext.callWithTenant(a.tenant, () -> transactions.execute(status -> {
            notifications.requestReplied(a.jonas, 1);
            notifications.requestChanged(a.jonas, 1);
            return null;
        }));

        assertThat(unread(jonas)).isEqualTo(2);
        assertThat(emails()).singleElement().satisfies(email -> {
            assertThat(email.value1()).startsWith("Neues im Portal");
            assertThat(email.value2()).contains("im Portal liegen 2 neue Nachrichten für Sie bereit");
        });
    }

    private void reply(String text) {
        assertThat(a.post(a.manager, "/api/v1/tickets/" + ticket + "/events",
                "{\"text\": \"%s\", \"visibleToReporter\": true}".formatted(text))).hasStatusOk();
    }

    private int unread(String subject) {
        return JsonPath.read(body(a.get(subject, "/api/v1/portal/notifications/unread")), "$.unread");
    }

    /** Subject and text of the portal emails to Jonas. */
    private List<Record2<String, String>> emails() {
        return database.asOwner().select(OUTGOING_EMAIL.SUBJECT, OUTGOING_EMAIL.TEXT).from(OUTGOING_EMAIL)
                .where(OUTGOING_EMAIL.TENANT_ID.eq(a.tenant), OUTGOING_EMAIL.SOURCE.eq("PORTAL"),
                        OUTGOING_EMAIL.RECIPIENTS.contains("jonas@example.com"))
                .orderBy(OUTGOING_EMAIL.ID)
                .fetch();
    }
}
