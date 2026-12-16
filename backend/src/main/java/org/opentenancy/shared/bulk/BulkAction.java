package org.opentenancy.shared.bulk;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.opentenancy.shared.security.Permission;

/**
 * One kind of bulk run, contributed by the module that owns the single action (requirement 026). Preview and execution
 * of an item call the same services as the single action, so every rule applies unchanged. Preview and execution run
 * in a transaction of their own per item; an exception marks the item as failed.
 */
public interface BulkAction {

    BulkKind kind();

    BulkTarget target();

    /** The permission of the single action; the user also needs {@link Permission#BULK_EXECUTE}. */
    Permission permission();

    /** Checks the parameters before the preview, e.g. required dates. */
    default void validate(BulkParameters parameters) {
    }

    /**
     * Checks what the whole run needs, e.g. that the templates of its documents are usable (requirement 217, L41):
     * called before the preview, at the start and before the runner processes items. An exception refuses the
     * preview or the start, or stops the run as a whole.
     */
    default void requireReady(BulkParameters parameters) {
    }

    /** The targets when the user selects none, e.g. all properties without a statement run for the period. */
    default List<Long> defaultSelection(BulkParameters parameters) {
        return List.of();
    }

    /** Short names of the existing targets for the result list (e.g. lease reference and unit); no personal data. */
    Map<Long, String> labels(List<Long> targetIds);

    /** What execution would do for the target, without saving anything. */
    BulkOutcome preview(BulkParameters parameters, long targetId);

    /** Does it; skips (with reason) what is no longer possible or already done. */
    BulkOutcome execute(BulkParameters parameters, long targetId);

    /** A file produced by the run, e.g. the letters as one PDF for printing; built from the results of the items. */
    default Optional<Document> document(BulkParameters parameters, List<Long> resultIds) {
        return Optional.empty();
    }

    record Document(String fileName, byte[] content) {

        @Override
        public String toString() {
            return "Document[" + fileName + ", " + content.length + " bytes]";
        }
    }
}
