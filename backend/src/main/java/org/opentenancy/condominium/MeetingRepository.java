package org.opentenancy.condominium;

import static org.opentenancy.jooq.Tables.ADVISORY_BOARD_MEMBER;
import static org.opentenancy.jooq.Tables.AGENDA_ITEM;
import static org.opentenancy.jooq.Tables.ATTENDANCE;
import static org.opentenancy.jooq.Tables.CONTACT;
import static org.opentenancy.jooq.Tables.MEETING;
import static org.opentenancy.jooq.Tables.OWNERSHIP;
import static org.opentenancy.jooq.Tables.RESOLUTION;
import static org.opentenancy.jooq.Tables.RESOLUTION_ANNOTATION;
import static org.opentenancy.jooq.Tables.VOTE;
import static org.opentenancy.jooq.Tables.WRITTEN_CONSENT;
import static org.opentenancy.jooq.Tables.WRITTEN_RESOLUTION;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

import org.opentenancy.condominium.VoteCounter.Choice;
import org.opentenancy.condominium.VoteCounter.Majority;
import org.opentenancy.condominium.VoteCounter.Totals;
import org.opentenancy.jooq.tables.records.AgendaItemRecord;
import org.opentenancy.jooq.tables.records.MeetingRecord;
import org.opentenancy.jooq.tables.records.ResolutionRecord;
import org.opentenancy.jooq.tables.records.WrittenResolutionRecord;
import org.opentenancy.shared.api.FieldValidationException;
import org.jooq.Condition;
import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.JSONB;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.ObjectMapper;

/** Owners' meetings, the resolution register, written resolutions and the advisory board (requirement 031). */
@Repository
class MeetingRepository {

    /** Advisory lock key for the numbering of the register (together with the community). */
    private static final int REGISTER_LOCK = 31_031;

    private final DSLContext dsl;
    private final ObjectMapper json;

    MeetingRepository(DSLContext dsl, ObjectMapper json) {
        this.dsl = dsl;
        this.json = json;
    }

    enum MeetingKind {
        ORDINARY,
        EXTRAORDINARY
    }

    enum MeetingStatus {
        PLANNED,
        INVITED,
        HELD,
        CANCELLED
    }

    enum ItemKind {
        RESOLUTION,
        INFORMATION
    }

    enum AttendanceMode {
        PRESENT,
        ONLINE,
        PROXY,
        ABSENT
    }

    enum ResolutionKind {
        MEETING,
        WRITTEN,
        COURT
    }

    enum ResolutionResult {
        ACCEPTED,
        REJECTED
    }

    enum AnnotationKind {
        CHALLENGED,
        ANNULLED,
        REVOKED,
        NOTE
    }

    record Meeting(long id, long communityId, MeetingKind kind, OffsetDateTime startsAt, String place, boolean online,
            MeetingStatus status, OffsetDateTime invitationSentAt, Long invitationDocumentId, String chairName,
            String minutesWriter, OffsetDateTime heldAt, Long minutesDocumentId, Long signedMinutesDocumentId,
            int version) {
    }

    record MeetingData(MeetingKind kind, OffsetDateTime startsAt, String place, boolean online) {
    }

    /** A special levy resolved on an agenda item, charged when the resolution is applied. */
    record LevyDraft(String purpose, BigDecimal amount, BudgetCalculator.Key key, LocalDate dueDate, Long reserveId) {
    }

    /** A key change resolved on an agenda item (§ 16 (2) WEG). */
    record KeyChange(long costTypeId, String allocationKey, LocalDate validFrom) {
    }

    record ItemData(String title, String explanation, String proposal, ItemKind kind, Majority majority,
            Long budgetId, Long statementId, LevyDraft levy, KeyChange keyChange) {
    }

    record Item(long id, long meetingId, int position, ItemData data, Totals totals) {
    }

    record Attendance(long unitId, AttendanceMode mode, String proxyHolder, Long proxyDocumentId) {

        @Override
        public String toString() {
            return "Attendance[unitId=" + unitId + ", mode=" + mode + ", redacted]";
        }
    }

