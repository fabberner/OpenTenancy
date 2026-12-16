package org.opentenancy.tenancy;

import static org.opentenancy.jooq.Tables.DOCUMENT;
import static org.opentenancy.jooq.Tables.LEASE;
import static org.opentenancy.jooq.Tables.LEASE_PERMISSION;
import static org.opentenancy.jooq.Tables.RENT_INCREASE;

import java.time.LocalDate;
import java.util.List;

import org.jooq.DSLContext;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Dates of leases other modules watch, e.g. for generated tasks (requirement 017). */
@Component
public class TenancyDeadlineQuery {

    private final DSLContext dsl;

    TenancyDeadlineQuery(DSLContext dsl) {
        this.dsl = dsl;
    }

    /** An activated lease with its end date. */
    public record LeaseEnd(long leaseId, String reference, long propertyId, LocalDate endDate) {
    }

    /** A declared rent increase waiting for the tenant's consent (requirement 010). */
    public record ConsentDeadline(long increaseId, long leaseId, String reference, long propertyId,
            LocalDate deadline) {
    }

    @Transactional(readOnly = true)
    public List<LeaseEnd> leaseEnds() {
        return dsl.select(LEASE.ID, LEASE.REFERENCE, LEASE.PROPERTY_ID, LEASE.END_DATE).from(LEASE)
                .where(LEASE.ACTIVATED_AT.isNotNull(), LEASE.END_DATE.isNotNull())
                .orderBy(LEASE.ID)
                .fetch(r -> new LeaseEnd(r.value1(), r.value2(), r.value3(), r.value4()));
    }

    /** An activated lease with a move-in date (shortly before or after today) and no landlord confirmation. */
    public record ConfirmationDue(long leaseId, String reference, long propertyId, LocalDate moveInDate) {
    }

    /** A granted sublease permission with an end. */
    public record SubleaseEnd(long permissionId, long leaseId, String reference, long propertyId,
            LocalDate validTo) {
    }

    /**
     * Leases whose move-in lies between 60 days ago and 30 days ahead and that have no document of the category
     * "confirmation" yet (decision 177).
     */
    @Transactional(readOnly = true)
    public List<ConfirmationDue> confirmationsDue(LocalDate today) {
        return dsl.select(LEASE.ID, LEASE.REFERENCE, LEASE.PROPERTY_ID, LEASE.MOVE_IN_DATE).from(LEASE)
                .where(LEASE.ACTIVATED_AT.isNotNull(), LEASE.MOVE_IN_DATE.between(today.minusDays(60),
                                today.plusDays(30)),
                        DSL.notExists(DSL.selectOne().from(DOCUMENT).where(DOCUMENT.LEASE_ID.eq(LEASE.ID),
                                DOCUMENT.CATEGORY.eq("CONFIRMATION"))))
                .orderBy(LEASE.ID)
                .fetch(r -> new ConfirmationDue(r.value1(), r.value2(), r.value3(), r.value4()));
    }

    @Transactional(readOnly = true)
    public List<SubleaseEnd> subleaseEnds() {
        return dsl.select(LEASE_PERMISSION.ID, LEASE.ID, LEASE.REFERENCE, LEASE.PROPERTY_ID, LEASE_PERMISSION.VALID_TO)
                .from(LEASE_PERMISSION).join(LEASE).on(LEASE.ID.eq(LEASE_PERMISSION.LEASE_ID))
                .where(LEASE_PERMISSION.KIND.eq("SUBLEASE"), LEASE_PERMISSION.DECISION.eq("GRANTED"),
                        LEASE_PERMISSION.VALID_TO.isNotNull())
                .orderBy(LEASE_PERMISSION.ID)
                .fetch(r -> new SubleaseEnd(r.value1(), r.value2(), r.value3(), r.value4(), r.value5()));
    }

    @Transactional(readOnly = true)
    public List<ConsentDeadline> consentDeadlines() {
        return dsl.select(RENT_INCREASE.ID, LEASE.ID, LEASE.REFERENCE, LEASE.PROPERTY_ID,
                        RENT_INCREASE.CONSENT_DEADLINE)
                .from(RENT_INCREASE).join(LEASE).on(LEASE.ID.eq(RENT_INCREASE.LEASE_ID))
                .where(RENT_INCREASE.STATUS.eq("DECLARED"), RENT_INCREASE.CONSENT_DEADLINE.isNotNull())
                .orderBy(RENT_INCREASE.ID)
                .fetch(r -> new ConsentDeadline(r.value1(), r.value2(), r.value3(), r.value4(), r.value5()));
    }
}
