package org.opentenancy.jurisdiction;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import java.time.YearMonth;

import org.opentenancy.accounting.HeatingCostLaw;
import org.opentenancy.accounting.RentDueLaw;
import org.opentenancy.accounting.UtilityStatementLaw;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/** Requirement 064: the jurisdiction of a country and the legal rules per jurisdiction. */
class JurisdictionTest {

    @Test
    void theCountryDecidesTheJurisdiction() {
        assertThat(Jurisdiction.of("DE")).isEqualTo(Jurisdiction.DE);
        assertThat(Jurisdiction.of("at")).isEqualTo(Jurisdiction.AT);
        assertThat(Jurisdiction.of("CH")).isEqualTo(Jurisdiction.CH);
        assertThat(Jurisdiction.of("NL")).isEqualTo(Jurisdiction.OTHER);
        assertThat(Jurisdiction.of(null)).isEqualTo(Jurisdiction.OTHER);
    }

    @Test
    void onlyGermanyCoversTheLegalAreas() {
        assertThat(Jurisdiction.DE.uncovered()).isEmpty();
        assertThat(Jurisdiction.AT.uncovered()).containsExactly(LegalArea.values());
        assertThat(Jurisdiction.OTHER.covers(LegalArea.DEPOSIT)).isFalse();
        assertThatThrownBy(() -> Jurisdiction.CH.require(LegalArea.RENT_INCREASE))
                .isInstanceOf(LegalAreaNotCoveredException.class);
    }

    /** Every legal rule has an answer for every jurisdiction – no silent gaps (ADR-033). */
    @ParameterizedTest
    @EnumSource(Jurisdiction.class)
    void everyLawHasAnImplementationForEveryJurisdiction(Jurisdiction jurisdiction) {
        boolean germany = jurisdiction == Jurisdiction.DE;
        assertThat(RentDueLaw.of(jurisdiction)).isSameAs(germany ? RentDueLaw.GERMANY : RentDueLaw.FIRST_OF_MONTH);
        assertThat(UtilityStatementLaw.of(jurisdiction))
                .isSameAs(germany ? UtilityStatementLaw.GERMANY : UtilityStatementLaw.FRAMEWORK);
        assertThat(HeatingCostLaw.of(jurisdiction))
                .isSameAs(germany ? HeatingCostLaw.GERMANY : HeatingCostLaw.FRAMEWORK);
    }

    @Test
    void theRulesOfGermanyAndOfTheFramework() {
        // January 2027: the 1st is a holiday, 2nd/3rd a weekend → third working day is Wednesday 6th.
        assertThat(RentDueLaw.GERMANY.dueDate(YearMonth.of(2027, 1))).isEqualTo(LocalDate.of(2027, 1, 6));
        assertThat(RentDueLaw.FIRST_OF_MONTH.dueDate(YearMonth.of(2027, 1))).isEqualTo(LocalDate.of(2027, 1, 1));
        assertThat(UtilityStatementLaw.GERMANY.deadline(LocalDate.of(2026, 12, 31)))
                .contains(LocalDate.of(2027, 12, 31));
        assertThat(UtilityStatementLaw.FRAMEWORK.deadline(LocalDate.of(2026, 12, 31))).isEmpty();
        assertThat(UtilityStatementLaw.FRAMEWORK.hasDeadline()).isFalse();
        assertThat(UtilityStatementLaw.FRAMEWORK.laborCostSection()).isFalse();
        assertThat(HeatingCostLaw.GERMANY.allowedShare(70)).isTrue();
        assertThat(HeatingCostLaw.GERMANY.allowedShare(100)).isFalse();
        assertThat(HeatingCostLaw.FRAMEWORK.allowedShare(100)).isTrue();
        assertThat(HeatingCostLaw.FRAMEWORK.allowedShare(null)).isFalse();
    }
}
