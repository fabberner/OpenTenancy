package org.opentenancy.tenancy;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.opentenancy.communication.CorrespondenceLanguages;
import org.opentenancy.communication.EmailDispatch;
import org.opentenancy.communication.EmailSource;
import org.opentenancy.contacts.ContactForwarding;
import org.opentenancy.documents.DocumentArchive;
import org.opentenancy.shared.appointment.ObjectDeleting;
import org.opentenancy.shared.handover.HandoverCompleted;
import org.opentenancy.documents.DocumentCategory;
import org.opentenancy.property.LeaseMeterReadings;
import org.opentenancy.property.LeaseMeterReadings.LeaseMeter;
import org.opentenancy.shared.api.ConcurrentModificationException;
import org.opentenancy.shared.api.ConflictException;
import org.opentenancy.shared.api.FieldValidationException;
import org.opentenancy.shared.api.ProblemCodes;
import org.opentenancy.shared.language.DocumentLanguage;
import org.opentenancy.shared.language.Language;
import org.opentenancy.tenancy.HandoverProtocol.Item;
import org.opentenancy.tenancy.HandoverProtocol.Kind;
import org.opentenancy.tenancy.HandoverProtocol.MeterEntry;
import org.opentenancy.tenancy.HandoverProtocol.Participant;
import org.opentenancy.tenancy.HandoverProtocol.Role;
import org.opentenancy.tenancy.HandoverProtocol.Room;
import org.opentenancy.tenancy.HandoverProtocol.Status;
import org.opentenancy.tenancy.HandoverRepository.Draft;
import org.opentenancy.tenancy.HandoverRepository.LeaseFacts;
import org.opentenancy.tenancy.HandoverRepository.MeterValue;
import org.opentenancy.tenancy.HandoverRepository.Summary;
import org.opentenancy.shared.process.ProcessSignal;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Handover protocols at move-in and move-out (requirement 020, decisions 65-67). A draft is prefilled with the
 * tenants, the current user, default rooms and the lease's meters; completing it records the meter readings, sets the
 * lease's handover dates, adds the forwarding address, writes the signed PDF and deletes the signatures.
 */
@Service
@Transactional
class HandoverService {

    /** Upper bound for one signature image. */
    static final int MAX_SIGNATURE_BYTES = 300 * 1024;
    private static final byte[] PNG_MAGIC = {(byte) 0x89, 'P', 'N', 'G'};

    private final HandoverRepository protocols;
    private final LeaseMeterReadings meters;
    private final ContactForwarding forwarding;
    private final DocumentArchive documents;
    private final HandoverPdf pdf;
    private final EmailDispatch emails;
    private final CorrespondenceLanguages languages;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    @SuppressWarnings("java:S107") // Completing a protocol touches all of these modules.
    HandoverService(HandoverRepository protocols, LeaseMeterReadings meters, ContactForwarding forwarding,
            DocumentArchive documents, HandoverPdf pdf, EmailDispatch emails, CorrespondenceLanguages languages,
            ApplicationEventPublisher events, Clock clock) {
        this.protocols = protocols;
        this.meters = meters;
        this.forwarding = forwarding;
        this.documents = documents;
        this.pdf = pdf;
        this.emails = emails;
        this.languages = languages;
        this.events = events;
        this.clock = clock;
    }

    /** What still prevents completion: missing or conflicting meter readings, missing signatures. */
    record Problem(String code, Long meterId, String participant) {

        @Override
        public String toString() {
            return "Problem[code=" + code + ", meterId=" + meterId + "]";
        }
    }

    @Transactional(readOnly = true)
    List<Summary> list(long leaseId) {
        lease(leaseId);
        return protocols.list(leaseId);
    }

    @Transactional(readOnly = true)
    HandoverProtocol get(long id) {
        HandoverProtocol protocol = protocols.find(id).orElseThrow(HandoverService::notFound);
        return withMeters(protocol);
    }

