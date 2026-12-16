package org.opentenancy.organization;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;

import org.opentenancy.IntegrationTest;
import org.opentenancy.TestDatabase;
import org.opentenancy.TestDatabase.TestUser;
import org.opentenancy.TestJwtConfiguration.TestTokens;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** The setup assistant of a new organization (requirement 154). */
@IntegrationTest
class SetupIntegrationTest {

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private TestDatabase database;

    @Autowired
    private TestTokens tokens;

    private TestUser admin;
    private TestUser clerk;
    private TestUser otherAdmin;

    @BeforeEach
    void newOrganizations() {
        long tenant = database.createOrganization("Setup " + UUID.randomUUID());
        admin = database.createUser(tenant, "ADMIN");
        clerk = database.createUser(tenant, "CLERK");
        otherAdmin = database.createUser(database.createOrganization("Other " + UUID.randomUUID()), "ADMIN");
    }

    @Test
    void aNewOrganizationAsksItsAdministratorToSetItUpUntilFinished() {
        assertThat(call(admin, "GET", "/api/v1/me")).bodyJson().extractingPath("$.setupPending").isEqualTo(true);
        assertThat(call(clerk, "GET", "/api/v1/me")).bodyJson().extractingPath("$.setupPending").isEqualTo(false);
        assertThat(call(admin, "GET", "/api/v1/organization/setup")).bodyJson().extractingPath("$.steps").asArray()
                .isEmpty();

        assertThat(call(admin, "PUT", "/api/v1/organization/setup/steps/ORGANIZATION")).hasStatusOk();
        assertThat(call(admin, "PUT", "/api/v1/organization/setup/steps/USERS")).hasStatusOk();
        // Marking a step twice keeps it once.
        assertThat(call(admin, "PUT", "/api/v1/organization/setup/steps/USERS")).bodyJson()
                .extractingPath("$.steps").asArray().containsExactly("ORGANIZATION", "USERS");
        assertThat(call(admin, "GET", "/api/v1/me")).bodyJson().extractingPath("$.setupPending").isEqualTo(true);

        assertThat(call(admin, "POST", "/api/v1/organization/setup/completion")).bodyJson()
                .extractingPath("$.completed").isEqualTo(true);
        assertThat(call(admin, "GET", "/api/v1/me")).bodyJson().extractingPath("$.setupPending").isEqualTo(false);
        // Each organization has its own state.
        assertThat(call(otherAdmin, "GET", "/api/v1/organization/setup")).bodyJson()
                .satisfies(json -> {
                    json.assertThat().extractingPath("$.completed").isEqualTo(false);
                    json.assertThat().extractingPath("$.steps").asArray().isEmpty();
                });
    }

    @Test
    void onlyAdministratorsUseTheAssistant() {
        assertThat(call(clerk, "GET", "/api/v1/organization/setup")).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(call(clerk, "POST", "/api/v1/organization/setup/completion")).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(call(admin, "PUT", "/api/v1/organization/setup/steps/NOTHING")).hasStatus(HttpStatus.BAD_REQUEST);
    }

    private MvcTestResult call(TestUser user, String method, String uri) {
        var request = switch (method) {
            case "PUT" -> mvc.put().uri(uri);
            case "POST" -> mvc.post().uri(uri);
            default -> mvc.get().uri(uri);
        };
        return request.header(HttpHeaders.AUTHORIZATION, "Bearer " + tokens.forSubject(user.subject())).exchange();
    }
}