    record Resolution(long id, long communityId, int number, LocalDate resolvedOn, ResolutionKind kind,
            Long meetingId, Long agendaItemId, Long writtenResolutionId, String title, String wording,
            ResolutionResult result, String voteSummary, OffsetDateTime appliedAt, List<Annotation> annotations) {
    }

    record ResolutionData(LocalDate resolvedOn, ResolutionKind kind, Long meetingId, Long agendaItemId,
            Long writtenResolutionId, String title, String wording, ResolutionResult result, String voteSummary) {
    }

    record Annotation(long id, LocalDate date, AnnotationKind kind, String text) {
    }

    record WrittenResolution(long id, long communityId, String title, String proposal, boolean majorityAllowed,
            boolean open, OffsetDateTime sentAt, OffsetDateTime closedAt, int version) {
    }

    record Consent(long contactId, String name, boolean consent, LocalDate receivedOn) {

        @Override
        public String toString() {
            return "Consent[contactId=" + contactId + ", redacted]";
        }
    }

    record BoardMember(long id, long contactId, String name, boolean chair, LocalDate validFrom, LocalDate validTo,
            Long resolutionId, int version) {

        @Override
        public String toString() {
            return "BoardMember[id=" + id + ", redacted]";
        }
    }

    // Meetings

    List<Meeting> meetings(long communityId) {
        return dsl.selectFrom(MEETING).where(MEETING.COMMUNITY_ID.eq(communityId)).orderBy(MEETING.STARTS_AT.desc())
                .fetch(MeetingRepository::toMeeting);
    }

    Optional<Meeting> meeting(long id) {
        return dsl.selectFrom(MEETING).where(MEETING.ID.eq(id)).fetchOptional(MeetingRepository::toMeeting);
    }

    long insertMeeting(long communityId, MeetingData d) {
        return dsl.insertInto(MEETING).set(MEETING.COMMUNITY_ID, communityId).set(MEETING.KIND, d.kind().name())
                .set(MEETING.STARTS_AT, d.startsAt()).set(MEETING.PLACE, d.place()).set(MEETING.ONLINE, d.online())
                .returning(MEETING.ID).fetchSingle(MEETING.ID);
    }

    boolean updateMeeting(long id, int version, MeetingData d) {
        return dsl.update(MEETING).set(MEETING.KIND, d.kind().name()).set(MEETING.STARTS_AT, d.startsAt())
                .set(MEETING.PLACE, d.place()).set(MEETING.ONLINE, d.online())
                .where(MEETING.ID.eq(id), MEETING.VERSION.eq(version)).execute() == 1;
    }

    boolean setStatus(long id, int version, MeetingStatus from, MeetingStatus to) {
        return dsl.update(MEETING).set(MEETING.STATUS, to.name())
                .where(MEETING.ID.eq(id), MEETING.VERSION.eq(version), MEETING.STATUS.eq(from.name()))
                .execute() == 1;
    }

    void invited(long id, OffsetDateTime at, long documentId) {
        dsl.update(MEETING).set(MEETING.STATUS, MeetingStatus.INVITED.name()).set(MEETING.INVITATION_SENT_AT, at)
                .set(MEETING.INVITATION_DOCUMENT_ID, documentId).where(MEETING.ID.eq(id)).execute();
    }

    boolean held(long id, int version, String chair, String writer, OffsetDateTime at) {
        return dsl.update(MEETING).set(MEETING.STATUS, MeetingStatus.HELD.name()).set(MEETING.CHAIR_NAME, chair)
                .set(MEETING.MINUTES_WRITER, writer).set(MEETING.HELD_AT, at)
                .where(MEETING.ID.eq(id), MEETING.VERSION.eq(version), MEETING.STATUS.in(
                        MeetingStatus.PLANNED.name(), MeetingStatus.INVITED.name()))
                .execute() == 1;
    }

    void minutes(long id, long documentId) {
        dsl.update(MEETING).set(MEETING.MINUTES_DOCUMENT_ID, documentId).where(MEETING.ID.eq(id)).execute();
    }

