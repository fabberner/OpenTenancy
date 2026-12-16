package org.opentenancy.tenancy;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;

import org.opentenancy.jurisdiction.Jurisdiction;
import org.opentenancy.jurisdiction.LegalArea;
import org.opentenancy.tenancy.LeasePartsRepository.VersionedDeposit;

/** A lease with all its parts, as shown on the lease page. */
record LeaseDetails(Lease lease, List<LeaseUnit> units, List<LeaseParty> parties, List<RentTerm> rentTerms,
        VersionedDeposit deposit, List<OccupancyPeriod> occupancy, Jurisdiction jurisdiction) {

    private static final BigDecimal DEPOSIT_CAP_MONTHS = BigDecimal.valueOf(3);
    private static final List<String> AREA_UNIT_TYPES = List.of("APARTMENT", "COMMERCIAL");

    LeaseDetails {
        units = List.copyOf(units);
        parties = List.copyOf(parties);
        rentTerms = List.copyOf(rentTerms);
        occupancy = List.copyOf(occupancy);
    }

    /** A lease of a property in Germany. */
    LeaseDetails(Lease lease, List<LeaseUnit> units, List<LeaseParty> parties, List<RentTerm> rentTerms,
            VersionedDeposit deposit, List<OccupancyPeriod> occupancy) {
        this(lease, units, parties, rentTerms, deposit, occupancy, Jurisdiction.DE);
    }

    /**
     * Residential deposits may not exceed three monthly base rents (§ 551 BGB, decision 21): a warning only. The base
     * rent of the initial term is the reference. Not checked outside Germany (requirement 064).
     */
    boolean depositAboveLimit() {
        if (deposit == null || lease.data().usage() != LeaseUsage.RESIDENTIAL || rentTerms.isEmpty()
                || !jurisdiction.covers(LegalArea.DEPOSIT)) {
            return false;
        }
        BigDecimal baseRent = rentTerms.getFirst().amountOf(RentComponentType.BASE_RENT);
        return deposit.deposit().amount().compareTo(baseRent.multiply(DEPOSIT_CAP_MONTHS)) > 0;
    }

    /** An activated lease running today without a tenant valid today. */
    boolean noCurrentTenant(LocalDate today) {
        return lease.activated() && lease.covers(today) && parties.stream()
                .noneMatch(p -> p.role() == PartyRole.TENANT && p.validOn(today));
    }

    /** The term valid today, before the start the first and after the end the last one. */
    RentTerm currentTerm(LocalDate today) {
        if (rentTerms.isEmpty()) {
            return null;
        }
        return rentTerms.stream().filter(t -> t.validOn(today)).findFirst()
                .orElse(rentTerms.getFirst().validFrom().isAfter(today) ? rentTerms.getFirst() : rentTerms.getLast());
    }

    /** Base rent of the current term per m² of the apartments and commercial units; empty without area. */
    BigDecimal baseRentPerSqm(LocalDate today) {
        RentTerm term = currentTerm(today);
        BigDecimal area = units.stream().filter(u -> AREA_UNIT_TYPES.contains(u.type()) && u.areaSqm() != null)
                .map(LeaseUnit::areaSqm).reduce(BigDecimal.ZERO, BigDecimal::add);
        if (term == null || area.signum() == 0) {
            return null;
        }
        return term.amountOf(RentComponentType.BASE_RENT).divide(area, 2, RoundingMode.HALF_UP);
    }
}
