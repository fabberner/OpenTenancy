package org.opentenancy.condominium;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.opentenancy.accounting.CommunityAccounting;
import org.opentenancy.accounting.UnitAccountLedger;
import org.opentenancy.condominium.CommunityStatementRepository.BankAccount;
import org.opentenancy.condominium.CommunityStatementRepository.Status;
import org.opentenancy.condominium.CommunityStatementRepository.UnitStatement;
import org.opentenancy.condominium.CondominiumRepository.Budget;
import org.opentenancy.condominium.CondominiumRepository.BudgetStatus;
import org.opentenancy.condominium.CondominiumRepository.Community;
import org.opentenancy.condominium.CondominiumRepository.UnitAccount;
import org.opentenancy.condominium.MeetingRepository.MeetingStatus;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * What the owner portal shows of a WEG (requirement 032, decision 116) for the units of one owner: their unit
 * accounts, the active budget with their units' amounts, final annual statements with their individual statements,
 * meetings, the resolution register, the advisory board, and for its members the bills and bank transactions.
 * Callers pass only the communities and units of the portal user; requires the tenant to be bound.
 */
@Component
public class PortalCommunityQuery {

    private final CondominiumRepository communities;
    private final CommunityStatementRepository statements;
    private final MeetingRepository meetings;
    private final UnitAccountLedger ledger;
    private final CommunityAccounting accounting;
    private final Clock clock;

    PortalCommunityQuery(CondominiumRepository communities, CommunityStatementRepository statements,
            MeetingRepository meetings, UnitAccountLedger ledger, CommunityAccounting accounting, Clock clock) {
        this.communities = communities;
        this.statements = statements;
        this.meetings = meetings;
        this.ledger = ledger;
        this.accounting = accounting;
        this.clock = clock;
    }

    /** A community on a property of the owner. */
    public record PortalCommunity(long id, long propertyId, String name, String propertyName) {
    }

    public record PortalUnitAccount(long id, long unitId, String unitName, String reference, LocalDate validFrom,
            LocalDate validTo, BigDecimal balance) {
    }

    public record PortalBudgetUnit(String unitName, BigDecimal monthly, BigDecimal yearTotal) {
    }

    public record PortalBudget(int year, LocalDate activeFrom, String resolutionReference, BigDecimal monthlyTotal,
            List<PortalBudgetUnit> units) {
    }

    public record PortalUnitStatement(String unitName, BigDecimal allocatedTotal, BigDecimal advancesDue,
            BigDecimal settlement, Long documentId) {
    }

    public record PortalStatement(long id, int year, LocalDate resolutionDate, Long documentId,
            List<PortalUnitStatement> units) {
    }

    public record PortalMeeting(long id, OffsetDateTime startsAt, String place, String status,
            Long invitationDocumentId, Long minutesDocumentId, Long signedMinutesDocumentId) {
    }

    /** Personal data (names of members): shown to owners of the community only. */
    public record PortalBoardMember(String name, boolean chair) {

        @Override
        public String toString() {
            return "PortalBoardMember[chair=" + chair + "]";
        }
    }

    public record PortalCommunityView(PortalCommunity community, List<PortalUnitAccount> accounts,
            PortalBudget budget, List<PortalStatement> statements, List<PortalMeeting> meetings,
            List<PortalBoardMember> board, boolean boardMember) {
    }

    public record PortalResolution(int number, LocalDate resolvedOn, String kind, String title, String wording,
            String result, String voteSummary, List<String> annotations) {
    }

    public record PortalBill(LocalDate paidDate, String costTypeName, String vendorName, String invoiceNumber,
            BigDecimal amount, Long documentId) {

        @Override
        public String toString() {
            return "PortalBill[" + costTypeName + ", " + amount + "]";
        }
    }

    public record PortalAudit(int year, List<PortalBill> bills, List<CommunityAccounting.Transaction> transactions) {
    }

