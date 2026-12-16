package org.opentenancy.communication;

import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import org.opentenancy.shared.api.ConflictException;
import org.opentenancy.shared.api.ProblemCodes;
import org.opentenancy.communication.EmlParser.Attachment;
import org.opentenancy.communication.EmlParser.ParsedEmail;
import org.opentenancy.communication.EmlParser.UnreadableEmailException;
import org.opentenancy.communication.NoteRepository.ContactNotes;
import org.opentenancy.communication.NoteRepository.Direction;
import org.opentenancy.communication.NoteRepository.Entry;
import org.opentenancy.communication.NoteRepository.EntryType;
import org.opentenancy.communication.NoteRepository.Link;
import org.opentenancy.communication.NoteRepository.NamedLink;
import org.opentenancy.communication.NoteRepository.Note;
import org.opentenancy.communication.NoteRepository.NoteData;
import org.opentenancy.communication.NoteRepository.NoteKind;
import org.opentenancy.communication.NoteRepository.Scope;
import org.opentenancy.documents.DocumentArchive;
import org.opentenancy.documents.DocumentArchive.NoteFile;
import org.opentenancy.shared.api.ConcurrentModificationException;
import org.opentenancy.shared.api.FieldValidationException;
import org.opentenancy.shared.api.PageQuery;
import org.opentenancy.shared.api.PageResponse;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Notes of calls, emails and conversations at properties, units, contacts and leases, and the communication timeline
 * of these objects (requirement 093, decisions 268 and 277-279). Never reachable from the portals.
 */
@Service
@Transactional
class NoteService {

    static final int MAX_LINKS = 20;

    private final NoteRepository notes;
    private final DocumentArchive documents;
    private final Clock clock;

    NoteService(NoteRepository notes, DocumentArchive documents, Clock clock) {
        this.notes = notes;
        this.documents = documents;
        this.clock = clock;
    }

    record NoteDetails(Note note, List<NoteFile> files) {
    }

    /** What an uploaded `.eml` proposes for the note; nothing is stored. */
    record EmailProposal(ParsedEmail email, List<NamedLink> contacts, List<String> unsupported,
            Long existingNoteId) {
    }

    /** The result of storing a `.eml` with a note: the attachments that could not be taken over. */
    record StoredEmail(List<String> unsupported) {
    }

    long create(NoteData data, List<Link> links) {
        NoteData checked = check(data, links);
        long id = notes.insert(checked);
        notes.replaceLinks(id, distinct(links));
        return id;
    }

    void update(long id, int version, NoteData data, List<Link> links) {
        notes.find(id).orElseThrow(NoteService::notFound);
        NoteData checked = check(data, links);
        if (!notes.update(id, version, checked)) {
            throw new ConcurrentModificationException();
        }
        notes.replaceLinks(id, distinct(links));
    }

    /** Deletes the note with its `.eml` original and attachments. */
    void delete(long id, int version) {
        notes.find(id).orElseThrow(NoteService::notFound);
        documents.deleteOfNote(id);
        if (!notes.delete(id, version)) {
            throw new ConcurrentModificationException();
        }
    }

    @Transactional(readOnly = true)
    NoteDetails get(long id) {
        Note note = notes.find(id).orElseThrow(NoteService::notFound);
        return new NoteDetails(note, documents.ofNote(id));
    }

    @Transactional(readOnly = true)
    EmailProposal propose(byte[] eml) {
        ParsedEmail email = parse(eml);
        List<NamedLink> contacts = email.fromAddress() == null ? List.of()
                : notes.contactsWithEmail(email.fromAddress());
        List<String> unsupported = email.attachments().stream()
                .filter(a -> !documents.accepts(a.fileName(), a.content())).map(Attachment::fileName).toList();
        Long existing = email.messageId() == null ? null : notes.withMessageId(email.messageId()).orElse(null);
        return new EmailProposal(email, contacts, unsupported, existing);
    }

    /**
     * Stores the `.eml` original and its attachments as documents of the note (decision 278), at the first object
     * of the note; attachments of types that uploads do not accept are left out and named.
     */
    StoredEmail attachEmail(long id, String fileName, byte[] eml) {
        return attachEmail(id, fileName, eml, true);
    }

