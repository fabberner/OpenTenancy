package org.opentenancy.tenancy;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * The WBS check of a lease of subsidized apartments (requirement 048, decisions 140-142): pure rules on facts, so
 * that the reference cases of `phase-8.md` are unit tests. A failed check is a warning, never a block.
 */
final class SubsidyCheck {

    private SubsidyCheck() {
    }

    enum Warning {
        /** No lease party has a WBS. */
        WBS_MISSING,
        /** No WBS of a party is valid on the check date. */
        WBS_NOT_VALID,
        /** The household of the WBS is smaller than the persons of the lease. */
        WBS_HOUSEHOLD_TOO_SMALL,
        /** A subsidized unit has more rooms or more area than the WBS allows. */
        WBS_UNIT_TOO_LARGE
    }

    /** A subsidized apartment of the lease. */
    record SubsidizedUnit(BigDecimal rooms, BigDecimal areaSqm, LocalDate bindingUntil) {
    }

    /** The details of a WBS of a lease party. */
    record Wbs(LocalDate issuedOn, LocalDate validUntil, int householdSize, BigDecimal maxRooms,
            BigDecimal maxAreaSqm) {
    }

    /**
     * The facts of a lease: its subsidized units, the check date (contract date, otherwise the start), the start
     * (only leases that start while the binding runs are checked), the persons at the check date, the WBS of all
     * parties and whether the housing office granted an exemption.
     */
    record Facts(List<SubsidizedUnit> units, LocalDate checkDate, LocalDate startDate, int persons, List<Wbs> wbs,
            boolean exempted) {
    }

    static List<Warning> check(Facts facts) {
        List<SubsidizedUnit> units = facts.units().stream()
                .filter(u -> u.bindingUntil() != null && !u.bindingUntil().isBefore(facts.startDate()))
                .toList();
        if (facts.exempted() || units.isEmpty()) {
            return List.of();
        }
        if (facts.wbs().isEmpty()) {
            return List.of(Warning.WBS_MISSING);
        }
        List<Wbs> valid = facts.wbs().stream().filter(w -> validOn(w, facts.checkDate())).toList();
        if (valid.isEmpty()) {
            return List.of(Warning.WBS_NOT_VALID);
        }
        // One fitting WBS of any party is enough; otherwise the problems of the best one are reported.
        List<Warning> best = null;
        for (Wbs wbs : valid) {
            List<Warning> warnings = new ArrayList<>();
            if (wbs.householdSize() < facts.persons()) {
                warnings.add(Warning.WBS_HOUSEHOLD_TOO_SMALL);
            }
            if (units.stream().anyMatch(u -> tooLarge(u, wbs))) {
                warnings.add(Warning.WBS_UNIT_TOO_LARGE);
            }
            if (best == null || warnings.size() < best.size()) {
                best = warnings;
            }
        }
        return List.copyOf(best);
    }

    private static boolean validOn(Wbs wbs, LocalDate day) {
        return (wbs.issuedOn() == null || !wbs.issuedOn().isAfter(day)) && !wbs.validUntil().isBefore(day);
    }

    /** Rooms or area above what the WBS allows; a limit not stated is not checked. */
    private static boolean tooLarge(SubsidizedUnit unit, Wbs wbs) {
        boolean rooms = wbs.maxRooms() != null && unit.rooms() != null && unit.rooms().compareTo(wbs.maxRooms()) > 0;
        boolean area = wbs.maxAreaSqm() != null && unit.areaSqm() != null
                && unit.areaSqm().compareTo(wbs.maxAreaSqm()) > 0;
        return rooms || area;
    }
}
