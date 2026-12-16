package org.opentenancy.communication;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.opentenancy.communication.CircularAudience.Channel;
import org.opentenancy.communication.CircularAudience.LeaseCandidate;
import org.opentenancy.communication.CircularAudience.OwnerCandidate;
import org.opentenancy.communication.CircularAudience.Reach;
import org.opentenancy.communication.CircularAudience.Scope;
import org.junit.jupiter.api.Test;

class CircularAudienceTest {

    private static final LocalDate DAY = LocalDate.of(2027, 1, 12);
    private static final Scope WHOLE = new Scope(Set.of(), Set.of());

    // Lease 1: building 10, unit 100, running. Lease 2: building 20, unit 200, running.
    // Lease 3: ended the day before. Lease 4: starts the day after. Lease 5: not activated.
    // Lease 6: ends on the day (still running). Lease 7: starts on the day.
    private static final List<LeaseCandidate> LEASES = List.of(
            lease(1, true, LocalDate.of(2020, 1, 1), null, 100, 10),
            lease(2, true, LocalDate.of(2021, 5, 1), null, 200, 20),
            lease(3, true, LocalDate.of(2019, 1, 1), DAY.minusDays(1), 101, 10),
            lease(4, true, DAY.plusDays(1), null, 102, 10),
            lease(5, false, LocalDate.of(2020, 1, 1), null, 103, 10),
            lease(6, true, LocalDate.of(2020, 1, 1), DAY, 201, 20),
            lease(7, true, DAY, null, 104, 10));

    private static LeaseCandidate lease(long id, boolean activated, LocalDate start, LocalDate end, long unit,
            long building) {
        return new LeaseCandidate(id, activated, start, end, Set.of(unit), Set.of(building));
    }

    @Test
    void takesActivatedLeasesRunningOnTheDate() {
        assertThat(CircularAudience.leases(LEASES, DAY, WHOLE)).containsExactly(1L, 2L, 6L, 7L);
    }

    @Test
    void scopeByBuildingKeepsItsLeases() {
        assertThat(CircularAudience.leases(LEASES, DAY, new Scope(Set.of(20L), Set.of()))).containsExactly(2L, 6L);
    }

    @Test
    void scopeByUnitKeepsItsLeasesAndAddsToBuildings() {
        assertThat(CircularAudience.leases(LEASES, DAY, new Scope(Set.of(), Set.of(104L)))).containsExactly(7L);
        assertThat(CircularAudience.leases(LEASES, DAY, new Scope(Set.of(20L), Set.of(100L))))
                .containsExactly(1L, 2L, 6L);
    }

    @Test
    void ownersOnTheDateOnceEachWholePropertyOwnersAlwaysInside() {
        List<OwnerCandidate> owners = List.of(
                new OwnerCandidate(50, 100L, 10L, null, null),
                new OwnerCandidate(50, 200L, 20L, null, null),
                new OwnerCandidate(51, 200L, 20L, LocalDate.of(2020, 1, 1), DAY.minusDays(1)),
                new OwnerCandidate(52, 201L, 20L, DAY, null),
                new OwnerCandidate(53, null, null, null, null));
        assertThat(CircularAudience.owners(owners, DAY, WHOLE)).containsExactly(50L, 52L, 53L);
        assertThat(CircularAudience.owners(owners, DAY, new Scope(Set.of(10L), Set.of()))).containsExactly(50L, 53L);
        assertThat(CircularAudience.owners(owners, DAY, new Scope(Set.of(), Set.of(201L)))).containsExactly(52L, 53L);
    }

    @Test
    void letterOnlyWhenNoChosenElectronicChannelReaches() {
        Set<Channel> all = EnumSet.of(Channel.PORTAL, Channel.EMAIL, Channel.LETTER, Channel.NOTICE);
        assertThat(CircularAudience.channels(all, new Reach(true, true)))
                .containsExactlyInAnyOrder(Channel.PORTAL, Channel.EMAIL);
        assertThat(CircularAudience.channels(all, new Reach(true, false))).containsExactly(Channel.EMAIL);
        assertThat(CircularAudience.channels(all, new Reach(false, true))).containsExactly(Channel.PORTAL);
        assertThat(CircularAudience.channels(all, new Reach(false, false))).containsExactly(Channel.LETTER);
        // Email not chosen: a household with email but no portal gets the letter.
        assertThat(CircularAudience.channels(EnumSet.of(Channel.PORTAL, Channel.LETTER), new Reach(true, false)))
                .containsExactly(Channel.LETTER);
        // No letter chosen: nothing.
        assertThat(CircularAudience.channels(EnumSet.of(Channel.EMAIL, Channel.NOTICE), new Reach(false, true)))
                .isEmpty();
    }

    @Test
    void noticeBuildingsFollowTheScope() {
        Map<Long, Long> buildingOfUnit = Map.of(100L, 10L, 200L, 20L, 300L, 30L);
        List<Long> all = List.of(10L, 20L, 30L);
        assertThat(CircularAudience.noticeBuildings(WHOLE, buildingOfUnit, all)).containsExactly(10L, 20L, 30L);
        assertThat(CircularAudience.noticeBuildings(new Scope(Set.of(30L), Set.of(100L)), buildingOfUnit, all))
                .containsExactly(10L, 30L);
    }
}
