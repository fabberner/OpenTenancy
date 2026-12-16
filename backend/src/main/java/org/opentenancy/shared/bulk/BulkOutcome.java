package org.opentenancy.shared.bulk;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The result of an item: in the preview {@code READY} (will be done) or {@code SKIPPED}; when executed {@code DONE} or
 * {@code SKIPPED}. {@code code} names the reason of a skip, {@code resultId} what was created (e.g. the rent
 * increase), {@code details} amounts, dates and counts for display; never personal data.
 */
public record BulkOutcome(Status status, String code, Long resultId, Map<String, String> details) {

    public enum Status {
        READY,
        DONE,
        SKIPPED
    }

    public BulkOutcome {
        details = Map.copyOf(details);
    }

    public static BulkOutcome ready(Map<String, String> details) {
        return new BulkOutcome(Status.READY, null, null, details);
    }

    public static BulkOutcome done(Long resultId, Map<String, String> details) {
        return new BulkOutcome(Status.DONE, null, resultId, details);
    }

    public static BulkOutcome skipped(String code) {
        return new BulkOutcome(Status.SKIPPED, code, null, Map.of());
    }

    public static BulkOutcome skipped(String code, Map<String, String> details) {
        return new BulkOutcome(Status.SKIPPED, code, null, details);
    }

    /** Detail key: letters written in German by a done item; summed per run (requirement 217, L55). */
    public static final String LETTERS_DE = "lettersDe";
    /** Detail key: letters written in English by a done item. */
    public static final String LETTERS_EN = "lettersEn";

    /** The details with the counts of letters per language added (counts only, never personal data). */
    public static Map<String, String> withLetters(Map<String, String> details, int german, int english) {
        Map<String, String> all = new LinkedHashMap<>(details);
        all.put(LETTERS_DE, String.valueOf(german));
        all.put(LETTERS_EN, String.valueOf(english));
        return all;
    }
}
