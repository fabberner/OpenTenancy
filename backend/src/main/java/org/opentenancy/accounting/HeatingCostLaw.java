package org.opentenancy.accounting;

import org.opentenancy.jurisdiction.Jurisdiction;
import org.opentenancy.jurisdiction.LegalArea;

/** The legal rules of the heating cost split per jurisdiction (requirement 064, ADR-033, decision 201). */
public interface HeatingCostLaw {

    /**
     * Germany: consumption share 50–70 % (§§ 7, 8 HeizkostenV, decision 97), area only if estimates cover more than
     * 25 % (§ 9a (2)), CO₂ costs split by the ten-step model (CO2KostAufG).
     */
    HeatingCostLaw GERMANY = new HeatingCostLaw() {
        @Override
        public int minimumConsumptionPercent() {
            return 50;
        }

        @Override
        public int maximumConsumptionPercent() {
            return 70;
        }

        @Override
        public boolean legalRules() {
            return true;
        }
    };

    /** Framework: any consumption share 0–100 %, no estimate rule, no CO₂ split. */
    HeatingCostLaw FRAMEWORK = new HeatingCostLaw() {
        @Override
        public int minimumConsumptionPercent() {
            return 0;
        }

        @Override
        public int maximumConsumptionPercent() {
            return 100;
        }

        @Override
        public boolean legalRules() {
            return false;
        }
    };

    int minimumConsumptionPercent();

    int maximumConsumptionPercent();

    /** Whether the estimate rule of § 9a (2) HeizkostenV and the CO₂ split of the CO2KostAufG apply. */
    boolean legalRules();

    default boolean allowedShare(Integer percent) {
        return percent != null && percent >= minimumConsumptionPercent() && percent <= maximumConsumptionPercent();
    }

    static HeatingCostLaw of(Jurisdiction jurisdiction) {
        return jurisdiction.covers(LegalArea.HEATING_COSTS) ? GERMANY : FRAMEWORK;
    }
}
