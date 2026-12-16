package org.opentenancy.condominium;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.opentenancy.accounting.CommunityAccounting;
import org.opentenancy.communication.CorrespondenceLanguages;
import org.opentenancy.communication.EmailDispatch;
import org.opentenancy.communication.EmailSource;
import org.opentenancy.condominium.CommunityStatementRepository.Statement;
import org.opentenancy.condominium.CondominiumRepository.Budget;
import org.opentenancy.condominium.CondominiumRepository.Community;
import org.opentenancy.condominium.CondominiumRepository.SpecialLevy;
import org.opentenancy.condominium.CondominiumRepository.UnitRow;
import org.opentenancy.condominium.MeetingRepository.Attendance;
import org.opentenancy.condominium.MeetingRepository.AttendanceMode;
import org.opentenancy.condominium.MeetingRepository.Item;
import org.opentenancy.condominium.MeetingRepository.ItemData;
import org.opentenancy.condominium.MeetingRepository.ItemKind;
import org.opentenancy.condominium.MeetingRepository.Meeting;
import org.opentenancy.condominium.MeetingRepository.MeetingData;
import org.opentenancy.condominium.MeetingRepository.MeetingStatus;
import org.opentenancy.condominium.MeetingRepository.Owner;
import org.opentenancy.condominium.MeetingRepository.Resolution;
import org.opentenancy.condominium.MeetingRepository.ResolutionData;
import org.opentenancy.condominium.MeetingRepository.ResolutionKind;
import org.opentenancy.condominium.MeetingRepository.ResolutionResult;
import org.opentenancy.condominium.VoteCounter.OwnerVote;
import org.opentenancy.condominium.VoteCounter.Principle;
import org.opentenancy.condominium.VoteCounter.Totals;
import org.opentenancy.documents.DocumentArchive;
import org.opentenancy.documents.DocumentCategory;
import org.opentenancy.documents.PortalAudience;
import org.opentenancy.jurisdiction.Jurisdictions;
import org.opentenancy.jurisdiction.LegalArea;
import org.opentenancy.shared.api.ConcurrentModificationException;
import org.opentenancy.shared.api.ConflictException;
import org.opentenancy.shared.api.FieldValidationException;
import org.opentenancy.shared.api.ProblemCodes;
import org.opentenancy.shared.language.DocumentLanguage;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.InputStreamSource;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * WEG owners' meetings (requirement 031, decisions 111-112): agenda, invitation by email or post with a warning below
 * three weeks, attendance and votes counted by the community's voting principle, closing with the minutes and the
 * entries of the resolution register, and applying accepted resolutions to budgets, statements, levies and keys.
 */
@Service
@Transactional
class MeetingService {

    /** Invitation period of § 24 (4) WEG. */
    static final int INVITATION_DAYS = 21;

    private final MeetingRepository meetings;
    private final CondominiumRepository communities;
    private final CondominiumService condominium;
    private final CommunityStatementService statements;
    private final CommunityAccounting accounting;
    private final MeetingLetters letters;
    private final DocumentArchive documents;
    private final EmailDispatch emails;
    private final CorrespondenceLanguages languages;
    private final Jurisdictions jurisdictions;
    private final Clock clock;

    MeetingService(MeetingRepository meetings, CondominiumRepository communities, CondominiumService condominium,
            CommunityStatementService statements, CommunityAccounting accounting, MeetingLetters letters,
            DocumentArchive documents, EmailDispatch emails, CorrespondenceLanguages languages,
            Jurisdictions jurisdictions, Clock clock) {
        this.jurisdictions = jurisdictions;
        this.meetings = meetings;
        this.communities = communities;
        this.condominium = condominium;
        this.statements = statements;
        this.accounting = accounting;
        this.letters = letters;
        this.documents = documents;
        this.languages = languages;
        this.clock = clock;
        this.emails = emails;
    }

    /** A unit with its share, owners and attendance at the meeting. */
    record UnitView(UnitRow unit, List<Owner> owners, Attendance attendance) {
    }

    /** An agenda item with its votes and the counted result (null for information items without votes). */
    record ItemView(Item item, List<OwnerVote> votes, VoteCounter.Result result, Resolution resolution) {
    }

    record Details(Meeting meeting, Community community, List<UnitView> units, List<ItemView> items,
            BigDecimal representedWeight, BigDecimal totalWeight, BigDecimal representedShares,
            BigDecimal totalShares, boolean lateInvitation) {
    }

