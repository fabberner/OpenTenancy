package org.opentenancy;

import org.opentenancy.shared.logging.PersonalDataLogGuard;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;

/**
 * Full application context with PostgreSQL (Testcontainers), MockMvc and test tokens. Tagged "integration": these
 * tests run in the Gradle task {@code integrationTest}, all others in {@code test} (ADR-026).
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
// Tests start the bulk runner and the nightly jobs themselves.
@SpringBootTest(properties = {"app.bulk.delay=PT24H", "app.transfer.delay=PT24H",
        "app.jobs.nightly-initial-delay=PT24H", "app.secret-key=test-only",
        "app.metering.allow-http=true", "app.outbound.check=false"})
@AutoConfigureMockMvc
@Tag("integration")
// Requirement 128: no personal data in the log of any integration test.
@ExtendWith(PersonalDataLogGuard.class)
@Import({TestcontainersConfiguration.class, TestJwtConfiguration.class})
public @interface IntegrationTest {
}
