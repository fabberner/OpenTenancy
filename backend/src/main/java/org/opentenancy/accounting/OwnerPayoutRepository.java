package org.opentenancy.accounting;

import static org.opentenancy.jooq.Tables.BANK_ACCOUNT;
import static org.opentenancy.jooq.Tables.CONTACT;
import static org.opentenancy.jooq.Tables.MANAGED_BANK_ACCOUNT_PROPERTY;
import static org.opentenancy.jooq.Tables.MANAGEMENT_FEE;
import static org.opentenancy.jooq.Tables.OWNERSHIP;
import static org.opentenancy.jooq.Tables.OWNER_PAYOUT;
import static org.opentenancy.jooq.Tables.PAYMENT;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.jooq.Condition;
import org.jooq.DSLContext;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Repository;

/** Payouts to owners and management fees of properties (requirement 023, decisions 77 and 78). */
@Repository
class OwnerPayoutRepository {

    private final DSLContext dsl;

    OwnerPayoutRepository(DSLContext dsl) {
        this.dsl = dsl;
    }

    /** A payout: the outgoing payment and the owner it was paid to (personal data). */
    record Payout(long id, long paymentId, LocalDate bookingDate, BigDecimal amount, String counterpartyName,
            long ownerContactId, String ownerName, long propertyId) {

        @Override
        public String toString() {
            return "Payout[id=" + id + ", paymentId=" + paymentId + ", redacted]";
        }
    }

    /** An open outgoing payment that may be a payout; {@code suggestedOwnerId} if the IBAN is an owner's. */
    record Candidate(long paymentId, LocalDate bookingDate, BigDecimal amount, String counterpartyName,
            String purpose, Long suggestedOwnerId) {

        @Override
        public String toString() {
            return "Candidate[paymentId=" + paymentId + ", redacted]";
        }
    }

    List<Payout> list(long propertyId) {
        return dsl.select(OWNER_PAYOUT.ID, OWNER_PAYOUT.PAYMENT_ID, PAYMENT.BOOKING_DATE, PAYMENT.AMOUNT,
                        PAYMENT.COUNTERPARTY_NAME, OWNER_PAYOUT.OWNER_CONTACT_ID, CONTACT.DISPLAY_NAME,
                        OWNER_PAYOUT.PROPERTY_ID)
                .from(OWNER_PAYOUT).join(PAYMENT).on(PAYMENT.ID.eq(OWNER_PAYOUT.PAYMENT_ID))
                .join(CONTACT).on(CONTACT.ID.eq(OWNER_PAYOUT.OWNER_CONTACT_ID))
                .where(OWNER_PAYOUT.PROPERTY_ID.eq(propertyId))
                .orderBy(PAYMENT.BOOKING_DATE.desc(), OWNER_PAYOUT.ID.desc())
                .fetch(r -> new Payout(r.value1(), r.value2(), r.value3(), r.value4(), r.value5(), r.value6(),
                        r.value7(), r.value8()));
    }

    Optional<Payout> find(long id) {
        return dsl.select(OWNER_PAYOUT.ID, OWNER_PAYOUT.PAYMENT_ID, PAYMENT.BOOKING_DATE, PAYMENT.AMOUNT,
                        PAYMENT.COUNTERPARTY_NAME, OWNER_PAYOUT.OWNER_CONTACT_ID, CONTACT.DISPLAY_NAME,
                        OWNER_PAYOUT.PROPERTY_ID)
                .from(OWNER_PAYOUT).join(PAYMENT).on(PAYMENT.ID.eq(OWNER_PAYOUT.PAYMENT_ID))
                .join(CONTACT).on(CONTACT.ID.eq(OWNER_PAYOUT.OWNER_CONTACT_ID))
                .where(OWNER_PAYOUT.ID.eq(id))
                .fetchOptional(r -> new Payout(r.value1(), r.value2(), r.value3(), r.value4(), r.value5(),
                        r.value6(), r.value7(), r.value8()));
    }

    /** Open outgoing payments (not linked to a bill or payout), newest first. */
    List<Candidate> candidates(long propertyId) {
        var owners = DSL.select(BANK_ACCOUNT.CONTACT_ID).from(BANK_ACCOUNT).join(OWNERSHIP)
                .on(OWNERSHIP.OWNER_CONTACT_ID.eq(BANK_ACCOUNT.CONTACT_ID))
                .where(OWNERSHIP.PROPERTY_ID.eq(propertyId), BANK_ACCOUNT.IBAN.eq(PAYMENT.COUNTERPARTY_IBAN))
                .limit(1);
        return dsl.select(PAYMENT.ID, PAYMENT.BOOKING_DATE, PAYMENT.AMOUNT, PAYMENT.COUNTERPARTY_NAME,
                        PAYMENT.PURPOSE, DSL.field(owners))
                .from(PAYMENT)
                .where(PAYMENT.DIRECTION.eq(PaymentDirection.OUT.name()),
                        PAYMENT.STATUS.eq(PaymentStatus.OPEN.name()), ofProperty(propertyId))
                .orderBy(PAYMENT.BOOKING_DATE.desc(), PAYMENT.ID.desc())
                .limit(200)
                .fetch(r -> new Candidate(r.value1(), r.value2(), r.value3(), r.value4(), r.value5(), r.value6()));
    }

