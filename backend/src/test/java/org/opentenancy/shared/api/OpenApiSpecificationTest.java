package org.opentenancy.shared.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.opentenancy.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

/**
 * Writes the OpenAPI specification to {@code backend/openapi.yaml}, which is checked in.
 * CI fails if the file differs from the committed version (API change without updated spec).
 */
@IntegrationTest
@TestPropertySource(properties = "springdoc.api-docs.enabled=true")
class OpenApiSpecificationTest {

    private static final Path SPEC_FILE = Path.of("openapi.yaml");

    @Autowired
    private MockMvcTester mvc;

    @Test
    void writesOpenApiSpecification() throws IOException {
        String spec = mvc.get().uri("/v3/api-docs.yaml")
                .exchange()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);

        assertThat(spec).contains("openapi:").contains("title: Property Management API");
        Files.writeString(SPEC_FILE, spec, StandardCharsets.UTF_8);
    }
}