    /** Owners invited by email; the others need the invitation by post. */
    record Invited(Details details, List<String> byPost) {

        @Override
        public String toString() {
            return "Invited[meetingId=" + details.meeting().id() + ", byPost=" + byPost.size() + "]";
        }
    }

    // Meetings

    @Transactional(readOnly = true)
    List<Meeting> list(long communityId) {
        community(communityId);
        return meetings.meetings(communityId);
    }

    @Transactional(readOnly = true)
    Details get(long id) {
        Meeting meeting = meetings.meeting(id).orElseThrow(MeetingService::notFound);
        Community community = community(meeting.communityId());
        LocalDate day = day(meeting.startsAt());
        List<UnitRow> units = units(community, day);
        List<Owner> owners = meetings.owners(units.stream().map(UnitRow::id).toList(), day);
        Map<Long, Attendance> attendance = new LinkedHashMap<>();
        meetings.attendance(id).forEach(a -> attendance.put(a.unitId(), a));
        List<UnitView> unitViews = units.stream().map(u -> new UnitView(u,
                owners.stream().filter(o -> o.unitId() == u.id()).toList(), attendance.get(u.id()))).toList();
        Principle principle = Principle.valueOf(community.votingPrinciple().name());
        List<VoteCounter.Unit> all = voteUnits(unitViews, false);
        List<VoteCounter.Unit> represented = voteUnits(unitViews, true);
        List<ItemView> items = new ArrayList<>();
        for (Item item : meetings.items(id)) {
            List<OwnerVote> votes = meetings.votes(item.id());
            VoteCounter.Result result = null;
            if (item.data().kind() == ItemKind.RESOLUTION && (item.totals() != null || !votes.isEmpty())) {
                result = item.totals() != null
                        ? VoteCounter.count(item.data().majority(), item.totals(),
                                VoteCounter.weight(principle, represented), VoteCounter.weight(principle, all),
                                VoteCounter.weight(Principle.SHARE, all))
                        : VoteCounter.count(principle, item.data().majority(), all, votes);
            }
            items.add(new ItemView(item, votes, result, meetings.resolutionOfItem(item.id()).orElse(null)));
        }
        // The invitation period is § 24 (4) WEG: checked for communities in Germany only (decision 205).
        boolean late = jurisdictions.ofProperty(community.propertyId()).covers(LegalArea.CONDOMINIUM)
                && ChronoUnit.DAYS.between(meeting.invitationSentAt() != null
                        ? day(meeting.invitationSentAt()) : LocalDate.now(clock), day) < INVITATION_DAYS;
        return new Details(meeting, community, unitViews, items, VoteCounter.weight(principle, represented),
                VoteCounter.weight(principle, all), VoteCounter.weight(Principle.SHARE, represented),
                VoteCounter.weight(Principle.SHARE, all), late);
    }

    Details create(long communityId, MeetingData data) {
        requireChangeable(communityId);
        return get(meetings.insertMeeting(communityId, data));
    }

    Details update(long id, int version, MeetingData data) {
        requireOpen(id);
        if (!meetings.updateMeeting(id, version, data)) {
            throw new ConcurrentModificationException();
        }
        return get(id);
    }

    /** Replaces the agenda (items given by ID are kept with their votes). */
    Details saveAgenda(long id, int version, List<Long> ids, List<ItemData> items) {
        Meeting meeting = requireOpen(id);
        if (meeting.version() != version) {
            throw new ConcurrentModificationException();
        }
        for (ItemData item : items) {
            validateLinks(meeting.communityId(), item);
        }
        meetings.replaceItems(id, ids, items);
        if (!meetings.setStatus(id, version, meeting.status(), meeting.status())) {
            throw new ConcurrentModificationException();
        }
        return get(id);
    }

