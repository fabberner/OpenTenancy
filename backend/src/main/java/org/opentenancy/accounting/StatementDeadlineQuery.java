package org.opentenancy.accounting;

import java.time.LocalDate;
import java.util.List;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Statement deadlines per property for other modules, e.g. generated tasks (requirement 017). */
@Component
public class StatementDeadlineQuery {

    private final StatementSendingService sending;

    StatementDeadlineQuery(StatementSendingService sending) {
        this.sending = sending;
    }

    /** The statement period due next of a property; {@code done} once all its statements are sent. */
    public record StatementDeadline(long propertyId, String propertyName, LocalDate periodFrom, LocalDate periodTo,
            LocalDate deadline, boolean done) {
    }

    @Transactional(readOnly = true)
    public List<StatementDeadline> deadlines() {
        return sending.deadlines().stream()
                .map(d -> new StatementDeadline(d.propertyId(), d.propertyName(), d.periodFrom(), d.periodTo(),
                        d.deadline(), d.state() == StatementSendingService.DeadlineState.DONE))
                .toList();
    }
}
