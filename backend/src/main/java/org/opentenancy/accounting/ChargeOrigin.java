package org.opentenancy.accounting;

/** How a charge came about: generated from the lease, as correction of generated charges, or entered by hand. */
public enum ChargeOrigin {
    GENERATED,
    CORRECTION,
    MANUAL
}
