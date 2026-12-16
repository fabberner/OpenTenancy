package org.opentenancy.tenancy;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;

import org.junit.jupiter.api.Test;

/** The hand-calculated examples of phase-5.md "Comparative rent proposal (bulk run, effective 1 June 2027)". */
class ComparativeRentProposalTest {

    private static final BigDecimal TWELVE_PER_SQM = new BigDecimal("12.00");

    @Test
    void targetPerSquareMeterBelowTheCappingLimit() {
        // Lease 1: 62.50 m² × 12.00 = 750.00; 650.00 three years before + 20 % = 780.00.
        assertThat(ComparativeRentProposal.propose(amount("700.00"), amount("780.00"), amount("62.50"),
                TWELVE_PER_SQM, null)).isEqualByComparingTo("750.00");
    }

    @Test
    void cappedByTheTwentyPercentLimit() {
        // Lease 2: 80.00 m² × 12.00 = 960.00, but 700.00 + 20 % = 840.00.
        assertThat(ComparativeRentProposal.propose(amount("760.00"), amount("840.00"), amount("80.00"),
                TWELVE_PER_SQM, null)).isEqualByComparingTo("840.00");
    }

    @Test
    void cappedByTheFifteenPercentLimit() {
        // Lease 3: 750.00, but 650.00 + 15 % = 747.50.
        assertThat(ComparativeRentProposal.propose(amount("700.00"), amount("747.50"), amount("62.50"),
                TWELVE_PER_SQM, null)).isEqualByComparingTo("747.50");
    }

    @Test
    void percentageOfTheCurrentRent() {
        // Lease 4: 700.00 + 5 % = 735.00; capping limit 840.00.
        assertThat(ComparativeRentProposal.propose(amount("700.00"), amount("840.00"), null, null,
                new BigDecimal("5"))).isEqualByComparingTo("735.00");
    }

    @Test
    void roundedDownToWholeCents() {
        // 71.33 m² × 11.11 = 792.4763 → 792.47; 3 % of 666.66 = 686.6598 → 686.65.
        assertThat(ComparativeRentProposal.propose(amount("700.00"), amount("900.00"), amount("71.33"),
                new BigDecimal("11.11"), null)).isEqualByComparingTo("792.47");
        assertThat(ComparativeRentProposal.propose(amount("666.66"), amount("900.00"), null, null,
                new BigDecimal("3"))).isEqualByComparingTo("686.65");
    }

    private static BigDecimal amount(String value) {
        return new BigDecimal(value);
    }
}
