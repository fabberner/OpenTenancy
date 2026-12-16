package org.opentenancy.portal;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

import org.opentenancy.accounting.CommunityAccounting.Transaction;
import org.opentenancy.accounting.PortalOwnerStatements.PortalOwnerStatement;
import org.opentenancy.accounting.UnitAccountLedger;
import org.opentenancy.condominium.PortalCommunityQuery.PortalAudit;
import org.opentenancy.condominium.PortalCommunityQuery.PortalCommunityView;
import org.opentenancy.condominium.PortalCommunityQuery.PortalResolution;
import org.opentenancy.condominium.PortalCommunityQuery;
import org.opentenancy.property.PortalOwnershipQuery.PendingSubsidyEnd;
import org.opentenancy.property.PortalOwnershipQuery.PortalOwnership;
import org.opentenancy.property.SubsidyEnds;
import org.opentenancy.shared.api.ApiPaths;
import org.opentenancy.tickets.TicketStatus;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** The owner part of the portal (requirement 032): only for portal users, scoped to their ownerships. */
@RestController
@RequestMapping(ApiPaths.BASE + "/portal")
@Tag(name = "Portal")
class PortalOwnerController {

    private final PortalOwnerService service;

    PortalOwnerController(PortalOwnerService service) {
        this.service = service;
    }

