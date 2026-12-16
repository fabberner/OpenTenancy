package org.opentenancy.organization;

import static org.opentenancy.jooq.Tables.ORGANIZATION;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;

import org.opentenancy.IntegrationTest;
import org.opentenancy.TestDatabase;
import org.opentenancy.TestDatabase.TestUser;
import org.opentenancy.TestJwtConfiguration.TestTokens;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MockMvcTester.MockMvcRequestBuilder;

/** Reading and changing the own organization (walking skeleton, roadmap phase 0). */
@IntegrationTest
class OrganizationIntegrationTest {

    private static final String URI = "/api/v1/organization";

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private TestDatabase database;

    @Autowired
    private TestTokens tokens;

    private String originalName;
    private long tenant;
    private TestUser admin;
    private TestUser reader;

    @BeforeEach
    void createOrganization() {
        originalName = "Org " + UUID.randomUUID();
        tenant = database.createOrganization(originalName);
        admin = database.createUser(tenant, "ADMIN");
        reader = database.createUser(tenant, "READONLY");
    }

    @Test
    void everyRoleCanReadTheOwnOrganization() {
        var response = assertThat(get(reader)).hasStatusOk().bodyJson();

        response.extractingPath("$.id").isEqualTo((int) tenant);
        response.extractingPath("$.name").isEqualTo(originalName);
        response.extractingPath("$.version").isEqualTo(0);
    }

    @Test
    void adminChangesTheNameAndItIsStored() {
        var response = assertThat(put(admin, "{\"name\": \"  Hausverwaltung Müller GmbH  \", \"version\": 0}"))
                .hasStatusOk()
                .bodyJson();
        response.extractingPath("$.name").isEqualTo("Hausverwaltung Müller GmbH");
        response.extractingPath("$.version").isEqualTo(1);

        assertThat(get(admin)).bodyJson().extractingPath("$.name").isEqualTo("Hausverwaltung Müller GmbH");
        assertThat(storedName(tenant)).isEqualTo("Hausverwaltung Müller GmbH");
        assertThat(database.asOwner().select(ORGANIZATION.UPDATED_BY).from(ORGANIZATION)
                .where(ORGANIZATION.ID.eq(tenant)).fetchSingle(ORGANIZATION.UPDATED_BY))
                .isEqualTo(admin.userId());
    }

    @Test
    void theAutomaticLogoutIsThirtyMinutesUnlessTheAdminChangesIt() {
        assertThat(get(reader)).bodyJson().extractingPath("$.sessionTimeoutMinutes").isEqualTo(30);

        assertThat(put(admin, "{\"name\": \"Org\", \"sessionTimeoutMinutes\": 60, \"version\": 0}")).hasStatusOk()
                .bodyJson().extractingPath("$.sessionTimeoutMinutes").isEqualTo(60);
        // Left out, the time stays as it is.
        assertThat(put(admin, "{\"name\": \"Org\", \"version\": 1}")).hasStatusOk()
                .bodyJson().extractingPath("$.sessionTimeoutMinutes").isEqualTo(60);
        assertThat(mvc.get().uri("/api/v1/me").header(HttpHeaders.AUTHORIZATION, bearer(reader))).hasStatusOk()
                .bodyJson().extractingPath("$.sessionTimeoutMinutes").isEqualTo(60);
    }

