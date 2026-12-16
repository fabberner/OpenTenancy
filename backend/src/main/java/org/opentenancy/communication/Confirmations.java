package org.opentenancy.communication;

import java.time.Instant;
import java.util.List;

import org.springframework.stereotype.Component;

/** The open confirmations of a contact for the portal (requirement 185, decision 532). */
@Component
public class Confirmations {

    private final ConfirmationService service;

    Confirmations(ConfirmationService service) {
        this.service = service;
    }

    /** An open confirmation; {@code path} is the page of its link. */
    public record Open(long recipientId, ConfirmationKind kind, String title, Instant sentAt, Instant validUntil,
            String path) {

        @Override
        public String toString() {
            return "Open[recipientId=" + recipientId + ", kind=" + kind + "]";
        }
    }

    public List<Open> openOf(long contactId) {
        return service.openOfContact(contactId).stream()
                .map(c -> new Open(c.recipient().id(), c.request().kind(), c.request().title(),
                        c.recipient().sentAt(), c.recipient().sentAt().plus(ConfirmationService.VALIDITY), c.path()))
                .toList();
    }
}
