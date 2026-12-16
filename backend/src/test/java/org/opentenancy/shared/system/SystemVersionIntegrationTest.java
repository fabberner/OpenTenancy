package org.opentenancy.shared.system;

import static org.assertj.core.api.Assertions.assertThat;

import org.opentenancy.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

/**
 * The installed version is readable without login, and only the version (requirement 080); "About" adds license and
 * source (requirement 101).
 */
@IntegrationTest
class SystemVersionIntegrationTest {

    @Autowired
    private MockMvcTester mvc;

    @Test
    void theVersionIsOpenAndHasNothingElse() {
        assertThat(mvc.get().uri("/api/v1/system/version").exchange()).hasStatusOk().bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.version").asString()
                    .matches("\\d{4}\\.\\d{1,2}\\.\\d+(-alpha\\.\\d+)?|0\\.0\\.0-dev(\\+\\w+)?");
            json.assertThat().extractingPath("$.length()").isEqualTo(1);
        });
        assertThat(mvc.get().uri("/api/v1/system/about").exchange()).hasStatusOk().bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.license").isEqualTo("AGPL-3.0-only");
            json.assertThat().extractingPath("$.sourceUrl").asString()
                    .startsWith("https://github.com/fabberner/OpenTenancy");
            json.assertThat().extractingPath("$.length()").isEqualTo(3);
        });
        // Other system paths stay closed.
        assertThat(mvc.get().uri("/api/v1/system/other").exchange()).hasStatus4xxClientError();
    }
}
