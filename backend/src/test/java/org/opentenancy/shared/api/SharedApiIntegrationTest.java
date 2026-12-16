package org.opentenancy.shared.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.UUID;

import org.opentenancy.IntegrationTest;
import org.opentenancy.TestDatabase;
import org.opentenancy.TestDatabase.TestUser;
import org.opentenancy.TestJwtConfiguration.TestTokens;
import org.opentenancy.shared.security.Permissions;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Conventions shared by all endpoints, exercised with a controller that exists only in this test. */
@IntegrationTest
@Import(SharedApiIntegrationTest.TestEndpoints.class)
class SharedApiIntegrationTest {

    private static final String BASE = ApiPaths.BASE + "/test-only";

    @TestConfiguration(proxyBeanMethods = false)
    @Import(TestController.class)
    static class TestEndpoints {
    }

    record Item(@NotBlank @Size(max = 5) String name, @Valid List<@NotBlank String> tags) {
    }

    @RestController
    @RequestMapping(BASE)
    static class TestController {

        @GetMapping("/page")
        PageResponse<String> page(@Valid @ParameterObject PageQuery query) {
            return PageResponse.of(List.of(String.valueOf(query.q())), query, 1);
        }

        @PostMapping("/validate")
        Item validate(@Valid @RequestBody Item item) {
            return item;
        }

        @PutMapping("/conflict")
        void conflict() {
            throw new ConcurrentModificationException();
        }

        @PutMapping("/master-data")
        @PreAuthorize(Permissions.MASTER_DATA_WRITE)
        void writeMasterData() {
            // Only the authorization is tested.
        }
    }

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private TestDatabase database;

    @Autowired
    private TestTokens tokens;

    @Test
    void validationErrorsNameTheFieldsWithoutTheirValues() {
        var response = assertThat(mvc.post().uri(BASE + "/validate")
                .header(HttpHeaders.AUTHORIZATION, bearer("ADMIN"))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\": \"too long\", \"tags\": [\"ok\", \"\"]}"))
                .hasStatus(HttpStatus.BAD_REQUEST)
                .bodyJson();

        response.extractingPath("$.status").isEqualTo(400);
        response.extractingPath("$.code").isEqualTo(ProblemCodes.VALIDATION_FAILED);
        response.extractingPath("$.errors[*].field").asArray().containsExactlyInAnyOrder("name", "tags[1]");
        response.extractingPath("$.errors[*].code").asArray().containsExactlyInAnyOrder("Size", "NotBlank");
        assertThat(response.actual().getJson()).doesNotContain("too long");
    }

    @Test
    void concurrentModificationIsAConflictWithCode() {
        assertThat(mvc.put().uri(BASE + "/conflict").header(HttpHeaders.AUTHORIZATION, bearer("ADMIN")))
                .hasStatus(HttpStatus.CONFLICT)
                .bodyJson()
                .extractingPath("$.code").isEqualTo(ProblemCodes.CONCURRENT_MODIFICATION);
    }

    @Test
    void pageQueryIsBoundWithDefaults() {
        var response = assertThat(mvc.get().uri(BASE + "/page").param("q", " Berlin ")
                .header(HttpHeaders.AUTHORIZATION, bearer("READONLY")))
                .hasStatusOk()
                .bodyJson();

        response.extractingPath("$.items[0]").isEqualTo("Berlin");
        response.extractingPath("$.page").isEqualTo(0);
        response.extractingPath("$.size").isEqualTo(PageQuery.DEFAULT_SIZE);
        response.extractingPath("$.totalItems").isEqualTo(1);
    }

    @ParameterizedTest
    @CsvSource({"size=0, size", "size=101, size", "page=-1, page"})
    void pageQueryIsValidated(String parameter, String field) {
        assertThat(mvc.get().uri(BASE + "/page?" + parameter).header(HttpHeaders.AUTHORIZATION, bearer("READONLY")))
                .hasStatus(HttpStatus.BAD_REQUEST)
                .bodyJson()
                .extractingPath("$.errors[0].field").isEqualTo(field);
    }

    @ParameterizedTest
    @CsvSource({"ADMIN, 200", "MANAGER, 200", "ACCOUNTANT, 403", "READONLY, 403"})
    void onlyAdminsAndManagersWriteMasterData(String role, int status) {
        assertThat(mvc.put().uri(BASE + "/master-data").header(HttpHeaders.AUTHORIZATION, bearer(role)))
                .hasStatus(status);
    }

    private String bearer(String role) {
        long tenant = database.createOrganization("Shared API " + UUID.randomUUID());
        TestUser user = database.createUser(tenant, role);
        return "Bearer " + tokens.forSubject(user.subject());
    }
}
