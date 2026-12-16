package org.opentenancy.accounting;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;

import org.opentenancy.tenancy.RentComponentType;

/** What a lease should have been charged for one type, component and month, according to its current data. */
record TargetCharge(ChargeType type, RentComponentType rentComponentType, LocalDate periodFrom, LocalDate periodTo,
        BigDecimal amount, LocalDate dueDate, String description) {

    Key key() {
        return new Key(type, rentComponentType, YearMonth.from(periodFrom));
    }

    /** Charges of the same key are compared with each other: generated charge plus its corrections. */
    record Key(ChargeType type, RentComponentType rentComponentType, YearMonth month) {
    }
}
