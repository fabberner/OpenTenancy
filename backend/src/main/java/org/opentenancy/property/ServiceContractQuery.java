package org.opentenancy.property;

import java.time.LocalDate;
import java.util.List;
import java.util.Objects;

import org.opentenancy.property.ContractTerms.PossibleEnd;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** What other modules read of the service contracts (requirement 174). Requires the tenant to be bound. */
@Component
public class ServiceContractQuery {

    private final ServiceContractRepository contracts;

    ServiceContractQuery(ServiceContractRepository contracts) {
        this.contracts = contracts;
    }

    /** The last day of notice of a running contract without notice yet, for the reminder (decision 475). */
    public record NoticeDeadline(long contractId, String label, long propertyId, LocalDate lastNoticeDay,
            LocalDate end) {
    }

    @Transactional(readOnly = true)
    public List<NoticeDeadline> noticeDeadlines(LocalDate today) {
        return contracts.all().stream().filter(c -> c.noticeDate() == null).map(c -> {
            PossibleEnd next = c.data().terms().nextEnd(today);
            if (next == null || next.lastNoticeDay() == null) {
                return null;
            }
            return new NoticeDeadline(c.id(), c.data().subject() + " (" + c.contactName() + ")",
                    c.data().propertyId(), next.lastNoticeDay(), next.end());
        }).filter(Objects::nonNull).toList();
    }
}