    void signedMinutes(long id, long documentId) {
        dsl.update(MEETING).set(MEETING.SIGNED_MINUTES_DOCUMENT_ID, documentId).where(MEETING.ID.eq(id)).execute();
    }

    // Agenda

    List<Item> items(long meetingId) {
        return dsl.selectFrom(AGENDA_ITEM).where(AGENDA_ITEM.MEETING_ID.eq(meetingId))
                .orderBy(AGENDA_ITEM.POSITION, AGENDA_ITEM.ID).fetch(this::toItem);
    }

    Optional<Item> item(long id) {
        return dsl.selectFrom(AGENDA_ITEM).where(AGENDA_ITEM.ID.eq(id)).fetchOptional(this::toItem);
    }

    /** Replaces the agenda; keeps the IDs of items given by ID (their votes stay). */
    void replaceItems(long meetingId, List<Long> ids, List<ItemData> items) {
        List<Long> kept = ids.stream().filter(Objects::nonNull).toList();
        dsl.deleteFrom(AGENDA_ITEM).where(AGENDA_ITEM.MEETING_ID.eq(meetingId), AGENDA_ITEM.ID.notIn(kept)).execute();
        for (int i = 0; i < items.size(); i++) {
            ItemData d = items.get(i);
            Long id = ids.get(i);
            var step = id == null ? dsl.insertInto(AGENDA_ITEM).set(AGENDA_ITEM.MEETING_ID, meetingId)
                    .set(itemFields(i + 1, d)).execute()
                    : dsl.update(AGENDA_ITEM).set(itemFields(i + 1, d))
                            .where(AGENDA_ITEM.ID.eq(id), AGENDA_ITEM.MEETING_ID.eq(meetingId)).execute();
            if (step == 0) {
                throw new FieldValidationException("items", "Invalid");
            }
        }
    }

    private Map<Field<?>, Object> itemFields(int position, ItemData d) {
        Map<Field<?>, Object> fields = new LinkedHashMap<>();
        fields.put(AGENDA_ITEM.POSITION, position);
        fields.put(AGENDA_ITEM.TITLE, d.title());
        fields.put(AGENDA_ITEM.EXPLANATION, d.explanation());
        fields.put(AGENDA_ITEM.PROPOSAL, d.proposal());
        fields.put(AGENDA_ITEM.KIND, d.kind().name());
        fields.put(AGENDA_ITEM.MAJORITY, d.majority().name());
        fields.put(AGENDA_ITEM.BUDGET_ID, d.budgetId());
        fields.put(AGENDA_ITEM.COMMUNITY_STATEMENT_ID, d.statementId());
        fields.put(AGENDA_ITEM.SPECIAL_LEVY, d.levy() == null ? null : JSONB.jsonb(json.writeValueAsString(d.levy())));
        fields.put(AGENDA_ITEM.KEY_CHANGE, d.keyChange() == null ? null
                : JSONB.jsonb(json.writeValueAsString(d.keyChange())));
        return fields;
    }

    boolean itemsHaveVotes(long meetingId) {
        return dsl.fetchExists(DSL.selectOne().from(VOTE).join(AGENDA_ITEM).on(AGENDA_ITEM.ID.eq(VOTE.AGENDA_ITEM_ID))
                .where(AGENDA_ITEM.MEETING_ID.eq(meetingId)));
    }

    // Attendance and votes

    List<Attendance> attendance(long meetingId) {
        return dsl.selectFrom(ATTENDANCE).where(ATTENDANCE.MEETING_ID.eq(meetingId)).orderBy(ATTENDANCE.UNIT_ID)
                .fetch(r -> new Attendance(r.getUnitId(), AttendanceMode.valueOf(r.getMode()), r.getProxyHolder(),
                        r.getProxyDocumentId()));
    }

    void replaceAttendance(long meetingId, List<Attendance> attendance) {
        dsl.deleteFrom(ATTENDANCE).where(ATTENDANCE.MEETING_ID.eq(meetingId)).execute();
        for (Attendance a : attendance) {
            dsl.insertInto(ATTENDANCE).set(ATTENDANCE.MEETING_ID, meetingId).set(ATTENDANCE.UNIT_ID, a.unitId())
                    .set(ATTENDANCE.MODE, a.mode().name()).set(ATTENDANCE.PROXY_HOLDER, a.proxyHolder())
                    .set(ATTENDANCE.PROXY_DOCUMENT_ID, a.proxyDocumentId()).execute();
        }
    }

