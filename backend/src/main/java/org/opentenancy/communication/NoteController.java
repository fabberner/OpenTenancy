package org.opentenancy.communication;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.time.Instant;
import java.time.LocalDate;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import org.opentenancy.communication.NoteRepository.ContactNotes;
import org.opentenancy.communication.NoteRepository.Direction;
import org.opentenancy.communication.NoteRepository.Entry;
import org.opentenancy.communication.NoteRepository.EntryType;
import org.opentenancy.communication.NoteRepository.Link;
import org.opentenancy.communication.NoteRepository.NamedLink;
import org.opentenancy.communication.NoteRepository.NoteData;
import org.opentenancy.communication.NoteRepository.NoteKind;
import org.opentenancy.communication.NoteRepository.Scope;
import org.opentenancy.communication.NoteService.EmailProposal;
import org.opentenancy.communication.NoteService.NoteDetails;
import org.opentenancy.documents.DocumentArchive.NoteFile;
import org.opentenancy.shared.api.ApiPaths;
import org.opentenancy.shared.api.FieldValidationException;
import org.opentenancy.shared.api.PageQuery;
import org.opentenancy.shared.api.PageResponse;
import org.opentenancy.shared.security.Permissions;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * Notes of calls, emails and conversations and the communication timeline (requirement 093). Notes are about persons:
 * reading needs PERSONAL_DATA_READ, changing additionally LETTER_WRITE (decision 268); the portals never see them.
 */
@RestController
@RequestMapping(ApiPaths.BASE)
@Tag(name = "Notes")
@PreAuthorize(Permissions.PERSONAL_DATA_READ)
class NoteController {

    private static final String WRITE = Permissions.LETTER_WRITE + " and " + Permissions.PERSONAL_DATA_READ;

    private final NoteService service;

    NoteController(NoteService service) {
        this.service = service;
    }

    record LinkDto(Long propertyId, Long unitId, Long contactId, Long leaseId) {

        Link toLink() {
            try {
                return new Link(propertyId, unitId, contactId, leaseId);
            } catch (IllegalArgumentException _) {
                throw new FieldValidationException("links", "OneObject");
            }
        }

        static LinkDto of(Link link) {
            return new LinkDto(link.propertyId(), link.unitId(), link.contactId(), link.leaseId());
        }
    }