    /**
     * Sends the invitation with the agenda (decision 111): stored as document of the property, emailed to every
     * owner with an email address – of a unit with a recipient of letters only to the recipient (decision 610); the
     * others are listed for the letter by post. Below three weeks the details carry the warning, sending is still
     * possible (urgent cases).
     */
    Invited invite(long id) {
        Meeting meeting = requireOpen(id);
        if (meeting.status() != MeetingStatus.PLANNED) {
            throw new ConflictException(ProblemCodes.MEETING_CLOSED, "The meeting was invited already.");
        }
        Details details = get(id);
        if (details.items().isEmpty()) {
            throw new FieldValidationException("items", "NotEmpty");
        }
        byte[] pdf = DocumentLanguage.call(languages.organization(), () -> letters.invitation(details));
        long documentId = documents.storeForProperty(details.community().propertyId(), null,
                letters.invitationFileName(meeting), pdf.length, new ByteArrayResource(pdf), DocumentCategory.LETTER,
                PortalAudience.OWNERS);
        List<Long> attachments = new ArrayList<>(List.of(documentId));
        for (ItemView item : details.items()) {
            if (item.item().data().statementId() != null) {
                byte[] statement = statements.totalPdf(item.item().data().statementId());
                attachments.add(documents.storeForProperty(details.community().propertyId(), null,
                        statements.totalFileName(item.item().data().statementId()), statement.length,
                        new ByteArrayResource(statement), DocumentCategory.STATEMENT, PortalAudience.OWNERS));
            }
        }
        List<String> byPost = new ArrayList<>();
        Set<Long> invited = new LinkedHashSet<>();
        for (UnitView unit : details.units()) {
            // A unit with a recipient of letters is invited through the recipient only (decision 610).
            boolean recipientOnly = unit.owners().stream().anyMatch(Owner::recipient);
            for (Owner owner : unit.owners()) {
                if ((recipientOnly && !owner.recipient()) || !invited.add(owner.contactId())) {
                    continue;
                }
                if (meetings.hasEmail(owner.contactId())) {
                    // The invitation is a document of the community; the email speaks the owner's language.
                    DocumentLanguage.call(languages.forContact(owner.contactId()), () -> emails.toContact(
                            EmailSource.MEETING, id, owner.contactId(), letters.invitationSubject(meeting),
                            letters.invitationText(meeting), attachments));
                } else {
                    byPost.add(owner.name());
                }
            }
        }
        meetings.invited(id, OffsetDateTime.now(clock), documentId);
        return new Invited(get(id), byPost);
    }

    Details cancel(long id, int version) {
        Meeting meeting = requireOpen(id);
        if (!meetings.setStatus(id, version, meeting.status(), MeetingStatus.CANCELLED)) {
            throw new ConcurrentModificationException();
        }
        return get(id);
    }

    Details saveAttendance(long id, List<Attendance> attendance) {
        requireOpen(id);
        Details details = get(id);
        Set<Long> unitIds = new LinkedHashSet<>(details.units().stream().map(u -> u.unit().id()).toList());
        for (Attendance a : attendance) {
            if (!unitIds.contains(a.unitId())) {
                throw new FieldValidationException("attendance", "UnitOfProperty");
            }
            if (a.mode() == AttendanceMode.PROXY && (a.proxyHolder() == null || a.proxyHolder().isBlank())) {
                throw new FieldValidationException("attendance", "ProxyHolder");
            }
        }
        meetings.replaceAttendance(id, attendance);
        return get(id);
    }

    /** Votes per owner of represented units, or totals in the weight of the voting principle. */
    Details saveVotes(long itemId, List<OwnerVote> votes, Totals totals) {
        Item item = meetings.item(itemId).orElseThrow(MeetingService::notFound);
        requireOpen(item.meetingId());
        if (item.data().kind() != ItemKind.RESOLUTION) {
            throw new FieldValidationException("votes", "Invalid");
        }
        Details details = get(item.meetingId());
        for (OwnerVote vote : votes) {
            UnitView unit = details.units().stream().filter(u -> u.unit().id() == vote.unitId()).findFirst()
                    .orElseThrow(() -> new FieldValidationException("votes", "UnitOfProperty"));
            if (!represented(unit.attendance())) {
                throw new FieldValidationException("votes", "NotRepresented");
            }
            if (unit.owners().stream().noneMatch(o -> o.contactId() == vote.contactId())) {
                throw new FieldValidationException("votes", "OwnerOfUnit");
            }
        }
        meetings.saveVotes(itemId, totals == null ? votes : List.of(), totals);
        return get(item.meetingId());
    }

