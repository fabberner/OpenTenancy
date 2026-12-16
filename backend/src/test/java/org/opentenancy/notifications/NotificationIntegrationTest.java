package org.opentenancy.notifications;

import static org.opentenancy.jooq.Tables.APP_USER;
import static org.opentenancy.jooq.Tables.NOTIFICATION;
import static org.opentenancy.jooq.Tables.OUTGOING_EMAIL;
import static org.assertj.core.api.Assertions.assertThat;

import java.io.UnsupportedEncodingException;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import org.opentenancy.IntegrationTest;
import org.opentenancy.TestDatabase;
import org.opentenancy.TestDatabase.TestUser;
import org.opentenancy.TestJwtConfiguration.TestTokens;
import org.opentenancy.shared.tenant.TenantContext;
import org.jooq.DSLContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** The bell, preferences and emails of notifications (requirement 143, ADR-047). */
@IntegrationTest
class NotificationIntegrationTest {

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private TestDatabase database;

    @Autowired
    private TestTokens tokens;

    @Autowired
    private NotificationService service;

    @Autowired
    private NotificationMailer mailer;

    @Autowired
    private NotificationRepository repository;

    private DSLContext owner;
    private long tenant;
    private TestUser admin;
    private TestUser manager;
    private TestUser reader;

    @BeforeEach
    void organization() {
        owner = database.asOwner();
        tenant = database.createOrganization("Notifications " + UUID.randomUUID());
        admin = database.createUser(tenant, "ADMIN");
        manager = database.createUser(tenant, "MANAGER");
        reader = database.createUser(tenant, "READONLY");
        owner.update(APP_USER).set(APP_USER.EMAIL, "mia@example.com").set(APP_USER.LANGUAGE, "en")
                .where(APP_USER.ID.eq(manager.userId())).execute();
    }

    @Test
    void theBellListsOwnNotificationsAndMarksThemRead() {
        notify(NotificationKind.TICKET_NEW, 11, "T-000011", List.of(manager.userId(), reader.userId()));
        notify(NotificationKind.TICKET_NEW, 12, "T-000012", List.of(manager.userId()));

        // The reader may not work on tickets: no notification (requirement 144).
        assertThat(JsonPath.<Integer>read(body(get(reader, "/api/v1/notifications/unread")), "$.unread")).isZero();
        assertThat(JsonPath.<Integer>read(body(get(manager, "/api/v1/notifications/unread")), "$.unread")).isEqualTo(2);
        String list = body(get(manager, "/api/v1/notifications"));
        assertThat(JsonPath.<List<Integer>>read(list, "$.items[*].recordId")).containsExactly(12, 11);
        assertThat(JsonPath.<String>read(list, "$.items[0].params.number")).isEqualTo("T-000012");
        int first = JsonPath.read(list, "$.items[0].id");

        // Someone else's notification cannot be marked read.
        assertThat(post(admin, "/api/v1/notifications/" + first + "/read", "")).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(post(manager, "/api/v1/notifications/" + first + "/read", ""))
                .hasStatus(HttpStatus.NO_CONTENT);
        assertThat(JsonPath.<List<Integer>>read(body(get(manager, "/api/v1/notifications?unread=true")),
                "$.items[*].recordId")).containsExactly(11);
        assertThat(post(manager, "/api/v1/notifications/read", "")).hasStatusOk();
        assertThat(JsonPath.<Integer>read(body(get(manager, "/api/v1/notifications/unread")), "$.unread")).isZero();
    }

    @Test
    void theActingUserIsNeverNotifiedOfTheirOwnAction() {
        int written = TenantContext.callAsUser(tenant, manager.userId(), () -> service.notify(
                NotificationKind.TICKET_REPLY, 5, Map.of("number", "T-000005"), List.of(manager.userId())));
        assertThat(written).isZero();
    }

    @Test
    void theUsersChoiceWinsOverTheOrganizationsDefault() {
        String defaults = """
                {"preferences": [{"kind": "TICKET_NEW", "delivery": "DAILY"},
                                 {"kind": "TASK_DUE", "delivery": "OFF"}]}""";
        assertThat(put(manager, "/api/v1/organization/notification-defaults", defaults))
                .hasStatus(HttpStatus.FORBIDDEN);
        assertThat(put(admin, "/api/v1/organization/notification-defaults", defaults)).hasStatusOk();

        String effective = body(get(manager, "/api/v1/me/notification-preferences"));
        assertThat(JsonPath.<List<String>>read(effective, "$[?(@.kind == 'TICKET_NEW')].delivery"))
                .containsExactly("DAILY");
        // Kinds without a default keep the built-in delivery.
        assertThat(JsonPath.<List<String>>read(effective, "$[?(@.kind == 'REQUEST_NEW')].delivery"))
                .containsExactly("IMMEDIATE");

        assertThat(put(manager, "/api/v1/me/notification-preferences",
                "{\"preferences\": [{\"kind\": \"TICKET_NEW\", \"delivery\": \"OFF\"}]}")).hasStatusOk();
        effective = body(get(manager, "/api/v1/me/notification-preferences"));
        assertThat(JsonPath.<List<String>>read(effective, "$[?(@.kind == 'TICKET_NEW')].delivery"))
                .containsExactly("OFF");
        assertThat(JsonPath.<List<String>>read(effective, "$[?(@.kind == 'TASK_DUE')].delivery"))
                .containsExactly("OFF");
        // Another user still gets the organization's default.
        assertThat(JsonPath.<List<String>>read(body(get(admin, "/api/v1/me/notification-preferences")),
                "$[?(@.kind == 'TICKET_NEW')].delivery")).containsExactly("DAILY");
    }

