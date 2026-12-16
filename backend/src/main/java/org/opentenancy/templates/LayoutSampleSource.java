package org.opentenancy.templates;

import java.util.List;

/**
 * Real records the letter layout preview can show (requirement 217, L54; requirement 055): approved dunning notices
 * and statements, contributed by the module that writes them, because {@code templates} must not call it. The
 * letter is rendered like the real one, in the layout bound by the preview; nothing is stored.
 */
public interface LayoutSampleSource {

    /** What the source shows. */
    Kind kind();

    /** The newest records, labelled without names (e.g. "M-000001 · 1. Mahnung · 01.12.2026"). */
    List<Sample> recent(int limit);

    /**
     * The PDF of the record's letter in the current letter layout (the unsaved one during a preview); a record that
     * does not exist (or is no sample) gives 404.
     */
    byte[] render(long id);

    /** The documents the preview offers besides the sample letter. */
    enum Kind {
        DUNNING_LETTER,
        UTILITY_STATEMENT
    }

    /** A record to choose; the label holds no personal data. */
    record Sample(long id, String label) {
    }
}
