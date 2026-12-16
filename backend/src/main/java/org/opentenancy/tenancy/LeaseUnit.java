package org.opentenancy.tenancy;

import java.math.BigDecimal;

/** A unit covered by a lease, with what the lease page shows of it. */
record LeaseUnit(long unitId, String name, String type, String buildingName, BigDecimal areaSqm) {
}
