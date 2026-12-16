package org.opentenancy.tenancy;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * The rent of a lease from {@code validFrom} on; {@code validTo} is derived from the next term (the day before it)
 * or empty for the last term.
 */
record RentTerm(long id, LocalDate validFrom, LocalDate validTo, RentTermReason reason, String justification,
        List<RentComponent> components, int version) {

    RentTerm {
        components = List.copyOf(components);
    }

    BigDecimal total() {
        return components.stream().map(RentComponent::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    BigDecimal amountOf(RentComponentType type) {
        return components.stream().filter(c -> c.type() == type).map(RentComponent::amount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    boolean validOn(LocalDate day) {
        return !validFrom.isAfter(day) && (validTo == null || !validTo.isBefore(day));
    }
}