    /** A new draft with tenants, the current user, default rooms and the meters of the leased units. */
    HandoverProtocol create(long leaseId, Kind kind, LocalDate date, Long userId) {
        LeaseFacts lease = lease(leaseId);
        requireChangeable(lease.propertyArchived());
        if (!lease.activated()) {
            throw new FieldValidationException("leaseId", "LeaseActive");
        }
        if (kind == Kind.MOVE_OUT && lease.endDate() == null) {
            throw new FieldValidationException("kind", "LeaseEnd");
        }
        if (protocols.completedExists(leaseId, kind)) {
            throw new ConflictException(ProblemCodes.HANDOVER_EXISTS,
                    "The lease already has a completed protocol of this kind.");
        }
        LocalDate day = date != null ? date : kind == Kind.MOVE_IN ? lease.startDate() : lease.endDate();
        List<Participant> participants = new ArrayList<>();
        protocols.tenants(leaseId, day).forEach(t -> participants.add(new Participant(t.contactId(), t.name(),
                Role.TENANT, null, null)));
        String landlord = userId == null ? null : protocols.userName(userId).orElse(null);
        participants.add(new Participant(null, landlord != null ? landlord : "Vermieter", Role.LANDLORD, null,
                null));
        List<Room> rooms = HandoverDefaults.rooms(lease.unitTypes()).stream()
                .map(name -> new Room(name, HandoverDefaults.ITEMS.stream()
                        .map(item -> new Item(null, item, HandoverProtocol.Condition.NOT_CHECKED, null, List.of(),
                                null))
                        .toList()))
                .toList();
        Map<Long, MeterValue> meterValues = new LinkedHashMap<>();
        meters.meters(leaseId).forEach(m -> meterValues.put(m.meterId(), new MeterValue(null, null, null)));
        long id = protocols.insert(leaseId, kind, day);
        protocols.replaceParts(id, new Draft(day, null, null, participants, rooms, meterValues, List.of()));
        return get(id);
    }

    HandoverProtocol save(long id, int version, Draft draft) {
        HandoverProtocol protocol = requireDraft(id);
        if (draft.forwardingAddress() != null && protocol.kind() != Kind.MOVE_OUT) {
            throw new FieldValidationException("forwardingAddress", "MoveOutOnly");
        }
        for (Participant participant : draft.participants()) {
            byte[] signature = participant.signature();
            if (signature != null && (signature.length > MAX_SIGNATURE_BYTES || !isPng(signature))) {
                throw new FieldValidationException("participants", "Signature");
            }
        }
        Set<Long> leaseMeters = meters.meters(protocol.leaseId()).stream().map(LeaseMeter::meterId)
                .collect(Collectors.toSet());
        if (!leaseMeters.containsAll(draft.meters().keySet())) {
            throw new FieldValidationException("meters", "MeterOfLease");
        }
        Set<Long> photos = draft.rooms().stream().flatMap(r -> r.items().stream())
                .flatMap(i -> i.photoIds().stream()).collect(Collectors.toSet());
        if (!protocols.documentsOfLease(photos, protocol.leaseId())) {
            throw new FieldValidationException("rooms", "DocumentOfLease");
        }
        if (!protocols.saveDraft(id, version, draft)) {
            throw new ConcurrentModificationException();
        }
        return get(id);
    }

    void delete(long id, int version) {
        requireDraft(id);
        // Requirement 216: its upcoming appointments are cancelled and its open offers withdrawn.
        events.publishEvent(new ObjectDeleting(ObjectDeleting.HANDOVER_PROTOCOL, id));
        if (!protocols.delete(id, version)) {
            throw new ConcurrentModificationException();
        }
    }

    /** Stores a photo as picture of the lease; the client adds its ID to an item and saves the draft. */
    long photo(long id, String fileName, byte[] content) {
        HandoverProtocol protocol = requireDraft(id);
        return documents.storeForLease(protocol.leaseId(), fileName, content, DocumentCategory.PICTURE,
                "Übergabeprotokoll " + LocalDate.now(clock));
    }

    @Transactional(readOnly = true)
    List<Problem> problems(long id) {
        return problems(get(id), true);
    }

