package org.opentenancy.tenancy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.List;
import java.util.Set;

import org.opentenancy.jurisdiction.Jurisdiction;
import org.opentenancy.shared.api.FieldValidationException;
import org.opentenancy.tenancy.LeaseContractClause.ConditionState;
import org.opentenancy.tenancy.LeaseContractClause.FixedTermReason;
import org.opentenancy.tenancy.LeaseContractService.Condition;
import org.opentenancy.tenancy.LeaseContractService.ContractInput;
import org.opentenancy.tenancy.LeaseContractService.Draft;
import org.opentenancy.tenancy.LeaseContractService.OfferedClause;
import org.junit.jupiter.api.Test;

/** Requirement 065, decision 211: which clauses a contract gets from the lease and from the user's choice. */
class LeaseContractClauseTest {

    private static Draft draft(OfferedClause... offered) {
        return new Draft(null, Jurisdiction.DE, List.of(), List.of(), List.of(), List.of(), List.of(offered),
                List.of(), List.of(), BigDecimal.ZERO, List.of());
    }

    private static ContractInput input(ConditionState state, FixedTermReason reason, LeaseContractClause... chosen) {
        return new ContractInput(Set.of(chosen), reason, new Condition(state, null, List.of(), List.of()), null,
                List.of(), false);
    }

    @Test
    void automaticClausesAlwaysApplyAndOptionalOnesOnlyWhenChosen() {
        Draft draft = draft(new OfferedClause(LeaseContractClause.INDEX_RENT, false, true),
                new OfferedClause(LeaseContractClause.PETS, true, true),
                new OfferedClause(LeaseContractClause.GARDEN, true, false));

        assertThat(LeaseContractService.effectiveClauses(draft,
                input(ConditionState.NOT_RENOVATED, null, LeaseContractClause.GARDEN)))
                .containsExactlyInAnyOrder(LeaseContractClause.INDEX_RENT, LeaseContractClause.GARDEN);
    }

    @Test
    void cosmeticRepairsOnlyForAFlatHandedOverRenovated() {
        Draft draft = draft(new OfferedClause(LeaseContractClause.COSMETIC_REPAIRS, true, false));

        assertThat(LeaseContractService.effectiveClauses(draft,
                input(ConditionState.RENOVATED, null, LeaseContractClause.COSMETIC_REPAIRS)))
                .containsExactly(LeaseContractClause.COSMETIC_REPAIRS);
        assertThat(LeaseContractService.effectiveClauses(draft,
                input(ConditionState.PARTLY_RENOVATED, null, LeaseContractClause.COSMETIC_REPAIRS))).isEmpty();
    }

    @Test
    void aFixedTermNeedsItsReason() {
        Draft draft = draft(new OfferedClause(LeaseContractClause.FIXED_TERM, false, true));

        assertThatThrownBy(() -> LeaseContractService.effectiveClauses(draft, input(null, null)))
                .isInstanceOf(FieldValidationException.class);
        assertThat(LeaseContractService.effectiveClauses(draft, input(null, FixedTermReason.OWN_USE)))
                .containsExactly(LeaseContractClause.FIXED_TERM);
    }

    @Test
    void clausesNotOfferedCannotBeChosen() {
        assertThat(LeaseContractService.effectiveClauses(draft(),
                input(ConditionState.RENOVATED, null, LeaseContractClause.PETS))).isEmpty();
    }

    @Test
    void basePerSquareMetreIsRoundedToCents() {
        // 680.00 / 58.40 = 11.6438… → 11.64
        assertThat(LeaseContractService.perSqm(new BigDecimal("680.00"), new BigDecimal("58.40")))
                .isEqualByComparingTo("11.64");
        assertThat(LeaseContractService.perSqm(new BigDecimal("680.00"), BigDecimal.ZERO)).isNull();
    }
}
