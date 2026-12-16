package org.opentenancy.portal;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;

import org.opentenancy.accounting.PortalOwnerStatements.PortalOwnerStatement;
import org.opentenancy.accounting.PortalOwnerStatements;
import org.opentenancy.accounting.UnitAccountLedger;
import org.opentenancy.condominium.PortalCommunityQuery.PortalAudit;
import org.opentenancy.condominium.PortalCommunityQuery.PortalCommunity;
import org.opentenancy.condominium.PortalCommunityQuery.PortalCommunityView;
import org.opentenancy.condominium.PortalCommunityQuery.PortalResolution;
import org.opentenancy.condominium.PortalCommunityQuery.PortalUnitAccount;
import org.opentenancy.condominium.PortalCommunityQuery;
import org.opentenancy.portal.PortalScope.Scope;
import org.opentenancy.property.PortalOwnershipQuery.PendingSubsidyEnd;
import org.opentenancy.property.PortalOwnershipQuery.PortalOwnership;
import org.opentenancy.property.PortalOwnershipQuery;
import org.opentenancy.property.PortalOwnershipQuery.PortalUnit;
import org.opentenancy.property.SubsidyEnds;
import org.opentenancy.tenancy.UnitOccupancyQuery;
import org.opentenancy.tenancy.UnitOccupancyQuery.OccupancyState;
import org.opentenancy.tickets.PortalTickets;
import org.opentenancy.tickets.PortalTickets.PortalTicket;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The owner portal (requirement 032, decision 116): properties and units of the owner, final owner statements, and
 * per WEG community their unit accounts, budget, statements, meetings and register; bills and bank transactions for
 * members of the advisory board. Everything starts from the {@link Scope} of the request.
 */
@Service
class PortalOwnerService {

    private final PortalScope scopes;
    private final PortalOwnerStatements ownerStatements;
    private final PortalCommunityQuery communities;
    private final Clock clock;

    private final UnitOccupancyQuery occupancy;
    private final PortalTickets tickets;
    private final PortalOwnershipQuery ownerships;
    private final SubsidyEnds subsidyEnds;

    PortalOwnerService(PortalScope scopes, PortalOwnerStatements ownerStatements, PortalCommunityQuery communities,
            PortalOwnershipQuery ownerships, SubsidyEnds subsidyEnds, UnitOccupancyQuery occupancy,
            PortalTickets tickets, Clock clock) {
        this.occupancy = occupancy;
        this.tickets = tickets;
        this.ownerships = ownerships;
        this.subsidyEnds = subsidyEnds;
        this.scopes = scopes;
        this.ownerStatements = ownerStatements;
        this.communities = communities;
        this.clock = clock;
    }

    /**
     * A unit page for its owners (requirement 058, decision 167): master data and the own shares; for current owners
     * also whether the unit is let and its tickets (status only, no tenant names). Owners of the whole property see
     * each of its units.
     */
    record UnitView(PortalUnit unit, List<PortalOwnership> shares, boolean current, OccupancyState occupancy,
            List<PortalTicket> tickets) {
    }

    @Transactional(readOnly = true)
    UnitView unit(PortalAuthentication authentication, long unitId) {
        PortalUnit unit = ownerships.unit(unitId).orElseThrow(PortalScope::notFound);
        LocalDate today = LocalDate.now(clock);
        List<PortalOwnership> shares = scopes.of(authentication).ownerships().stream()
                .filter(o -> o.unitId() == null ? o.propertyId() == unit.propertyId() : o.unitId() == unitId)
                .toList();
        if (shares.isEmpty()) {
            throw PortalScope.notFound();
        }
        boolean current = shares.stream().anyMatch(o -> o.validTo() == null || !o.validTo().isBefore(today));
        return current
                ? new UnitView(unit, shares, true, occupancy.state(unitId), tickets.ofUnit(unitId))
                : new UnitView(unit, shares, false, null, List.of());
    }

    /** The units of a property the portal user owns as a whole (or a share of the whole). */
    @Transactional(readOnly = true)
    List<PortalUnit> unitsOfProperty(PortalAuthentication authentication, long propertyId) {
        boolean wholeOwner = scopes.of(authentication).ownerships().stream()
                .anyMatch(o -> o.unitId() == null && o.propertyId() == propertyId);
        if (!wholeOwner) {
            throw PortalScope.notFound();
        }
        return ownerships.unitsOfProperty(propertyId);
    }

