package org.opentenancy.installation;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;

import org.opentenancy.installation.BackupSnapshot.FileProblem;
import org.opentenancy.installation.BackupStatus.Backup;
import org.opentenancy.installation.BackupStatus.Check;
import org.opentenancy.installation.BackupStatus.Disk;
import org.opentenancy.installation.BackupStatus.Documents;
import org.opentenancy.installation.BackupStatus.RestoreTest;
import org.jooq.DSLContext;
import org.jooq.Record2;
import org.jooq.impl.DSL;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Reads the status file of the backup service (requirement 083) tolerantly: unknown members are ignored, missing
 * ones stay null; a file of a newer format is not interpreted. The WAL archiver ({@code pg_stat_archiver}) is read
 * from the database, so a stopped backup service does not hide a broken archive.
 */
@Component
class BackupStatusReader {

    /** The newest format of the status file the application understands. */
    static final int FORMAT = 1;

    private static final Logger LOG = LoggerFactory.getLogger(BackupStatusReader.class);

    private final DSLContext dsl;
    private final ObjectMapper json;
    private final BackupSettings settings;

    BackupStatusReader(DSLContext dsl, ObjectMapper json, BackupSettings settings) {
        this.dsl = dsl;
        this.json = json;
        this.settings = settings;
    }

    BackupSnapshot read() {
        Record2<java.time.OffsetDateTime, java.time.OffsetDateTime> archiver = dsl
                .select(DSL.field("last_archived_time", java.time.OffsetDateTime.class),
                        DSL.field("last_failed_time", java.time.OffsetDateTime.class))
                .from(DSL.table("pg_stat_archiver")).fetchOne();
        Instant archived = archiver == null || archiver.value1() == null ? null : archiver.value1().toInstant();
        Instant failed = archiver == null || archiver.value2() == null ? null : archiver.value2().toInstant();
        Path file = settings.statusFile();
        if (!Files.isRegularFile(file)) {
            return new BackupSnapshot(null, FileProblem.MISSING, archived, failed);
        }
        try {
            JsonNode root = json.readTree(Files.readString(file));
            int format = root.path("format").asInt(0);
            if (format < 1 || format > FORMAT) {
                return new BackupSnapshot(null, FileProblem.UNKNOWN_FORMAT, archived, failed);
            }
            return new BackupSnapshot(parse(root), null, archived, failed);
        } catch (IOException | JacksonException | DateTimeParseException e) {
            // The file holds no personal data; the message names only the problem.
            LOG.warn("Backup status file is unreadable: {}", e.getClass().getSimpleName());
            return new BackupSnapshot(null, FileProblem.UNREADABLE, archived, failed);
        }
    }

    static BackupStatus parse(JsonNode root) {
        JsonNode restore = root.path("restoreTest");
        List<Check> checks = new ArrayList<>();
        restore.path("checks").forEach(c -> checks.add(new Check(text(c, "name"), text(c, "result"))));
        JsonNode documents = root.path("documents");
        JsonNode disk = root.path("disk");
        return new BackupStatus(root.path("format").asInt(),
                instant(root, "updatedAt"),
                text(root, "target"),
                root.path("retentionFull").isNumber() ? root.path("retentionFull").asInt() : null,
                backup(root.path("fullBackup")),
                backup(root.path("diffBackup")),
                instant(root, "oldestRestorePoint"),
                instant(root.path("walArchive"), "lastArchivedAt"),
                text(root.path("repository"), "result"),
                restore.isObject() ? new RestoreTest(instant(restore, "at"), text(restore, "result"), checks) : null,
                documents.isObject() ? new Documents(instant(documents, "at"), instant(documents, "lastSuccessAt"),
                        number(documents, "files"), text(documents, "result")) : null,
                disk.isObject() ? new Disk(number(disk, "totalBytes"), number(disk, "freeBytes"),
                        number(disk, "dataBytes")) : null);
    }

    private static Backup backup(JsonNode node) {
        if (!node.isObject()) {
            return null;
        }
        return new Backup(instant(node, "at"), number(node, "sizeBytes"), number(node, "durationSeconds"),
                text(node, "result"));
    }

    private static String text(JsonNode node, String name) {
        JsonNode value = node.path(name);
        return value.isString() ? value.asString() : null;
    }

    private static Long number(JsonNode node, String name) {
        JsonNode value = node.path(name);
        return value.isNumber() ? value.asLong() : null;
    }

    private static Instant instant(JsonNode node, String name) {
        String value = text(node, name);
        return value == null || value.isBlank() ? null : Instant.parse(value);
    }
}
