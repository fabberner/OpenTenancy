package org.opentenancy.shared;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.opentenancy.IntegrationTest;
import org.opentenancy.TestDatabase;
import org.opentenancy.TestDatabase.TestUser;
import org.opentenancy.TestJwtConfiguration.TestTokens;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

/**
 * Smoke test of the {@code .http} files of the developer documentation (requirement 078): every GET example names an
 * endpoint of {@code openapi.yaml} and answers 200, or 404 where the demo ID does not exist in the test database; a
 * broken example (unknown path, wrong parameter) fails.
 */
@IntegrationTest
class HttpExamplesTest {

    private static final Path FOLDER = Path.of("../docs/developer/http");
    private static final Pattern GET = Pattern.compile("^GET \\{\\{host}}(\\S+)$", Pattern.MULTILINE);

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private TestDatabase database;

    @Autowired
    private TestTokens tokens;

    @Test
    void theGetExamplesWork() throws IOException {
        List<Pattern> templates = new ArrayList<>();
        Matcher paths = Pattern.compile("^  (/api/v1/\\S+):$", Pattern.MULTILINE)
                .matcher(Files.readString(Path.of("openapi.yaml")));
        while (paths.find()) {
            templates.add(Pattern.compile(paths.group(1).replaceAll("\\{[^}]+}", "[^/]+")));
        }
        long tenant = database.createOrganization("HTTP examples " + UUID.randomUUID());
        TestUser admin = database.createUser(tenant, "ADMIN");
        List<String> checked = new ArrayList<>();
        try (Stream<Path> files = Files.list(FOLDER)) {
            for (Path file : files.filter(f -> f.toString().endsWith(".http")).sorted().toList()) {
                Matcher get = GET.matcher(Files.readString(file));
                while (get.find()) {
                    String uri = get.group(1);
                    String path = uri.split("\\?")[0];
                    assertThat(templates).as(file.getFileName() + ": " + uri + " is in openapi.yaml")
                            .anyMatch(t -> t.matcher(path).matches());
                    if (uri.contains("{{")) {
                        continue;
                    }
                    int status = mvc.get().uri(uri).header(HttpHeaders.AUTHORIZATION,
                            "Bearer " + tokens.forSubject(admin.subject())).exchange().getResponse().getStatus();
                    assertThat(status).as(file.getFileName() + ": GET " + uri).isIn(200, 404);
                    checked.add(uri);
                }
            }
        }
        assertThat(checked).hasSizeGreaterThan(20);
    }
}
