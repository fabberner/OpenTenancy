package org.opentenancy.tenancy;

/**
 * Published when the rent, period or activation of an activated lease changed; listeners (charges, requirement 007)
 * react after the commit.
 */
public record LeaseChanged(long leaseId) {
}
