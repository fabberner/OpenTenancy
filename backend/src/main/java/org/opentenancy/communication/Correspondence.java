package org.opentenancy.communication;

import java.time.Instant;
import java.util.List;

import org.opentenancy.communication.NoteRepository.Direction;
import org.opentenancy.communication.NoteRepository.Link;
import org.opentenancy.communication.NoteRepository.NoteData;
import org.opentenancy.communication.NoteRepository.NoteKind;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Keeps an email sent from a mailbox in the correspondence (requirement 160): a note of kind email, direction out,
 * at the given places, with the sent message as `.eml`. Its attachments are documents already and are not stored again.
 */
@Service
@Transactional
public class Correspondence {

    private final NoteService notes;
    private final NoteRepository repository;

    Correspondence(NoteService notes, NoteRepository repository) {
        this.notes = notes;
        this.repository = repository;
    }

    /** A place of the correspondence: exactly one of property, unit, contact and lease. */
    public record Place(Long propertyId, Long unitId, Long contactId, Long leaseId) {
    }

    /** The parts of a sent email that the correspondence keeps; may contain personal data. */
    public record SentEmail(String from, String to, String subject, String text, Instant sentAt, byte[] eml) {

        @Override
        public String toString() {
            return "SentEmail[size=" + eml.length + ", redacted]";
        }
    }

    /**
     * Keeps the email at the places; without places at the contacts with a recipient's address. Returns the note, or
     * null when no place is known (the email is in the mailbox's sent folder only).
     */
    public Long keepSent(SentEmail email, List<Place> places, List<String> recipients) {
        List<Link> links = places.stream().map(p -> new Link(p.propertyId(), p.unitId(), p.contactId(), p.leaseId()))
                .toList();
        if (links.isEmpty()) {
            links = recipients.stream().flatMap(address -> repository.contactsWithEmail(address).stream())
                    .map(NoteRepository.NamedLink::link).distinct().limit(NoteService.MAX_LINKS).toList();
        }
        if (links.isEmpty()) {
            return null;
        }
        String subject = email.subject() == null || email.subject().isBlank() ? "-" : email.subject();
        long id = notes.create(new NoteData(NoteKind.EMAIL, Direction.OUT, email.sentAt(), limit(subject, 200),
                limit(email.text(), 10_000), limit(email.from(), 500), limit(email.to(), 500), null), links);
        notes.attachEmail(id, "email.eml", email.eml(), false);
        return id;
    }

    private static String limit(String value, int max) {
        return value == null || value.length() <= max ? value : value.substring(0, max);
    }
}
