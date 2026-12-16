package org.opentenancy.condominium;

import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.opentenancy.communication.CorrespondenceLanguages;
import org.opentenancy.communication.EmailDispatch;
import org.opentenancy.communication.EmailSource;
import org.opentenancy.condominium.CondominiumRepository.Community;
import org.opentenancy.condominium.CondominiumRepository.UnitRow;
import org.opentenancy.condominium.MeetingRepository.AnnotationKind;
import org.opentenancy.condominium.MeetingRepository.BoardMember;
import org.opentenancy.condominium.MeetingRepository.Consent;
import org.opentenancy.condominium.MeetingRepository.Owner;
import org.opentenancy.condominium.MeetingRepository.Resolution;
import org.opentenancy.condominium.MeetingRepository.ResolutionData;
import org.opentenancy.condominium.MeetingRepository.ResolutionKind;
import org.opentenancy.condominium.MeetingRepository.ResolutionResult;
import org.opentenancy.condominium.MeetingRepository.WrittenResolution;
import org.opentenancy.condominium.VoteCounter.Choice;
import org.opentenancy.condominium.VoteCounter.Majority;
import org.opentenancy.condominium.VoteCounter.OwnerVote;
import org.opentenancy.condominium.VoteCounter.Principle;
import org.opentenancy.shared.api.ConcurrentModificationException;
import org.opentenancy.shared.api.ConflictException;
import org.opentenancy.shared.api.FieldValidationException;
import org.opentenancy.shared.api.ProblemCodes;
import org.opentenancy.shared.language.DocumentLanguage;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The resolution register (requirement 031, decisions 112-114): entries of meetings, written resolutions and court
 * decisions with consecutive numbers per community, annotations instead of deletion, written resolutions with the
 * owners' consents, and the advisory board.
 */
@Service
@Transactional
class ResolutionService {

    private final MeetingRepository meetings;
    private final CondominiumRepository communities;
    private final MeetingService meetingService;
    private final MeetingLetters letters;
    private final EmailDispatch emails;
    private final CorrespondenceLanguages languages;
    private final Clock clock;

    ResolutionService(MeetingRepository meetings, CondominiumRepository communities, MeetingService meetingService,
            MeetingLetters letters, EmailDispatch emails, CorrespondenceLanguages languages, Clock clock) {
        this.meetings = meetings;
        this.communities = communities;
        this.meetingService = meetingService;
        this.letters = letters;
        this.emails = emails;
        this.languages = languages;
        this.clock = clock;
    }

    record CourtDecision(LocalDate decidedOn, String title, String wording, ResolutionResult result) {
    }

    record WrittenDetails(WrittenResolution resolution, List<Owner> owners, List<Consent> consents,
            Resolution entry) {
    }

    // Register

    @Transactional(readOnly = true)
    List<Resolution> register(long communityId, String search) {
        meetingService.community(communityId);
        return meetings.resolutions(communityId, search);
    }

    /** Accepted, from a meeting item with a linked budget, statement, levy or key change, and not yet applied. */
    @Transactional(readOnly = true)
    boolean applicable(Resolution r) {
        if (r.result() != ResolutionResult.ACCEPTED || r.appliedAt() != null || r.agendaItemId() == null) {
            return false;
        }
        return meetings.item(r.agendaItemId()).map(i -> i.data().budgetId() != null || i.data().statementId() != null
                || i.data().levy() != null || i.data().keyChange() != null).orElse(false);
    }

    Resolution addCourtDecision(long communityId, CourtDecision d) {
        meetingService.requireChangeable(communityId);
        long id = meetings.insertResolution(communityId, new ResolutionData(d.decidedOn(), ResolutionKind.COURT,
                null, null, null, d.title(), d.wording(), d.result(), null));
        return meetings.resolution(id).orElseThrow();
    }

    Resolution annotate(long resolutionId, LocalDate date, AnnotationKind kind, String text) {
        Resolution resolution = meetings.resolution(resolutionId).orElseThrow(MeetingService::notFound);
        meetingService.requireChangeable(resolution.communityId());
        meetings.insertAnnotation(resolutionId, date, kind, text);
        return meetings.resolution(resolutionId).orElseThrow();
    }

    @Transactional(readOnly = true)
    byte[] registerPdf(long communityId) {
        Community community = meetingService.community(communityId);
        var resolutions = meetings.resolutions(communityId, null);
        return DocumentLanguage.call(languages.organization(), () -> letters.register(community, resolutions));
    }

    // Written resolutions (§ 23 (3) WEG)

    @Transactional(readOnly = true)
    List<WrittenResolution> writtenResolutions(long communityId) {
        meetingService.community(communityId);
        return meetings.writtenResolutions(communityId);
    }

    @Transactional(readOnly = true)
    WrittenDetails written(long id) {
        WrittenResolution written = meetings.writtenResolution(id).orElseThrow(MeetingService::notFound);
        Community community = meetingService.community(written.communityId());
        Resolution entry = meetings.resolutions(community.id(), null).stream()
                .filter(r -> Long.valueOf(id).equals(r.writtenResolutionId())).findFirst().orElse(null);
        return new WrittenDetails(written, owners(community), meetings.consents(id), entry);
    }

    WrittenDetails createWritten(long communityId, String title, String proposal, boolean majorityAllowed) {
        meetingService.requireChangeable(communityId);
        return written(meetings.insertWritten(communityId, title, proposal, majorityAllowed));
    }