    /**
     * Payments that can be a payout of the property (requirement 149): from an account of the property, from an account
     * that serves no property (the management's own) or entered without an account – not from another property's
     * account.
     */
    private static Condition ofProperty(long propertyId) {
        var accountsOfProperty = DSL.select(MANAGED_BANK_ACCOUNT_PROPERTY.BANK_ACCOUNT_ID)
                .from(MANAGED_BANK_ACCOUNT_PROPERTY).where(MANAGED_BANK_ACCOUNT_PROPERTY.PROPERTY_ID.eq(propertyId));
        var accountsOfAnyProperty = DSL.select(MANAGED_BANK_ACCOUNT_PROPERTY.BANK_ACCOUNT_ID)
                .from(MANAGED_BANK_ACCOUNT_PROPERTY);
        return PAYMENT.BANK_ACCOUNT_ID.isNull().or(PAYMENT.BANK_ACCOUNT_ID.in(accountsOfProperty))
                .or(PAYMENT.BANK_ACCOUNT_ID.notIn(accountsOfAnyProperty));
    }

    /** Whether the contact owns (or owned) the whole property or one of its units. */
    boolean isOwner(long propertyId, long contactId) {
        return dsl.fetchExists(OWNERSHIP, OWNERSHIP.PROPERTY_ID.eq(propertyId),
                OWNERSHIP.OWNER_CONTACT_ID.eq(contactId));
    }

    long insert(long paymentId, long ownerContactId, long propertyId) {
        return dsl.insertInto(OWNER_PAYOUT)
                .set(OWNER_PAYOUT.PAYMENT_ID, paymentId)
                .set(OWNER_PAYOUT.OWNER_CONTACT_ID, ownerContactId)
                .set(OWNER_PAYOUT.PROPERTY_ID, propertyId)
                .returning(OWNER_PAYOUT.ID).fetchSingle(OWNER_PAYOUT.ID);
    }

    void delete(long id) {
        dsl.deleteFrom(OWNER_PAYOUT).where(OWNER_PAYOUT.ID.eq(id)).execute();
    }

    // Management fees

    record Fee(long id, long propertyId, String unitType, BigDecimal monthlyNetAmount, LocalDate validFrom,
            int version) {
    }

    List<Fee> fees(long propertyId) {
        return dsl.selectFrom(MANAGEMENT_FEE).where(MANAGEMENT_FEE.PROPERTY_ID.eq(propertyId))
                .orderBy(MANAGEMENT_FEE.UNIT_TYPE, MANAGEMENT_FEE.VALID_FROM.desc())
                .fetch(r -> new Fee(r.getId(), r.getPropertyId(), r.getUnitType(), r.getMonthlyNetAmount(),
                        r.getValidFrom(), r.getVersion()));
    }

    /** Saves the fee of a unit type from a date; replaces the amount if a fee starts on the same date. */
    void saveFee(long propertyId, String unitType, BigDecimal amount, LocalDate validFrom) {
        dsl.insertInto(MANAGEMENT_FEE)
                .set(MANAGEMENT_FEE.PROPERTY_ID, propertyId)
                .set(MANAGEMENT_FEE.UNIT_TYPE, unitType)
                .set(MANAGEMENT_FEE.MONTHLY_NET_AMOUNT, amount)
                .set(MANAGEMENT_FEE.VALID_FROM, validFrom)
                .onConflict(MANAGEMENT_FEE.PROPERTY_ID, MANAGEMENT_FEE.UNIT_TYPE, MANAGEMENT_FEE.VALID_FROM)
                .doUpdate().set(MANAGEMENT_FEE.MONTHLY_NET_AMOUNT, amount)
                .execute();
    }

    boolean deleteFee(long propertyId, long id, int version) {
        return dsl.deleteFrom(MANAGEMENT_FEE).where(MANAGEMENT_FEE.ID.eq(id),
                MANAGEMENT_FEE.PROPERTY_ID.eq(propertyId), MANAGEMENT_FEE.VERSION.eq(version)).execute() == 1;
    }
}
