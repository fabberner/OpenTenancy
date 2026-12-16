package org.opentenancy.processes;

import org.opentenancy.jurisdiction.LegalArea;

/**
 * The legal area a step's action depends on (requirement 064): outside Germany such steps are skipped automatically
 * when the process starts, like conditional steps (ADR-030).
 */
final class StepLaw {

    private StepLaw() {
    }

    /** The legal area of the action; null for actions that work everywhere. */
    static LegalArea area(StepDefinition.Action action) {
        if (action == null) {
            return null;
        }
        return switch (action.kind()) {
            case "RENT_INCREASE" -> LegalArea.RENT_INCREASE;
            case "LANDLORD_CONFIRMATION" -> LegalArea.REGISTRATION;
            case "WRITE_LETTER" -> "CHANGE_OF_LANDLORD".equals(action.param())
                    || "WEG_SALE_CONSENT".equals(action.param()) ? LegalArea.SALE : null;
            case "OPEN_PAGE" -> "lease:subsidy".equals(action.param()) ? LegalArea.SUBSIDY : null;
            default -> null;
        };
    }
}