    /** Sends the proposal to all owners by email; returns the owners who need it by post. */
    List<String> sendWritten(long id) {
        WrittenDetails details = requireOpen(id);
        List<String> byPost = new ArrayList<>();
        for (Owner owner : distinct(details.owners())) {
            if (meetings.hasEmail(owner.contactId())) {
                DocumentLanguage.call(languages.forContact(owner.contactId()), () -> emails.toContact(
                        EmailSource.WRITTEN_RESOLUTION, id, owner.contactId(),
                        letters.writtenSubject(details.resolution()), letters.writtenText(details.resolution()),
                        List.of()));
            } else {
                byPost.add(owner.name());
            }
        }
        meetings.writtenSent(id, OffsetDateTime.now(clock));
        return byPost;
    }

    WrittenDetails recordConsent(long id, long contactId, boolean consent, LocalDate receivedOn) {
        WrittenDetails details = requireOpen(id);
        if (details.owners().stream().noneMatch(o -> o.contactId() == contactId)) {
            throw new FieldValidationException("contactId", "OwnerOfCommunity");
        }
        meetings.saveConsent(id, contactId, consent, receivedOn);
        return written(id);
    }

    /**
     * Closes the written resolution and enters it into the register: accepted if all owners consented, or – if a
     * prior resolution allows it – by majority of the consents by the community's voting principle (decision 113).
     */
    WrittenDetails closeWritten(long id, int version) {
        WrittenDetails details = requireOpen(id);
        Community community = meetingService.community(details.resolution().communityId());
        Map<Long, Boolean> consents = new LinkedHashMap<>();
        details.consents().forEach(c -> consents.put(c.contactId(), c.consent()));
        List<UnitRow> units = units(community);
        List<VoteCounter.Unit> voteUnits = units.stream().map(u -> new VoteCounter.Unit(u.id(), u.share(),
                Set.copyOf(details.owners().stream().filter(o -> o.unitId() == u.id()).map(Owner::contactId)
                        .toList()))).toList();
        List<OwnerVote> votes = details.owners().stream().filter(o -> consents.containsKey(o.contactId()))
                .map(o -> new OwnerVote(o.unitId(), o.contactId(), consents.get(o.contactId()) ? Choice.YES
                        : Choice.NO))
                .toList();
        Principle principle = Principle.valueOf(community.votingPrinciple().name());
        VoteCounter.Result result = VoteCounter.count(principle,
                details.resolution().majorityAllowed() ? Majority.SIMPLE : Majority.UNANIMOUS, voteUnits, votes);
        if (!meetings.closeWritten(id, version, OffsetDateTime.now(clock))) {
            throw new ConcurrentModificationException();
        }
        meetings.insertResolution(community.id(), new ResolutionData(LocalDate.now(clock), ResolutionKind.WRITTEN,
                null, null, id, details.resolution().title(), details.resolution().proposal(),
                result.accepted() ? ResolutionResult.ACCEPTED : ResolutionResult.REJECTED,
                letters.voteSummary(result, principle,
                        details.resolution().majorityAllowed() ? Majority.SIMPLE : Majority.UNANIMOUS, false)));
        return written(id);
    }

    /** The owners of the community today, once per contact. */
    @Transactional(readOnly = true)
    List<Owner> communityOwners(long communityId) {
        return distinct(owners(meetingService.community(communityId)));
    }

    // Advisory board (§ 29 WEG)

    @Transactional(readOnly = true)
    List<BoardMember> board(long communityId) {
        meetingService.community(communityId);
        return meetings.board(communityId);
    }

    List<BoardMember> addMember(long communityId, long contactId, boolean chair, LocalDate from, LocalDate to,
            Long resolutionId) {
        Community community = meetingService.requireChangeable(communityId);
        if (owners(community).stream().noneMatch(o -> o.contactId() == contactId)) {
            throw new FieldValidationException("contactId", "OwnerOfCommunity");
        }
        if (resolutionId != null && !meetings.resolutionOf(resolutionId, communityId)) {
            throw new FieldValidationException("resolutionId", "Invalid");
        }
        meetings.insertMember(communityId, contactId, chair, from, to, resolutionId);
        return meetings.board(communityId);
    }

    List<BoardMember> endMember(long communityId, long memberId, int version, LocalDate to) {
        meetingService.requireChangeable(communityId);
        if (!meetings.endMember(memberId, communityId, version, to)) {
            throw new ConcurrentModificationException();
        }
        return meetings.board(communityId);
    }

    private WrittenDetails requireOpen(long id) {
        WrittenDetails details = written(id);
        meetingService.requireChangeable(details.resolution().communityId());
        if (!details.resolution().open()) {
            throw new ConflictException(ProblemCodes.WRITTEN_RESOLUTION_CLOSED, "The written resolution is closed.");
        }
        return details;
    }

    private List<UnitRow> units(Community community) {
        LocalDate today = LocalDate.now(clock);
        return communities.units(community.propertyId(), today).stream()
                .filter(u -> u.share() != null && u.share().signum() > 0).toList();
    }

    /** The owners of the community's units today, one entry per unit and owner. */
    private List<Owner> owners(Community community) {
        return meetings.owners(units(community).stream().map(UnitRow::id).toList(), LocalDate.now(clock));
    }

    private static List<Owner> distinct(List<Owner> owners) {
        Map<Long, Owner> byContact = new LinkedHashMap<>();
        owners.forEach(o -> byContact.putIfAbsent(o.contactId(), o));
        return List.copyOf(byContact.values());
    }
}