    List<VoteCounter.OwnerVote> votes(long itemId) {
        return dsl.selectFrom(VOTE).where(VOTE.AGENDA_ITEM_ID.eq(itemId)).orderBy(VOTE.UNIT_ID, VOTE.CONTACT_ID)
                .fetch(r -> new VoteCounter.OwnerVote(r.getUnitId(), r.getContactId(), Choice.valueOf(r.getChoice())));
    }

    /** Stores votes per owner (clearing totals) or totals (clearing votes per owner). */
    void saveVotes(long itemId, List<VoteCounter.OwnerVote> votes, Totals totals) {
        dsl.deleteFrom(VOTE).where(VOTE.AGENDA_ITEM_ID.eq(itemId)).execute();
        for (VoteCounter.OwnerVote v : votes) {
            dsl.insertInto(VOTE).set(VOTE.AGENDA_ITEM_ID, itemId).set(VOTE.UNIT_ID, v.unitId())
                    .set(VOTE.CONTACT_ID, v.contactId()).set(VOTE.CHOICE, v.choice().name()).execute();
        }
        dsl.update(AGENDA_ITEM).set(AGENDA_ITEM.TOTALS_YES, totals == null ? null : totals.yes())
                .set(AGENDA_ITEM.TOTALS_NO, totals == null ? null : totals.no())
                .set(AGENDA_ITEM.TOTALS_ABSTAIN, totals == null ? null : totals.abstain())
                .set(AGENDA_ITEM.TOTALS_YES_SHARES, totals == null ? null : totals.yesShares())
                .where(AGENDA_ITEM.ID.eq(itemId)).execute();
    }

    // Register

    /** A new entry with the next number of the community; serialized per community (no gaps, decision 112). */
    long insertResolution(long communityId, ResolutionData d) {
        dsl.select(DSL.field("pg_advisory_xact_lock({0}, {1})", Object.class, DSL.inline(REGISTER_LOCK),
                DSL.val((int) communityId))).fetch();
        int next = dsl.select(DSL.coalesce(DSL.max(RESOLUTION.NUMBER), 0)).from(RESOLUTION)
                .where(RESOLUTION.COMMUNITY_ID.eq(communityId)).fetchSingle().value1() + 1;
        return dsl.insertInto(RESOLUTION).set(RESOLUTION.COMMUNITY_ID, communityId).set(RESOLUTION.NUMBER, next)
                .set(RESOLUTION.RESOLVED_ON, d.resolvedOn()).set(RESOLUTION.KIND, d.kind().name())
                .set(RESOLUTION.MEETING_ID, d.meetingId()).set(RESOLUTION.AGENDA_ITEM_ID, d.agendaItemId())
                .set(RESOLUTION.WRITTEN_RESOLUTION_ID, d.writtenResolutionId()).set(RESOLUTION.TITLE, d.title())
                .set(RESOLUTION.WORDING, d.wording()).set(RESOLUTION.RESULT, d.result().name())
                .set(RESOLUTION.VOTE_SUMMARY, d.voteSummary())
                .returning(RESOLUTION.ID).fetchSingle(RESOLUTION.ID);
    }

    List<Resolution> resolutions(long communityId, String search) {
        Condition condition = RESOLUTION.COMMUNITY_ID.eq(communityId);
        if (search != null && !search.isBlank()) {
            String like = "%" + search.trim().toLowerCase(Locale.ROOT) + "%";
            condition = condition.and(DSL.lower(RESOLUTION.TITLE).like(like).or(DSL.lower(RESOLUTION.WORDING).like(like)));
        }
        List<Resolution> result = new ArrayList<>();
        dsl.selectFrom(RESOLUTION).where(condition).orderBy(RESOLUTION.NUMBER.desc())
                .forEach(r -> result.add(toResolution(r)));
        return result;
    }

