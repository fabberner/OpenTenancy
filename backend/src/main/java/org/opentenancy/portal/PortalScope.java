package org.opentenancy.portal;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.opentenancy.condominium.PortalCommunityQuery;
import org.opentenancy.condominium.PortalCommunityQuery.PortalCommunity;
import org.opentenancy.property.PortalOwnershipQuery;
import org.opentenancy.property.PortalOwnershipQuery.PortalOwnership;

import org.opentenancy.documents.PortalDocumentScope;
import org.opentenancy.shared.time.BusinessDays;
import org.opentenancy.tenancy.PortalLeaseQuery;
import org.opentenancy.tenancy.PortalLeaseQuery.PortalUnit;
import org.opentenancy.tickets.PortalTickets;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

/**
 * What a portal user may see (ADR-019), computed from the contact's relations on every request: the leases where the
 * contact is a tenant, the tickets they reported, their ownerships and the WEG communities of their properties, and
 * for documents also the properties and units of their leases and ownerships.
 * Every portal endpoint goes through here; IDs outside the scope are answered with 404 (nothing is revealed).
 */
@Component
class PortalScope {

    private final PortalLeaseQuery leases;
    private final PortalTickets tickets;
    private final PortalOwnershipQuery ownerships;
    private final PortalCommunityQuery communities;

    PortalScope(PortalLeaseQuery leases, PortalTickets tickets, PortalOwnershipQuery ownerships,
            PortalCommunityQuery communities) {
        this.leases = leases;
        this.tickets = tickets;
        this.ownerships = ownerships;
        this.communities = communities;
    }

    /**
     * The portal user of the request: the leases where they are a tenant and their ownerships (current and former,
     * requirement 032).
     */
    record Scope(long portalAccountId, long contactId, Set<Long> leaseIds, List<PortalOwnership> ownerships) {

        Scope {
            leaseIds = Set.copyOf(leaseIds);
            ownerships = List.copyOf(ownerships);
        }

        Scope(long portalAccountId, long contactId, Set<Long> leaseIds) {
            this(portalAccountId, contactId, leaseIds, List.of());
        }

        void requireLease(long leaseId) {
            if (!leaseIds.contains(leaseId)) {
                throw notFound();
            }
        }

        Set<Long> ownedPropertyIds() {
            Set<Long> ids = new HashSet<>();
            ownerships.forEach(o -> ids.add(o.propertyId()));
            return ids;
        }

        /** The units of the property the contact owns or owned, each with the periods {from, to}. */
        Map<Long, List<LocalDate[]>> ownedPeriods(long propertyId) {
            Map<Long, List<LocalDate[]>> periods = new LinkedHashMap<>();
            ownerships.stream().filter(o -> o.propertyId() == propertyId && o.unitId() != null)
                    .forEach(o -> periods.computeIfAbsent(o.unitId(), k -> new ArrayList<>())
                            .add(new LocalDate[] {o.validFrom(), o.validTo()}));
            return periods;
        }
    }

    Scope of(PortalAuthentication authentication) {
        return new Scope(authentication.portalAccountId(), authentication.contactId(),
                leases.tenantLeaseIds(authentication.contactId()), ownerships.ownerships(authentication.contactId()));
    }

    /** The WEG communities on the properties the contact owns (a share of). */
    List<PortalCommunity> communities(Scope scope) {
        return communities.communities(scope.ownedPropertyIds());
    }

    /** A community of the scope; others are not found. */
    PortalCommunity requireCommunity(Scope scope, long communityId) {
        return communities(scope).stream().filter(c -> c.id() == communityId).findFirst()
                .orElseThrow(PortalScope::notFound);
    }

    /** Documents of the leases, the contact, the reported tickets and the leases' properties and units. */
    PortalDocumentScope documents(Scope scope) {
        LocalDate today = BusinessDays.today();
        List<PortalDocumentScope.Rented> rented = leases.leases(scope.leaseIds()).stream()
                .map(lease -> new PortalDocumentScope.Rented(lease.propertyId(),
                        lease.units().stream().map(PortalUnit::unitId).collect(Collectors.toSet()),
                        lease.endDate() != null && lease.endDate().isBefore(today) ? lease.endDate() : null))
                .toList();
        List<PortalDocumentScope.Owned> owned = scope.ownerships().stream()
                .filter(o -> o.validFrom() == null || !o.validFrom().isAfter(today))
                .map(o -> new PortalDocumentScope.Owned(o.propertyId(), o.unitId(), o.validFrom(), o.validTo()))
                .toList();
        Set<Long> board = new HashSet<>();
        communities(scope).stream().filter(c -> communities.boardMember(c.id(), scope.contactId()))
                .forEach(c -> board.add(c.propertyId()));
        return new PortalDocumentScope(scope.leaseIds(), scope.contactId(), tickets.idsReportedBy(scope.contactId()),
                rented, owned, board);
    }

    static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND);
    }
}
