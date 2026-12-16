package org.opentenancy.metering;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.Optional;

import org.junit.jupiter.api.Test;

/** The months the nightly job looks at: data may arrive up to two months late (requirement 208). */
class ConsumptionPeriodsTest {

    private final MeteringRepository repository = mock(MeteringRepository.class);
    private final ConsumptionInformationService service = new ConsumptionInformationService(repository, null, null,
            null, null, null, null, Clock.fixed(Instant.parse("2026-12-14T07:00:00Z"), ZoneId.of("Europe/Berlin")));

    @Test
    void lateDataCountsFromTheFirstInformationOn() {
        when(repository.firstInformation()).thenReturn(Optional.of(YearMonth.of(2026, 10)));
        assertThat(service.openPeriods()).containsExactly(YearMonth.of(2026, 10), YearMonth.of(2026, 11));
        when(repository.firstInformation()).thenReturn(Optional.of(YearMonth.of(2025, 1)));
        assertThat(service.openPeriods()).containsExactly(YearMonth.of(2026, 9), YearMonth.of(2026, 10),
                YearMonth.of(2026, 11));
    }

    @Test
    void theFirstInformationIsAboutThePreviousMonthOnly() {
        when(repository.firstInformation()).thenReturn(Optional.empty());
        assertThat(service.openPeriods()).containsExactly(YearMonth.of(2026, 11));
    }
}
