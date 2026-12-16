package org.opentenancy.communication;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Who gets a circular (requirement 178, decisions 488, 489). Pure, no I/O: the households are the activated leases of
 * the property running on the reference date and, when chosen, the owners on that date; a scope of buildings or units
 * keeps the households living there. Each household gets the chosen electronic channels it can be reached by and a
 * letter only when none of them reaches it.
 */
final class CircularAudience {

    private CircularAudience() {
    }

    enum Channel {
        PORTAL,
        EMAIL,
        LETTER,
        NOTICE
    }

    /** A lease of the property with its units and their buildings. */
    record LeaseCandidate(long leaseId, boolean activated, LocalDate start, LocalDate end, Set<Long> unitIds,
            Set<Long> buildingIds) {
    }

    /** An ownership of the property; without unit it covers the whole property. */
    record OwnerCandidate(long contactId, Long unitId, Long buildingId, LocalDate validFrom, LocalDate validTo) {
    }

    /** The chosen buildings and units; both empty means the whole property. */
    record Scope(Set<Long> buildingIds, Set<Long> unitIds) {

        Scope {
            buildingIds = Set.copyOf(buildingIds);
            unitIds = Set.copyOf(unitIds);
        }

        boolean whole() {
            return buildingIds.isEmpty() && unitIds.isEmpty();
        }

        boolean covers(Collection<Long> units, Collection<Long> buildings) {
            return whole() || units.stream().anyMatch(unitIds::contains)
                    || buildings.stream().anyMatch(buildingIds::contains);
        }
    }

    /** The leases running on the date inside the scope, in the order given. */
    static List<Long> leases(List<LeaseCandidate> candidates, LocalDate date, Scope scope) {
        return candidates.stream()
                .filter(c -> c.activated() && !c.start().isAfter(date) && (c.end() == null || !c.end().isBefore(date)))
                .filter(c -> scope.covers(c.unitIds(), c.buildingIds()))
                .map(LeaseCandidate::leaseId).toList();
    }

    /** The owners on the date inside the scope, each once; an owner of the whole property is always inside. */
    static List<Long> owners(List<OwnerCandidate> candidates, LocalDate date, Scope scope) {
        return candidates.stream()
                .filter(o -> (o.validFrom() == null || !o.validFrom().isAfter(date))
                        && (o.validTo() == null || !o.validTo().isBefore(date)))
                .filter(o -> o.unitId() == null || scope.covers(List.of(o.unitId()),
                        o.buildingId() == null ? List.of() : List.of(o.buildingId())))
                .map(OwnerCandidate::contactId).distinct().toList();
    }

    /** How a household can be reached. */
    record Reach(boolean email, boolean portal) {
    }

    /**
     * The channels of one household: portal and email when chosen and possible; a letter when chosen and neither
     * electronic channel reaches it (decision 489).
     */
    static Set<Channel> channels(Set<Channel> chosen, Reach reach) {
        Set<Channel> channels = EnumSet.noneOf(Channel.class);
        if (chosen.contains(Channel.PORTAL) && reach.portal()) {
            channels.add(Channel.PORTAL);
        }
        if (chosen.contains(Channel.EMAIL) && reach.email()) {
            channels.add(Channel.EMAIL);
        }
        if (chosen.contains(Channel.LETTER) && channels.isEmpty()) {
            channels.add(Channel.LETTER);
        }
        return channels;
    }

    /** The buildings for the stairwell notices: the chosen ones, those of the chosen units, else all. */
    static List<Long> noticeBuildings(Scope scope, Map<Long, Long> buildingOfUnit, List<Long> allBuildings) {
        if (scope.whole()) {
            return allBuildings;
        }
        Map<Long, Boolean> chosen = new LinkedHashMap<>();
        for (long building : allBuildings) {
            if (scope.buildingIds().contains(building) || scope.unitIds().stream()
                    .anyMatch(unit -> Long.valueOf(building).equals(buildingOfUnit.get(unit)))) {
                chosen.put(building, true);
            }
        }
        return new ArrayList<>(chosen.keySet());
    }
}