    /** As above; a sent email's attachments are documents already and are left out (requirement 160). */
    StoredEmail attachEmail(long id, String fileName, byte[] eml, boolean withAttachments) {
        Note note = notes.find(id).orElseThrow(NoteService::notFound);
        ParsedEmail email = parse(eml);
        Link target = note.links().getFirst().link();
        String name = fileName == null || fileName.isBlank() || !fileName.toLowerCase(java.util.Locale.ROOT)
                .endsWith(".eml") ? "email.eml" : fileName;
        if (!documents.accepts(name, eml)) {
            throw new FieldValidationException("file", "FileType");
        }
        store(id, target, name, eml);
        if (email.messageId() != null) {
            notes.setMessageId(id, email.messageId());
        }
        List<String> unsupported = new ArrayList<>();
        for (Attachment attachment : withAttachments ? email.attachments() : List.<Attachment>of()) {
            if (documents.accepts(attachment.fileName(), attachment.content())) {
                store(id, target, attachment.fileName(), attachment.content());
            } else {
                unsupported.add(attachment.fileName());
            }
        }
        return new StoredEmail(unsupported);
    }

    @Transactional(readOnly = true)
    List<NoteRepository.Recipient> recipients(Long contactId, Long leaseId) {
        return notes.recipients(contactId, leaseId);
    }

    /** The emails of the correspondence (requirement 159). */
    @Transactional(readOnly = true)
    PageResponse<NoteRepository.EmailEntry> emails(Direction direction, Long propertyId, Long contactId,
            LocalDate from, LocalDate to, PageQuery query) {
        return notes.emails(direction, propertyId, contactId, from, to, query);
    }

    @Transactional(readOnly = true)
    PageResponse<Entry> timeline(Scope scope, Set<EntryType> types, PageQuery query) {
        requireOneObject(scope);
        return notes.timeline(scope, types.isEmpty() ? Set.of(EntryType.values()) : types, query);
    }

    /** At most this many notes are pinned per object (requirement 125). */
    static final int MAX_PINNED = 5;
    /** The card shows the newest notes that are not pinned. */
    static final int CARD_RECENT = 3;

    @Transactional(readOnly = true)
    List<NoteRepository.CardNote> card(Scope scope) {
        requireOneObject(scope);
        return notes.card(scope, CARD_RECENT);
    }

    /** Pins a note at one object of it (requirement 125); a sixth pin is refused. */
    void pin(long noteId, Scope scope, boolean pinned) {
        requireOneObject(scope);
        if (pinned && notes.pinnedCount(scope) >= MAX_PINNED) {
            throw new ConflictException(ProblemCodes.NOTE_PIN_LIMIT, "At most " + MAX_PINNED + " pinned notes");
        }
        if (!notes.pin(noteId, scope, pinned ? OffsetDateTime.now(clock) : null)) {
            throw notFound();
        }
    }

    private static void requireOneObject(Scope scope) {
        int objects = (scope.propertyId() == null ? 0 : 1) + (scope.unitId() == null ? 0 : 1)
                + (scope.contactId() == null ? 0 : 1) + (scope.leaseId() == null ? 0 : 1);
        if (objects != 1) {
            throw new FieldValidationException("propertyId", "OneObject");
        }
    }

    @Transactional(readOnly = true)
    ContactNotes ofContact(long contactId) {
        return notes.ofContact(contactId);
    }

    private void store(long noteId, Link target, String fileName, byte[] content) {
        documents.storeForNote(noteId, target.propertyId(), target.unitId(), target.contactId(), target.leaseId(),
                fileName, content);
    }

    private NoteData check(NoteData data, List<Link> links) {
        if (links == null || links.isEmpty() || links.size() > MAX_LINKS) {
            throw new FieldValidationException("links", "Size");
        }
        for (Link link : links) {
            if (!notes.exists(link)) {
                throw new FieldValidationException("links", "NotFound");
            }
        }
        if (data.taskId() != null && !notes.taskExists(data.taskId())) {
            throw new FieldValidationException("taskId", "NotFound");
        }
        String subject = data.subject() == null ? "" : data.subject().strip();
        if (subject.isEmpty()) {
            throw new FieldValidationException("subject", "NotBlank");
        }
        Direction direction = data.kind() == NoteKind.CALL || data.kind() == NoteKind.EMAIL ? data.direction() : null;
        return new NoteData(data.kind(), direction,
                data.occurredAt() == null ? clock.instant() : data.occurredAt(), subject, blankToNull(data.body()),
                data.kind() == NoteKind.EMAIL ? blankToNull(data.emailFrom()) : null,
                data.kind() == NoteKind.EMAIL ? blankToNull(data.emailTo()) : null, data.taskId());
    }

    private static ParsedEmail parse(byte[] eml) {
        try {
            return EmlParser.parse(eml);
        } catch (UnreadableEmailException _) {
            throw new FieldValidationException("file", "EmailUnreadable");
        }
    }

    private static List<Link> distinct(List<Link> links) {
        return List.copyOf(new LinkedHashSet<>(links));
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND);
    }
}
