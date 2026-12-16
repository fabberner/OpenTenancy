package org.opentenancy.shared.logging;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.UUID;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.spi.ILoggingEvent;
import org.opentenancy.IntegrationTest;
import org.opentenancy.TestDatabase;
import org.opentenancy.TestDatabase.TestUser;
import org.opentenancy.TestJwtConfiguration.TestTokens;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Requirement 128: every response has a request id, problem details carry it, log lines of the request carry the
 * request id, organization, user and operation, and an unexpected error is logged once – without its message
 * reaching the client.
 */
@IntegrationTest
@Import(LoggingIntegrationTest.FailingController.class)
class LoggingIntegrationTest {

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private TestDatabase database;

    @Autowired
    private TestTokens tokens;

    private TestUser admin;
    private TestUser reader;

    @BeforeEach
    void createOrganization() {
        long tenant = database.createOrganization("Org " + UUID.randomUUID());
        admin = database.createUser(tenant, "ADMIN");
        reader = database.createUser(tenant, "READONLY");
    }

    @Test
    void everyResponseHasARequestIdTakenFromTheProxyOrGenerated() {
        MvcTestResult proxied = mvc.get().uri("/api/v1/organization").header(HttpHeaders.AUTHORIZATION, bearer(admin))
                .header(RequestIdFilter.HEADER, "proxy-request-0001").exchange();
        assertThat(proxied).hasStatusOk().headers().hasValue(RequestIdFilter.HEADER, "proxy-request-0001");

        MvcTestResult generated = mvc.get().uri("/api/v1/organization")
                .header(HttpHeaders.AUTHORIZATION, bearer(admin)).exchange();
        assertThat(generated.getResponse().getHeader(RequestIdFilter.HEADER)).matches("[0-9a-f]{16}");

        // Also when the request is refused before it reaches the application.
        assertThat(mvc.get().uri("/api/v1/organization").exchange().getResponse().getHeader(RequestIdFilter.HEADER))
                .isNotBlank();
    }

    @Test
    void aRefusedRequestIsAWarningWithItsContext() {
        try (LogCapture capture = LogCapture.attach()) {
            MvcTestResult result = mvc.put().uri("/api/v1/organization")
                    .header(HttpHeaders.AUTHORIZATION, bearer(reader))
                    .header(RequestIdFilter.HEADER, "refused-request-01")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"name\":\"X\",\"version\":0}").exchange();

            assertThat(result).hasStatus(403).bodyJson().extractingPath("$.requestId")
                    .isEqualTo("refused-request-01");
            ILoggingEvent warning = only(capture, "refused-request-01", Level.WARN);
            assertThat(warning.getFormattedMessage()).isEqualTo("Access refused");
            assertThat(warning.getMDCPropertyMap())
                    .containsEntry(LogContext.ORGANIZATION_ID, String.valueOf(reader.tenantId()))
                    .containsEntry(LogContext.USER_ID, String.valueOf(reader.userId()))
                    .containsEntry(LogContext.OPERATION, "updateOrganization");
        }
    }

    @Test
    void aConcurrentChangeIsAWarningAndItsProblemCarriesTheRequestId() {
        try (LogCapture capture = LogCapture.attach()) {
            MvcTestResult result = mvc.put().uri("/api/v1/organization")
                    .header(HttpHeaders.AUTHORIZATION, bearer(admin))
                    .header(RequestIdFilter.HEADER, "conflict-request-01")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"name\":\"Renamed\",\"version\":99}").exchange();

            assertThat(result).hasStatus(409).bodyJson().extractingPath("$.requestId")
                    .isEqualTo("conflict-request-01");
            assertThat(only(capture, "conflict-request-01", Level.WARN).getFormattedMessage())
                    .isEqualTo("Concurrent modification refused");
        }
    }

    @Test
    void anUnexpectedErrorIsLoggedOnceAndTheClientGetsOnlyTheRequestId() {
        try (LogCapture capture = LogCapture.attach()) {
            MvcTestResult result = mvc.get().uri("/api/v1/test-failure")
                    .header(HttpHeaders.AUTHORIZATION, bearer(admin))
                    .header(RequestIdFilter.HEADER, "failing-request-01").exchange();

            assertThat(result).hasStatus(500);
            assertThat(result).bodyJson().extractingPath("$.requestId").isEqualTo("failing-request-01");
            assertThat(result).bodyJson().extractingPath("$.detail").isEqualTo("An unexpected error occurred.");
            assertThat(result.getResponse().getContentAsString()).doesNotContain("internal detail");
            ILoggingEvent error = only(capture, "failing-request-01", Level.ERROR);
            assertThat(error.getThrowableProxy().getClassName()).isEqualTo(IllegalStateException.class.getName());
        } catch (java.io.UnsupportedEncodingException e) {
            throw new IllegalStateException(e);
        }
    }

    private static ILoggingEvent only(LogCapture capture, String requestId, Level level) {
        List<ILoggingEvent> events = capture.events().stream()
                .filter(e -> requestId.equals(e.getMDCPropertyMap().get(LogContext.REQUEST_ID)))
                .filter(e -> e.getLevel().isGreaterOrEqual(Level.WARN))
                .toList();
        assertThat(events).hasSize(1);
        assertThat(events.getFirst().getLevel()).isEqualTo(level);
        return events.getFirst();
    }

    private String bearer(TestUser user) {
        return "Bearer " + tokens.forSubject(user.subject());
    }

    /** An endpoint that fails unexpectedly, only in this test. */
    @RestController
    static class FailingController {

        @GetMapping("/api/v1/test-failure")
        String fail() {
            throw new IllegalStateException("internal detail");
        }
    }
}
