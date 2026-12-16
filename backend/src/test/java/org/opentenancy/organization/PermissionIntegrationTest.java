package org.opentenancy.organization;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

import org.opentenancy.IntegrationTest;
import org.opentenancy.TestDatabase;
import org.opentenancy.TestDatabase.TestUser;
import org.opentenancy.TestJwtConfiguration.TestTokens;
import org.opentenancy.shared.security.Permission;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * Every permission guards its endpoints exactly as the matrix of requirement 022 says (ADR-016): for one
 * representative endpoint per permission, each role either gets past the check (404 or 409 for the missing record,
 * 200 for reads) or is rejected with 403. Records do not exist, so allowed requests change nothing.
 */
@IntegrationTest
class PermissionIntegrationTest {

    private static final String MISSING = "/999999999";

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private TestDatabase database;

    @Autowired
    private TestTokens tokens;

    private final Map<Role, TestUser> users = new EnumMap<>(Role.class);

    @BeforeEach
    void usersOfEveryRole() {
        long tenant = database.createOrganization("Permissions " + UUID.randomUUID());
        for (Role role : Role.values()) {
            users.put(role, database.createUser(tenant, role.name()));
        }
    }

    static Stream<Arguments> endpoints() {
        String version = "{\"version\": 0}";
        return Stream.of(
                Arguments.of(Permission.MASTER_DATA_WRITE, HttpMethod.POST, "/properties" + MISSING + "/archive",
                        version),
                Arguments.of(Permission.LEASE_APPROVE, HttpMethod.POST,
                        "/leases" + MISSING + "/rent-increases" + MISSING + "/declare",
                        "{\"receivedDate\": \"2027-05-20\", \"version\": 0}"),
                Arguments.of(Permission.ACCOUNTING_WRITE, HttpMethod.POST, "/payments" + MISSING + "/ignore", version),
                Arguments.of(Permission.ACCOUNTING_APPROVE, HttpMethod.POST,
                        "/dunning-notices" + MISSING + "/approve", version),
                Arguments.of(Permission.ACCOUNTING_APPROVE, HttpMethod.POST,
                        "/statement-runs" + MISSING + "/finalization", version),
                Arguments.of(Permission.STATEMENT_PREPARE, HttpMethod.POST,
                        "/statement-runs" + MISSING + "/calculation", null),
                Arguments.of(Permission.METER_READING_WRITE, HttpMethod.DELETE,
                        "/meters" + MISSING + "/readings" + MISSING + "?version=0", null),
                Arguments.of(Permission.TASK_WRITE, HttpMethod.POST, "/tasks" + MISSING + "/completion", version),
                Arguments.of(Permission.PROCESS_RUN, HttpMethod.POST, "/processes" + MISSING + "/cancellation",
                        "{\"reason\": \"Test\"}"),
                Arguments.of(Permission.PROCESS_TEMPLATE_WRITE, HttpMethod.DELETE, "/process-templates/OWN_MISSING",
                        null),
                Arguments.of(Permission.SALE_RECORD, HttpMethod.POST, "/sales" + MISSING + "/cancellation",
                        "{\"reason\": \"Test\", \"version\": 0}"),
                Arguments.of(Permission.LETTER_WRITE, HttpMethod.POST, "/emails" + MISSING + "/retry", version),
                Arguments.of(Permission.TEMPLATE_WRITE, HttpMethod.POST, "/letter-templates" + MISSING + "/reset",
                        version),
                Arguments.of(Permission.ACCOUNTING_SETTINGS, HttpMethod.DELETE,
                        "/bank-accounts" + MISSING + "?version=0", null),
                Arguments.of(Permission.PERSONAL_DATA_READ, HttpMethod.GET, "/contacts" + MISSING + "/documents",
                        null),
                Arguments.of(Permission.DATEV_EXPORT, HttpMethod.GET, "/datev/clients", null),
                Arguments.of(Permission.AUDIT_READ, HttpMethod.GET, "/audit-log", null),
                Arguments.of(Permission.BULK_EXECUTE, HttpMethod.POST, "/bulk-runs" + MISSING + "/stop", null),
                Arguments.of(Permission.ORGANIZATION_ADMIN, HttpMethod.PUT, "/organization",
                        "{\"name\": \"Unchanged\", \"version\": 999999}"),
                Arguments.of(Permission.USER_ADMIN, HttpMethod.GET, "/user-accounts", null),
                Arguments.of(Permission.USER_ADMIN, HttpMethod.POST, "/invitations" + MISSING + "/withdrawal", null),
                Arguments.of(Permission.SELECTION_LISTS_WRITE, HttpMethod.PUT, "/selection-lists/ACADEMIC_TITLE",
                        "{\"entries\": [\"Dr.\"], \"version\": 999999}"));
    }

    @ParameterizedTest(name = "{0}: {1} {2}")
    @MethodSource("endpoints")
    void endpointFollowsTheMatrix(Permission permission, HttpMethod method, String path, String body) {
        for (Role role : Role.values()) {
            boolean allowed = RolePermissions.of(List.of(role)).contains(permission);
            var request = mvc.method(method).uri("/api/v1" + path)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokens.forSubject(users.get(role).subject()));
            if (body != null) {
                request = request.contentType(MediaType.APPLICATION_JSON).content(body);
            }
            MvcTestResult result = request.exchange();

            int status = result.getResponse().getStatus();
            if (allowed) {
                assertThat(Set.of(200, 204, 404, 409)).as("%s as %s: %s %s", permission, role, method, path)
                        .contains(status);
            } else {
                assertThat(status).as("%s as %s: %s %s", permission, role, method, path)
                        .isEqualTo(HttpStatus.FORBIDDEN.value());
            }
        }
    }
}