    @Test
    void theColourSchemeIsBlueUnlessTheAdminChoosesAnother() {
        // Requirement 126: one of six schemes per organization, for staff and portal.
        assertThat(get(reader)).bodyJson().extractingPath("$.colourScheme").isEqualTo("BLUE");
        assertThat(put(admin, "{\"name\": \"Org\", \"colourScheme\": \"TEAL\", \"version\": 0}")).hasStatusOk()
                .bodyJson().extractingPath("$.colourScheme").isEqualTo("TEAL");
        assertThat(put(admin, "{\"name\": \"Org\", \"version\": 1}")).hasStatusOk()
                .bodyJson().extractingPath("$.colourScheme").isEqualTo("TEAL");
        assertThat(mvc.get().uri("/api/v1/me").header(HttpHeaders.AUTHORIZATION, bearer(reader))).hasStatusOk()
                .bodyJson().extractingPath("$.colourScheme").isEqualTo("TEAL");
        assertThat(put(admin, "{\"name\": \"Org\", \"colourScheme\": \"PINK\", \"version\": 2}"))
                .hasStatus(HttpStatus.BAD_REQUEST);

        // Other organizations keep theirs.
        long other = database.createOrganization("Other " + java.util.UUID.randomUUID());
        TestUser stranger = database.createUser(other, "READONLY");
        assertThat(mvc.get().uri("/api/v1/me").header(HttpHeaders.AUTHORIZATION, bearer(stranger))).hasStatusOk()
                .bodyJson().extractingPath("$.colourScheme").isEqualTo("BLUE");
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 4, 481})
    void anAutomaticLogoutOutside5To480MinutesIsRejected(int minutes) {
        assertThat(put(admin, "{\"name\": \"Org\", \"sessionTimeoutMinutes\": " + minutes + ", \"version\": 0}"))
                .hasStatus(HttpStatus.BAD_REQUEST);
    }

    @ParameterizedTest
    @ValueSource(strings = {"READONLY", "MANAGER", "ACCOUNTANT"})
    void onlyAdminsMayChangeTheOrganization(String role) {
        TestUser user = database.createUser(tenant, role);

        assertThat(put(user, "{\"name\": \"Changed\", \"version\": 0}")).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(storedName(tenant)).isEqualTo(originalName);
    }

    @ParameterizedTest
    @ValueSource(strings = {"{\"name\": \"\", \"version\": 0}", "{\"name\": \"   \", \"version\": 0}",
            "{\"version\": 0}"})
    void blankNameIsRejectedWithFieldError(String body) {
        var response = assertThat(put(admin, body)).hasStatus(HttpStatus.BAD_REQUEST).bodyJson();
        response.extractingPath("$.errors[0].field").isEqualTo("name");
        response.extractingPath("$.errors[0].code").isEqualTo("NotBlank");
        assertThat(storedName(tenant)).isEqualTo(originalName);
    }

    @Test
    void updateWithoutVersionIsRejected() {
        assertThat(put(admin, "{\"name\": \"Changed\"}"))
                .hasStatus(HttpStatus.BAD_REQUEST)
                .bodyJson()
                .extractingPath("$.errors[0].field").isEqualTo("version");
    }

    @Test
    void updateBasedOnAnOutdatedVersionIsAConflict() {
        assertThat(put(admin, "{\"name\": \"First change\", \"version\": 0}")).hasStatusOk();

        assertThat(put(admin, "{\"name\": \"Second change\", \"version\": 0}"))
                .hasStatus(HttpStatus.CONFLICT)
                .bodyJson()
                .extractingPath("$.code").isEqualTo("CONCURRENT_MODIFICATION");
        assertThat(storedName(tenant)).isEqualTo("First change");
    }

    @Test
    void nameLongerThanTheLimitIsRejected() {
        String tooLong = "x".repeat(OrganizationController.NAME_MAX_LENGTH + 1);

        assertThat(put(admin, "{\"name\": \"" + tooLong + "\", \"version\": 0}")).hasStatus(HttpStatus.BAD_REQUEST);
    }

    @Test
    void changeAffectsOnlyTheOwnOrganization() {
        String otherName = "Other " + UUID.randomUUID();
        long otherTenant = database.createOrganization(otherName);

        assertThat(put(admin, "{\"name\": \"Changed\", \"version\": 0}")).hasStatusOk();

        assertThat(storedName(otherTenant)).isEqualTo(otherName);
    }

    private MockMvcRequestBuilder get(TestUser user) {
        return mvc.get().uri(URI).header(HttpHeaders.AUTHORIZATION, bearer(user));
    }

    private MockMvcRequestBuilder put(TestUser user, String json) {
        return mvc.put().uri(URI)
                .header(HttpHeaders.AUTHORIZATION, bearer(user))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json);
    }

    private String bearer(TestUser user) {
        return "Bearer " + tokens.forSubject(user.subject());
    }

    private String storedName(long organizationId) {
        return database.asOwner()
                .select(ORGANIZATION.NAME)
                .from(ORGANIZATION)
                .where(ORGANIZATION.ID.eq(organizationId))
                .fetchSingle(ORGANIZATION.NAME);
    }
}
