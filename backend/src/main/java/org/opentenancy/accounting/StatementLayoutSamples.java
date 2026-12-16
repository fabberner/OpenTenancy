package org.opentenancy.accounting;

import java.util.List;

import org.opentenancy.templates.LayoutSampleSource;
import org.springframework.stereotype.Component;

/** Utility statements of final runs for the preview of the letter layout (requirement 217, L54). */
@Component
class StatementLayoutSamples implements LayoutSampleSource {

    private final StatementSendingService sending;

    StatementLayoutSamples(StatementSendingService sending) {
        this.sending = sending;
    }

    @Override
    public Kind kind() {
        return Kind.UTILITY_STATEMENT;
    }

    /** Labelled "lease reference · year · property". */
    @Override
    public List<Sample> recent(int limit) {
        return sending.layoutSamples(limit).stream()
                .map(s -> new Sample(s.id(), s.reference() + " · " + s.year() + " · " + s.propertyName())).toList();
    }

    @Override
    public byte[] render(long id) {
        return sending.previewLetter(id);
    }
}
