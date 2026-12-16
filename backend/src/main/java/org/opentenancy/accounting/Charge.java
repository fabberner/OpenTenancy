package org.opentenancy.accounting;

import java.math.BigDecimal;
import java.time.LocalDate;

import org.opentenancy.tenancy.RentComponentType;

/** A receivable of a lease (requirement 007); paid and open amounts follow from the allocations (requirement 008). */
record Charge(long id, Long leaseId, ChargeType type, RentComponentType rentComponentType, ChargeOrigin origin,
        LocalDate periodFrom, LocalDate periodTo, BigDecimal amount, LocalDate dueDate, String description,
        BigDecimal paidAmount, int version) {

    BigDecimal openAmount() {
        return amount.subtract(paidAmount);
    }
}
