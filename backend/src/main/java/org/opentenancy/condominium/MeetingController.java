package org.opentenancy.condominium;

import java.io.IOException;
import java.math.BigDecimal;
import java.net.URI;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;

import org.opentenancy.condominium.MeetingRepository.Annotation;
import org.opentenancy.condominium.MeetingRepository.AnnotationKind;
import org.opentenancy.condominium.MeetingRepository.Attendance;
import org.opentenancy.condominium.MeetingRepository.AttendanceMode;
import org.opentenancy.condominium.MeetingRepository.BoardMember;
import org.opentenancy.condominium.MeetingRepository.Consent;
import org.opentenancy.condominium.MeetingRepository.ItemData;
import org.opentenancy.condominium.MeetingRepository.ItemKind;
import org.opentenancy.condominium.MeetingRepository.KeyChange;
import org.opentenancy.condominium.MeetingRepository.LevyDraft;
import org.opentenancy.condominium.MeetingRepository.Meeting;
import org.opentenancy.condominium.MeetingRepository.MeetingData;
import org.opentenancy.condominium.MeetingRepository.MeetingKind;
import org.opentenancy.condominium.MeetingRepository.MeetingStatus;
import org.opentenancy.condominium.MeetingRepository.Owner;
import org.opentenancy.condominium.MeetingRepository.Resolution;
import org.opentenancy.condominium.MeetingRepository.ResolutionKind;
import org.opentenancy.condominium.MeetingRepository.ResolutionResult;
import org.opentenancy.condominium.MeetingRepository.WrittenResolution;
import org.opentenancy.condominium.MeetingService.Details;
import org.opentenancy.condominium.MeetingService.ItemView;
import org.opentenancy.condominium.MeetingService.UnitView;
import org.opentenancy.condominium.ResolutionService.WrittenDetails;
import org.opentenancy.condominium.VoteCounter.Choice;
import org.opentenancy.condominium.VoteCounter.Majority;
import org.opentenancy.condominium.VoteCounter.OwnerVote;
import org.opentenancy.condominium.VoteCounter.Totals;
import org.opentenancy.shared.api.ApiPaths;
import org.opentenancy.shared.api.FieldValidationException;
import org.opentenancy.shared.security.Permissions;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * WEG owners' meetings, resolution register, written resolutions and advisory board (requirement 031): every role
 * reads; CONDOMINIUM_WRITE prepares, runs and closes meetings and keeps the register; ACCOUNTING_APPROVE applies
 * accepted resolutions (budget, annual statement, special levy, key change).
 */
@RestController
@RequestMapping(ApiPaths.BASE)
@Tag(name = "Meetings")
class MeetingController {

    private final MeetingService meetings;
    private final ResolutionService resolutions;

    MeetingController(MeetingService meetings, ResolutionService resolutions) {
        this.meetings = meetings;
        this.resolutions = resolutions;
    }

    // Meetings