    Optional<Resolution> resolution(long id) {
        return dsl.selectFrom(RESOLUTION).where(RESOLUTION.ID.eq(id)).fetchOptional(this::toResolution);
    }

    Optional<Resolution> resolutionOfItem(long itemId) {
        return dsl.selectFrom(RESOLUTION).where(RESOLUTION.AGENDA_ITEM_ID.eq(itemId)).fetchOptional(this::toResolution);
    }

    /** Marks the resolution applied; false if it was applied already (applied exactly once). */
    boolean markApplied(long id, OffsetDateTime at) {
        return dsl.update(RESOLUTION).set(RESOLUTION.APPLIED_AT, at)
                .where(RESOLUTION.ID.eq(id), RESOLUTION.APPLIED_AT.isNull()).execute() == 1;
    }

    void insertAnnotation(long resolutionId, LocalDate date, AnnotationKind kind, String text) {
        dsl.insertInto(RESOLUTION_ANNOTATION).set(RESOLUTION_ANNOTATION.RESOLUTION_ID, resolutionId)
                .set(RESOLUTION_ANNOTATION.ANNOTATED_ON, date).set(RESOLUTION_ANNOTATION.KIND, kind.name())
                .set(RESOLUTION_ANNOTATION.TEXT, text).execute();
    }

    // Written resolutions

    List<WrittenResolution> writtenResolutions(long communityId) {
        return dsl.selectFrom(WRITTEN_RESOLUTION).where(WRITTEN_RESOLUTION.COMMUNITY_ID.eq(communityId))
                .orderBy(WRITTEN_RESOLUTION.ID.desc()).fetch(MeetingRepository::toWritten);
    }

    Optional<WrittenResolution> writtenResolution(long id) {
        return dsl.selectFrom(WRITTEN_RESOLUTION).where(WRITTEN_RESOLUTION.ID.eq(id))
                .fetchOptional(MeetingRepository::toWritten);
    }

    long insertWritten(long communityId, String title, String proposal, boolean majorityAllowed) {
        return dsl.insertInto(WRITTEN_RESOLUTION).set(WRITTEN_RESOLUTION.COMMUNITY_ID, communityId)
                .set(WRITTEN_RESOLUTION.TITLE, title).set(WRITTEN_RESOLUTION.PROPOSAL, proposal)
                .set(WRITTEN_RESOLUTION.MAJORITY_ALLOWED, majorityAllowed)
                .returning(WRITTEN_RESOLUTION.ID).fetchSingle(WRITTEN_RESOLUTION.ID);
    }

    void writtenSent(long id, OffsetDateTime at) {
        dsl.update(WRITTEN_RESOLUTION).set(WRITTEN_RESOLUTION.SENT_AT, at).where(WRITTEN_RESOLUTION.ID.eq(id))
                .execute();
    }

    boolean closeWritten(long id, int version, OffsetDateTime at) {
        return dsl.update(WRITTEN_RESOLUTION).set(WRITTEN_RESOLUTION.STATUS, "CLOSED")
                .set(WRITTEN_RESOLUTION.CLOSED_AT, at)
                .where(WRITTEN_RESOLUTION.ID.eq(id), WRITTEN_RESOLUTION.VERSION.eq(version),
                        WRITTEN_RESOLUTION.STATUS.eq("OPEN"))
                .execute() == 1;
    }

    List<Consent> consents(long writtenId) {
        return dsl.select(WRITTEN_CONSENT.CONTACT_ID, CONTACT.DISPLAY_NAME, WRITTEN_CONSENT.CONSENT,
                        WRITTEN_CONSENT.RECEIVED_ON)
                .from(WRITTEN_CONSENT).join(CONTACT).on(CONTACT.ID.eq(WRITTEN_CONSENT.CONTACT_ID))
                .where(WRITTEN_CONSENT.WRITTEN_RESOLUTION_ID.eq(writtenId)).orderBy(CONTACT.DISPLAY_NAME)
                .fetch(r -> new Consent(r.value1(), r.value2(), r.value3(), r.value4()));
    }