    @Test
    void immediateEmailsBundleOccasionsAndNameOnlyKindNumberAndLink() {
        notify(NotificationKind.TICKET_NEW, 21, "T-000021", List.of(manager.userId()));
        notify(NotificationKind.TICKET_NEW, 22, "T-000022", List.of(manager.userId()));
        notify(NotificationKind.TICKET_NEW, 23, "T-000023", List.of(manager.userId()));
        Instant now = Instant.now();

        // Still within the minute of quiet: nothing yet.
        assertThat(inTenant(() -> mailer.sendImmediate(now))).isZero();
        // Later all three go in one email.
        assertThat(inTenant(() -> mailer.sendImmediate(now.plus(Duration.ofMinutes(2))))).isEqualTo(1);
        assertThat(inTenant(() -> mailer.sendImmediate(now.plus(Duration.ofMinutes(3))))).isZero();

        var email = owner.selectFrom(OUTGOING_EMAIL)
                .where(OUTGOING_EMAIL.TENANT_ID.eq(tenant), OUTGOING_EMAIL.SOURCE.eq("NOTIFICATION")).fetchSingle();
        assertThat(email.getRecipients()).contains("mia@example.com");
        assertThat(email.getSubject()).isEqualTo("New in your property management");
        assertThat(email.getText()).contains("3 new tickets", "/notifications?kind=TICKET_NEW",
                "your menu at the top right > Notifications");
        // Decision 383: no names of users, contacts or titles.
        assertThat(email.getText()).doesNotContain("Mia", "Schulz");
    }

    @Test
    void theDailySummaryCollectsTheDayAndOffSendsNothing() {
        assertThat(put(manager, "/api/v1/me/notification-preferences", """
                {"preferences": [{"kind": "TICKET_NEW", "delivery": "DAILY"},
                                 {"kind": "REQUEST_NEW", "delivery": "OFF"}]}""")).hasStatusOk();
        notify(NotificationKind.TICKET_NEW, 31, "T-000031", List.of(manager.userId()));
        notify(NotificationKind.REQUEST_NEW, 32, "32", List.of(manager.userId()));
        Instant later = Instant.now().plus(Duration.ofMinutes(10));

        assertThat(inTenant(() -> mailer.sendImmediate(later))).isZero();
        assertThat(inTenant(() -> mailer.sendDigest(later, later))).isEqualTo(1);
        assertThat(inTenant(() -> mailer.sendDigest(later, later))).isZero();

        String text = owner.select(OUTGOING_EMAIL.TEXT).from(OUTGOING_EMAIL)
                .where(OUTGOING_EMAIL.TENANT_ID.eq(tenant)).fetchSingle(OUTGOING_EMAIL.TEXT);
        assertThat(text).contains("this happened since the last summary", "New ticket T-000031", "/tickets/31")
                .doesNotContain("request");
    }

    @Test
    void dailyOccasionsAreWrittenOncePerDay() {
        var day = java.time.LocalDate.of(2026, 12, 3);
        for (int run = 0; run < 2; run++) {
            TenantContext.callWithTenant(tenant, () -> service.notifyOnce(NotificationKind.TASK_DUE, 7,
                    Map.of(), List.of(manager.userId()), day));
        }
        assertThat(owner.fetchCount(NOTIFICATION, NOTIFICATION.TENANT_ID.eq(tenant))).isEqualTo(1);
    }

    @Test
    void oldNotificationsAreDeleted() {
        notify(NotificationKind.TICKET_NEW, 41, "T-000041", List.of(manager.userId()));
        assertThat(inTenant(() -> repository.deleteOld(Instant.now().plus(Duration.ofDays(100))))).isZero();
        assertThat(inTenant(() -> repository.deleteOld(Instant.now().plus(Duration.ofDays(181))))).isEqualTo(1);
    }

    private void notify(NotificationKind kind, long recordId, String number, List<Long> users) {
        TenantContext.callWithTenant(tenant, () -> service.notify(kind, recordId, Map.of("number", number), users));
    }

    private int inTenant(ScopedValue.CallableOp<Integer, RuntimeException> work) {
        return TenantContext.callWithTenant(tenant, work);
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

    private String bearer(TestUser user) {
        return "Bearer " + tokens.forSubject(user.subject());
    }

    private static String body(MvcTestResult result) {
        assertThat(result).hasStatusOk();
        try {
            return result.getResponse().getContentAsString();
        } catch (UnsupportedEncodingException e) {
            throw new IllegalStateException(e);
        }
    }
}
