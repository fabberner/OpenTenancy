package org.opentenancy.portal;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;

import org.opentenancy.accounting.OwnerDevelopment;
import org.opentenancy.organization.OrganizationNames;
import org.opentenancy.reports.OwnerReports;
import org.opentenancy.reports.OwnerReports.OwnedUnit;
import org.opentenancy.reports.OwnerReports.UnitYear;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * The page "Development" of the owner portal (requirement 073, decision 233): only for owners of rented units and
 * only if the organization shows charts; everything else is not found. The scope is the portal user's own contact.
 */
@Service
@Transactional(readOnly = true)
class PortalDevelopmentService {

    private final PortalScope scopes;
    private final OwnerDevelopment development;
    private final OwnerReports reports;
    private final OrganizationNames organizations;
    private final Clock clock;

    PortalDevelopmentService(PortalScope scopes, OwnerDevelopment development, OwnerReports reports,
            OrganizationNames organizations, Clock clock) {
        this.scopes = scopes;
        this.development = development;
        this.reports = reports;
        this.organizations = organizations;
        this.clock = clock;
    }

    record Development(List<OwnedUnit> units, OwnerDevelopment.Result finances, List<UnitYear> unitYears) {
    }

    /** Whether the portal user sees the page: the setting is on and they own a rented unit. */
    boolean available(PortalAuthentication authentication) {
        return organizations.ownerPortalCharts(authentication.tenantId())
                && rentedUnits(scopes.of(authentication).contactId()).stream().findAny().isPresent();
    }

    Development of(PortalAuthentication authentication, Long unitId) {
        if (!organizations.ownerPortalCharts(authentication.tenantId())) {
            throw notFound();
        }
        long contactId = scopes.of(authentication).contactId();
        List<OwnedUnit> units = rentedUnits(contactId);
        if (units.isEmpty() || unitId != null && units.stream().noneMatch(u -> u.unitId() == unitId)) {
            throw notFound();
        }
        LocalDate today = LocalDate.now(clock);
        return new Development(units, development.of(contactId, unitId, today),
                reports.years(contactId, unitId, today));
    }

    private List<OwnedUnit> rentedUnits(long contactId) {
        return reports.units(contactId, LocalDate.now(clock)).stream().filter(OwnedUnit::rented).toList();
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND);
    }
}
