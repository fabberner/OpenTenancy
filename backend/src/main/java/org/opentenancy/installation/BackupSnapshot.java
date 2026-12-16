package org.opentenancy.installation;

import java.time.Instant;

/**
 * What the application knows about the backups at one moment: the status file (null when missing or unreadable,
 * {@code fileProblem} says why) and the WAL archiver of the database as a second opinion.
 */
record BackupSnapshot(BackupStatus status, FileProblem fileProblem, Instant lastArchivedAt, Instant lastFailedAt) {

    enum FileProblem {
        MISSING,
        UNREADABLE,
        /** Written by a newer version of the backup service. */
        UNKNOWN_FORMAT
    }
}
