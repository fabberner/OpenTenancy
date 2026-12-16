package org.opentenancy.tenancy;

import java.time.LocalDate;

/** A tenant or guarantor of a lease. The contact name is personal data. */
record LeaseParty(long id, long contactId, String contactName, PartyRole role, LocalDate validFrom,
        LocalDate validTo, int version) {

    boolean validOn(LocalDate day) {
        return (validFrom == null || !validFrom.isAfter(day)) && (validTo == null || !validTo.isBefore(day));
    }

    @Override
    public String toString() {
        return "LeaseParty[id=" + id + ", role=" + role + ", redacted]";
    }
}
