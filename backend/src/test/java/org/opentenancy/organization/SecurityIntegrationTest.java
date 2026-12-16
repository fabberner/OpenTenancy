package org.opentenancy.organization;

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
import org.springframework.test.web.servlet.assertj.MockMvcTester;

/** Authentication and authorization of the REST API with signed tokens (ADR-003). */
@IntegrationTest
class SecurityIntegrationTest {

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private TestDatabase database;

    @Autowired
    private TestTokens tokens;

    private String bearer(String subject) {
        return "Bearer " + tokens.forSubject(subject);
    }

    @Test
    void apiWithoutTokenIsUnauthorized() {
        assertThat(mvc.get().uri("/api/v1/me")).hasStatus(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void apiWithInvalidTokenIsUnauthorized() {
        assertThat(mvc.get().uri("/api/v1/me").header(HttpHeaders.AUTHORIZATION, "Bearer not-a-jwt"))
                .hasStatus(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void validTokenOfUnknownUserIsForbidden() {
        assertThat(mvc.get().uri("/api/v1/me")
                .header(HttpHeaders.AUTHORIZATION, bearer(UUID.randomUUID().toString())))
                .hasStatus(HttpStatus.FORBIDDEN);
    }

    @Test
    void userWithoutRoleIsForbidden() {
        long tenant = database.createOrganization("No roles " + UUID.randomUUID());
        TestUser user = database.createUser(tenant);

        assertThat(mvc.get().uri("/api/v1/me").header(HttpHeaders.AUTHORIZATION, bearer(user.subject())))
                .hasStatus(HttpStatus.FORBIDDEN);
    }

    @Test
    void meReturnsOrganizationAndRolesFromTheDatabase() {
        long tenant = database.createOrganization("Me " + UUID.randomUUID());
        TestUser user = database.createUser(tenant, "MANAGER", "ACCOUNTANT");

        var response = assertThat(mvc.get().uri("/api/v1/me")
                .header(HttpHeaders.AUTHORIZATION, bearer(user.subject())))
                .hasStatusOk()
                .bodyJson();
        response.extractingPath("$.userId").isEqualTo((int) user.userId());
        response.extractingPath("$.organizationId").isEqualTo((int) tenant);
        response.extractingPath("$.roles").asArray().containsExactlyInAnyOrder("MANAGER", "ACCOUNTANT");
    }

    @Test
    void unknownApiPathReturnsProblemDetailForAuthenticatedUser() {
        long tenant = database.createOrganization("404 " + UUID.randomUUID());
        TestUser user = database.createUser(tenant, "READONLY");

        assertThat(mvc.get().uri("/api/v1/does-not-exist")
                .header(HttpHeaders.AUTHORIZATION, bearer(user.subject())))
                .hasStatus(HttpStatus.NOT_FOUND)
                .bodyJson()
                .extractingPath("$.status").isEqualTo(404);
    }

    @Test
    void pathsOutsideTheApiAreDenied() {
        long tenant = database.createOrganization("Deny " + UUID.randomUUID());
        TestUser user = database.createUser(tenant, "ADMIN");

        assertThat(mvc.get().uri("/actuator/env").header(HttpHeaders.AUTHORIZATION, bearer(user.subject())))
                .hasStatus(HttpStatus.FORBIDDEN);
    }
}
