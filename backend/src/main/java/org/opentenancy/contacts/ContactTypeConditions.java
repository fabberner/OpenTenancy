package org.opentenancy.contacts;

import static org.opentenancy.jooq.Tables.BILL;
import static org.opentenancy.jooq.Tables.CONTACT;
import static org.opentenancy.jooq.Tables.LEASE;
import static org.opentenancy.jooq.Tables.LEASE_PARTY;
import static org.opentenancy.jooq.Tables.OWNERSHIP;
import static org.opentenancy.jooq.Tables.PORTAL_ACCOUNT;
import static org.opentenancy.jooq.Tables.TICKET;

import java.time.LocalDate;

import org.jooq.Condition;
import org.jooq.impl.DSL;

/**
 * SQL conditions of the contact types (decision 133). They read tables of the modules {@code tenancy},
 * {@code property}, {@code accounting}, {@code tickets} and {@code portal}, read-only, like the dashboard queries.
 */
final class ContactTypeConditions {

    private static final String TENANT_ROLE = "TENANT";

    private ContactTypeConditions() {
    }

    static Condition of(ContactType type, LocalDate today) {
        return switch (type) {
            case TENANT -> currentTenant(today);
            case FORMER_TENANT -> anyTenant().andNot(currentTenant(today));
            case OWNER -> DSL.exists(DSL.selectOne().from(OWNERSHIP).where(OWNERSHIP.OWNER_CONTACT_ID.eq(CONTACT.ID),
                    OWNERSHIP.VALID_TO.isNull().or(OWNERSHIP.VALID_TO.ge(today))));
            case SERVICE_PROVIDER -> CONTACT.SERVICE_PROVIDER.isTrue()
                    .or(DSL.exists(DSL.selectOne().from(BILL).where(BILL.VENDOR_CONTACT_ID.eq(CONTACT.ID))))
                    .or(DSL.exists(DSL.selectOne().from(TICKET).where(TICKET.VENDOR_CONTACT_ID.eq(CONTACT.ID))));
            case PORTAL_USER -> DSL.exists(DSL.selectOne().from(PORTAL_ACCOUNT)
                    .where(PORTAL_ACCOUNT.CONTACT_ID.eq(CONTACT.ID), PORTAL_ACCOUNT.STATUS.eq("ACTIVE")));
        };
    }

    private static Condition anyTenant() {
        return DSL.exists(DSL.selectOne().from(LEASE_PARTY).join(LEASE).on(LEASE.ID.eq(LEASE_PARTY.LEASE_ID))
                .where(LEASE_PARTY.CONTACT_ID.eq(CONTACT.ID), LEASE_PARTY.ROLE.eq(TENANT_ROLE),
                        LEASE.ACTIVATED_AT.isNotNull()));
    }

    private static Condition currentTenant(LocalDate today) {
        return DSL.exists(DSL.selectOne().from(LEASE_PARTY).join(LEASE).on(LEASE.ID.eq(LEASE_PARTY.LEASE_ID))
                .where(LEASE_PARTY.CONTACT_ID.eq(CONTACT.ID), LEASE_PARTY.ROLE.eq(TENANT_ROLE),
                        LEASE.ACTIVATED_AT.isNotNull(),
                        LEASE.END_DATE.isNull().or(LEASE.END_DATE.ge(today)),
                        LEASE_PARTY.VALID_TO.isNull().or(LEASE_PARTY.VALID_TO.ge(today))));
    }
}
