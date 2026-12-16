package org.opentenancy.shared.audit;

import java.util.Set;

/**
 * A table whose single changes can be undone from the history (requirement 124, ADR-044). The domain module sets the
 * old values back through its own service, with the normal validation and version check – never by writing audit
 * values directly into the table.
 */
public interface UndoTarget {

    /** The table name, as in the audit log (e.g. {@code property}). */
    String table();

    /** The columns this target can set back; other changed columns make the change not undoable. */
    Set<String> columns();

    /**
     * Sets the given columns of the record back to the old values.
     *
     * @param recordId the record
     * @param oldValues the old values of the changed columns
     */
    void undo(long recordId, UndoValues oldValues);
}
