package org.opentenancy.tenancy;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.opentenancy.shared.api.ConcurrentModificationException;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * New monthly prepayments after a utility statement (requirement 016, § 560 BGB): a rent term from the given day
 * with the other components unchanged. With separate heating prepayments the new amount is split in the ratio of the
 * current prepayments. Charges are regenerated like after any rent change.
 */
@Component
public class PrepaymentAdjustment {

    private static final List<RentComponentType> PREPAYMENTS = List.of(RentComponentType.UTILITY_PREPAYMENT,
            RentComponentType.HEATING_PREPAYMENT);

    private final LeaseRepository leases;
    private final LeasePartsRepository parts;
    private final ApplicationEventPublisher events;

    PrepaymentAdjustment(LeaseRepository leases, LeasePartsRepository parts, ApplicationEventPublisher events) {
        this.leases = leases;
        this.parts = parts;
        this.events = events;
    }

    /**
     * Sets the monthly prepayments from {@code validFrom} on; false if the lease ends before that day.
     *
     * @param prepayment the new sum of utility and heating prepayments per month
     */
    @Transactional
    public boolean adjust(long leaseId, LocalDate validFrom, BigDecimal prepayment) {
        Lease lease = leases.find(leaseId).orElseThrow();
        if (lease.data().endDate() != null && lease.data().endDate().isBefore(validFrom)) {
            return false;
        }
        List<RentTerm> terms = parts.terms(leaseId);
        RentTerm current = terms.stream().filter(t -> !t.validFrom().isAfter(validFrom))
                .max(Comparator.comparing(RentTerm::validFrom)).orElse(terms.getFirst());
        List<RentComponent> components = components(current.components(), prepayment);
        Optional<RentTerm> sameDay = terms.stream().filter(t -> t.validFrom().equals(validFrom)).findFirst();
        if (sameDay.isPresent()) {
            RentTerm term = sameDay.get();
            if (!parts.updateTerm(leaseId, term.id(), term.version(), validFrom, term.reason(), term.justification(),
                    components)) {
                throw new ConcurrentModificationException();
            }
        } else {
            parts.insertTerm(leaseId, validFrom, RentTermReason.PREPAYMENT_ADJUSTMENT, null, components);
        }
        // Decision 641: later terms, e.g. rent steps entered in advance, take the new prepayments unless they have
        // different ones of their own.
        for (RentTerm later : terms) {
            if (later.validFrom().isAfter(validFrom)) {
                Optional<List<RentComponent>> carried = carried(later.components(), current.components(),
                        components);
                if (carried.isPresent() && !parts.updateTerm(leaseId, later.id(), later.version(), later.validFrom(),
                        later.reason(), later.justification(), carried.get())) {
                    throw new ConcurrentModificationException();
                }
            }
        }
        events.publishEvent(new LeaseChanged(leaseId));
        return true;
    }

    /**
     * The components of a later term with the new prepayments, if its prepayment lines equal those of the replaced
     * term (decision 641); empty if it has prepayments of its own.
     */
    static Optional<List<RentComponent>> carried(List<RentComponent> later, List<RentComponent> replaced,
            List<RentComponent> adjusted) {
        if (!prepayments(later).equals(prepayments(replaced)) || prepayments(later).equals(prepayments(adjusted))) {
            return Optional.empty();
        }
        List<RentComponent> result = new ArrayList<>(later.stream().filter(c -> !PREPAYMENTS.contains(c.type()))
                .toList());
        result.addAll(adjusted.stream().filter(c -> PREPAYMENTS.contains(c.type())).toList());
        return Optional.of(result);
    }

    /** The prepayment lines as type → amount, amounts compared by value. */
    private static Map<RentComponentType, BigDecimal> prepayments(List<RentComponent> components) {
        Map<RentComponentType, BigDecimal> result = new EnumMap<>(RentComponentType.class);
        for (RentComponentType type : PREPAYMENTS) {
            BigDecimal amount = sum(components, type);
            if (amount.signum() != 0) {
                result.put(type, amount.stripTrailingZeros());
            }
        }
        return result;
    }

    /** The monthly utility and heating prepayments of a lease. */
    public record Prepayments(BigDecimal utility, BigDecimal heating) {

        public BigDecimal total() {
            return utility.add(heating);
        }
    }

    /** The prepayments of the rent term valid on the day (the first term before the lease starts). */
    @Transactional(readOnly = true)
    public Prepayments current(long leaseId, LocalDate day) {
        List<RentTerm> terms = parts.terms(leaseId);
        if (terms.isEmpty()) {
            return new Prepayments(BigDecimal.ZERO, BigDecimal.ZERO);
        }
        RentTerm current = terms.stream().filter(t -> !t.validFrom().isAfter(day))
                .max(Comparator.comparing(RentTerm::validFrom)).orElse(terms.getFirst());
        return new Prepayments(sum(current.components(), RentComponentType.UTILITY_PREPAYMENT),
                sum(current.components(), RentComponentType.HEATING_PREPAYMENT));
    }

    /** How a new total is split, as {@link #adjust} does it. */
    public static Prepayments split(Prepayments current, BigDecimal total) {
        List<RentComponent> components = components(List.of(
                new RentComponent(RentComponentType.UTILITY_PREPAYMENT, current.utility(), null),
                new RentComponent(RentComponentType.HEATING_PREPAYMENT, current.heating(), null)), total);
        return new Prepayments(sum(components, RentComponentType.UTILITY_PREPAYMENT),
                sum(components, RentComponentType.HEATING_PREPAYMENT));
    }

    /** The components with the prepayments replaced. */
    static List<RentComponent> components(List<RentComponent> current, BigDecimal prepayment) {
        BigDecimal utility = sum(current, RentComponentType.UTILITY_PREPAYMENT);
        BigDecimal heating = sum(current, RentComponentType.HEATING_PREPAYMENT);
        BigDecimal newHeating = BigDecimal.ZERO;
        if (heating.signum() > 0) {
            newHeating = prepayment.multiply(heating).divide(utility.add(heating), 2, RoundingMode.HALF_UP);
        }
        BigDecimal newUtility = prepayment.subtract(newHeating);
        List<RentComponent> result = new ArrayList<>(current.stream().filter(c -> !PREPAYMENTS.contains(c.type()))
                .toList());
        if (newUtility.signum() > 0) {
            result.add(new RentComponent(RentComponentType.UTILITY_PREPAYMENT, newUtility, null));
        }
        if (newHeating.signum() > 0) {
            result.add(new RentComponent(RentComponentType.HEATING_PREPAYMENT, newHeating, null));
        }
        return result;
    }

    private static BigDecimal sum(List<RentComponent> components, RentComponentType type) {
        return components.stream().filter(c -> c.type() == type).map(RentComponent::amount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }
}