    /**
     * Completes the protocol (decision 66, 67): readings, lease dates, forwarding address, PDF as contract document
     * of the lease; the signatures are deleted. Without signatures the paper copy is signed and uploaded.
     */
    HandoverProtocol complete(long id, int version, boolean withoutSignatures) {
        HandoverProtocol protocol = withMeters(requireDraft(id));
        if (protocol.version() != version) {
            throw new ConcurrentModificationException();
        }
        if (protocols.completedExists(protocol.leaseId(), protocol.kind())) {
            throw new ConflictException(ProblemCodes.HANDOVER_EXISTS,
                    "The lease already has a completed protocol of this kind.");
        }
        if (!problems(protocol, !withoutSignatures).isEmpty()) {
            throw new ConflictException(ProblemCodes.HANDOVER_INCOMPLETE,
                    "Meter readings or signatures are missing or conflicting.");
        }
        Map<Long, BigDecimal> values = new LinkedHashMap<>();
        protocol.meters().stream().filter(m -> m.value() != null).forEach(m -> values.put(m.meterId(), m.value()));
        meters.record(protocol.leaseId(), protocol.date(), protocol.kind() == Kind.MOVE_IN, "Übergabeprotokoll",
                values).forEach((meterId, readingId) -> protocols.setMeterReading(id, meterId, readingId));
        protocols.setLeaseDates(protocol.leaseId(), protocol.kind(), protocol.date());
        if (protocol.kind() == Kind.MOVE_OUT && protocol.forwardingAddress() != null) {
            protocol.participants().stream().filter(p -> p.role() == Role.TENANT && p.contactId() != null)
                    .forEach(p -> forwarding.add(p.contactId(), protocol.forwardingAddress(),
                            protocol.date().plusDays(1)));
        }
        HandoverProtocol printed = withoutSignatures ? withoutSignatures(protocol) : protocol;
        // The protocol is written in the correspondence language of the (first) tenant (requirement 057).
        Language language = languages.forLease(protocol.leaseId());
        var place = protocols.place(protocol.leaseId());
        String organization = protocols.organizationName();
        byte[] file = DocumentLanguage.call(language, () -> pdf.render(printed, place, organization,
                documents::attachment));
        String documentTitle = DocumentLanguage.call(language, () -> pdf.documentTitle(protocol.kind()));
        String fileName = "Uebergabeprotokoll-" + (protocol.kind() == Kind.MOVE_IN ? "Einzug" : "Auszug") + "-"
                + (protocol.leaseReference() == null ? protocol.leaseId() : protocol.leaseReference()) + "-"
                + protocol.date() + ".pdf";
        long documentId = documents.storeForLease(protocol.leaseId(), fileName, file, DocumentCategory.PROTOCOL,
                documentTitle, true);
        try {
            if (!protocols.complete(id, version, documentId, withoutSignatures, clock.instant())) {
                throw new ConcurrentModificationException();
            }
        } catch (DuplicateKeyException _) {
            throw new ConflictException(ProblemCodes.HANDOVER_EXISTS,
                    "The lease already has a completed protocol of this kind.");
        }
        events.publishEvent(ProcessSignal.lease("HANDOVER", protocol.kind().name(), protocol.leaseId(),
                "DOCUMENT", documentId));
        // Requirement 176: the register keys of the protocol are issued or returned.
        events.publishEvent(new HandoverCompleted(id, protocol.leaseId(), protocol.kind() == Kind.MOVE_IN,
                protocol.date()));
        return get(id);
    }

    /** Emails the PDF to the current tenants (decision 62); returns the tenants without email address. */
    List<String> email(long id) {
        HandoverProtocol protocol = get(id);
        if (protocol.status() != Status.COMPLETED || protocol.documentId() == null) {
            throw new ConflictException(ProblemCodes.HANDOVER_NOT_COMPLETED, "Only completed protocols are sent.");
        }
        return DocumentLanguage.call(languages.forLease(protocol.leaseId()), () -> emails.toLease(
                EmailSource.HANDOVER_PROTOCOL, id, protocol.leaseId(), pdf.documentTitle(protocol.kind()),
                pdf.emailText(protocol.kind(), protocol.date()), List.of(protocol.documentId())).withoutEmail());
    }

