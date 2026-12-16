package org.opentenancy.tenancy;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * The proposed base rent of a comparative rent increase in a bulk run (requirement 026): the target as € per m² of
 * the lease's area or as percentage of the current base rent, rounded down to whole cents and limited by the capping
 * limit. A proposal not above the current rent means no increase.
 */
final class ComparativeRentProposal {

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    private ComparativeRentProposal() {
    }

    /**
     * @param area the lease's area in m²; needed with {@code perSquareMeter}
     * @param perSquareMeter target rent per m², or null
     * @param percentage increase in percent of the current base rent, used without {@code perSquareMeter}
     */
    static BigDecimal propose(BigDecimal currentBaseRent, BigDecimal cappedRent, BigDecimal area,
            BigDecimal perSquareMeter, BigDecimal percentage) {
        BigDecimal target = perSquareMeter != null ? area.multiply(perSquareMeter)
                : currentBaseRent.multiply(HUNDRED.add(percentage)).divide(HUNDRED);
        return target.setScale(2, RoundingMode.DOWN).min(cappedRent);
    }
}
