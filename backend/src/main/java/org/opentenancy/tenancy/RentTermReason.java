package org.opentenancy.tenancy;

/** Why a rent term starts. */
public enum RentTermReason {
    INITIAL,
    AGREEMENT,
    INDEX,
    STEP,
    COMPARATIVE_RENT,
    MODERNIZATION,
    /** New prepayments after a utility statement (§ 560 BGB); not a rent increase. */
    PREPAYMENT_ADJUSTMENT
}