    /** The communities on the properties. */
    @Transactional(readOnly = true)
    public List<PortalCommunity> communities(Collection<Long> propertyIds) {
        return communities.communities().stream().filter(c -> propertyIds.contains(c.propertyId()))
                .map(PortalCommunityQuery::of).toList();
    }

    /** Communities where the contact is a member of the advisory board today. */
    @Transactional(readOnly = true)
    public boolean boardMember(long communityId, long contactId) {
        LocalDate today = LocalDate.now(clock);
        return meetings.board(communityId).stream().anyMatch(m -> m.contactId() == contactId
                && !m.validFrom().isAfter(today) && (m.validTo() == null || !m.validTo().isBefore(today)));
    }

    /** The unit accounts of the units in the owner's periods (an account is theirs if the periods overlap). */
    @Transactional(readOnly = true)
    public List<PortalUnitAccount> accounts(long communityId, Map<Long, List<LocalDate[]>> ownedPeriods) {
        List<PortalUnitAccount> result = new ArrayList<>();
        for (UnitAccount a : communities.unitAccounts(communityId)) {
            List<LocalDate[]> periods = ownedPeriods.get(a.unitId());
            if (periods == null || periods.stream().noneMatch(p -> overlaps(p, a.validFrom(), a.validTo()))) {
                continue;
            }
            result.add(new PortalUnitAccount(a.id(), a.unitId(), a.unitName(), a.reference(), a.validFrom(),
                    a.validTo(), ledger.account(a.id()).balance()));
        }
        return result;
    }

    /**
     * The owner's unit accounts for the portal start page (requirement 215, L53): those that are current (no end, or
     * the end is today or later) or still have a balance.
     */
    @Transactional(readOnly = true)
    public List<PortalUnitAccount> openAccounts(long communityId, Map<Long, List<LocalDate[]>> ownedPeriods) {
        LocalDate today = LocalDate.now(clock);
        return accounts(communityId, ownedPeriods).stream()
                .filter(a -> a.validTo() == null || !a.validTo().isBefore(today) || a.balance().signum() != 0)
                .toList();
    }

    /** The first invited meeting that starts now or later (requirement 215, L53); planned ones are not shown. */
    @Transactional(readOnly = true)
    public Optional<PortalMeeting> nextMeeting(long communityId) {
        OffsetDateTime now = OffsetDateTime.now(clock);
        return meetings.meetings(communityId).stream()
                .filter(m -> m.status() == MeetingStatus.INVITED && !m.startsAt().isBefore(now))
                .min(Comparator.comparing(MeetingRepository.Meeting::startsAt))
                .map(m -> new PortalMeeting(m.id(), m.startsAt(), m.place(), m.status().name(),
                        m.invitationDocumentId(), m.minutesDocumentId(), m.signedMinutesDocumentId()));
    }

    @Transactional(readOnly = true)
    public PortalCommunityView view(long communityId, long contactId, Map<Long, List<LocalDate[]>> ownedPeriods) {
        Community community = communities.community(communityId).orElseThrow();
        Set<Long> unitIds = ownedPeriods.keySet();
        List<PortalUnitAccount> accounts = accounts(communityId, ownedPeriods);

        Optional<Budget> active = communities.budgets(communityId).stream()
                .filter(b -> b.status() == BudgetStatus.ACTIVE).max(Comparator.comparingInt(Budget::year));
        PortalBudget budget = active.map(b -> {
            Map<Long, BigDecimal> monthly = communities.monthlyAmounts(b.id());
            List<PortalBudgetUnit> own = communities.units(community.propertyId(), LocalDate.now(clock)).stream()
                    .filter(u -> unitIds.contains(u.id()) && monthly.containsKey(u.id()))
                    .map(u -> new PortalBudgetUnit(u.name(), monthly.get(u.id()),
                            monthly.get(u.id()).multiply(BigDecimal.valueOf(12))))
                    .toList();
            return new PortalBudget(b.year(), b.activeFrom(), b.resolutionReference(),
                    monthly.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add), own);
        }).orElse(null);

