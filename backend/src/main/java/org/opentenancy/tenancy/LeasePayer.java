package org.opentenancy.tenancy;

import java.math.BigDecimal;
import java.util.List;

/**
 * An activated lease as a receiver of payments (requirement 008): payment reference, tenants with their bank
 * accounts and the monthly rent of the term valid today. Names and IBANs are personal data.
 */
public record LeasePayer(long leaseId, String reference, long propertyId, String propertyName, List<String> unitNames,
        List<String> tenantNames, List<String> tenantIbans, BigDecimal monthlyRent) {

    public LeasePayer {
        unitNames = List.copyOf(unitNames);
        tenantNames = List.copyOf(tenantNames);
        tenantIbans = List.copyOf(tenantIbans);
    }

    @Override
    public String toString() {
        return "LeasePayer[leaseId=" + leaseId + ", redacted]";
    }
}