    /**
     * Closes the meeting (decision 112): every resolution item needs valid votes; each enters the register with
     * the next number, accepted or rejected; the minutes are generated and stored.
     */
    Details close(long id, int version, String chair, String writer) {
        Details details = get(id);
        requireOpen(id);
        for (ItemView item : details.items()) {
            if (item.item().data().kind() == ItemKind.RESOLUTION
                    && (item.result() == null || !item.result().errors().isEmpty())) {
                throw new ConflictException(ProblemCodes.MEETING_VOTES_INVALID,
                        "Every resolution item needs valid votes.");
            }
        }
        if (!meetings.held(id, version, chair, writer, OffsetDateTime.now(clock))) {
            throw new ConcurrentModificationException();
        }
        Principle principle = Principle.valueOf(details.community().votingPrinciple().name());
        LocalDate day = day(details.meeting().startsAt());
        for (ItemView item : details.items()) {
            if (item.item().data().kind() != ItemKind.RESOLUTION) {
                continue;
            }
            ItemData data = item.item().data();
            meetings.insertResolution(details.community().id(), new ResolutionData(day, ResolutionKind.MEETING, id,
                    item.item().id(), null, data.title(),
                    data.proposal() == null || data.proposal().isBlank() ? data.title() : data.proposal(),
                    item.result().accepted() ? ResolutionResult.ACCEPTED : ResolutionResult.REJECTED,
                    letters.voteSummary(item.result(), principle, data.majority(), item.item().totals() != null)));
        }
        Details closed = get(id);
        byte[] pdf = DocumentLanguage.call(languages.organization(), () -> letters.minutes(closed));
        long documentId = documents.storeForProperty(details.community().propertyId(), null,
                letters.minutesFileName(closed.meeting()), pdf.length, new ByteArrayResource(pdf),
                DocumentCategory.PROTOCOL, PortalAudience.OWNERS);
        meetings.minutes(id, documentId);
        return get(id);
    }

    Details uploadSignedMinutes(long id, String fileName, long size, InputStreamSource content) {
        Meeting meeting = meetings.meeting(id).orElseThrow(MeetingService::notFound);
        Community community = requireChangeable(meeting.communityId());
        if (meeting.status() != MeetingStatus.HELD) {
            throw new ConflictException(ProblemCodes.MEETING_CLOSED, "Only held meetings have minutes.");
        }
        meetings.signedMinutes(id, documents.storeForProperty(community.propertyId(), null, fileName, size, content,
                DocumentCategory.PROTOCOL, PortalAudience.OWNERS));
        return get(id);
    }

    @Transactional(readOnly = true)
    byte[] invitationPdf(long id) {
        Details details = get(id);
        return DocumentLanguage.call(languages.organization(), () -> letters.invitation(details));
    }

    @Transactional(readOnly = true)
    byte[] minutesPdf(long id) {
        Details details = get(id);
        return DocumentLanguage.call(languages.organization(), () -> letters.minutes(details));
    }

    // Applying resolutions

    /** What applying needs beyond the resolution: the first month of a budget, the due date of settlements. */
    record Application(YearMonth activeFrom, LocalDate dueDate) {
    }

    /**
     * Applies an accepted resolution exactly once: activates the linked budget, finalizes the linked annual
     * statement, charges the special levy or sets the key of the cost type.
     */
    Resolution apply(long resolutionId, Application application) {
        Resolution resolution = meetings.resolution(resolutionId).orElseThrow(MeetingService::notFound);
        requireChangeable(resolution.communityId());
        Item item = resolution.agendaItemId() == null ? null
                : meetings.item(resolution.agendaItemId()).orElse(null);
        if (resolution.result() != ResolutionResult.ACCEPTED || item == null || !hasEffect(item.data())
                || !meetings.markApplied(resolutionId, OffsetDateTime.now(clock))) {
            throw new ConflictException(ProblemCodes.RESOLUTION_NOT_APPLICABLE,
                    "Only accepted resolutions with an effect are applied, once.");
        }
        ItemData data = item.data();
        String reference = letters.reference(resolution);
        if (data.budgetId() != null) {
            Budget budget = communities.budget(data.budgetId()).orElseThrow(MeetingService::notFound);
            YearMonth from = application.activeFrom() != null ? application.activeFrom()
                    : defaultStart(budget.year(), resolution.resolvedOn());
            condominium.activate(budget.id(), budget.version(), from, true, resolution.resolvedOn(), reference);
        } else if (data.statementId() != null) {
            Statement statement = statements.get(data.statementId()).statement();
            statements.finalizeStatement(statement.id(), new CommunityStatementService.Finalization(
                    resolution.resolvedOn(), reference, application.dueDate(), statement.version()));
        } else if (data.levy() != null) {
            MeetingRepository.LevyDraft levy = data.levy();
            condominium.chargeSpecialLevy(resolution.communityId(), new SpecialLevy(0, levy.purpose(), levy.amount(),
                    levy.key(), levy.reserveId(), levy.dueDate(), resolution.resolvedOn(), reference));
        } else {
            Community community = community(resolution.communityId());
            accounting.changeKey(community.propertyId(), data.keyChange().costTypeId(),
                    data.keyChange().allocationKey(), data.keyChange().validFrom());
        }
        return meetings.resolution(resolutionId).orElseThrow();
    }

