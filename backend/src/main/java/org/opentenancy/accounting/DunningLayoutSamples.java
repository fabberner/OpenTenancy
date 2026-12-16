package org.opentenancy.accounting;

import java.util.List;

import org.opentenancy.templates.LayoutSampleSource;
import org.springframework.stereotype.Component;

/** Approved dunning notices for the preview of the letter layout (requirement 217, L54). */
@Component
class DunningLayoutSamples implements LayoutSampleSource {

    private final DunningService dunning;

    DunningLayoutSamples(DunningService dunning) {
        this.dunning = dunning;
    }

    @Override
    public Kind kind() {
        return Kind.DUNNING_LETTER;
    }

    @Override
    public List<Sample> recent(int limit) {
        return dunning.layoutSamples(limit);
    }

    @Override
    public byte[] render(long id) {
        return dunning.previewLetter(id);
    }
}
