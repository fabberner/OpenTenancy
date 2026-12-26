package org.opentenancy.portal;

import static org.opentenancy.jooq.Tables.NOTIFICATION;
import static org.opentenancy.jooq.Tables.PROPERTY;
import static org.opentenancy.jooq.Tables.TASK;
import static org.opentenancy.jooq.Tables.TICKET;
import static org.opentenancy.portal.PortalFixture.body;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.List;

import com.jayway.jsonpath.JsonPath;
import org.opentenancy.IntegrationTest;
import org.opentenancy.TestDatabase;
import org.opentenancy.TestDatabase.TestUser;
import org.opentenancy.TestJwtConfiguration.TestTokens;
import org.opentenancy.notifications.NotificationTestSupport;
import org.opentenancy.shared.time.BusinessDays;
import org.jooq.DSLContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** Who is notified of what (requirement 144, decisions 380 and 381). */
@IntegrationTest
class NotificationOccasionsIntegrationTest {

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private TestDatabase database;

    @Autowired
    private TestTokens tokens;

    @Autowired
    private NotificationTestSupport occasions;

    private PortalFixture a;
    private DSLContext owner;
    private TestUser responsible;
    private TestUser clerk;
    private TestUser reader;
    private String jonas;

    @BeforeEach
    void setUp() {
        a = new PortalFixture(mvc, database, tokens);
        owner = database.asOwner();
        responsible = database.createUser(a.tenant, "MANAGER");
        clerk = database.createUser(a.tenant, "CLERK");
        reader = database.createUser(a.tenant, "READONLY");
        jonas = a.portalLogin(a.jonas);
    }

    @Test
    void aDamageReportGoesToTheResponsibleElseToEveryoneWorkingOnTasks() {
        long first = report("Heizung kalt");
        assertThat(recipients("TICKET_NEW", first))
                .containsExactlyInAnyOrder(a.manager.userId(), responsible.userId(), clerk.userId());

        makeResponsible(responsible);
        long second = report("Fenster klemmt");
        assertThat(recipients("TICKET_NEW", second)).containsExactly(responsible.userId());
        // No names or titles in the notification: only the number.
        assertThat(owner.select(NOTIFICATION.PARAMS).from(NOTIFICATION)
                .where(NOTIFICATION.TENANT_ID.eq(a.tenant), NOTIFICATION.KIND.eq("TICKET_NEW"),
                        NOTIFICATION.RECORD_ID.eq(second)).fetchAny(NOTIFICATION.PARAMS).data())
                .doesNotContain("Fenster").contains("T-");
    }

    @Test
    void repliesGoToTheAssigneeAndNeverToTheirAuthor() {
        makeResponsible(responsible);
        long ticket = report("Wasserhahn tropft");
        owner.update(TICKET).set(TICKET.ASSIGNEE_ID, clerk.userId()).where(TICKET.ID.eq(ticket)).execute();

        assertThat(a.post(jonas, "/api/v1/portal/tickets/" + ticket + "/comments", "{\"text\": \"Noch da\"}"))
                .hasStatusOk();
        assertThat(recipients("TICKET_REPLY", ticket)).containsExactly(clerk.userId());

        // The assignee writes: nobody else is the assignee, so nobody is notified – not the author.
        owner.deleteFrom(NOTIFICATION).where(NOTIFICATION.TENANT_ID.eq(a.tenant)).execute();
        assertThat(a.post(clerk, "/api/v1/tickets/" + ticket + "/events", "{\"text\": \"Termin am Montag\"}"))
                .hasStatusOk();
        assertThat(recipients("TICKET_REPLY", ticket)).isEmpty();
    }

