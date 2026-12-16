package org.opentenancy.shared.bulk;

/** A bulk run has processed all its items; the user who started it gets a task (requirement 026). */
public record BulkRunFinished(long runId, long userId, BulkKind kind, int done, int skipped, int failed) {
}
