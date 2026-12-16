package org.opentenancy.communication;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Circulars in the portal (requirement 178): the notices sent to the portal account, current ones first, and their
 * read status. Public for the portal module, which passes the account of the request.
 */
@Service
@Transactional
public class PortalCirculars {

    private final CircularRepository circulars;
    private final Clock clock;

    PortalCirculars(CircularRepository circulars, Clock clock) {
        this.circulars = circulars;
        this.clock = clock;
    }

    /** A notice; {@code current} while today is in its display period. */
    public record Notice(long id, String subject, String body, String propertyName, LocalDate visibleFrom,
            LocalDate visibleTo, boolean current, Instant publishedAt, Instant readAt) {

        @Override
        public String toString() {
            return "Notice[id=" + id + ", redacted]";
        }
    }

    @Transactional(readOnly = true)
    public List<Notice> of(long portalAccountId) {
        LocalDate today = LocalDate.now(clock);
        return circulars.forPortal(portalAccountId, today).stream()
                .map(c -> new Notice(c.id(), c.subject(), c.body(), c.propertyName(), c.visibleFrom(),
                        c.visibleTo(), !c.visibleTo().isBefore(today), c.publishedAt(), c.readAt()))
                .toList();
    }

    /** Marks the notice read; 404 when it was not sent to the account. */
    public void markRead(long portalAccountId, long circularId) {
        if (!circulars.markRead(portalAccountId, circularId, clock.instant())) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
    }
}
