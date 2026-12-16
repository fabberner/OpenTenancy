package org.opentenancy.communication;

import java.util.List;

/** Emails of the bound organization that are not tried again; the notifications tell who sent them (requirement 209). */
public record EmailsNotDelivered(List<Email> emails) {

    /** {@code sentBy} is empty for emails written by a job. */
    public record Email(long id, EmailSource source, long sourceId, Long sentBy, Long leaseId) {
    }
}