    void saveConsent(long writtenId, long contactId, boolean consent, LocalDate receivedOn) {
        dsl.insertInto(WRITTEN_CONSENT).set(WRITTEN_CONSENT.WRITTEN_RESOLUTION_ID, writtenId)
                .set(WRITTEN_CONSENT.CONTACT_ID, contactId).set(WRITTEN_CONSENT.CONSENT, consent)
                .set(WRITTEN_CONSENT.RECEIVED_ON, receivedOn)
                .onConflict(WRITTEN_CONSENT.WRITTEN_RESOLUTION_ID, WRITTEN_CONSENT.CONTACT_ID).doUpdate()
                .set(WRITTEN_CONSENT.CONSENT, consent).set(WRITTEN_CONSENT.RECEIVED_ON, receivedOn).execute();
    }

    // Advisory board

    List<BoardMember> board(long communityId) {
        return dsl.select(ADVISORY_BOARD_MEMBER.fields()).select(CONTACT.DISPLAY_NAME).from(ADVISORY_BOARD_MEMBER)
                .join(CONTACT).on(CONTACT.ID.eq(ADVISORY_BOARD_MEMBER.CONTACT_ID))
                .where(ADVISORY_BOARD_MEMBER.COMMUNITY_ID.eq(communityId))
                .orderBy(ADVISORY_BOARD_MEMBER.CHAIR.desc(), CONTACT.DISPLAY_NAME)
                .fetch(r -> new BoardMember(r.get(ADVISORY_BOARD_MEMBER.ID), r.get(ADVISORY_BOARD_MEMBER.CONTACT_ID),
                        r.get(CONTACT.DISPLAY_NAME), r.get(ADVISORY_BOARD_MEMBER.CHAIR),
                        r.get(ADVISORY_BOARD_MEMBER.VALID_FROM), r.get(ADVISORY_BOARD_MEMBER.VALID_TO),
                        r.get(ADVISORY_BOARD_MEMBER.RESOLUTION_ID), r.get(ADVISORY_BOARD_MEMBER.VERSION)));
    }

    long insertMember(long communityId, long contactId, boolean chair, LocalDate from, LocalDate to,
            Long resolutionId) {
        return dsl.insertInto(ADVISORY_BOARD_MEMBER).set(ADVISORY_BOARD_MEMBER.COMMUNITY_ID, communityId)
                .set(ADVISORY_BOARD_MEMBER.CONTACT_ID, contactId).set(ADVISORY_BOARD_MEMBER.CHAIR, chair)
                .set(ADVISORY_BOARD_MEMBER.VALID_FROM, from).set(ADVISORY_BOARD_MEMBER.VALID_TO, to)
                .set(ADVISORY_BOARD_MEMBER.RESOLUTION_ID, resolutionId)
                .returning(ADVISORY_BOARD_MEMBER.ID).fetchSingle(ADVISORY_BOARD_MEMBER.ID);
    }

    boolean endMember(long id, long communityId, int version, LocalDate to) {
        return dsl.update(ADVISORY_BOARD_MEMBER).set(ADVISORY_BOARD_MEMBER.VALID_TO, to)
                .where(ADVISORY_BOARD_MEMBER.ID.eq(id), ADVISORY_BOARD_MEMBER.COMMUNITY_ID.eq(communityId),
                        ADVISORY_BOARD_MEMBER.VERSION.eq(version))
                .execute() == 1;
    }

    boolean resolutionOf(long resolutionId, long communityId) {
        return dsl.fetchExists(RESOLUTION, RESOLUTION.ID.eq(resolutionId), RESOLUTION.COMMUNITY_ID.eq(communityId));
    }

    /** Owner e-mail addresses exist (invitation by email, otherwise by post). */
    boolean hasEmail(long contactId) {
        return dsl.fetchExists(CONTACT, CONTACT.ID.eq(contactId), CONTACT.EMAIL.isNotNull(), CONTACT.EMAIL.ne(""));
    }

    /** An owner of a unit on a day. Personal data: the name is never logged. */
    /** {@code recipient}: marked as recipient of letters for the unit (requirement 215). */
    record Owner(long unitId, long contactId, String name, boolean recipient) {

