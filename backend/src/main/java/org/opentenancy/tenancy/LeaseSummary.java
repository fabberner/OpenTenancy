package org.opentenancy.tenancy;

import java.math.BigDecimal;
import java.util.List;

/** One row of a lease list. Tenant names are personal data. */
record LeaseSummary(Lease lease, List<String> unitNames, List<String> tenantNames, BigDecimal currentRent) {

    LeaseSummary {
        unitNames = List.copyOf(unitNames);
        tenantNames = List.copyOf(tenantNames);
    }

    @Override
    public String toString() {
        return "LeaseSummary[id=" + lease.id() + ", redacted]";
    }
}