    record MeetingSummary(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) long communityId,
            @Schema(requiredMode = RequiredMode.REQUIRED) MeetingKind kind,
            @Schema(requiredMode = RequiredMode.REQUIRED) OffsetDateTime startsAt,
            @Schema(requiredMode = RequiredMode.REQUIRED) String place,
            @Schema(requiredMode = RequiredMode.REQUIRED) boolean online,
            @Schema(requiredMode = RequiredMode.REQUIRED) MeetingStatus status,
            OffsetDateTime invitationSentAt,
            Long invitationDocumentId,
            String chairName,
            String minutesWriter,
            OffsetDateTime heldAt,
            Long minutesDocumentId,
            Long signedMinutesDocumentId,
            @Schema(requiredMode = RequiredMode.REQUIRED) int version) {

        static MeetingSummary of(Meeting m) {
            return new MeetingSummary(m.id(), m.communityId(), m.kind(), m.startsAt(), m.place(), m.online(),
                    m.status(), m.invitationSentAt(), m.invitationDocumentId(), m.chairName(), m.minutesWriter(),
                    m.heldAt(), m.minutesDocumentId(), m.signedMinutesDocumentId(), m.version());
        }

        @Override
        public String toString() {
            return "MeetingSummary[id=" + id + ", status=" + status + ", redacted]";
        }
    }

    record MeetingRequest(@NotNull MeetingKind kind, @NotNull OffsetDateTime startsAt,
            @NotBlank @Size(max = 300) String place, Boolean online, Integer version) {

        MeetingData data() {
            return new MeetingData(kind, startsAt, place.trim(), Boolean.TRUE.equals(online));
        }
    }

    record MeetingOwner(
            @Schema(requiredMode = RequiredMode.REQUIRED) long contactId,
            @Schema(requiredMode = RequiredMode.REQUIRED) String name) {

        @Override
        public String toString() {
            return "MeetingOwner[contactId=" + contactId + "]";
        }
    }

    record MeetingUnit(
            @Schema(requiredMode = RequiredMode.REQUIRED) long unitId,
            @Schema(requiredMode = RequiredMode.REQUIRED) String name,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal share,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<MeetingOwner> owners,
            AttendanceMode mode,
            String proxyHolder) {

        static MeetingUnit of(UnitView u) {
            return new MeetingUnit(u.unit().id(), u.unit().name(), u.unit().share(),
                    u.owners().stream().map(o -> new MeetingOwner(o.contactId(), o.name())).toList(),
                    u.attendance() == null ? null : u.attendance().mode(),
                    u.attendance() == null ? null : u.attendance().proxyHolder());
        }

        @Override
        public String toString() {
            return "MeetingUnit[unitId=" + unitId + ", redacted]";
        }
    }

    record SpecialLevyDraft(@NotBlank @Size(max = 300) String purpose,
            @NotNull @DecimalMin("0.01") @Digits(integer = 10, fraction = 2) BigDecimal amount,
            @NotNull BudgetCalculator.Key allocationKey, @NotNull LocalDate dueDate, Long reserveId) {
    }

    record KeyChangeDraft(@NotNull Long costTypeId,
            @Schema(description = "CO_OWNERSHIP_SHARE, UNITS, AREA or DIRECT") @NotBlank String allocationKey,
            @NotNull LocalDate validFrom) {
    }

    record VoteResult(
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal yes,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal no,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal abstain,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal invalid,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal yesShares,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal totalShares,
            @Schema(requiredMode = RequiredMode.REQUIRED) boolean accepted,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<VoteCounter.ErrorCode> errors) {

        static VoteResult of(VoteCounter.Result r) {
            return r == null ? null : new VoteResult(r.yes(), r.no(), r.abstain(), r.invalid(), r.yesShares(),
                    r.totalShares(), r.accepted(), r.errors());
        }
    }

    record VoteDto(@NotNull Long unitId, @NotNull Long contactId, @NotNull Choice choice) {
    }

    record VoteTotals(
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull @DecimalMin("0")
            @Digits(integer = 12, fraction = 6) BigDecimal yes,
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull @DecimalMin("0")
            @Digits(integer = 12, fraction = 6) BigDecimal no,
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull @DecimalMin("0")
            @Digits(integer = 12, fraction = 6) BigDecimal abstain,
            @Schema(description = "Co-ownership shares of the yes votes, needed for QUALIFIED")
            @Digits(integer = 12, fraction = 6) BigDecimal yesShares) {
    }

    record ResolutionRef(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) int number,
            @Schema(requiredMode = RequiredMode.REQUIRED) ResolutionResult result,
            OffsetDateTime appliedAt) {
    }

    record AgendaItemResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) int position,
            @Schema(requiredMode = RequiredMode.REQUIRED) String title,
            String explanation,
            String proposal,
            @Schema(requiredMode = RequiredMode.REQUIRED) ItemKind kind,
            @Schema(requiredMode = RequiredMode.REQUIRED) Majority majority,
            Long budgetId,
            Long statementId,
            SpecialLevyDraft specialLevy,
            KeyChangeDraft keyChange,
            VoteTotals totals,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<VoteDto> votes,
            VoteResult result,
            ResolutionRef resolution) {

        static AgendaItemResponse of(ItemView v) {
            ItemData d = v.item().data();
            Totals t = v.item().totals();
            Resolution r = v.resolution();
            return new AgendaItemResponse(v.item().id(), v.item().position(), d.title(), d.explanation(),
                    d.proposal(), d.kind(), d.majority(), d.budgetId(), d.statementId(),
                    d.levy() == null ? null : new SpecialLevyDraft(d.levy().purpose(), d.levy().amount(),
                            d.levy().key(), d.levy().dueDate(), d.levy().reserveId()),
                    d.keyChange() == null ? null : new KeyChangeDraft(d.keyChange().costTypeId(),
                            d.keyChange().allocationKey(), d.keyChange().validFrom()),
                    t == null ? null : new VoteTotals(t.yes(), t.no(), t.abstain(), t.yesShares()),
                    v.votes().stream().map(o -> new VoteDto(o.unitId(), o.contactId(), o.choice())).toList(),
                    VoteResult.of(v.result()),
                    r == null ? null : new ResolutionRef(r.id(), r.number(), r.result(), r.appliedAt()));
        }
    }

    record MeetingResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) MeetingSummary meeting,
            @Schema(requiredMode = RequiredMode.REQUIRED) long propertyId,
            @Schema(requiredMode = RequiredMode.REQUIRED) String communityName,
            @Schema(requiredMode = RequiredMode.REQUIRED) CondominiumRepository.VotingPrinciple votingPrinciple,
            @Schema(requiredMode = RequiredMode.REQUIRED) boolean propertyArchived,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<MeetingUnit> units,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<AgendaItemResponse> items,
            @Schema(requiredMode = RequiredMode.REQUIRED,
                    description = "Weight present or represented by the voting principle")
            BigDecimal representedWeight,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal totalWeight,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal representedShares,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal totalShares,
            @Schema(requiredMode = RequiredMode.REQUIRED,
                    description = "Less than three weeks between invitation (or today) and the meeting")
            boolean lateInvitation) {

        static MeetingResponse of(Details d) {
            return new MeetingResponse(MeetingSummary.of(d.meeting()), d.community().propertyId(),
                    d.community().name(), d.community().votingPrinciple(), d.community().propertyArchived(),
                    d.units().stream().map(MeetingUnit::of).toList(),
                    d.items().stream().map(AgendaItemResponse::of).toList(), d.representedWeight(), d.totalWeight(),
                    d.representedShares(), d.totalShares(), d.lateInvitation());
        }
    }

    record AgendaItemRequest(Long id, @NotBlank @Size(max = 300) String title,
            @Size(max = 4000) String explanation, @Size(max = 4000) String proposal, @NotNull ItemKind kind,
            @NotNull Majority majority, Long budgetId, Long statementId, @Valid SpecialLevyDraft specialLevy,
            @Valid KeyChangeDraft keyChange) {

        ItemData data() {
            return new ItemData(title.trim(), blank(explanation), blank(proposal), kind, majority, budgetId,
                    statementId,
                    specialLevy == null ? null : new LevyDraft(specialLevy.purpose().trim(), specialLevy.amount(),
                            specialLevy.allocationKey(), specialLevy.dueDate(), specialLevy.reserveId()),
                    keyChange == null ? null : new KeyChange(keyChange.costTypeId(), keyChange.allocationKey(),
                            keyChange.validFrom()));
        }
    }

    record AgendaRequest(@NotNull Integer version, @NotNull @Size(max = 50) List<@Valid AgendaItemRequest> items) {
    }

    record MeetingInvitationResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) MeetingResponse meeting,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Owners without email: invite by post")
            List<String> byPost) {

        @Override
        public String toString() {
            return "MeetingInvitationResponse[byPost=" + byPost.size() + "]";
        }
    }

    record MeetingVersionRequest(@NotNull Integer version) {
    }

    record AttendanceDto(@NotNull Long unitId, @NotNull AttendanceMode mode, @Size(max = 200) String proxyHolder) {

        @Override
        public String toString() {
            return "AttendanceDto[unitId=" + unitId + ", mode=" + mode + "]";
        }
    }

    record AttendanceRequest(@NotNull List<@Valid AttendanceDto> attendance) {
    }

    record VotesRequest(List<@Valid VoteDto> votes, @Valid VoteTotals totals) {
    }

    record ClosingRequest(@NotBlank @Size(max = 200) String chairName, @Size(max = 200) String minutesWriter,
            @NotNull Integer version) {
    }

    @GetMapping("/communities/{id}/meetings")
    @Operation(operationId = "listMeetings", summary = "Owners' meetings of the community")
    List<MeetingSummary> list(@PathVariable long id) {
        return meetings.list(id).stream().map(MeetingSummary::of).toList();
    }

    @PostMapping("/communities/{id}/meetings")
    @PreAuthorize(Permissions.CONDOMINIUM_WRITE)
    @Operation(operationId = "createMeeting", summary = "Plan an owners' meeting")
    ResponseEntity<MeetingResponse> create(@PathVariable long id, @Valid @RequestBody MeetingRequest request) {
        MeetingResponse created = MeetingResponse.of(meetings.create(id, request.data()));
        return ResponseEntity.created(URI.create(ApiPaths.BASE + "/meetings/" + created.meeting().id()))
                .body(created);
    }

    @GetMapping("/meetings/{id}")
    @Operation(operationId = "getMeeting", summary = "Meeting with units, attendance, agenda, votes and results")
    MeetingResponse get(@PathVariable long id) {
        return MeetingResponse.of(meetings.get(id));
    }

    @PutMapping("/meetings/{id}")
    @PreAuthorize(Permissions.CONDOMINIUM_WRITE)
    @Operation(operationId = "updateMeeting", summary = "Change date, place and kind of a planned meeting")
    MeetingResponse update(@PathVariable long id, @Valid @RequestBody MeetingRequest request) {
        if (request.version() == null) {
            throw new FieldValidationException("version", "NotNull");
        }
        return MeetingResponse.of(meetings.update(id, request.version(), request.data()));
    }

    @PutMapping("/meetings/{id}/agenda")
    @PreAuthorize(Permissions.CONDOMINIUM_WRITE)
    @Operation(operationId = "saveAgenda", summary = "Replace the agenda (items with ID keep their votes)")
    MeetingResponse saveAgenda(@PathVariable long id, @Valid @RequestBody AgendaRequest request) {
        List<Long> ids = new ArrayList<>();
        List<ItemData> items = new ArrayList<>();
        request.items().forEach(i -> {
            ids.add(i.id());
            items.add(i.data());
        });
        return MeetingResponse.of(meetings.saveAgenda(id, request.version(), ids, items));
    }

    @PostMapping("/meetings/{id}/invitation")
    @PreAuthorize(Permissions.CONDOMINIUM_WRITE)
    @Operation(operationId = "inviteMeeting",
            summary = "Send the invitation: email to owners with address, the others are listed for the post")
    MeetingInvitationResponse invite(@PathVariable long id) {
        MeetingService.Invited invited = meetings.invite(id);
        return new MeetingInvitationResponse(MeetingResponse.of(invited.details()), invited.byPost());
    }

    @PostMapping("/meetings/{id}/cancellation")
    @PreAuthorize(Permissions.CONDOMINIUM_WRITE)
    @Operation(operationId = "cancelMeeting", summary = "Cancel the meeting")
    MeetingResponse cancel(@PathVariable long id, @Valid @RequestBody MeetingVersionRequest request) {
        return MeetingResponse.of(meetings.cancel(id, request.version()));
    }

    @PutMapping("/meetings/{id}/attendance")
    @PreAuthorize(Permissions.CONDOMINIUM_WRITE)
    @Operation(operationId = "saveAttendance", summary = "Attendance per unit (present, online, proxy, absent)")
    MeetingResponse saveAttendance(@PathVariable long id, @Valid @RequestBody AttendanceRequest request) {
        return MeetingResponse.of(meetings.saveAttendance(id, request.attendance().stream()
                .map(a -> new Attendance(a.unitId(), a.mode(),
                        a.proxyHolder() == null || a.proxyHolder().isBlank() ? null : a.proxyHolder().trim(), null))
                .toList()));
    }

    @PutMapping("/agenda-items/{id}/votes")
    @PreAuthorize(Permissions.CONDOMINIUM_WRITE)
    @Operation(operationId = "saveVotes", summary = "Votes per owner or as totals; the result is counted live")
    MeetingResponse saveVotes(@PathVariable long id, @Valid @RequestBody VotesRequest request) {
        List<OwnerVote> votes = request.votes() == null ? List.of() : request.votes().stream()
                .map(v -> new OwnerVote(v.unitId(), v.contactId(), v.choice())).toList();
        Totals totals = request.totals() == null ? null : new Totals(request.totals().yes(), request.totals().no(),
                request.totals().abstain(), request.totals().yesShares());
        return MeetingResponse.of(meetings.saveVotes(id, votes, totals));
    }

    @PostMapping("/meetings/{id}/closing")
    @PreAuthorize(Permissions.CONDOMINIUM_WRITE)
    @Operation(operationId = "closeMeeting",
            summary = "Close the meeting: resolutions enter the register, the minutes are generated")
    MeetingResponse close(@PathVariable long id, @Valid @RequestBody ClosingRequest request) {
        return MeetingResponse.of(meetings.close(id, request.version(), request.chairName().trim(),
                blank(request.minutesWriter())));
    }

    @PostMapping(path = "/meetings/{id}/signed-minutes", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize(Permissions.CONDOMINIUM_WRITE)
    @Operation(operationId = "uploadSignedMinutes", summary = "Upload the signed minutes (scan)")
    MeetingResponse uploadSignedMinutes(@PathVariable long id, @RequestPart("file") MultipartFile file)
            throws IOException {
        String name = file.getOriginalFilename() == null ? "Protokoll-unterschrieben.pdf" : file.getOriginalFilename();
        return MeetingResponse.of(meetings.uploadSignedMinutes(id, name, file.getSize(), file::getInputStream));
    }

    @GetMapping(path = "/meetings/{id}/invitation-pdf", produces = MediaType.APPLICATION_PDF_VALUE)
    @Operation(operationId = "downloadMeetingInvitation", summary = "The invitation as PDF (preview or for the post)",
            responses = @ApiResponse(responseCode = "200", content = @Content(
                    mediaType = MediaType.APPLICATION_PDF_VALUE, schema = @Schema(type = "string", format = "binary"))))
    ResponseEntity<byte[]> invitationPdf(@PathVariable long id) {
        return pdf(meetings.invitationPdf(id), "Einladung.pdf");
    }

    @GetMapping(path = "/meetings/{id}/minutes-pdf", produces = MediaType.APPLICATION_PDF_VALUE)
    @Operation(operationId = "downloadMeetingMinutes", summary = "The minutes as PDF",
            responses = @ApiResponse(responseCode = "200", content = @Content(
                    mediaType = MediaType.APPLICATION_PDF_VALUE, schema = @Schema(type = "string", format = "binary"))))
    ResponseEntity<byte[]> minutesPdf(@PathVariable long id) {
        return pdf(meetings.minutesPdf(id), "Protokoll.pdf");
    }

    // Register

    record AnnotationResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) LocalDate date,
            @Schema(requiredMode = RequiredMode.REQUIRED) AnnotationKind kind,
            @Schema(requiredMode = RequiredMode.REQUIRED) String text) {

        static AnnotationResponse of(Annotation a) {
            return new AnnotationResponse(a.id(), a.date(), a.kind(), a.text());
        }
    }

    record ResolutionResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) long communityId,
            @Schema(requiredMode = RequiredMode.REQUIRED) int number,
            @Schema(requiredMode = RequiredMode.REQUIRED) LocalDate resolvedOn,
            @Schema(requiredMode = RequiredMode.REQUIRED) ResolutionKind kind,
            Long meetingId,
            Long agendaItemId,
            Long writtenResolutionId,
            @Schema(requiredMode = RequiredMode.REQUIRED) String title,
            @Schema(requiredMode = RequiredMode.REQUIRED) String wording,
            @Schema(requiredMode = RequiredMode.REQUIRED) ResolutionResult result,
            String voteSummary,
            OffsetDateTime appliedAt,
            @Schema(requiredMode = RequiredMode.REQUIRED,
                    description = "Accepted with a linked budget, statement, levy or key change, not yet applied")
            boolean applicable,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<AnnotationResponse> annotations) {

        static ResolutionResponse of(Resolution r, boolean applicable) {
            return new ResolutionResponse(r.id(), r.communityId(), r.number(), r.resolvedOn(), r.kind(),
                    r.meetingId(), r.agendaItemId(), r.writtenResolutionId(), r.title(), r.wording(), r.result(),
                    r.voteSummary(), r.appliedAt(), applicable,
                    r.annotations().stream().map(AnnotationResponse::of).toList());
        }
    }

    record CourtDecisionRequest(@NotNull LocalDate decidedOn, @NotBlank @Size(max = 300) String title,
            @NotBlank @Size(max = 4000) String wording, @NotNull ResolutionResult result) {
    }

    record AnnotationRequest(@NotNull LocalDate date, @NotNull AnnotationKind kind,
            @NotBlank @Size(max = 2000) String text) {
    }

    record ApplicationRequest(
            @Schema(description = "Budget: first month of house money (default: January or the month after)")
            YearMonth activeFrom,
            @Schema(description = "Annual statement: due date of the settlements (default 30 days)")
            LocalDate dueDate) {
    }

    @GetMapping("/communities/{id}/resolutions")
    @Operation(operationId = "listResolutions", summary = "The resolution register, newest first; search in text")
    List<ResolutionResponse> register(@PathVariable long id, @RequestParam(required = false) String search) {
        return resolutions.register(id, search).stream().map(r -> ResolutionResponse.of(r,
                resolutions.applicable(r))).toList();
    }

    @PostMapping("/communities/{id}/resolutions")
    @PreAuthorize(Permissions.CONDOMINIUM_WRITE)
    @Operation(operationId = "addCourtDecision", summary = "Enter a court decision into the register")
    ResponseEntity<ResolutionResponse> addCourtDecision(@PathVariable long id,
            @Valid @RequestBody CourtDecisionRequest request) {
        Resolution created = resolutions.addCourtDecision(id, new ResolutionService.CourtDecision(
                request.decidedOn(), request.title().trim(), request.wording().trim(), request.result()));
        return ResponseEntity.created(URI.create(ApiPaths.BASE + "/communities/" + id + "/resolutions"))
                .body(ResolutionResponse.of(created, false));
    }

    @GetMapping(path = "/communities/{id}/resolutions-pdf", produces = MediaType.APPLICATION_PDF_VALUE)
    @Operation(operationId = "downloadResolutionRegister", summary = "The resolution register as PDF",
            responses = @ApiResponse(responseCode = "200", content = @Content(
                    mediaType = MediaType.APPLICATION_PDF_VALUE, schema = @Schema(type = "string", format = "binary"))))
    ResponseEntity<byte[]> registerPdf(@PathVariable long id) {
        return pdf(resolutions.registerPdf(id), "Beschlusssammlung.pdf");
    }

    @PostMapping("/resolutions/{id}/annotations")
    @PreAuthorize(Permissions.CONDOMINIUM_WRITE)
    @Operation(operationId = "annotateResolution", summary = "Annotate a resolution (entries are never deleted)")
    ResolutionResponse annotate(@PathVariable long id, @Valid @RequestBody AnnotationRequest request) {
        Resolution r = resolutions.annotate(id, request.date(), request.kind(), request.text().trim());
        return ResolutionResponse.of(r, resolutions.applicable(r));
    }

    @PostMapping("/resolutions/{id}/application")
    @PreAuthorize(Permissions.ACCOUNTING_APPROVE)
    @Operation(operationId = "applyResolution",
            summary = "Apply an accepted resolution once: activate budget, finalize statement, charge levy, set key")
    ResolutionResponse apply(@PathVariable long id, @RequestBody(required = false) ApplicationRequest request) {
        ApplicationRequest r = request == null ? new ApplicationRequest(null, null) : request;
        return ResolutionResponse.of(meetings.apply(id, new MeetingService.Application(r.activeFrom(), r.dueDate())),
                false);
    }

    // Written resolutions

    record ConsentResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long contactId,
            @Schema(requiredMode = RequiredMode.REQUIRED) String name,
            @Schema(requiredMode = RequiredMode.REQUIRED) boolean consent,
            @Schema(requiredMode = RequiredMode.REQUIRED) LocalDate receivedOn) {

        static ConsentResponse of(Consent c) {
            return new ConsentResponse(c.contactId(), c.name(), c.consent(), c.receivedOn());
        }

        @Override
        public String toString() {
            return "ConsentResponse[contactId=" + contactId + "]";
        }
    }

    record WrittenResolutionResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) long communityId,
            @Schema(requiredMode = RequiredMode.REQUIRED) String title,
            @Schema(requiredMode = RequiredMode.REQUIRED) String proposal,
            @Schema(requiredMode = RequiredMode.REQUIRED) boolean majorityAllowed,
            @Schema(requiredMode = RequiredMode.REQUIRED) boolean open,
            OffsetDateTime sentAt,
            OffsetDateTime closedAt,
            @Schema(requiredMode = RequiredMode.REQUIRED) int version,
            List<MeetingOwner> owners,
            List<ConsentResponse> consents,
            ResolutionRef resolution) {

        static WrittenResolutionResponse of(WrittenResolution w) {
            return new WrittenResolutionResponse(w.id(), w.communityId(), w.title(), w.proposal(),
                    w.majorityAllowed(), w.open(), w.sentAt(), w.closedAt(), w.version(), null, null, null);
        }

        static WrittenResolutionResponse of(WrittenDetails d) {
            WrittenResolution w = d.resolution();
            List<MeetingOwner> owners = new ArrayList<>();
            d.owners().stream().map(Owner::contactId).distinct().forEach(id -> owners.add(new MeetingOwner(id,
                    d.owners().stream().filter(o -> o.contactId() == id).findFirst().orElseThrow().name())));
            Resolution r = d.entry();
            return new WrittenResolutionResponse(w.id(), w.communityId(), w.title(), w.proposal(),
                    w.majorityAllowed(), w.open(), w.sentAt(), w.closedAt(), w.version(), owners,
                    d.consents().stream().map(ConsentResponse::of).toList(),
                    r == null ? null : new ResolutionRef(r.id(), r.number(), r.result(), r.appliedAt()));
        }
    }

    record WrittenResolutionRequest(@NotBlank @Size(max = 300) String title,
            @NotBlank @Size(max = 4000) String proposal,
            @Schema(description = "A prior resolution allows a majority for this matter") Boolean majorityAllowed) {
    }

    record WrittenConsentRequest(@NotNull Boolean consent, @NotNull LocalDate receivedOn) {
    }

    record SendingResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) WrittenResolutionResponse resolution,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<String> byPost) {

        @Override
        public String toString() {
            return "SendingResponse[byPost=" + byPost.size() + "]";
        }
    }

    @GetMapping("/communities/{id}/written-resolutions")
    @Operation(operationId = "listWrittenResolutions", summary = "Written resolutions of the community")
    List<WrittenResolutionResponse> writtenResolutions(@PathVariable long id) {
        return resolutions.writtenResolutions(id).stream().map(WrittenResolutionResponse::of).toList();
    }

    @PostMapping("/communities/{id}/written-resolutions")
    @PreAuthorize(Permissions.CONDOMINIUM_WRITE)
    @Operation(operationId = "createWrittenResolution", summary = "Propose a written resolution (§ 23 (3) WEG)")
    ResponseEntity<WrittenResolutionResponse> createWritten(@PathVariable long id,
            @Valid @RequestBody WrittenResolutionRequest request) {
        WrittenResolutionResponse created = WrittenResolutionResponse.of(resolutions.createWritten(id,
                request.title().trim(), request.proposal().trim(), Boolean.TRUE.equals(request.majorityAllowed())));
        return ResponseEntity.created(URI.create(ApiPaths.BASE + "/written-resolutions/" + created.id()))
                .body(created);
    }

    @GetMapping("/written-resolutions/{id}")
    @Operation(operationId = "getWrittenResolution", summary = "Written resolution with owners and consents")
    WrittenResolutionResponse written(@PathVariable long id) {
        return WrittenResolutionResponse.of(resolutions.written(id));
    }

    @PostMapping("/written-resolutions/{id}/sending")
    @PreAuthorize(Permissions.CONDOMINIUM_WRITE)
    @Operation(operationId = "sendWrittenResolution", summary = "Email the proposal to the owners")
    SendingResponse sendWritten(@PathVariable long id) {
        List<String> byPost = resolutions.sendWritten(id);
        return new SendingResponse(WrittenResolutionResponse.of(resolutions.written(id)), byPost);
    }

    @PutMapping("/written-resolutions/{id}/consents/{contactId}")
    @PreAuthorize(Permissions.CONDOMINIUM_WRITE)
    @Operation(operationId = "recordConsent", summary = "Record the consent or refusal of an owner")
    WrittenResolutionResponse recordConsent(@PathVariable long id, @PathVariable long contactId,
            @Valid @RequestBody WrittenConsentRequest request) {
        return WrittenResolutionResponse.of(resolutions.recordConsent(id, contactId, request.consent(),
                request.receivedOn()));
    }

    @PostMapping("/written-resolutions/{id}/closing")
    @PreAuthorize(Permissions.CONDOMINIUM_WRITE)
    @Operation(operationId = "closeWrittenResolution", summary = "Close and enter the result into the register")
    WrittenResolutionResponse closeWritten(@PathVariable long id, @Valid @RequestBody MeetingVersionRequest request) {
        return WrittenResolutionResponse.of(resolutions.closeWritten(id, request.version()));
    }

    // Advisory board

    record BoardMemberResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) long contactId,
            @Schema(requiredMode = RequiredMode.REQUIRED) String name,
            @Schema(requiredMode = RequiredMode.REQUIRED) boolean chair,
            @Schema(requiredMode = RequiredMode.REQUIRED) LocalDate validFrom,
            LocalDate validTo,
            Long resolutionId,
            @Schema(requiredMode = RequiredMode.REQUIRED) int version) {

        static BoardMemberResponse of(BoardMember m) {
            return new BoardMemberResponse(m.id(), m.contactId(), m.name(), m.chair(), m.validFrom(), m.validTo(),
                    m.resolutionId(), m.version());
        }

        @Override
        public String toString() {
            return "BoardMemberResponse[id=" + id + "]";
        }
    }

    record BoardMemberRequest(@NotNull Long contactId, Boolean chair, @NotNull LocalDate validFrom,
            LocalDate validTo, Long resolutionId) {
    }

    record BoardMemberEnd(@NotNull LocalDate validTo, @NotNull Integer version) {
    }

    @GetMapping("/communities/{id}/owners")
    @Operation(operationId = "listCommunityOwners", summary = "The owners of the community today")
    List<MeetingOwner> owners(@PathVariable long id) {
        return resolutions.communityOwners(id).stream().map(o -> new MeetingOwner(o.contactId(), o.name())).toList();
    }

    @GetMapping("/communities/{id}/advisory-board")
    @Operation(operationId = "listAdvisoryBoard", summary = "Members of the advisory board")
    List<BoardMemberResponse> board(@PathVariable long id) {
        return resolutions.board(id).stream().map(BoardMemberResponse::of).toList();
    }

    @PostMapping("/communities/{id}/advisory-board")
    @PreAuthorize(Permissions.CONDOMINIUM_WRITE)
    @Operation(operationId = "addAdvisoryBoardMember", summary = "Add an owner to the advisory board")
    List<BoardMemberResponse> addMember(@PathVariable long id, @Valid @RequestBody BoardMemberRequest request) {
        return resolutions.addMember(id, request.contactId(), Boolean.TRUE.equals(request.chair()), request.validFrom(),
                request.validTo(), request.resolutionId()).stream().map(BoardMemberResponse::of).toList();
    }

    @PostMapping("/communities/{id}/advisory-board/{memberId}/end")
    @PreAuthorize(Permissions.CONDOMINIUM_WRITE)
    @Operation(operationId = "endAdvisoryBoardMember", summary = "End the term of a member")
    List<BoardMemberResponse> endMember(@PathVariable long id, @PathVariable long memberId,
            @Valid @RequestBody BoardMemberEnd request) {
        return resolutions.endMember(id, memberId, request.version(), request.validTo()).stream()
                .map(BoardMemberResponse::of).toList();
    }

    private static String blank(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private static ResponseEntity<byte[]> pdf(byte[] content, String fileName) {
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(fileName).build().toString())
                .header("X-Content-Type-Options", "nosniff")
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(content);
    }
}
