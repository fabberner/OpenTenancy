package org.opentenancy.communication;

import java.util.Collection;
import java.util.Set;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Whether the emails of other modules' records arrived at the mail server (requirement 209). */
@Component
public class EmailDeliveries {

    private final EmailRepository emails;

    EmailDeliveries(EmailRepository emails) {
        this.emails = emails;
    }

    /**
     * The records whose latest email was not delivered: given up, or failed three times and still tried. Records
     * without an email are not among them.
     */
    @Transactional(readOnly = true)
    public Set<Long> undelivered(EmailSource source, Collection<Long> sourceIds) {
        return sourceIds.isEmpty() ? Set.of() : emails.undelivered(source, sourceIds);
    }
}
