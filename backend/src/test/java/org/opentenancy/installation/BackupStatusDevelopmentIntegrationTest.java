package org.opentenancy.installation;

import static org.opentenancy.jooq.Tables.INSTALLATION_ALERT;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;

import org.opentenancy.IntegrationTest;
import org.opentenancy.TestDatabase;
import org.opentenancy.TestDatabase.TestUser;
import org.opentenancy.TestJwtConfiguration.TestTokens;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

/** Development installation (no status file, requirement 083): no backup, no problems, the job sends nothing. */
@IntegrationTest
class BackupStatusDevelopmentIntegrationTest {

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private TestDatabase database;

    @Autowired
    private TestTokens tokens;

    @Autowired
    private BackupMonitor monitor;

    @Test
    void theDevelopmentEnvironmentHasNoBackup() {
        TestUser admin = database.createUser(database.createOrganization("Entwicklung " + UUID.randomUUID()),
                "ADMIN");
        monitor.check();
        assertThat(database.asOwner().fetchCount(INSTALLATION_ALERT)).isZero();
        assertThat(mvc.get().uri("/api/v1/system/backup-status").header(HttpHeaders.AUTHORIZATION,
                "Bearer " + tokens.forSubject(admin.subject(), "Alice Admin", "alice@example.com")).exchange())
                .hasStatusOk().bodyJson().satisfies(json -> {
                    json.assertThat().extractingPath("$.monitored").isEqualTo(false);
                    json.assertThat().extractingPath("$.level").isEqualTo("GREEN");
                    json.assertThat().extractingPath("$.problems").asArray().isEmpty();
                    json.assertThat().extractingPath("$.version").isNotNull();
                });
    }
}
