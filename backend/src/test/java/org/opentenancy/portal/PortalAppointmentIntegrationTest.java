package org.opentenancy.portal;

import static org.opentenancy.jooq.Tables.OUTGOING_EMAIL;
import static org.assertj.core.api.Assertions.assertThat;

import java.io.UnsupportedEncodingException;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

import com.jayway.jsonpath.JsonPath;
import org.opentenancy.IntegrationTest;
import org.opentenancy.TestDatabase;
import org.opentenancy.TestJwtConfiguration.TestTokens;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** Appointments offered to tenants and booked in the portal (requirement 177, decision 486). */
@IntegrationTest
class PortalAppointmentIntegrationTest {

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private TestDatabase database;

    @Autowired
    private TestTokens tokens;

    private PortalFixture a;
    private String jonas;
    private String mia;

    @BeforeEach
    void createPortalUsers() {
        a = new PortalFixture(mvc, database, tokens);
        jonas = a.portalLogin(a.jonas);
        mia = a.portalLogin(a.mia);
    }

    @Test
    void theTenantBooksASlotAndTheOtherSlotsAreReleased() {
        Instant first = Instant.now().plus(3, ChronoUnit.DAYS).truncatedTo(ChronoUnit.HOURS);
        Instant second = first.plus(1, ChronoUnit.DAYS);
        String created = body(a.post(a.manager, "/api/v1/appointment-offers", """
                {"leaseId": %d, "title": "Reparatur Wasserhahn", "place": "WE 01",
                 "slots": [{"startsAt": "%s", "endsAt": "%s"}, {"startsAt": "%s", "endsAt": "%s"}]}
                """.formatted(a.leaseJonas, first, first.plusSeconds(3600), second, second.plusSeconds(3600))));
        long offer = ((Number) JsonPath.read(created, "$.id")).longValue();
        List<Integer> slots = JsonPath.read(created, "$.slots[*].id");

        assertThat(a.get(jonas, "/api/v1/portal/appointment-offers")).bodyJson()
                .extractingPath("$[0].slots").asArray().hasSize(2);
        assertThat(a.get(mia, "/api/v1/portal/appointment-offers")).bodyJson().extractingPath("$").asArray()
                .isEmpty();
        assertThat(a.post(mia, "/api/v1/portal/appointment-offers/" + offer + "/slots/" + slots.get(1) + "/booking",
                "{}")).hasStatus(HttpStatus.NOT_FOUND);

        assertThat(a.post(jonas, "/api/v1/portal/appointment-offers/" + offer + "/slots/" + slots.get(1)
                + "/booking", "{}")).hasStatusOk();
        assertThat(a.get(jonas, "/api/v1/portal/appointment-offers")).bodyJson().extractingPath("$").asArray()
                .isEmpty();
        assertThat(a.get(jonas, "/api/v1/portal/appointments")).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$[0].title").isEqualTo("Reparatur Wasserhahn");
            json.assertThat().extractingPath("$[0].cancellable").isEqualTo(true);
        });
        assertThat(a.post(jonas, "/api/v1/portal/appointment-offers/" + offer + "/slots/" + slots.get(0)
                + "/booking", "{}")).hasStatus(HttpStatus.CONFLICT).bodyJson().extractingPath("$.code")
                .isEqualTo("SLOT_TAKEN");
        // Confirmation with the calendar file to the tenant who has an email address.
        assertThat(database.asOwner().fetchCount(OUTGOING_EMAIL, OUTGOING_EMAIL.TENANT_ID.eq(a.tenant),
                OUTGOING_EMAIL.SOURCE.eq("APPOINTMENT"), OUTGOING_EMAIL.CALENDAR.isNotNull())).isEqualTo(1);

        // Cancelled: the offer is open again.
        long appointment = ((Number) JsonPath.read(body(a.get(jonas, "/api/v1/portal/appointments")), "$[0].id"))
                .longValue();
        assertThat(a.post(jonas, "/api/v1/portal/appointments/" + appointment + "/cancellation", "{}"))
                .hasStatus(HttpStatus.NO_CONTENT);
        assertThat(a.get(jonas, "/api/v1/portal/appointment-offers")).bodyJson().extractingPath("$[0].slots")
                .asArray().hasSize(2);
    }

    private static String body(MvcTestResult result) {
        try {
            return result.getResponse().getContentAsString();
        } catch (UnsupportedEncodingException e) {
            throw new IllegalStateException(e);
        }
    }
}
