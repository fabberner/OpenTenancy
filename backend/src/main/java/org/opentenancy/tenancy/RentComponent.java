package org.opentenancy.tenancy;

import java.math.BigDecimal;

/** One line of the rent of a rent term, e.g. the base rent. */
public record RentComponent(RentComponentType type, BigDecimal amount, String description) {
}
