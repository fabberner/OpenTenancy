package org.opentenancy.processes;

import static org.assertj.core.api.Assertions.assertThat;

import org.opentenancy.jurisdiction.LegalArea;
import org.junit.jupiter.api.Test;

/** Requirement 064: the legal area of a step's action decides whether it is skipped outside Germany. */
class StepLawTest {

    @Test
    void actionsWithGermanLegalEffectsNameTheirArea() {
        assertThat(StepLaw.area(new StepDefinition.Action("RENT_INCREASE", "declared")))
                .isEqualTo(LegalArea.RENT_INCREASE);
        assertThat(StepLaw.area(new StepDefinition.Action("LANDLORD_CONFIRMATION", null)))
                .isEqualTo(LegalArea.REGISTRATION);
        assertThat(StepLaw.area(new StepDefinition.Action("WRITE_LETTER", "CHANGE_OF_LANDLORD")))
                .isEqualTo(LegalArea.SALE);
        assertThat(StepLaw.area(new StepDefinition.Action("OPEN_PAGE", "lease:subsidy")))
                .isEqualTo(LegalArea.SUBSIDY);
        assertThat(StepLaw.area(new StepDefinition.Action("WRITE_LETTER", "TENANT_LETTER"))).isNull();
        assertThat(StepLaw.area(new StepDefinition.Action("HANDOVER", "MOVE_IN"))).isNull();
        assertThat(StepLaw.area(null)).isNull();
    }
}
