package org.opentenancy.shared.system;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** The source of the running version (requirement 101, AGPL-3.0 § 13). */
class SystemControllerTest {

    private static final String REPOSITORY = "https://github.com/fabberner/OpenTenancy";

    @Test
    void aReleaseLinksToItsTag() {
        assertThat(SystemController.sourceUrl(REPOSITORY, "2026.12.0-alpha.1"))
                .isEqualTo(REPOSITORY + "/tree/v2026.12.0-alpha.1");
        assertThat(SystemController.sourceUrl(REPOSITORY, "2027.1.3")).isEqualTo(REPOSITORY + "/tree/v2027.1.3");
    }

    @Test
    void otherBuildsLinkToTheRepository() {
        assertThat(SystemController.sourceUrl(REPOSITORY, "0.0.0-dev+abc123")).isEqualTo(REPOSITORY);
        assertThat(SystemController.sourceUrl("https://git.example.org/fork", "0.0.0-dev"))
                .isEqualTo("https://git.example.org/fork");
    }
}
