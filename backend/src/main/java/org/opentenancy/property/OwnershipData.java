package org.opentenancy.property;

import java.time.LocalDate;

import org.opentenancy.shared.validation.Period;

/**
 * The changeable values of an ownership (requirement 004). Without {@code unitId} the owner owns a share of
 * the whole property, otherwise of one of its units. The share is kept as entered, e.g. 50/100. {@code
 * letterRecipient}: letters about the unit go to this owner only (requirement 215, L51).
 */
record OwnershipData(Long unitId, long ownerContactId, int shareNumerator, int shareDenominator,
        LocalDate validFrom, LocalDate validTo, boolean letterRecipient) implements Period {

    /** Without the recipient mark (sales, imports). */
    OwnershipData(Long unitId, long ownerContactId, int shareNumerator, int shareDenominator, LocalDate validFrom,
            LocalDate validTo) {
        this(unitId, ownerContactId, shareNumerator, shareDenominator, validFrom, validTo, false);
    }
}
