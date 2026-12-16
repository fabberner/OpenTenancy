package org.opentenancy.tickets;

import static org.assertj.core.api.Assertions.assertThat;

import org.opentenancy.tickets.TicketRepository.ComponentPlace;
import org.junit.jupiter.api.Test;

/** Status machine (decision 56) and component places of tickets (requirement 018). */
class TicketStatusTest {

    @Test
    void ticketsMoveForwardWaitAndReopenButNeverReturnToNew() {
        assertThat(TicketStatus.NEW.next()).containsExactlyInAnyOrder(TicketStatus.IN_PROGRESS, TicketStatus.WAITING,
                TicketStatus.DONE, TicketStatus.CANCELLED);
        assertThat(TicketStatus.IN_PROGRESS.canChangeTo(TicketStatus.WAITING)).isTrue();
        assertThat(TicketStatus.WAITING.canChangeTo(TicketStatus.IN_PROGRESS)).isTrue();
        assertThat(TicketStatus.IN_PROGRESS.canChangeTo(TicketStatus.NEW)).isFalse();
        assertThat(TicketStatus.IN_PROGRESS.canChangeTo(TicketStatus.IN_PROGRESS)).isFalse();
        assertThat(TicketStatus.DONE.next()).containsExactly(TicketStatus.IN_PROGRESS);
        assertThat(TicketStatus.CANCELLED.next()).containsExactly(TicketStatus.IN_PROGRESS);
        assertThat(TicketStatus.DONE.canChangeTo(TicketStatus.CANCELLED)).isFalse();
        assertThat(TicketStatus.CANCELLED.isClosed()).isTrue();
        assertThat(TicketStatus.WAITING.isClosed()).isFalse();
    }

    @Test
    void componentsFitTheirBuildingTheirUnitAndUnitsOfTheirBuilding() {
        ComponentPlace heating = new ComponentPlace(1, null);
        ComponentPlace window = new ComponentPlace(1, 10L);

        // Without place every component of the property fits.
        assertThat(TicketService.componentFits(heating, null, null, null)).isTrue();
        // Building tickets: components of the building and of its units.
        assertThat(TicketService.componentFits(heating, 1L, null, null)).isTrue();
        assertThat(TicketService.componentFits(window, 1L, null, null)).isTrue();
        assertThat(TicketService.componentFits(heating, 2L, null, null)).isFalse();
        // Unit tickets: components of the unit and of the unit's building, not of other units.
        assertThat(TicketService.componentFits(window, null, 10L, 1L)).isTrue();
        assertThat(TicketService.componentFits(heating, null, 10L, 1L)).isTrue();
        assertThat(TicketService.componentFits(window, null, 11L, 1L)).isFalse();
        assertThat(TicketService.componentFits(heating, null, 20L, 2L)).isFalse();
    }
}