    /** January of the budget year, or the month after the resolution if it is later in that year. */
    static YearMonth defaultStart(int year, LocalDate resolvedOn) {
        YearMonth next = YearMonth.from(resolvedOn).plusMonths(1);
        YearMonth first = YearMonth.of(year, 1);
        YearMonth last = YearMonth.of(year, 12);
        if (next.isBefore(first)) {
            return first;
        }
        return next.isAfter(last) ? last : next;
    }

    private static boolean hasEffect(ItemData data) {
        return data.budgetId() != null || data.statementId() != null || data.levy() != null
                || data.keyChange() != null;
    }

    private void validateLinks(long communityId, ItemData item) {
        int effects = (item.budgetId() != null ? 1 : 0) + (item.statementId() != null ? 1 : 0)
                + (item.levy() != null ? 1 : 0) + (item.keyChange() != null ? 1 : 0);
        if (effects > 1 || (effects == 1 && item.kind() != ItemKind.RESOLUTION)) {
            throw new FieldValidationException("items", "OneEffect");
        }
        if (item.budgetId() != null && communities.budget(item.budgetId())
                .filter(b -> b.communityId() == communityId).isEmpty()) {
            throw new FieldValidationException("items", "BudgetOfCommunity");
        }
        if (item.statementId() != null && statements.list(communityId).stream()
                .noneMatch(s -> s.id() == item.statementId())) {
            throw new FieldValidationException("items", "StatementOfCommunity");
        }
        if (item.levy() != null && item.levy().reserveId() != null
                && !communities.reserveOf(item.levy().reserveId(), communityId)) {
            throw new FieldValidationException("items", "ReserveOfCommunity");
        }
        if (item.keyChange() != null && !CommunityAccounting.COMMUNITY_KEYS.contains(item.keyChange().allocationKey())) {
            throw new FieldValidationException("items", "KeyOfCommunity");
        }
    }

    // Helpers

    private List<UnitRow> units(Community community, LocalDate day) {
        return communities.units(community.propertyId(), day).stream()
                .filter(u -> u.share() != null && u.share().signum() > 0).toList();
    }

    private static List<VoteCounter.Unit> voteUnits(List<UnitView> units, boolean representedOnly) {
        return units.stream().filter(u -> !representedOnly || represented(u.attendance()))
                .map(u -> new VoteCounter.Unit(u.unit().id(), u.unit().share(),
                        Set.copyOf(u.owners().stream().map(Owner::contactId).toList())))
                .toList();
    }

    private static boolean represented(Attendance attendance) {
        return attendance != null && attendance.mode() != AttendanceMode.ABSENT;
    }

    private LocalDate day(OffsetDateTime at) {
        return at.atZoneSameInstant(clock.getZone()).toLocalDate();
    }

    private Meeting requireOpen(long id) {
        Meeting meeting = meetings.meeting(id).orElseThrow(MeetingService::notFound);
        requireChangeable(meeting.communityId());
        if (meeting.status() == MeetingStatus.HELD || meeting.status() == MeetingStatus.CANCELLED) {
            throw new ConflictException(ProblemCodes.MEETING_CLOSED, "Held or cancelled meetings cannot be changed.");
        }
        return meeting;
    }

    Community community(long communityId) {
        return communities.community(communityId).orElseThrow(MeetingService::notFound);
    }

    Community requireChangeable(long communityId) {
        Community community = community(communityId);
        if (community.propertyArchived()) {
            throw new ConflictException(ProblemCodes.PROPERTY_ARCHIVED, "Archived properties are read-only.");
        }
        return community;
    }

    static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND);
    }
}
