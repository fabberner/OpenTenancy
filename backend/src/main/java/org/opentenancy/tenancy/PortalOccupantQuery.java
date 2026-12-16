package org.opentenancy.tenancy;

import java.time.LocalDate;
import java.util.List;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** The co-residents not moved out, for the portal (requirement 061); the caller checks the lease. */
@Component
public class PortalOccupantQuery {

    private final OccupantService occupants;

    PortalOccupantQuery(OccupantService occupants) {
        this.occupants = occupants;
    }

    /** A co-resident; personal data of the tenant's household. */
    public record PortalOccupant(long id, String firstName, String lastName, String relationship,
            LocalDate movedInOn) {

        @Override
        public String toString() {
            return "PortalOccupant[id=" + id + ", redacted]";
        }
    }

    @Transactional(readOnly = true)
    public List<PortalOccupant> current(long leaseId) {
        return occupants.overview(leaseId).occupants().stream().filter(o -> o.movedOutOn() == null)
                .map(o -> new PortalOccupant(o.id(), o.firstName(), o.lastName(), o.relationship(), o.movedInOn()))
                .toList();
    }
}
