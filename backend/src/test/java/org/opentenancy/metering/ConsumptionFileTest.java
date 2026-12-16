package org.opentenancy.metering;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.YearMonth;

import org.opentenancy.metering.MeteringRepository.FileProfile;
import org.opentenancy.shared.importing.ImportTable;
import org.junit.jupiter.api.Test;

/** Consumption files of metering companies without web service (requirement 183, decision 522). */
class ConsumptionFileTest {

    private static final FileProfile PROFILE = new FileProfile("Liegenschaft", "Nutzeinheit", "Monat", "Dienst",
            "Verbrauch", "Einheit", "Durchschnitt");

    @Test
    void readsGermanAndEnglishSpellings() {
        ImportTable table = ImportTable.readCsv("""
                Liegenschaft;Nutzeinheit;Monat;Dienst;Verbrauch;Einheit;Durchschnitt
                4711;0001;11/2026;Heizung;1.234,5;kWh;1.100
                4711;0001;2026-11;Warmwasser;80,2;KWH;
                4711;0002;01.11.2026;Kaltwasser;3,25;m³;3,5
                4711;0002;2026-11-30;HCU-Test;84;Einheiten;
                4711;;2026-11;Heizung;10;kWh;
                4711;0003;13/2026;Heizung;10;kWh;
                4711;0003;2026-11;Heizung;-5;kWh;
                """);

        ConsumptionFile.Parsed parsed = ConsumptionFile.parse(table, PROFILE);

        assertThat(parsed.rows()).hasSize(3);
        ConsumptionFile.Row heating = parsed.rows().getFirst();
        assertThat(heating.period()).isEqualTo(YearMonth.of(2026, 11));
        assertThat(heating.service()).isEqualTo(MeteredService.HEATING);
        assertThat(heating.amount()).isEqualByComparingTo("1234.5");
        assertThat(heating.benchmark()).isEqualByComparingTo("1100");
        assertThat(parsed.rows().get(1).benchmark()).isNull();
        assertThat(parsed.rows().get(2).unitOfMeasure()).isEqualTo(UnitOfMeasure.M3);
        assertThat(parsed.problems()).extracting(ConsumptionFile.Problem::row, ConsumptionFile.Problem::code)
                .containsExactly(org.assertj.core.groups.Tuple.tuple(4, "SERVICE"),
                        org.assertj.core.groups.Tuple.tuple(5, "UNIT_MISSING"),
                        org.assertj.core.groups.Tuple.tuple(6, "MONTH"),
                        org.assertj.core.groups.Tuple.tuple(7, "AMOUNT"));
    }

    @Test
    void anUnknownColumnIsRefused() {
        ImportTable table = ImportTable.readCsv("A;B\n1;2\n");
        assertThatThrownBy(() -> ConsumptionFile.parse(table, PROFILE)).isInstanceOf(IllegalArgumentException.class);
        assertThat(ConsumptionFile.decimal("1,234.5")).isEqualByComparingTo("1234.5");
        assertThat(ConsumptionFile.month("2026.3")).isEqualTo(YearMonth.of(2026, 3));
        assertThat(ConsumptionFile.month("x")).isNull();
        assertThat(ConsumptionFile.decimal("1.5")).isEqualByComparingTo("1.5");
    }
}
