package org.opentenancy.installation;

import static org.opentenancy.jooq.Tables.APP_USER;
import static org.opentenancy.jooq.Tables.INSTALLATION_ALERT;
import static org.opentenancy.jooq.Tables.OUTGOING_EMAIL;
import static org.opentenancy.jooq.Tables.TASK;
import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;

import org.opentenancy.IntegrationTest;
import org.opentenancy.TestDatabase;
import org.opentenancy.TestDatabase.TestUser;
import org.opentenancy.TestJwtConfiguration.TestTokens;
import org.jooq.DSLContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

/**
 * Backup problems become alerts, tasks and emails (requirement 083): a problem starts with one task and one email
 * per administrator, nothing for other roles, one reminder after 24 hours, and a "solved" email at the end. The
 * status file is written by the test with times relative to now; the job's schedule is off.
 */
@IntegrationTest
@TestPropertySource(properties = {"app.backup.status-file=${java.io.tmpdir}/ot-backup-monitor-it/status.json",
        "app.backup.cron=-"})
class BackupMonitorIntegrationTest {

    private static final Path FILE = Path.of(System.getProperty("java.io.tmpdir"), "ot-backup-monitor-it",
            "status.json");

    @Autowired
    private BackupMonitor monitor;

    @Autowired
    private TestDatabase database;

    @Autowired
    private TestTokens tokens;

    @Autowired
    private MockMvcTester mvc;

    private DSLContext owner;
    private long tenant;
    private TestUser admin;
    private TestUser manager;

    @BeforeEach
    void organization() throws IOException {
        owner = database.asOwner();
        owner.deleteFrom(INSTALLATION_ALERT).execute();
        tenant = database.createOrganization("Sicherung " + UUID.randomUUID());
        admin = database.createUser(tenant, "ADMIN");
        manager = database.createUser(tenant, "MANAGER");
        owner.update(APP_USER).set(APP_USER.EMAIL, "chef@example.com").where(APP_USER.ID.eq(admin.userId())).execute();
        owner.update(APP_USER).set(APP_USER.EMAIL, "mia@example.com").where(APP_USER.ID.eq(manager.userId())).execute();
        Files.createDirectories(FILE.getParent());
    }

    @Test
    void aProblemStartsLastsAndIsSolved() throws IOException {
        // The last full backup is 10 days old: NO_FULL_BACKUP.
        writeStatus(Duration.ofDays(10));
        monitor.check();
        assertThat(owner.fetchCount(INSTALLATION_ALERT, INSTALLATION_ALERT.SOLVED_AT.isNull())).isEqualTo(1);
        assertThat(tasks(admin)).isEqualTo(1);
        assertThat(tasks(manager)).isZero();
        assertThat(owner.select(TASK.SUBJECT).from(TASK).where(TASK.ASSIGNEE_ID.eq(admin.userId()),
                TASK.KIND.eq("BACKUP")).fetchOne(TASK.SUBJECT)).isEqualTo("Seit mehr als 8 Tagen keine Vollsicherung");
        assertThat(emails()).isEqualTo(1);
        assertThat(emailText()).contains("Seit mehr als 8 Tagen keine Vollsicherung", "/settings/backup")
                .doesNotContain("pgbackrest", "/backup-status");

        // Five minutes later nothing new.
        monitor.check();
        assertThat(emails()).isEqualTo(1);
        assertThat(tasks(admin)).isEqualTo(1);

        // 24 hours after the last email: one reminder.
        owner.update(INSTALLATION_ALERT).set(INSTALLATION_ALERT.LAST_NOTIFIED_AT,
                Instant.now().minus(Duration.ofHours(25)).atOffset(ZoneOffset.UTC)).execute();
        monitor.check();
        assertThat(emails()).isEqualTo(2);
        monitor.check();
        assertThat(emails()).isEqualTo(2);

        // A new full backup: solved, the task is done, one "solved" email.
        writeStatus(Duration.ofHours(2));
        monitor.check();
        assertThat(owner.fetchCount(INSTALLATION_ALERT, INSTALLATION_ALERT.SOLVED_AT.isNull())).isZero();
        assertThat(tasks(admin)).isZero();
        assertThat(emails()).isEqualTo(3);
        assertThat(owner.select(OUTGOING_EMAIL.SUBJECT).from(OUTGOING_EMAIL)
                .where(OUTGOING_EMAIL.TENANT_ID.eq(tenant)).orderBy(OUTGOING_EMAIL.ID.desc()).limit(1)
                .fetchOne(OUTGOING_EMAIL.SUBJECT)).isEqualTo("Problem mit der Sicherung behoben");
    }

    @Test
    void administratorsSeeTheStatusOthersDoNot() throws IOException {
        writeStatus(Duration.ofHours(2));
        assertThat(mvc.get().uri("/api/v1/system/backup-status").header(HttpHeaders.AUTHORIZATION,
                "Bearer " + tokens.forSubject(admin.subject(), "Clara Chefin", "chef@example.com")).exchange())
                .hasStatusOk().bodyJson().satisfies(json -> {
                    json.assertThat().extractingPath("$.monitored").isEqualTo(true);
                    json.assertThat().extractingPath("$.level").isEqualTo("GREEN");
                    json.assertThat().extractingPath("$.target").isEqualTo("s3");
                    json.assertThat().extractingPath("$.restoreTest.checks.length()").isEqualTo(1);
                    json.assertThat().extractingPath("$.disk.usedPercent").isEqualTo(40);
                    json.assertThat().extractingPath("$.problems").asArray().isEmpty();
                });
        assertThat(mvc.get().uri("/api/v1/system/backup-status").header(HttpHeaders.AUTHORIZATION,
                "Bearer " + tokens.forSubject(manager.subject(), "Mia Manager", "mia@example.com")).exchange())
                .hasStatus(HttpStatus.FORBIDDEN);
    }

    private int tasks(TestUser user) {
        return owner.fetchCount(TASK, TASK.ASSIGNEE_ID.eq(user.userId()), TASK.KIND.eq("BACKUP"),
                TASK.STATUS.eq("OPEN"));
    }

    private int emails() {
        return owner.fetchCount(OUTGOING_EMAIL, OUTGOING_EMAIL.TENANT_ID.eq(tenant),
                OUTGOING_EMAIL.SOURCE.eq("INSTALLATION"));
    }

    private String emailText() {
        return owner.select(OUTGOING_EMAIL.TEXT).from(OUTGOING_EMAIL)
                .where(OUTGOING_EMAIL.TENANT_ID.eq(tenant), OUTGOING_EMAIL.SOURCE.eq("INSTALLATION"))
                .orderBy(OUTGOING_EMAIL.ID.desc()).limit(1).fetchOne(OUTGOING_EMAIL.TEXT);
    }

    private static void writeStatus(Duration fullBackupAge) throws IOException {
        Instant now = Instant.now();
        Files.writeString(FILE, """
                {"format": 1, "updatedAt": "%s", "target": "s3", "retentionFull": 4,
                 "fullBackup": {"at": "%s", "sizeBytes": 1000, "durationSeconds": 4, "result": "ok"},
                 "oldestRestorePoint": "%s",
                 "restoreTest": {"at": "%s", "result": "ok", "checks": [{"name": "restore", "result": "ok"}]},
                 "documents": {"at": "%s", "lastSuccessAt": "%s", "result": "ok", "files": 2},
                 "disk": {"totalBytes": 100, "freeBytes": 60, "dataBytes": 1}}
                """.formatted(now, now.minus(fullBackupAge), now.minus(Duration.ofDays(10)),
                now.minus(Duration.ofDays(2)), now, now));
    }
}