    // Helpers

    /** Missing and conflicting readings of the lease's meters, and participants without signature. */
    private List<Problem> problems(HandoverProtocol protocol, boolean signatures) {
        List<Problem> problems = new ArrayList<>();
        Map<Long, BigDecimal> values = new LinkedHashMap<>();
        for (MeterEntry meter : protocol.meters()) {
            boolean noted = meter.notReadableNote() != null && !meter.notReadableNote().isBlank();
            if (meter.value() == null && !noted) {
                problems.add(new Problem("MeterMissing", meter.meterId(), null));
            } else if (meter.value() != null) {
                values.put(meter.meterId(), meter.value());
            }
        }
        if (protocol.status() == Status.DRAFT) {
            meters.conflicts(protocol.leaseId(), protocol.date(), values)
                    .forEach((meterId, code) -> problems.add(new Problem(code, meterId, null)));
        }
        if (signatures) {
            protocol.participants().stream().filter(p -> p.signature() == null)
                    .forEach(p -> problems.add(new Problem("NotSigned", null, p.name())));
        }
        return problems;
    }

    /** The lease's meters with the protocol's values (meters without entry have none yet). */
    private HandoverProtocol withMeters(HandoverProtocol p) {
        Map<Long, MeterEntry> stored = p.meters().stream()
                .collect(Collectors.toMap(MeterEntry::meterId, m -> m, (a, _) -> a, LinkedHashMap::new));
        List<MeterEntry> merged = new ArrayList<>();
        for (LeaseMeter meter : meters.meters(p.leaseId())) {
            MeterEntry entry = stored.remove(meter.meterId());
            merged.add(new MeterEntry(meter.meterId(), meter.officialId(), meter.type(), meter.measurementUnit(),
                    meter.place(), meter.lastReadingDate(), meter.lastReadingValue(),
                    entry == null ? null : entry.value(), entry == null ? null : entry.notReadableNote(),
                    entry == null ? null : entry.meterReadingId()));
        }
        // Meters removed since: keep what the protocol recorded.
        merged.addAll(stored.values());
        return new HandoverProtocol(p.id(), p.leaseId(), p.leaseReference(), p.propertyId(), p.propertyArchived(),
                p.kind(), p.date(), p.status(), p.remarks(), p.forwardingAddress(), p.signedOnPaper(), p.documentId(),
                p.completedAt(), p.participants(), p.rooms(), merged, p.keys(), p.version());
    }

    private static HandoverProtocol withoutSignatures(HandoverProtocol p) {
        List<Participant> unsigned = p.participants().stream()
                .map(x -> new Participant(x.contactId(), x.name(), x.role(), null, null)).toList();
        return new HandoverProtocol(p.id(), p.leaseId(), p.leaseReference(), p.propertyId(), p.propertyArchived(),
                p.kind(), p.date(), p.status(), p.remarks(), p.forwardingAddress(), true, p.documentId(),
                p.completedAt(), unsigned, p.rooms(), p.meters(), p.keys(), p.version());
    }

    private HandoverProtocol requireDraft(long id) {
        HandoverProtocol protocol = protocols.find(id).orElseThrow(HandoverService::notFound);
        requireChangeable(protocol.propertyArchived());
        if (protocol.status() != Status.DRAFT) {
            throw new ConflictException(ProblemCodes.HANDOVER_NOT_DRAFT,
                    "Completed protocols cannot be changed.");
        }
        return protocol;
    }

    private LeaseFacts lease(long leaseId) {
        return protocols.lease(leaseId).orElseThrow(HandoverService::notFound);
    }

    private static void requireChangeable(boolean archived) {
        if (archived) {
            throw new ConflictException(ProblemCodes.PROPERTY_ARCHIVED, "Archived properties are read-only.");
        }
    }

    static boolean isPng(byte[] content) {
        if (content.length < PNG_MAGIC.length) {
            return false;
        }
        for (int i = 0; i < PNG_MAGIC.length; i++) {
            if (content[i] != PNG_MAGIC[i]) {
                return false;
            }
        }
        return true;
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND);
    }
}
