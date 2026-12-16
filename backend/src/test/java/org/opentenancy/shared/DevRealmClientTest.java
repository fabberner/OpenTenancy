package org.opentenancy.shared;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The client {@code ot-dev-cli} of the {@code .http} files (requirement 078) logs in demo users with their password;
 * it exists only in the dev realm, never in another realm (e.g. the self-hosting realm of requirement 081).
 */
class DevRealmClientTest {

    private static final Path INFRA = Path.of("../infra");
    private static final Path DEV_REALM = INFRA.resolve("keycloak/realm-opentenancy.json");

    @Test
    void theDevRealmHasTheCliClientWithDirectAccessGrants() throws IOException {
        JsonNode realm = JsonMapper.builder().build().readTree(Files.readString(DEV_REALM));
        List<JsonNode> clients = realm.get("clients").valueStream()
                .filter(c -> "ot-dev-cli".equals(c.get("clientId").asString())).toList();
        assertThat(clients).singleElement().satisfies(c -> {
            assertThat(c.get("publicClient").asBoolean()).isTrue();
            assertThat(c.get("directAccessGrantsEnabled").asBoolean()).isTrue();
            assertThat(c.get("standardFlowEnabled").asBoolean()).isFalse();
        });
    }

    @Test
    void noOtherRealmHasTheCliClient() throws IOException {
        try (Stream<Path> files = Files.walk(INFRA)) {
            List<Path> others = files.filter(f -> f.getFileName().toString().endsWith(".json"))
                    .filter(f -> !f.normalize().equals(DEV_REALM.normalize())).toList();
            for (Path file : others) {
                assertThat(Files.readString(file)).as(file.toString()).doesNotContain("ot-dev-cli");
            }
        }
    }
}
