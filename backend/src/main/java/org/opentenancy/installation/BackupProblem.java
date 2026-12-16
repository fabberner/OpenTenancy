package org.opentenancy.installation;

/** The problems of the backups (requirement 083, Q16), with their level. */
enum BackupProblem {
    /** {@code BACKUP_TARGET=none}: red as long as it lasts (decision 252). */
    NO_TARGET,
    /** WAL archiving fails for longer than 15 minutes. */
    ARCHIVE_LAG,
    /** No successful full backup for 8 days. */
    NO_FULL_BACKUP,
    /** The last monthly restore test failed. */
    RESTORE_TEST_FAILED,
    /**
     * No restore test for 36 days: it runs on the first Sunday of the month, and first Sundays are 28 or 35 days apart
     * (requirement 223, decision 646).
     */
    RESTORE_TEST_MISSING,
    /** The data disk is more than 85 % (yellow) or 95 % (red) full. */
    DISK_LOW,
    /** The status file is missing, unreadable or older than 30 minutes: the backup service does not run. */
    STATUS_STALE,
    /** The document copy is older than 1 hour. */
    DOCUMENTS_LAG;

    enum Level {
        GREEN,
        YELLOW,
        RED
    }

    /** A problem found now, with its level. */
    record Found(BackupProblem problem, Level level) {
    }
}
