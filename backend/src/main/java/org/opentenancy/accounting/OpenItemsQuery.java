package org.opentenancy.accounting;

import static org.opentenancy.jooq.Tables.CHARGE;
import static org.opentenancy.jooq.Tables.DUNNING_NOTICE;
import static org.opentenancy.jooq.Tables.LEASE;
import static org.opentenancy.jooq.Tables.PAYMENT;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;

import org.opentenancy.accounting.Allocator.OpenCharge;
import org.jooq.Condition;
import org.jooq.DSLContext;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Open items for the dashboard (requirement 021): the missing total with the same rule as the open items list and
 * the tenant portal (requirement 066: activated leases, charges unpaid after their due date plus the organization's
 * days), leases in arrears, dunning drafts and payments to check. One query for all charges.
 */
@Component
public class OpenItemsQuery {

    private final PaymentRepository payments;
    private final MissingRent missingRent;
    private final DSLContext dsl;
    private final Clock clock;

    OpenItemsQuery(PaymentRepository payments, MissingRent missingRent, DSLContext dsl, Clock clock) {
        this.payments = payments;
        this.missingRent = missingRent;
        this.dsl = dsl;
        this.clock = clock;
    }

    /** {@code paymentsToCheck} are open incoming payments of the whole organization (they have no property yet). */
    public record OpenItems(BigDecimal overdueTotal, int leasesInArrears, int dunningDrafts, int paymentsToCheck) {
    }

    @Transactional(readOnly = true)
    public OpenItems summary(Long propertyId) {
        LocalDate today = LocalDate.now(clock);
        int afterDays = missingRent.afterDays();
        Condition leases = LEASE.ACTIVATED_AT.isNotNull()
                .and(propertyId == null ? DSL.noCondition() : LEASE.PROPERTY_ID.eq(propertyId));
        BigDecimal total = BigDecimal.ZERO;
        int inArrears = 0;
        for (List<OpenCharge> charges : payments.openCharges(CHARGE.LEASE_ID.in(DSL.select(LEASE.ID).from(LEASE)
                .where(leases))).values()) {
            BigDecimal overdue = charges.stream()
                    .filter(c -> c.open().signum() > 0 && MissingRent.isMissing(c.dueDate(), today, afterDays))
                    .map(OpenCharge::open).reduce(BigDecimal.ZERO, BigDecimal::add);
            if (overdue.signum() > 0) {
                total = total.add(overdue);
                inArrears++;
            }
        }
        int drafts = dsl.fetchCount(DSL.selectOne().from(DUNNING_NOTICE).join(LEASE)
                .on(LEASE.ID.eq(DUNNING_NOTICE.LEASE_ID))
                .where(DUNNING_NOTICE.STATUS.eq("DRAFT"), leases));
        int toCheck = dsl.fetchCount(PAYMENT, PAYMENT.STATUS.eq(PaymentStatus.OPEN.name()),
                PAYMENT.DIRECTION.eq(PaymentDirection.IN.name()));
        return new OpenItems(total, inArrears, drafts, toCheck);
    }
}