    @Test
    void requestsAndTheirRepliesGoToWhoDecidesRequests() {
        long request = PortalFixture.id(a.post(jonas, "/api/v1/portal/requests", """
                {"type": "OTHER", "leaseId": %d, "payload": {"text": "Namensschild"}}
                """.formatted(a.leaseJonas)));
        // REQUEST_DECIDE: managers and clerks, not the reader.
        assertThat(recipients("REQUEST_NEW", request))
                .containsExactlyInAnyOrder(a.manager.userId(), responsible.userId(), clerk.userId());

        MvcTestResult asked = a.post(clerk, "/api/v1/requests/" + request + "/messages",
                "{\"text\": \"Welcher Name?\", \"question\": true}");
        assertThat(asked).hasStatusOk();
        // The clerk wrote: the others learn of it, the clerk does not.
        assertThat(recipients("REQUEST_REPLY", request))
                .containsExactlyInAnyOrder(a.manager.userId(), responsible.userId());

        owner.deleteFrom(NOTIFICATION).where(NOTIFICATION.TENANT_ID.eq(a.tenant)).execute();
        assertThat(a.post(jonas, "/api/v1/portal/requests/" + request + "/messages", "{\"text\": \"Schulz\"}"))
                .hasStatusOk();
        assertThat(recipients("REQUEST_REPLY", request))
                .containsExactlyInAnyOrder(a.manager.userId(), responsible.userId(), clerk.userId());
        assertThat(recipients("REQUEST_REPLY", request)).doesNotContain(reader.userId());
    }

    @Test
    void dueAndOverdueTasksNotifyTheAssigneeOnceADay() {
        LocalDate today = BusinessDays.today();
        long due = task(today.plusDays(1), clerk.userId());
        long overdue = task(today.minusDays(1), null);
        long later = task(today.plusDays(5), clerk.userId());
        makeResponsible(responsible);

        assertThat(occasions.runDaily(a.tenant, today)).isPositive();
        // Idempotent: the second run of the day writes nothing.
        assertThat(occasions.runDaily(a.tenant, today)).isZero();
        assertThat(recipients("TASK_DUE", due)).containsExactly(clerk.userId());
        // Without assignee: the responsible user of the task's property.
        assertThat(recipients("TASK_OVERDUE", overdue)).containsExactly(responsible.userId());
        assertThat(owner.fetchCount(NOTIFICATION, NOTIFICATION.RECORD_ID.eq(later),
                NOTIFICATION.RECORD_TABLE.eq("task"))).isZero();
    }

    @Test
    void aRecipientWithoutThePermissionGetsNothing() {
        makeResponsible(reader);
        long ticket = report("Licht im Flur");
        // The responsible reader may not work on tickets: nobody is notified rather than the wrong person.
        assertThat(recipients("TICKET_NEW", ticket)).isEmpty();
        assertThat(a.get(reader, "/api/v1/notifications/unread")).hasStatus(HttpStatus.OK);
    }

    private long report(String title) {
        MvcTestResult created = a.post(jonas, "/api/v1/portal/tickets", """
                {"leaseId": %d, "unitId": %d, "title": "%s", "urgent": false}
                """.formatted(a.leaseJonas, a.flat1, title));
        assertThat(created).hasStatus(HttpStatus.CREATED);
        return ((Number) JsonPath.read(body(created), "$.ticket.id")).longValue();
    }

    private long task(LocalDate due, Long assignee) {
        return owner.insertInto(TASK)
                .set(TASK.TENANT_ID, a.tenant)
                .set(TASK.TYPE, "REMINDER")
                .set(TASK.TITLE, "Rauchmelder prüfen")
                .set(TASK.DUE_DATE, due)
                .set(TASK.ASSIGNEE_ID, assignee)
                .set(TASK.PROPERTY_ID, a.propertyId)
                .returning(TASK.ID).fetchSingle(TASK.ID);
    }

    private void makeResponsible(TestUser user) {
        owner.update(PROPERTY).set(PROPERTY.RESPONSIBLE_USER_ID, user.userId())
                .where(PROPERTY.ID.eq(a.propertyId)).execute();
    }

    private List<Long> recipients(String kind, long recordId) {
        return owner.select(NOTIFICATION.USER_ID).from(NOTIFICATION)
                .where(NOTIFICATION.TENANT_ID.eq(a.tenant), NOTIFICATION.KIND.eq(kind),
                        NOTIFICATION.RECORD_ID.eq(recordId))
                .fetch(NOTIFICATION.USER_ID);
    }
}
