package org.opentenancy.shared.logging;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashMap;
import java.util.Map;

import ch.qos.logback.classic.spi.ILoggingEvent;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.boot.SpringApplication;
import org.springframework.mock.env.MockEnvironment;

/** The building blocks of the logging for operation (requirement 128). */
class LoggingUnitTest {

    @Test
    void takesAPlainRequestIdOfTheProxyAndGeneratesOneOtherwise() {
        assertThat(RequestIdFilter.requestId("4f2c9a1b-77de")).isEqualTo("4f2c9a1b-77de");
        assertThat(RequestIdFilter.requestId(null)).matches("[0-9a-f]{16}");
        // Log injection and overlong values are replaced.
        assertThat(RequestIdFilter.requestId("abc\nFAKE LOG LINE")).matches("[0-9a-f]{16}");
        assertThat(RequestIdFilter.requestId("x".repeat(65))).matches("[0-9a-f]{16}");
        assertThat(RequestIdFilter.requestId("short")).matches("[0-9a-f]{16}");
    }

    @Test
    void setsTheContextForAPieceOfWorkAndRestoresTheOuterOne() {
        MDC.put(LogContext.ORGANIZATION_ID, "1");
        try {
            String inner = LogContext.with(mapOf(LogContext.ORGANIZATION_ID, "2", LogContext.USER_ID, null),
                    () -> MDC.get(LogContext.ORGANIZATION_ID));
            assertThat(inner).isEqualTo("2");
            assertThat(MDC.get(LogContext.ORGANIZATION_ID)).isEqualTo("1");

            LogContext.job("charge-generation",
                    () -> assertThat(MDC.get(LogContext.JOB_KEY)).isEqualTo("charge-generation"));
            assertThat(MDC.get(LogContext.JOB_KEY)).isNull();
        } finally {
            MDC.clear();
        }
    }

    @Test
    void switchesToEcsJsonOnlyWithLogFormatJson() {
        MockEnvironment json = new MockEnvironment().withProperty("LOG_FORMAT", "json");
        new LogFormatEnvironment().postProcessEnvironment(json, new SpringApplication());
        assertThat(json.getProperty(LogFormatEnvironment.PROPERTY)).isEqualTo("ecs");

        MockEnvironment text = new MockEnvironment();
        new LogFormatEnvironment().postProcessEnvironment(text, new SpringApplication());
        assertThat(text.getProperty(LogFormatEnvironment.PROPERTY)).isNull();
    }

    @Test
    void businessEventsCarryIdsAndCountsOnly() {
        try (LogCapture capture = LogCapture.attach()) {
            BusinessEvents.statementSent(7, 3);
            BusinessEvents.statementEmailed(7, 1);
            BusinessEvents.bulkRunStarted(5, "RENT_INCREASE");
            BusinessEvents.bulkRunFinished(5, "RENT_INCREASE", 10, 1, 0);
            BusinessEvents.paymentsImported(2, 9, 12, 8);
            BusinessEvents.userInvited(4);
            BusinessEvents.rolesChanged(6, "[ADMIN, CLERK]");
            BusinessEvents.portalAccessGranted(11, "CODE");

            assertThat(capture.events()).extracting(ILoggingEvent::getFormattedMessage).containsExactly(
                    "Statement 7 of run 3 sent",
                    "Statement 7 emailed, 1 tenants without email address",
                    "Bulk run 5 (RENT_INCREASE) started",
                    "Bulk run 5 (RENT_INCREASE) finished: 10 done, 1 skipped, 0 failed",
                    "Bank statement 9 imported for account 2: 12 payments, 8 allocated",
                    "Invitation 4 sent",
                    "Roles of user 6 changed to [ADMIN, CLERK]",
                    "Portal access for contact 11 granted by CODE");
            assertThat(capture.events()).allSatisfy(event -> {
                assertThat(event.getLoggerName()).isEqualTo("org.opentenancy.events");
                assertThat(event.getLevel()).hasToString("INFO");
            });
        }
    }

    private static Map<String, String> mapOf(String k1, String v1, String k2, String v2) {
        Map<String, String> map = new HashMap<>();
        map.put(k1, v1);
        map.put(k2, v2);
        return map;
    }

    @Test
    void theGuardRecognizesEmailsIbansAndDemoNames() {
        assertThat(PersonalDataLogGuard.personal("Mail to jonas.schulz@example.com failed")).isTrue();
        assertThat(PersonalDataLogGuard.personal("Payment from DE89 3704 0044 0532 0130 00")).isTrue();
        assertThat(PersonalDataLogGuard.personal("Payment from DE89370400440532013000")).isTrue();
        assertThat(PersonalDataLogGuard.personal("Letter for Jonas Schulz")).isTrue();
        assertThat(PersonalDataLogGuard.personal("Statement 7 of run 3 sent")).isFalse();
        assertThat(PersonalDataLogGuard.personal("Bulk run 5 (RENT_INCREASE) started")).isFalse();
    }
}