        List<PortalStatement> finals = new ArrayList<>();
        for (var s : statements.statements(communityId)) {
            if (s.status() != Status.FINAL) {
                continue;
            }
            List<PortalUnitStatement> own = new ArrayList<>();
            for (UnitStatement u : statements.unitStatements(s.id())) {
                if (accounts.stream().anyMatch(a -> a.id() == (u.unitAccountId() == null ? -1 : u.unitAccountId()))) {
                    own.add(new PortalUnitStatement(u.unitName(), u.allocatedTotal(), u.advancesDue(), u.settlement(),
                            u.documentId()));
                }
            }
            finals.add(new PortalStatement(s.id(), s.year(), s.resolutionDate(), s.documentId(), own));
        }

        List<PortalMeeting> meetingList = meetings.meetings(communityId).stream()
                .filter(m -> m.status() == MeetingStatus.INVITED || m.status() == MeetingStatus.HELD)
                .map(m -> new PortalMeeting(m.id(), m.startsAt(), m.place(), m.status().name(),
                        m.invitationDocumentId(), m.minutesDocumentId(), m.signedMinutesDocumentId()))
                .toList();
        LocalDate today = LocalDate.now(clock);
        List<PortalBoardMember> board = meetings.board(communityId).stream()
                .filter(m -> m.validTo() == null || !m.validTo().isBefore(today))
                .map(m -> new PortalBoardMember(m.name(), m.chair())).toList();
        return new PortalCommunityView(of(community), accounts, budget, finals, meetingList, board,
                boardMember(communityId, contactId));
    }

    /** The account of a unit account; the caller checked that it is one of the owner's. */
    @Transactional(readOnly = true)
    public UnitAccountLedger.Account account(long unitAccountId) {
        return ledger.account(unitAccountId);
    }

    @Transactional(readOnly = true)
    public List<PortalResolution> register(long communityId) {
        return meetings.resolutions(communityId, null).stream()
                .map(r -> new PortalResolution(r.number(), r.resolvedOn(), r.kind().name(), r.title(), r.wording(),
                        r.result().name(), r.voteSummary(), r.annotations().stream()
                                .map(a -> a.date() + " " + a.kind().name() + ": " + a.text()).toList()))
                .toList();
    }

    /** Bills and bank transactions of the year, for members of the advisory board (§ 29 (2) WEG). */
    @Transactional(readOnly = true)
    public PortalAudit audit(long communityId, int year) {
        Community community = communities.community(communityId).orElseThrow();
        LocalDate from = LocalDate.of(year, 1, 1);
        LocalDate to = LocalDate.of(year, 12, 31);
        List<PortalBill> bills = accounting.bills(community.propertyId(), from, to).stream()
                .filter(b -> b.paidDate() != null && !b.paidDate().isAfter(to))
                .map(b -> new PortalBill(b.paidDate(), b.costTypeName(), b.vendorName(), b.invoiceNumber(), b.gross(),
                        b.documentId()))
                .toList();
        List<Long> accountIds = statements.bankAccounts(communityId).stream().map(BankAccount::bankAccountId)
                .toList();
        return new PortalAudit(year, bills, accountIds.isEmpty() ? List.of()
                : accounting.transactions(accountIds, from, to));
    }

    private static boolean overlaps(LocalDate[] owned, LocalDate from, LocalDate to) {
        LocalDate ownedFrom = owned[0];
        LocalDate ownedTo = owned[1];
        return (ownedFrom == null || to == null || !ownedFrom.isAfter(to))
                && (ownedTo == null || !ownedTo.isBefore(from));
    }

    private static PortalCommunity of(Community c) {
        return new PortalCommunity(c.id(), c.propertyId(), c.name(), c.propertyName());
    }
}
