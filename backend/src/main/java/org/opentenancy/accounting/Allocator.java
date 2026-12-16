package org.opentenancy.accounting;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import org.opentenancy.tenancy.RentComponentType;

/**
 * Distributes an amount over the open charges of a lease when the tenant did not say what for (§§ 366, 367 BGB,
 * decision 28): fees first, then the oldest due charge; within the same due date base rent, other rent components,
 * deposit, other charges. Pure calculation.
 */
final class Allocator {

    private Allocator() {
    }

    /** An open charge: what is still to be paid on it. */
    record OpenCharge(long chargeId, ChargeType type, RentComponentType rentComponentType, LocalDate dueDate,
            BigDecimal open) {
    }

    record Allocation(long chargeId, BigDecimal amount) {
    }

    static final Comparator<OpenCharge> ORDER = Comparator
            .comparing((OpenCharge c) -> c.type() == ChargeType.DUNNING_FEE ? 0 : 1)
            .thenComparing(OpenCharge::dueDate)
            .thenComparing(Allocator::rank)
            .thenComparing(OpenCharge::chargeId);

    /** Allocations in order; the amount not needed for open charges remains (credit). */
    static List<Allocation> allocate(BigDecimal amount, List<OpenCharge> charges) {
        List<Allocation> allocations = new ArrayList<>();
        BigDecimal rest = amount;
        for (OpenCharge charge : charges.stream().filter(c -> c.open().signum() > 0).sorted(ORDER).toList()) {
            if (rest.signum() <= 0) {
                break;
            }
            BigDecimal part = rest.min(charge.open());
            allocations.add(new Allocation(charge.chargeId(), part));
            rest = rest.subtract(part);
        }
        return allocations;
    }

    private static int rank(OpenCharge charge) {
        return switch (charge.type()) {
            case RENT -> charge.rentComponentType() == RentComponentType.BASE_RENT ? 0 : 1;
            case DEPOSIT -> 2;
            case STATEMENT_BALANCE -> 3;
            case OTHER -> 4;
            case DUNNING_FEE, RETURN_FEE -> -1;
            case HOUSE_MONEY -> 1;
            case SPECIAL_LEVY, SETTLEMENT -> 3;
        };
    }
}
