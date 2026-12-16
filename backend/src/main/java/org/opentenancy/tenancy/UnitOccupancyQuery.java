package org.opentenancy.tenancy;

import java.time.LocalDate;

import org.springframework.stereotype.Component;

/** Whether a unit is let today, for other modules such as the owner portal (requirement 058); no tenant data. */
@Component
public class UnitOccupancyQuery {

    private final LeaseService leases;

    UnitOccupancyQuery(LeaseService leases) {
        this.leases = leases;
    }

    /** Let today, or vacant since a day (null: never let) and let again from a day. */
    public record OccupancyState(boolean let, LocalDate vacantSince, LocalDate letFrom) {
    }

    public OccupancyState state(long unitId) {
        OccupancyTimeline.State s = leases.occupancyOfUnit(unitId).timeline().state();
        return new OccupancyState(s.let(), s.vacantSince(), s.letFrom());
    }
}
