package org.opentenancy.tenancy;

import java.time.LocalDate;

/** Number of persons from {@code validFrom} on; {@code validTo} is derived from the next period. */
record OccupancyPeriod(long id, LocalDate validFrom, LocalDate validTo, int numberOfPersons, int version) {
}
