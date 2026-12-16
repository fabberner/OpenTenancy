package org.opentenancy.portal;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;

import org.opentenancy.IntegrationTest;
import org.opentenancy.TestDatabase;
import org.opentenancy.TestDatabase.TestUser;
import org.opentenancy.TestJwtConfiguration.TestTokens;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** The state of the interactive tour per staff user and per portal account (requirement 052). */
@IntegrationTest
class TourIntegrationTest {

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private TestDatabase database;

    @Autowired
    private TestTokens tokens;

    private PortalFixture f;

    @BeforeEach
    void createOrganization() {
        f = new PortalFixture(mvc, database, tokens);
    }

    @Test
    void staffUsersSeePostponeAndResetTheirOwnTour() {
        TestUser clerk = database.createUser(f.tenant, "CLERK");
        assertThat(f.get(f.manager, "/api/v1/me")).bodyJson().extractingPath("$.tour").isEqualTo("NEW");

        assertThat(put(f.manager.subject(), "/api/v1/me/tour", "POSTPONED")).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(f.get(f.manager, "/api/v1/me")).bodyJson().extractingPath("$.tour").isEqualTo("POSTPONED");
        assertThat(put(f.manager.subject(), "/api/v1/me/tour", "SEEN")).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(f.get(f.manager, "/api/v1/me")).bodyJson().extractingPath("$.tour").isEqualTo("SEEN");
        // Other users are not affected; NEW offers the tour again.
        assertThat(f.get(clerk, "/api/v1/me")).bodyJson().extractingPath("$.tour").isEqualTo("NEW");
        assertThat(put(f.manager.subject(), "/api/v1/me/tour", "NEW")).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(f.get(f.manager, "/api/v1/me")).bodyJson().extractingPath("$.tour").isEqualTo("NEW");

        // Requirement 140: the step where the tour was ended, to continue there; finishing clears it.
        assertThat(f.put(f.manager, "/api/v1/me/tour", "{\"state\": \"SEEN\", \"progress\": \"lease.rent\"}"))
                .hasStatus(HttpStatus.NO_CONTENT);
        assertThat(f.get(f.manager, "/api/v1/me")).bodyJson().extractingPath("$.tourProgress").isEqualTo("lease.rent");
        assertThat(put(f.manager.subject(), "/api/v1/me/tour", "SEEN")).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(f.get(f.manager, "/api/v1/me")).bodyJson().extractingPath("$.tourProgress").isNull();
        assertThat(f.put(f.manager, "/api/v1/me/tour", "{\"state\": \"SEEN\", \"progress\": \"<x>\"}"))
                .hasStatus(HttpStatus.BAD_REQUEST);

        assertThat(f.put(f.manager, "/api/v1/me/tour", "{}")).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(put(f.manager.subject(), "/api/v1/me/tour", "LATER")).hasStatus(HttpStatus.BAD_REQUEST);
    }

    @Test
    void portalUsersHaveTheirOwnTourState() {
        String jonas = f.portalLogin(f.jonas);
        String mia = f.portalLogin(f.mia);
        assertThat(f.get(jonas, "/api/v1/portal/me")).bodyJson().extractingPath("$.tour").isEqualTo("NEW");

        assertThat(put(jonas, "/api/v1/portal/me/tour", "SEEN")).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(f.get(jonas, "/api/v1/portal/me")).bodyJson().extractingPath("$.tour").isEqualTo("SEEN");
        // Isolation: another portal account keeps its own state.
        assertThat(f.get(mia, "/api/v1/portal/me")).bodyJson().extractingPath("$.tour").isEqualTo("NEW");
        // Staff users cannot use the portal endpoint.
        assertThat(put(f.manager.subject(), "/api/v1/portal/me/tour", "SEEN")).hasStatus(HttpStatus.FORBIDDEN);
    }

    private MvcTestResult put(String subject, String uri, String state) {
        return mvc.put().uri(uri).header("Authorization", f.bearer(subject))
                .contentType(MediaType.APPLICATION_JSON)
                .content(("{\"state\": \"" + state + "\"}").getBytes(StandardCharsets.UTF_8)).exchange();
    }
}