        @Override
        public String toString() {
            return "Owner[unitId=" + unitId + ", contactId=" + contactId + "]";
        }
    }

    /** The owners of the units on the day. */
    List<Owner> owners(List<Long> unitIds, LocalDate day) {
        return dsl.selectDistinct(OWNERSHIP.UNIT_ID, OWNERSHIP.OWNER_CONTACT_ID, CONTACT.DISPLAY_NAME,
                        OWNERSHIP.LETTER_RECIPIENT).from(OWNERSHIP)
                .join(CONTACT).on(CONTACT.ID.eq(OWNERSHIP.OWNER_CONTACT_ID))
                .where(OWNERSHIP.UNIT_ID.in(unitIds),
                        OWNERSHIP.VALID_FROM.isNull().or(OWNERSHIP.VALID_FROM.le(day)),
                        OWNERSHIP.VALID_TO.isNull().or(OWNERSHIP.VALID_TO.ge(day)))
                .orderBy(OWNERSHIP.UNIT_ID, CONTACT.DISPLAY_NAME)
                .fetch(r -> new Owner(r.value1(), r.value2(), r.value3(), r.value4()));
    }

    String contactName(long contactId) {
        return dsl.select(CONTACT.DISPLAY_NAME).from(CONTACT).where(CONTACT.ID.eq(contactId))
                .fetchOptional(CONTACT.DISPLAY_NAME).orElse("");
    }

    private static Meeting toMeeting(MeetingRecord r) {
        return new Meeting(r.getId(), r.getCommunityId(), MeetingKind.valueOf(r.getKind()), r.getStartsAt(),
                r.getPlace(), r.getOnline(), MeetingStatus.valueOf(r.getStatus()), r.getInvitationSentAt(),
                r.getInvitationDocumentId(), r.getChairName(), r.getMinutesWriter(), r.getHeldAt(),
                r.getMinutesDocumentId(), r.getSignedMinutesDocumentId(), r.getVersion());
    }

    private Item toItem(AgendaItemRecord r) {
        LevyDraft levy = r.getSpecialLevy() == null ? null
                : json.readValue(r.getSpecialLevy().data(), LevyDraft.class);
        KeyChange key = r.getKeyChange() == null ? null : json.readValue(r.getKeyChange().data(), KeyChange.class);
        Totals totals = r.getTotalsYes() == null ? null
                : new Totals(r.getTotalsYes(), r.getTotalsNo(), r.getTotalsAbstain(), r.getTotalsYesShares());
        return new Item(r.getId(), r.getMeetingId(), r.getPosition(), new ItemData(r.getTitle(), r.getExplanation(),
                r.getProposal(), ItemKind.valueOf(r.getKind()), Majority.valueOf(r.getMajority()), r.getBudgetId(),
                r.getCommunityStatementId(), levy, key), totals);
    }

    private Resolution toResolution(ResolutionRecord r) {
        List<Annotation> annotations = dsl.selectFrom(RESOLUTION_ANNOTATION)
                .where(RESOLUTION_ANNOTATION.RESOLUTION_ID.eq(r.getId()))
                .orderBy(RESOLUTION_ANNOTATION.ANNOTATED_ON, RESOLUTION_ANNOTATION.ID)
                .fetch(a -> new Annotation(a.getId(), a.getAnnotatedOn(), AnnotationKind.valueOf(a.getKind()),
                        a.getText()));
        return new Resolution(r.getId(), r.getCommunityId(), r.getNumber(), r.getResolvedOn(),
                ResolutionKind.valueOf(r.getKind()), r.getMeetingId(), r.getAgendaItemId(),
                r.getWrittenResolutionId(), r.getTitle(), r.getWording(), ResolutionResult.valueOf(r.getResult()),
                r.getVoteSummary(), r.getAppliedAt(), annotations);
    }

    private static WrittenResolution toWritten(WrittenResolutionRecord r) {
        return new WrittenResolution(r.getId(), r.getCommunityId(), r.getTitle(), r.getProposal(),
                r.getMajorityAllowed(), "OPEN".equals(r.getStatus()), r.getSentAt(), r.getClosedAt(), r.getVersion());
    }
}
