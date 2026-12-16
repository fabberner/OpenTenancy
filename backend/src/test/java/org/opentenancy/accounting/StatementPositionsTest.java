package org.opentenancy.accounting;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.opentenancy.accounting.CostTypeRepository.CostType;
import org.opentenancy.accounting.StatementPositionRepository.Position;
import org.junit.jupiter.api.Test;

/** The preset and the completion of statement positions (requirement 074). */
class StatementPositionsTest {

    private static final CostType TAX = type(1, "BETRKV_01_PUBLIC_CHARGES", "Grundsteuer", 10, true);
    private static final CostType WATER = type(2, StatementPositionService.WATER_SUPPLY, "Wasserversorgung", 20, true);
    private static final CostType SEWAGE = type(3, StatementPositionService.SEWAGE, "Entwässerung", 30, true);
    private static final CostType OWN = type(4, "CUSTOM_1", "Winterdienst", 500, true);
    private static final CostType OLD = type(5, "CUSTOM_2", "Alte Kostenart", 600, false);
    private static final CostType REPAIR = new CostType(6, "MAINTENANCE", "Instandhaltung", false, AllocationKey.AREA,
            true, 700, ExpenseGroup.MAINTENANCE, ExpenseGroup.MAINTENANCE.defaultTaxCategory(), 0);

    @Test
    void presetIsOnePositionPerCostTypeWithWaterAndSewageTogether() {
        List<Position> preset = StatementPositionService.preset(List.of(SEWAGE, OWN, WATER, TAX));

        assertThat(preset).extracting(Position::nameDe)
                .containsExactly("Grundsteuer", "Wasser und Abwasser", "Winterdienst");
        assertThat(preset.get(1).costTypeIds()).containsExactly(2L, 3L);
        assertThat(preset.get(1).nameEn()).isEqualTo("Water and sewage");
    }

    @Test
    void completionAddsMissingCostTypesAndDropsInactiveLandlordAndEmptyPositions() {
        List<Position> own = List.of(new Position("Wasser", "Water", List.of(2L, 5L)),
                new Position("Leer", "Empty", List.of(5L)), new Position("Doppelt", "Twice", List.of(2L, 99L)));

        List<Position> shown = StatementPositionService.complete(own, List.of(TAX, WATER, SEWAGE, OWN, OLD, REPAIR),
                false);
        assertThat(shown).extracting(Position::nameDe)
                .containsExactly("Wasser", "Grundsteuer", "Entwässerung", "Winterdienst");
        assertThat(shown.getFirst().costTypeIds()).containsExactly(2L);

        // Statements keep the position of an inactive cost type that still has costs.
        List<Position> placed = StatementPositionService.complete(own, List.of(TAX, WATER, SEWAGE, OWN, OLD), true);
        assertThat(placed.getFirst().costTypeIds()).containsExactly(2L, 5L);
    }

    private static CostType type(long id, String code, String name, int sortOrder, boolean active) {
        return new CostType(id, code, name, true, AllocationKey.AREA, active, sortOrder, ExpenseGroup.OPERATING,
                ExpenseGroup.OPERATING.defaultTaxCategory(), 0);
    }
}