    /** Units of the owner whose subsidy binding ended and waits for confirmation (requirement 048). */
    @Transactional(readOnly = true)
    List<PendingSubsidyEnd> pendingSubsidyEnds(PortalAuthentication authentication) {
        return ownerships.pendingSubsidyEnds(scopes.of(authentication).contactId(), LocalDate.now(clock));
    }

    /** An owner confirms the end or the extension of the binding of one of their units (decision 143). */
    @Transactional
    void confirmSubsidyEnd(PortalAuthentication authentication, long unitId, SubsidyEnds.Confirmation confirmation) {
        boolean own = pendingSubsidyEnds(authentication).stream().anyMatch(p -> p.unitId() == unitId);
        if (!own) {
            throw PortalScope.notFound();
        }
        subsidyEnds.confirmByOwner(unitId, confirmation, authentication.portalAccountId());
    }

    /** A community of the owner and whether they are on its advisory board. */
    /**
     * A community with the owner's open unit accounts and the next invited meeting, if any (requirement 215).
     */
    record CommunityEntry(PortalCommunity community, boolean boardMember, List<PortalUnitAccount> accounts,
            PortalCommunityQuery.PortalMeeting nextMeeting) {
    }

    @Transactional(readOnly = true)
    List<PortalOwnership> properties(PortalAuthentication authentication) {
        return scopes.of(authentication).ownerships();
    }

    @Transactional(readOnly = true)
    List<PortalOwnerStatement> ownerStatements(PortalAuthentication authentication) {
        return ownerStatements.finals(scopes.of(authentication).contactId());
    }

    @Transactional
    byte[] ownerStatementLetter(PortalAuthentication authentication, long shareId) {
        return ownerStatements.letter(shareId, scopes.of(authentication).contactId())
                .orElseThrow(PortalScope::notFound);
    }

    @Transactional(readOnly = true)
    List<CommunityEntry> communities(PortalAuthentication authentication) {
        Scope scope = scopes.of(authentication);
        return scopes.communities(scope).stream()
                .map(c -> new CommunityEntry(c, communities.boardMember(c.id(), scope.contactId()),
                        communities.openAccounts(c.id(), scope.ownedPeriods(c.propertyId())),
                        communities.nextMeeting(c.id()).orElse(null)))
                .toList();
    }

    @Transactional(readOnly = true)
    PortalCommunityView community(PortalAuthentication authentication, long communityId) {
        Scope scope = scopes.of(authentication);
        PortalCommunity community = scopes.requireCommunity(scope, communityId);
        return communities.view(communityId, scope.contactId(), scope.ownedPeriods(community.propertyId()));
    }

    /** One of the owner's unit accounts; others are not found. */
    @Transactional(readOnly = true)
    UnitAccountLedger.Account unitAccount(PortalAuthentication authentication, long unitAccountId) {
        Scope scope = scopes.of(authentication);
        for (PortalCommunity community : scopes.communities(scope)) {
            List<PortalUnitAccount> own = communities.accounts(community.id(),
                    scope.ownedPeriods(community.propertyId()));
            if (own.stream().anyMatch(a -> a.id() == unitAccountId)) {
                return communities.account(unitAccountId);
            }
        }
        throw PortalScope.notFound();
    }

    @Transactional(readOnly = true)
    List<PortalResolution> resolutions(PortalAuthentication authentication, long communityId) {
        scopes.requireCommunity(scopes.of(authentication), communityId);
        return communities.register(communityId);
    }

    /** Bills and bank transactions of a year, for members of the advisory board only (decision 114). */
    @Transactional(readOnly = true)
    PortalAudit audit(PortalAuthentication authentication, long communityId, Integer year) {
        Scope scope = scopes.of(authentication);
        scopes.requireCommunity(scope, communityId);
        if (!communities.boardMember(communityId, scope.contactId())) {
            throw PortalScope.notFound();
        }
        return communities.audit(communityId, year == null ? LocalDate.now(clock).getYear() - 1 : year);
    }
}
