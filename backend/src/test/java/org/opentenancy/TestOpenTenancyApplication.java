package org.opentenancy;

import org.springframework.boot.SpringApplication;

/**
 * Starts the application against a PostgreSQL container instead of the Docker Compose database:
 * {@code ./gradlew bootTestRun}.
 */
public class TestOpenTenancyApplication {

    public static void main(String[] args) {
        SpringApplication.from(OpenTenancyApplication::main)
                .with(TestcontainersConfiguration.class)
                .run(args);
    }
}