    record OwnerPropertyResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long propertyId,
            @Schema(requiredMode = RequiredMode.REQUIRED) String propertyName,
            Long unitId,
            String unitName,
            @Schema(requiredMode = RequiredMode.REQUIRED) int shareNumerator,
            @Schema(requiredMode = RequiredMode.REQUIRED) int shareDenominator,
            LocalDate validFrom,
            LocalDate validTo) {

        static OwnerPropertyResponse of(PortalOwnership o) {
            return new OwnerPropertyResponse(o.propertyId(), o.propertyName(), o.unitId(), o.unitName(),
                    o.numerator(), o.denominator(), o.validFrom(), o.validTo());
        }
    }

    record OwnerStatementEntry(
            @Schema(requiredMode = RequiredMode.REQUIRED) long statementId,
            @Schema(requiredMode = RequiredMode.REQUIRED) long shareId,
            @Schema(requiredMode = RequiredMode.REQUIRED) String propertyName,
            @Schema(requiredMode = RequiredMode.REQUIRED) LocalDate periodFrom,
            @Schema(requiredMode = RequiredMode.REQUIRED) LocalDate periodTo,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Negative: the owner owes the management")
            BigDecimal closingBalance) {

        static OwnerStatementEntry of(PortalOwnerStatement s) {
            return new OwnerStatementEntry(s.statementId(), s.shareId(), s.propertyName(), s.periodFrom(),
                    s.periodTo(), s.closingBalance());
        }
    }

    record OwnerCommunityEntry(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) String name,
            @Schema(requiredMode = RequiredMode.REQUIRED) String propertyName,
            @Schema(requiredMode = RequiredMode.REQUIRED) boolean boardMember,
            @Schema(requiredMode = RequiredMode.REQUIRED,
                    description = "The owner's unit accounts that are current or still have a balance")
            List<OwnerUnitAccount> accounts,
            @Schema(description = "The first invited meeting that starts now or later") OwnerMeeting nextMeeting) {

        static OwnerCommunityEntry of(PortalOwnerService.CommunityEntry c) {
            return new OwnerCommunityEntry(c.community().id(), c.community().name(), c.community().propertyName(),
                    c.boardMember(), c.accounts().stream().map(a -> new OwnerUnitAccount(a.id(), a.unitName(),
                            a.reference(), a.validFrom(), a.validTo(), a.balance())).toList(),
                    c.nextMeeting() == null ? null : meeting(c.nextMeeting()));
        }

        private static OwnerMeeting meeting(PortalCommunityQuery.PortalMeeting m) {
            return new OwnerMeeting(m.id(), m.startsAt(), m.place(), m.status(), m.invitationDocumentId(),
                    m.minutesDocumentId(), m.signedMinutesDocumentId());
        }
    }

    record OwnerUnitAccount(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) String unitName,
            @Schema(requiredMode = RequiredMode.REQUIRED) String reference,
            @Schema(requiredMode = RequiredMode.REQUIRED) LocalDate validFrom,
            LocalDate validTo,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Open amount; negative is credit")
            BigDecimal balance) {
    }

    record OwnerBudgetUnit(
            @Schema(requiredMode = RequiredMode.REQUIRED) String unitName,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal monthly,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal yearTotal) {
    }

    record OwnerBudget(
            @Schema(requiredMode = RequiredMode.REQUIRED) int year,
            LocalDate activeFrom,
            String resolutionReference,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal monthlyTotal,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<OwnerBudgetUnit> units) {
    }

    record OwnerUnitStatement(
            @Schema(requiredMode = RequiredMode.REQUIRED) String unitName,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal allocatedTotal,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal advancesDue,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal settlement,
            Long documentId) {
    }

    record OwnerAnnualStatement(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) int year,
            LocalDate resolutionDate,
            @Schema(description = "Total statement with asset report") Long documentId,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<OwnerUnitStatement> units) {
    }

    record OwnerMeeting(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) OffsetDateTime startsAt,
            @Schema(requiredMode = RequiredMode.REQUIRED) String place,
            @Schema(requiredMode = RequiredMode.REQUIRED) String status,
            Long invitationDocumentId,
            Long minutesDocumentId,
            Long signedMinutesDocumentId) {
    }

    record OwnerBoardMember(
            @Schema(requiredMode = RequiredMode.REQUIRED) String name,
            @Schema(requiredMode = RequiredMode.REQUIRED) boolean chair) {

        @Override
        public String toString() {
            return "OwnerBoardMember[chair=" + chair + "]";
        }
    }

    record OwnerCommunityResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) String name,
            @Schema(requiredMode = RequiredMode.REQUIRED) String propertyName,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<OwnerUnitAccount> accounts,
            OwnerBudget budget,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<OwnerAnnualStatement> statements,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<OwnerMeeting> meetings,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<OwnerBoardMember> board,
            @Schema(requiredMode = RequiredMode.REQUIRED) boolean boardMember) {

        static OwnerCommunityResponse of(PortalCommunityView v) {
            PortalCommunityQuery.PortalBudget b = v.budget();
            return new OwnerCommunityResponse(v.community().id(), v.community().name(), v.community().propertyName(),
                    v.accounts().stream().map(a -> new OwnerUnitAccount(a.id(), a.unitName(), a.reference(),
                            a.validFrom(), a.validTo(), a.balance())).toList(),
                    b == null ? null : new OwnerBudget(b.year(), b.activeFrom(), b.resolutionReference(),
                            b.monthlyTotal(), b.units().stream().map(u -> new OwnerBudgetUnit(u.unitName(),
                                    u.monthly(), u.yearTotal())).toList()),
                    v.statements().stream().map(s -> new OwnerAnnualStatement(s.id(), s.year(), s.resolutionDate(),
                            s.documentId(), s.units().stream().map(u -> new OwnerUnitStatement(u.unitName(),
                                    u.allocatedTotal(), u.advancesDue(), u.settlement(), u.documentId())).toList()))
                            .toList(),
                    v.meetings().stream().map(m -> new OwnerMeeting(m.id(), m.startsAt(), m.place(), m.status(),
                            m.invitationDocumentId(), m.minutesDocumentId(), m.signedMinutesDocumentId())).toList(),
                    v.board().stream().map(m -> new OwnerBoardMember(m.name(), m.chair())).toList(),
                    v.boardMember());
        }
    }

    record OwnerAccountEntry(
            @Schema(requiredMode = RequiredMode.REQUIRED) boolean payment,
            @Schema(requiredMode = RequiredMode.REQUIRED) LocalDate date,
            String type,
            LocalDate periodFrom,
            LocalDate periodTo,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal amount,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal balance) {
    }

    @Schema(description = "A unit account in the owner portal; descriptions and purposes are left out")
    record OwnerUnitAccountResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal charged,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal paid,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal balance,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<OwnerAccountEntry> entries) {

        static OwnerUnitAccountResponse of(UnitAccountLedger.Account a) {
            return new OwnerUnitAccountResponse(a.charged(), a.paid(), a.balance(), a.entries().stream()
                    .map(e -> new OwnerAccountEntry(e.payment(), e.date(), e.type(), e.periodFrom(), e.periodTo(),
                            e.amount(), e.balance()))
                    .toList());
        }
    }

    record OwnerResolution(
            @Schema(requiredMode = RequiredMode.REQUIRED) int number,
            @Schema(requiredMode = RequiredMode.REQUIRED) LocalDate resolvedOn,
            @Schema(requiredMode = RequiredMode.REQUIRED) String kind,
            @Schema(requiredMode = RequiredMode.REQUIRED) String title,
            @Schema(requiredMode = RequiredMode.REQUIRED) String wording,
            @Schema(requiredMode = RequiredMode.REQUIRED) String result,
            String voteSummary,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<String> annotations) {

        static OwnerResolution of(PortalResolution r) {
            return new OwnerResolution(r.number(), r.resolvedOn(), r.kind(), r.title(), r.wording(), r.result(),
                    r.voteSummary(), r.annotations());
        }
    }

    record OwnerAuditBill(
            @Schema(requiredMode = RequiredMode.REQUIRED) LocalDate paidDate,
            @Schema(requiredMode = RequiredMode.REQUIRED) String costTypeName,
            String vendorName,
            String invoiceNumber,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal amount,
            Long documentId) {

        @Override
        public String toString() {
            return "OwnerAuditBill[" + costTypeName + "]";
        }
    }

    record OwnerAuditTransaction(
            @Schema(requiredMode = RequiredMode.REQUIRED) LocalDate date,
            @Schema(requiredMode = RequiredMode.REQUIRED) boolean incoming,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal amount,
            String counterparty,
            String purpose) {

        static OwnerAuditTransaction of(Transaction t) {
            return new OwnerAuditTransaction(t.date(), t.incoming(), t.amount(), t.counterparty(), t.purpose());
        }

        @Override
        public String toString() {
            return "OwnerAuditTransaction[date=" + date + "]";
        }
    }

    record OwnerAuditResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) int year,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<OwnerAuditBill> bills,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<OwnerAuditTransaction> transactions) {

        static OwnerAuditResponse of(PortalAudit a) {
            return new OwnerAuditResponse(a.year(), a.bills().stream().map(b -> new OwnerAuditBill(b.paidDate(),
                    b.costTypeName(), b.vendorName(), b.invoiceNumber(), b.amount(), b.documentId())).toList(),
                    a.transactions().stream().map(OwnerAuditTransaction::of).toList());
        }
    }

    record PendingSubsidyEndResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long unitId,
            @Schema(requiredMode = RequiredMode.REQUIRED) String unitName,
            @Schema(requiredMode = RequiredMode.REQUIRED) String propertyName,
            @Schema(requiredMode = RequiredMode.REQUIRED) LocalDate bindingUntil,
            @Schema(requiredMode = RequiredMode.REQUIRED) int version) {

        static PendingSubsidyEndResponse of(PendingSubsidyEnd p) {
            return new PendingSubsidyEndResponse(p.unitId(), p.unitName(), p.propertyName(), p.bindingUntil(),
                    p.version());
        }
    }

    record PortalSubsidyEndRequest(
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull SubsidyEnds.Outcome outcome,
            @Schema(description = "New end of the binding (EXTENDED only)") LocalDate extendedUntil,
            @Size(max = 500) String note,
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull Integer version) {
    }

    @GetMapping("/subsidy-ends")
    @Operation(operationId = "listPortalSubsidyEnds",
            summary = "Units of the owner whose subsidy binding ended and waits for confirmation")
    List<PendingSubsidyEndResponse> subsidyEnds(PortalAuthentication authentication) {
        return service.pendingSubsidyEnds(authentication).stream().map(PendingSubsidyEndResponse::of).toList();
    }

    @PostMapping("/units/{unitId}/subsidy-end")
    @Operation(operationId = "confirmPortalSubsidyEnd",
            summary = "An owner confirms the end of the subsidy binding of their unit or its extension")
    ResponseEntity<Void> confirmSubsidyEnd(@PathVariable long unitId,
            @Valid @RequestBody PortalSubsidyEndRequest request, PortalAuthentication authentication) {
        service.confirmSubsidyEnd(authentication, unitId,
                new SubsidyEnds.Confirmation(request.outcome(), request.extendedUntil(), request.note(),
                        request.version()));
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/properties")
    @Operation(operationId = "listPortalProperties", summary = "Properties and units the portal user owns or owned")
    List<OwnerPropertyResponse> properties(PortalAuthentication authentication) {
        return service.properties(authentication).stream().map(OwnerPropertyResponse::of).toList();
    }

    record OwnerUnitShare(
            @Schema(requiredMode = RequiredMode.REQUIRED) int shareNumerator,
            @Schema(requiredMode = RequiredMode.REQUIRED) int shareDenominator,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "The share is of the whole property")
            boolean wholeProperty,
            LocalDate validFrom,
            LocalDate validTo) {
    }

    record OwnerUnitTicket(
            @Schema(requiredMode = RequiredMode.REQUIRED) String reference,
            @Schema(requiredMode = RequiredMode.REQUIRED) String title,
            @Schema(requiredMode = RequiredMode.REQUIRED) TicketStatus status,
            @Schema(requiredMode = RequiredMode.REQUIRED) LocalDate reportedAt) {
    }

    record OwnerUnitPageResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long unitId,
            @Schema(requiredMode = RequiredMode.REQUIRED) long propertyId,
            @Schema(requiredMode = RequiredMode.REQUIRED) String propertyName,
            @Schema(requiredMode = RequiredMode.REQUIRED) String buildingName,
            @Schema(requiredMode = RequiredMode.REQUIRED) String name,
            @Schema(requiredMode = RequiredMode.REQUIRED) String type,
            String floor,
            BigDecimal areaSqm,
            BigDecimal numberOfRooms,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<OwnerUnitShare> shares,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "The portal user owns the unit today")
            boolean currentOwner,
            @Schema(description = "Let today (current owners only)") Boolean let,
            LocalDate vacantSince,
            LocalDate letFrom,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Open first; status only")
            List<OwnerUnitTicket> tickets) {
    }

    record OwnerPropertyUnit(
            @Schema(requiredMode = RequiredMode.REQUIRED) long unitId,
            @Schema(requiredMode = RequiredMode.REQUIRED) String name,
            @Schema(requiredMode = RequiredMode.REQUIRED) String type,
            @Schema(requiredMode = RequiredMode.REQUIRED) String buildingName) {
    }

    @GetMapping("/units/{unitId}")
    @Operation(operationId = "getPortalUnit",
            summary = "A unit the portal user owns or owned, or a unit of a property they own as a whole")
    OwnerUnitPageResponse unit(PortalAuthentication authentication, @PathVariable long unitId) {
        PortalOwnerService.UnitView v = service.unit(authentication, unitId);
        var u = v.unit();
        List<OwnerUnitShare> shares = v.shares().stream().map(o -> new OwnerUnitShare(o.numerator(),
                o.denominator(), o.unitId() == null, o.validFrom(), o.validTo())).toList();
        List<OwnerUnitTicket> tickets = v.tickets().stream().map(t -> new OwnerUnitTicket(t.reference(),
                t.title(), t.status(), t.reportedAt())).toList();
        return new OwnerUnitPageResponse(u.unitId(), u.propertyId(), u.propertyName(), u.buildingName(), u.name(),
                u.type(), u.floor(), u.areaSqm(), u.numberOfRooms(), shares, v.current(),
                v.occupancy() == null ? null : v.occupancy().let(),
                v.occupancy() == null ? null : v.occupancy().vacantSince(),
                v.occupancy() == null ? null : v.occupancy().letFrom(), tickets);
    }

    @GetMapping("/properties/{propertyId}/units")
    @Operation(operationId = "listPortalPropertyUnits", summary = "Units of a property the portal user owns as a whole")
    List<OwnerPropertyUnit> propertyUnits(PortalAuthentication authentication, @PathVariable long propertyId) {
        return service.unitsOfProperty(authentication, propertyId).stream()
                .map(u -> new OwnerPropertyUnit(u.unitId(), u.name(), u.type(), u.buildingName())).toList();
    }

    @GetMapping("/owner-statements")
    @Operation(operationId = "listPortalOwnerStatements", summary = "Final owner statements of the portal user")
    List<OwnerStatementEntry> ownerStatements(PortalAuthentication authentication) {
        return service.ownerStatements(authentication).stream().map(OwnerStatementEntry::of).toList();
    }

    @GetMapping(path = "/owner-statements/{shareId}/letter", produces = MediaType.APPLICATION_PDF_VALUE)
    @Operation(operationId = "downloadPortalOwnerStatement", summary = "The owner statement with report as PDF",
            responses = @ApiResponse(responseCode = "200", content = @Content(
                    mediaType = MediaType.APPLICATION_PDF_VALUE, schema = @Schema(type = "string", format = "binary"))))
    ResponseEntity<byte[]> ownerStatementLetter(PortalAuthentication authentication, @PathVariable long shareId) {
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename("Eigentuemerabrechnung.pdf").build().toString())
                .header("X-Content-Type-Options", "nosniff")
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(service.ownerStatementLetter(authentication, shareId));
    }

    @GetMapping("/communities")
    @Operation(operationId = "listPortalCommunities", summary = "WEG communities of the portal user's units")
    List<OwnerCommunityEntry> communities(PortalAuthentication authentication) {
        return service.communities(authentication).stream().map(OwnerCommunityEntry::of).toList();
    }

    @GetMapping("/communities/{id}")
    @Operation(operationId = "getPortalCommunity",
            summary = "Own unit accounts, budget, statements, meetings and advisory board of a community")
    OwnerCommunityResponse community(PortalAuthentication authentication, @PathVariable long id) {
        return OwnerCommunityResponse.of(service.community(authentication, id));
    }

    @GetMapping("/unit-accounts/{id}")
    @Operation(operationId = "getPortalUnitAccount", summary = "One of the portal user's unit accounts")
    OwnerUnitAccountResponse unitAccount(PortalAuthentication authentication, @PathVariable long id) {
        return OwnerUnitAccountResponse.of(service.unitAccount(authentication, id));
    }

    @GetMapping("/communities/{id}/resolutions")
    @Operation(operationId = "listPortalResolutions", summary = "The resolution register of the community")
    List<OwnerResolution> resolutions(PortalAuthentication authentication, @PathVariable long id) {
        return service.resolutions(authentication, id).stream().map(OwnerResolution::of).toList();
    }

    @GetMapping("/communities/{id}/audit")
    @Operation(operationId = "getPortalCommunityAudit",
            summary = "Bills and bank transactions of a year, for members of the advisory board")
    OwnerAuditResponse audit(PortalAuthentication authentication, @PathVariable long id,
            @RequestParam(required = false) Integer year) {
        return OwnerAuditResponse.of(service.audit(authentication, id, year));
    }
}
