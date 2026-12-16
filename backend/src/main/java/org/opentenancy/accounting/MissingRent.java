package org.opentenancy.accounting;

import static org.opentenancy.jooq.Tables.CHARGE;
import static org.opentenancy.jooq.Tables.DUNNING_POLICY;
import static org.opentenancy.jooq.Tables.PAYMENT_ALLOCATION;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.opentenancy.accounting.Allocator.OpenCharge;
import org.opentenancy.tenancy.RentComponentType;
import org.jooq.DSLContext;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * When an unpaid charge counts as missing (requirement 066, decision 221): its due date plus the days set by the
 * organization lies before today. The same rule for the dashboard, the open items list, the reports and the tenant
 * portal; dunning proposals keep their own grace days. Requires the tenant to be bound.
 */
@Component
public class MissingRent {

    /** Without stored settings (decision 221). */
    static final int DEFAULT_DAYS = 3;

    private final PaymentRepository payments;
    private final ChargeRepository charges;
    private final DSLContext dsl;
    private final Clock clock;

    MissingRent(PaymentRepository payments, ChargeRepository charges, DSLContext dsl, Clock clock) {
        this.payments = payments;
        this.charges = charges;
        this.dsl = dsl;
        this.clock = clock;
    }

    /** An unpaid charge past its due date and the days; {@code daysOverdue} counts from the due date. */
    public record MissingCharge(long chargeId, ChargeType type, RentComponentType rentComponentType,
            LocalDate periodFrom, LocalDate dueDate, BigDecimal open, long daysOverdue) {
    }

    /** Age bands of arrears in days after the due date (decision 231). */
    public enum AgeBand {
        UP_TO_30,
        DAYS_31_TO_60,
        DAYS_61_TO_90,
        OVER_90;

        public static AgeBand of(long daysOverdue) {
            if (daysOverdue <= 30) {
                return UP_TO_30;
            }
            if (daysOverdue <= 60) {
                return DAYS_31_TO_60;
            }
            return daysOverdue <= 90 ? DAYS_61_TO_90 : OVER_90;
        }
    }

    /** Days after the due date until a charge counts as missing. */
    @Transactional(readOnly = true)
    public int afterDays() {
        return dsl.select(DUNNING_POLICY.RENT_MISSING_AFTER_DAYS).from(DUNNING_POLICY).fetchOptional()
                .map(r -> r.value1().intValue()).orElse(DEFAULT_DAYS);
    }

    public static boolean isMissing(LocalDate dueDate, LocalDate today, int afterDays) {
        return dueDate.plusDays(afterDays).isBefore(today);
    }

    LocalDate today() {
        return LocalDate.now(clock);
    }

    /** The missing charges of a lease, oldest first. */
    @Transactional(readOnly = true)
    public List<MissingCharge> ofLease(long leaseId) {
        Map<Long, LocalDate> periods = charges.periodsOf(leaseId);
        return missing(payments.openCharges(leaseId), periods, today(), afterDays());
    }

    /** The missing charges of several leases (reports, requirement 068); leases without are left out. */
    @Transactional(readOnly = true)
    public Map<Long, List<MissingCharge>> ofLeases(Collection<Long> leaseIds) {
        LocalDate today = today();
        int days = afterDays();
        Map<Long, List<MissingCharge>> result = new LinkedHashMap<>();
        // Only leases with an unpaid charge past the days can have missing charges; the others are not computed.
        List<Long> candidates = dsl.selectDistinct(CHARGE.LEASE_ID).from(CHARGE)
                .where(CHARGE.LEASE_ID.in(leaseIds), CHARGE.DUE_DATE.lt(today.minusDays(days)),
                        CHARGE.AMOUNT.gt(DSL.select(DSL.coalesce(DSL.sum(PAYMENT_ALLOCATION.AMOUNT), BigDecimal.ZERO))
                                .from(PAYMENT_ALLOCATION).where(PAYMENT_ALLOCATION.CHARGE_ID.eq(CHARGE.ID))))
                .fetch(CHARGE.LEASE_ID);
        if (candidates.isEmpty()) {
            return result;
        }
        payments.openCharges(CHARGE.LEASE_ID.in(candidates)).forEach((lease, open) -> {
            List<MissingCharge> missing = missing(open, charges.periodsOf(lease), today, days);
            if (!missing.isEmpty()) {
                result.put(lease, missing);
            }
        });
        return result;
    }

    static List<MissingCharge> missing(List<OpenCharge> open, Map<Long, LocalDate> periods, LocalDate today,
            int afterDays) {
        return open.stream()
                .filter(c -> c.open().signum() > 0 && isMissing(c.dueDate(), today, afterDays))
                .map(c -> new MissingCharge(c.chargeId(), c.type(), c.rentComponentType(),
                        periods.getOrDefault(c.chargeId(), c.dueDate()), c.dueDate(), c.open(),
                        ChronoUnit.DAYS.between(c.dueDate(), today)))
                .sorted(Comparator.comparing(MissingCharge::dueDate).thenComparing(MissingCharge::chargeId))
                .toList();
    }
}
