package org.opentenancy.installation;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;

import org.opentenancy.installation.BackupSettings.Thresholds;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/** The tolerant parser of the status file (requirement 083): the current format, missing members, unknown ones. */
class BackupStatusReaderTest {

    @Test
    void theCurrentFormat() throws IOException {
        BackupStatus status = BackupProblemsTest.healthy();
        assertThat(status.format()).isEqualTo(1);
        assertThat(status.target()).isEqualTo("s3");
        assertThat(status.fullBackup().at()).isEqualTo(Instant.parse("2026-11-29T01:04:00Z"));
        assertThat(status.fullBackup().sizeBytes()).isEqualTo(52_428_800L);
        assertThat(status.restoreTest().checks()).hasSize(2);
        assertThat(status.documents().files()).isEqualTo(318L);
        // (100 GiB − 60 GiB) / 100 GiB = 40 %.
        assertThat(status.disk().usedPercent()).isEqualTo(40);
    }

    /**
     * The sample of the development stack ({@code infra/backup-status/sample.json}, requirement 223) is read in the
     * current format and is healthy three minutes after it was written, as {@code write-sample.mjs} writes it.
     */
    @Test
    void theSampleOfTheDevelopmentStack() throws IOException {
        Path sample = Path.of("..", "infra", "backup-status", "sample.json");
        BackupStatus status = BackupStatusReader.parse(JsonMapper.builder().build()
                .readTree(Files.readString(sample)));
        assertThat(status.format()).isEqualTo(BackupStatusReader.FORMAT);
        assertThat(status.fullBackup()).isNotNull();
        assertThat(status.diffBackup()).isNotNull();
        assertThat(status.lastArchivedAt()).isNotNull();
        assertThat(status.restoreTest().checks()).hasSize(6);
        assertThat(status.documents().lastSuccess()).isNotNull();
        assertThat(status.disk().usedPercent()).isEqualTo(38);
        Instant now = status.updatedAt().plus(Duration.ofMinutes(3));
        assertThat(BackupProblems.evaluate(new BackupSnapshot(status, null, null, null), now,
                now.minus(Duration.ofDays(1)), Thresholds.defaults())).isEmpty();
    }

    @Test
    void missingMembersStayEmpty() {
        BackupStatus status = BackupStatusReader.parse(JsonMapper.builder().build()
                .readTree("{\"format\":1,\"target\":\"none\",\"fullBackup\":null}"));
        assertThat(status.target()).isEqualTo("none");
        assertThat(status.fullBackup()).isNull();
        assertThat(status.restoreTest()).isNull();
        assertThat(status.disk()).isNull();
        assertThat(status.updatedAt()).isNull();
    }

    @Test
    void documentsWrittenBeforeLastSuccessAtExisted() {
        BackupStatus status = BackupStatusReader.parse(JsonMapper.builder().build().readTree(
                "{\"format\":1,\"documents\":{\"at\":\"2026-12-03T13:50:00Z\",\"result\":\"ok\",\"files\":2}}"));
        assertThat(status.documents().lastSuccess()).isEqualTo(Instant.parse("2026-12-03T13:50:00Z"));
    }
}