    record NamedLinkResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) LinkDto link,
            @Schema(requiredMode = RequiredMode.REQUIRED) String label) {

        static NamedLinkResponse of(NamedLink link) {
            return new NamedLinkResponse(LinkDto.of(link.link()), link.label());
        }

        @Override
        public String toString() {
            return "NamedLinkResponse[redacted]";
        }
    }

    record NoteRequest(
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull NoteKind kind,
            @Schema(description = "Calls and emails only") Direction direction,
            @Schema(description = "Default now") Instant occurredAt,
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull @Size(max = 200) String subject,
            @Size(max = 10_000) String body,
            @Schema(description = "Emails only") @Size(max = 500) String emailFrom,
            @Schema(description = "Emails only") @Size(max = 500) String emailTo,
            @Schema(description = "The follow-up task created for the note") Long taskId,
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull @Size(min = 1, max = NoteService.MAX_LINKS)
            List<@Valid LinkDto> links,
            @Schema(description = "Required for updates") Integer version) {

        NoteData data() {
            return new NoteData(kind, direction, occurredAt, subject, body, emailFrom, emailTo, taskId);
        }

        List<Link> toLinks() {
            return links.stream().map(LinkDto::toLink).toList();
        }

        @Override
        public String toString() {
            return "NoteRequest[kind=" + kind + ", redacted]";
        }
    }

    record NoteFileResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long documentId,
            @Schema(requiredMode = RequiredMode.REQUIRED) String fileName,
            @Schema(requiredMode = RequiredMode.REQUIRED) String mimeType,
            @Schema(requiredMode = RequiredMode.REQUIRED) long sizeBytes) {

        static NoteFileResponse of(NoteFile f) {
            return new NoteFileResponse(f.documentId(), f.fileName(), f.mimeType(), f.sizeBytes());
        }

        @Override
        public String toString() {
            return "NoteFileResponse[id=" + documentId + ", redacted]";
        }
    }

    record NoteResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) NoteKind kind,
            Direction direction,
            @Schema(requiredMode = RequiredMode.REQUIRED) Instant occurredAt,
            @Schema(requiredMode = RequiredMode.REQUIRED) String subject,
            String body,
            String emailFrom,
            String emailTo,
            Long taskId,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<NamedLinkResponse> links,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<NoteFileResponse> files,
            String authorName,
            @Schema(requiredMode = RequiredMode.REQUIRED) Instant createdAt,
            @Schema(requiredMode = RequiredMode.REQUIRED) int version) {

        static NoteResponse of(NoteDetails details) {
            var n = details.note();
            var d = n.data();
            return new NoteResponse(n.id(), d.kind(), d.direction(), d.occurredAt(), d.subject(), d.body(),
                    d.emailFrom(), d.emailTo(), d.taskId(), n.links().stream().map(NamedLinkResponse::of).toList(),
                    details.files().stream().map(NoteFileResponse::of).toList(), n.authorName(), n.createdAt(),
                    n.version());
        }

        @Override
        public String toString() {
            return "NoteResponse[id=" + id + ", redacted]";
        }
    }

    record EmlForm(@Schema(requiredMode = RequiredMode.REQUIRED, type = "string", format = "binary")
            @NotNull MultipartFile file) {
    }

    record EmailProposalResponse(
            String subject,
            Instant sentAt,
            String fromName,
            String fromAddress,
            String to,
            String text,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<String> attachments,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Attachments that cannot be stored")
            List<String> unsupported,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Contacts with the sender's email address")
            List<NamedLinkResponse> contacts,
            @Schema(description = "The note that keeps this email already (same Message-ID)") Long existingNoteId) {

        static EmailProposalResponse of(EmailProposal p) {
            var e = p.email();
            return new EmailProposalResponse(e.subject(), e.sentAt(), e.fromName(), e.fromAddress(), e.to(),
                    e.text(), e.attachments().stream().map(EmlParser.Attachment::fileName).toList(), p.unsupported(),
                    p.contacts().stream().map(NamedLinkResponse::of).toList(), p.existingNoteId());
        }

        @Override
        public String toString() {
            return "EmailProposalResponse[redacted]";
        }
    }

    record StoredEmailResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Attachments that were not taken over")
            List<String> unsupported) {
    }

    record VersionRequest(@Schema(requiredMode = RequiredMode.REQUIRED) @NotNull Integer version) {
    }

    record TimelineEntryResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) EntryType type,
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) Instant occurredAt,
            @Schema(requiredMode = RequiredMode.REQUIRED) String subject,
            @Schema(description = "Notes and dispatches: the start of the text") String summary,
            @Schema(description = "Notes: CALL, EMAIL, MEETING, OTHER") String noteKind,
            @Schema(description = "Notes: IN or OUT") String direction,
            @Schema(description = "Letters: the channel; emails: the delivery status; dispatches: read/recipients or "
                    + "WITHDRAWN") String status,
            @Schema(description = "Letters: the PDF") Long documentId,
            String authorName,
            @Schema(description = "Notes linked to the object of the timeline: whether pinned there (requirement 125); "
                    + "empty for other entries and for notes of its parts") Boolean pinned) {

        static TimelineEntryResponse of(Entry e) {
            return new TimelineEntryResponse(e.type(), e.id(), e.occurredAt(), e.subject(), e.summary(),
                    e.noteKind(), e.direction(), e.status(), e.documentId(), e.authorName(), e.pinned());
        }

        @Override
        public String toString() {
            return "TimelineEntryResponse[" + type + " " + id + ", redacted]";
        }
    }

    record CardNoteResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) Instant occurredAt,
            @Schema(requiredMode = RequiredMode.REQUIRED) String subject,
            @Schema(description = "The start of the text") String summary,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "CALL, EMAIL, MEETING, OTHER") String kind,
            String direction,
            String authorName,
            @Schema(description = "Pinned at the object; empty if not pinned") Instant pinnedAt) {

        static CardNoteResponse of(NoteRepository.CardNote n) {
            return new CardNoteResponse(n.id(), n.occurredAt(), n.subject(), n.summary(), n.kind(), n.direction(),
                    n.authorName(), n.pinnedAt());
        }

        @Override
        public String toString() {
            return "CardNoteResponse[" + id + ", redacted]";
        }
    }

    record ContactNotesResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) int total,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Notes that also concern other objects")
            List<Long> sharedNoteIds) {
    }

    @PostMapping("/notes")
    @PreAuthorize(WRITE)
    @Operation(operationId = "createNote", summary = "Record a call, email or conversation")
    ResponseEntity<NoteResponse> create(@Valid @RequestBody NoteRequest request) {
        long id = service.create(request.data(), request.toLinks());
        return ResponseEntity.created(URI.create(ApiPaths.BASE + "/notes/" + id))
                .body(NoteResponse.of(service.get(id)));
    }

    @GetMapping("/notes/{id}")
    @Operation(operationId = "getNote", summary = "A note with its objects and files")
    NoteResponse get(@PathVariable long id) {
        return NoteResponse.of(service.get(id));
    }

    @PutMapping("/notes/{id}")
    @PreAuthorize(WRITE)
    @Operation(operationId = "updateNote", summary = "Change a note and the objects it concerns")
    NoteResponse update(@PathVariable long id, @Valid @RequestBody NoteRequest request) {
        if (request.version() == null) {
            throw new FieldValidationException("version", "NotNull");
        }
        service.update(id, request.version(), request.data(), request.toLinks());
        return NoteResponse.of(service.get(id));
    }

    @DeleteMapping("/notes/{id}")
    @PreAuthorize(WRITE)
    @Operation(operationId = "deleteNote", summary = "Delete a note with its email original and attachments")
    ResponseEntity<Void> delete(@PathVariable long id, @RequestParam int version) {
        service.delete(id, version);
        return ResponseEntity.noContent().build();
    }

    @PostMapping(path = "/notes/eml", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize(WRITE)
    @Operation(operationId = "readEml", summary = "Read a .eml file for a new note; nothing is stored")
    EmailProposalResponse readEml(@Valid @ModelAttribute EmlForm form) {
        return EmailProposalResponse.of(service.propose(bytes(form.file())));
    }

    @PostMapping(path = "/notes/{id}/eml", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize(WRITE)
    @Operation(operationId = "attachEml",
            summary = "Store the .eml original and its attachments as documents of the note")
    StoredEmailResponse attachEml(@PathVariable long id, @Valid @ModelAttribute EmlForm form) {
        return new StoredEmailResponse(service.attachEmail(id, form.file().getOriginalFilename(),
                bytes(form.file())).unsupported());
    }

    record CorrespondenceEmailResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) Instant occurredAt,
            Direction direction,
            @Schema(requiredMode = RequiredMode.REQUIRED) String subject,
            String emailFrom,
            String emailTo,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<NamedLinkResponse> links,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Stored files: the .eml and attachments")
            int files) {

        static CorrespondenceEmailResponse of(NoteRepository.EmailEntry e) {
            return new CorrespondenceEmailResponse(e.id(), e.occurredAt(), e.direction(), e.subject(), e.emailFrom(),
                    e.emailTo(), e.links().stream().map(NamedLinkResponse::of).toList(), e.files());
        }

        @Override
        public String toString() {
            return "CorrespondenceEmailResponse[id=" + id + ", redacted]";
        }
    }

    @GetMapping("/correspondence/emails")
    @Operation(operationId = "listCorrespondenceEmails",
            summary = "Emails kept in the correspondence (notes of kind EMAIL), newest first",
            description = "Searched in subject, sender and recipients; optionally one direction, one property "
                    + "(with its units and leases), one contact (with the leases in which it is a tenant) and a "
                    + "period (from, to: dates of Europe/Berlin, included).")
    PageResponse<CorrespondenceEmailResponse> emails(@Valid @ParameterObject PageQuery query,
            @RequestParam(required = false) Direction direction,
            @RequestParam(required = false) Long propertyId,
            @RequestParam(required = false) Long contactId,
            @RequestParam(required = false) LocalDate from,
            @RequestParam(required = false) LocalDate to) {
        return service.emails(direction, propertyId, contactId, from, to, query)
                .map(CorrespondenceEmailResponse::of);
    }

    record CorrespondenceRecipientResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long contactId,
            @Schema(requiredMode = RequiredMode.REQUIRED) String name,
            @Schema(requiredMode = RequiredMode.REQUIRED) String address) {

        @Override
        public String toString() {
            return "CorrespondenceRecipientResponse[contactId=" + contactId + ", redacted]";
        }
    }

    @GetMapping("/correspondence/recipients")
    @Operation(operationId = "listCorrespondenceRecipients",
            summary = "Email recipients proposed for a contact or the tenants of a lease (requirement 160)",
            description = "Exactly one of contactId and leaseId; contacts without an email address are left out.")
    List<CorrespondenceRecipientResponse> recipients(@RequestParam(required = false) Long contactId,
            @RequestParam(required = false) Long leaseId) {
        if ((contactId == null) == (leaseId == null)) {
            throw new FieldValidationException("contactId", "OneObject");
        }
        return service.recipients(contactId, leaseId).stream()
                .map(r -> new CorrespondenceRecipientResponse(r.contactId(), r.name(), r.address())).toList();
    }

    @GetMapping("/timeline")
    @Operation(operationId = "getTimeline",
            summary = "Notes, letters, emails and dispatches of a property, unit, contact or lease, newest first",
            description = "Exactly one of propertyId, unitId, contactId and leaseId. Without `direct` a property "
                    + "includes its units and leases, a unit its leases and a contact its leases.")
    PageResponse<TimelineEntryResponse> timeline(@Valid @ParameterObject PageQuery query,
            @RequestParam(required = false) Long propertyId,
            @RequestParam(required = false) Long unitId,
            @RequestParam(required = false) Long contactId,
            @RequestParam(required = false) Long leaseId,
            @RequestParam(required = false) Set<EntryType> types,
            @RequestParam(defaultValue = "false") boolean direct) {
        Set<EntryType> chosen = types == null || types.isEmpty() ? EnumSet.allOf(EntryType.class) : types;
        return service.timeline(new Scope(propertyId, unitId, contactId, leaseId, direct), chosen, query)
                .map(TimelineEntryResponse::of);
    }

    @GetMapping("/notes/card")
    @Operation(operationId = "getNoteCard",
            summary = "The pinned notes and the newest other notes of a property, unit, contact or lease",
            description = "Exactly one of propertyId, unitId, contactId and leaseId (requirement 125).")
    List<CardNoteResponse> card(@RequestParam(required = false) Long propertyId,
            @RequestParam(required = false) Long unitId,
            @RequestParam(required = false) Long contactId,
            @RequestParam(required = false) Long leaseId) {
        return service.card(new Scope(propertyId, unitId, contactId, leaseId, true)).stream()
                .map(CardNoteResponse::of).toList();
    }

    @PutMapping("/notes/{id}/pin")
    @PreAuthorize(WRITE)
    @Operation(operationId = "pinNote", summary = "Pin a note at one of its objects (at most five per object)")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void pin(@PathVariable long id, @RequestParam(required = false) Long propertyId,
            @RequestParam(required = false) Long unitId, @RequestParam(required = false) Long contactId,
            @RequestParam(required = false) Long leaseId) {
        service.pin(id, new Scope(propertyId, unitId, contactId, leaseId, true), true);
    }

    @DeleteMapping("/notes/{id}/pin")
    @PreAuthorize(WRITE)
    @Operation(operationId = "unpinNote", summary = "Unpin a note at one of its objects")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void unpin(@PathVariable long id, @RequestParam(required = false) Long propertyId,
            @RequestParam(required = false) Long unitId, @RequestParam(required = false) Long contactId,
            @RequestParam(required = false) Long leaseId) {
        service.pin(id, new Scope(propertyId, unitId, contactId, leaseId, true), false);
    }

    @GetMapping("/contacts/{contactId}/notes/summary")
    @Operation(operationId = "getContactNoteSummary",
            summary = "Number of notes of the contact and the notes that also concern other objects",
            description = "The deletion dialog of a contact offers to delete these notes after the contact "
                    + "(decision 277); they stay at their other objects otherwise.")
    ContactNotesResponse contactNotes(@PathVariable long contactId) {
        ContactNotes notes = service.ofContact(contactId);
        return new ContactNotesResponse(notes.total(), notes.shared());
    }

    private static byte[] bytes(MultipartFile file) {
        if (file.getSize() > EmlParser.MAX_BYTES) {
            throw new FieldValidationException("file", "FileSize");
        }
        try {
            return file.getBytes();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
