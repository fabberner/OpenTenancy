package org.opentenancy.finance;

import static org.opentenancy.jooq.Tables.CONTACT;
import static org.opentenancy.jooq.Tables.LOAN;
import static org.opentenancy.jooq.Tables.LOAN_EVENT;
import static org.opentenancy.jooq.Tables.LOAN_PAYMENT;
import static org.opentenancy.jooq.Tables.LOAN_PROPERTY;
import static org.opentenancy.jooq.Tables.PAYMENT;
import static org.opentenancy.jooq.Tables.PROPERTY;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.opentenancy.finance.LoanPlan.EventType;
import org.opentenancy.finance.LoanPlan.Terms;
import org.opentenancy.finance.LoanPlan.Type;
import org.jooq.DSLContext;
import org.jooq.Record;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Repository;

/** Loans, their properties, events and assigned payments (requirement 070). Requires the tenant to be bound. */
@Repository
class LoanRepository {

    private final DSLContext dsl;

    LoanRepository(DSLContext dsl) {
        this.dsl = dsl;
    }

    enum Purpose {
        PURCHASE,
        MODERNIZATION,
        OTHER
    }

    /** The changeable data of a loan. */
    record LoanData(Long lenderContactId, Long ownerContactId, String loanNumber, Purpose purpose, Type type,
            BigDecimal principal, LocalDate payoutDate, BigDecimal interestRate, LocalDate fixedUntil,
            BigDecimal instalment, BigDecimal repayment, LocalDate firstInstalmentDate, LocalDate endDate,
            String notes) {

        Terms terms() {
            return new Terms(type, principal, payoutDate, interestRate, instalment, repayment, firstInstalmentDate,
                    endDate);
        }

        @Override
        public String toString() {
            return "LoanData[type=" + type + ", redacted]";
        }
    }

    record PropertyShare(long propertyId, String propertyName, BigDecimal sharePercent) {
    }

    record Loan(long id, LoanData data, String lenderName, String ownerName, List<PropertyShare> properties,
            int version) {

        @Override
        public String toString() {
            return "Loan[id=" + id + ", redacted]";
        }
    }

    record StoredEvent(long id, LocalDate date, EventType type, BigDecimal amount, BigDecimal interestRate,
            BigDecimal instalment, int version) {

        LoanPlan.Event event() {
            return new LoanPlan.Event(date, type, amount, interestRate, instalment);
        }
    }

    /** A bank payment assigned to an instalment. */
    record LinkedPayment(LocalDate dueDate, long paymentId, LocalDate bookingDate, BigDecimal amount) {
    }

    List<Loan> list(Long propertyId) {
        var condition = propertyId == null ? DSL.noCondition()
                : DSL.exists(DSL.selectOne().from(LOAN_PROPERTY).where(LOAN_PROPERTY.LOAN_ID.eq(LOAN.ID),
                        LOAN_PROPERTY.PROPERTY_ID.eq(propertyId)));
        return fetch(condition);
    }

    Optional<Loan> find(long id) {
        return fetch(LOAN.ID.eq(id)).stream().findFirst();
    }

    private List<Loan> fetch(org.jooq.Condition condition) {
        var lender = CONTACT.as("lender");
        var owner = CONTACT.as("owner");
        List<Record> rows = dsl.select(LOAN.fields()).select(lender.DISPLAY_NAME, owner.DISPLAY_NAME).from(LOAN)
                .leftJoin(lender).on(lender.ID.eq(LOAN.LENDER_CONTACT_ID))
                .leftJoin(owner).on(owner.ID.eq(LOAN.OWNER_CONTACT_ID))
                .where(condition).orderBy(LOAN.PAYOUT_DATE, LOAN.ID).fetch().stream().toList();
        Map<Long, List<PropertyShare>> shares = new HashMap<>();
        dsl.select(LOAN_PROPERTY.LOAN_ID, PROPERTY.ID, PROPERTY.NAME, LOAN_PROPERTY.SHARE_PERCENT)
                .from(LOAN_PROPERTY).join(PROPERTY).on(PROPERTY.ID.eq(LOAN_PROPERTY.PROPERTY_ID))
                .where(LOAN_PROPERTY.LOAN_ID.in(rows.stream().map(r -> r.get(LOAN.ID)).toList()))
                .orderBy(PROPERTY.NAME)
                .forEach(r -> shares.computeIfAbsent(r.value1(), k -> new ArrayList<>())
                        .add(new PropertyShare(r.value2(), r.value3(), r.value4())));
        return rows.stream().map(r -> new Loan(r.get(LOAN.ID), data(r), r.get(lender.DISPLAY_NAME),
                r.get(owner.DISPLAY_NAME), shares.getOrDefault(r.get(LOAN.ID), List.of()), r.get(LOAN.VERSION)))
                .toList();
    }

    private static LoanData data(Record r) {
        return new LoanData(r.get(LOAN.LENDER_CONTACT_ID), r.get(LOAN.OWNER_CONTACT_ID), r.get(LOAN.LOAN_NUMBER),
                Purpose.valueOf(r.get(LOAN.PURPOSE)), Type.valueOf(r.get(LOAN.TYPE)), r.get(LOAN.PRINCIPAL),
                r.get(LOAN.PAYOUT_DATE), r.get(LOAN.INTEREST_RATE), r.get(LOAN.FIXED_UNTIL), r.get(LOAN.INSTALMENT),
                r.get(LOAN.REPAYMENT), r.get(LOAN.FIRST_INSTALMENT_DATE), r.get(LOAN.END_DATE), r.get(LOAN.NOTES));
    }

    long insert(LoanData d) {
        return dsl.insertInto(LOAN).set(values(d)).returning(LOAN.ID).fetchSingle(LOAN.ID);
    }

    boolean update(long id, int version, LoanData d) {
        return dsl.update(LOAN).set(values(d)).where(LOAN.ID.eq(id), LOAN.VERSION.eq(version)).execute() == 1;
    }

    boolean delete(long id, int version) {
        return dsl.deleteFrom(LOAN).where(LOAN.ID.eq(id), LOAN.VERSION.eq(version)).execute() == 1;
    }

    private static Map<org.jooq.Field<?>, Object> values(LoanData d) {
        Map<org.jooq.Field<?>, Object> values = new HashMap<>();
        values.put(LOAN.LENDER_CONTACT_ID, d.lenderContactId());
        values.put(LOAN.OWNER_CONTACT_ID, d.ownerContactId());
        values.put(LOAN.LOAN_NUMBER, d.loanNumber());
        values.put(LOAN.PURPOSE, d.purpose().name());
        values.put(LOAN.TYPE, d.type().name());
        values.put(LOAN.PRINCIPAL, d.principal());
        values.put(LOAN.PAYOUT_DATE, d.payoutDate());
        values.put(LOAN.INTEREST_RATE, d.interestRate());
        values.put(LOAN.FIXED_UNTIL, d.fixedUntil());
        values.put(LOAN.INSTALMENT, d.instalment());
        values.put(LOAN.REPAYMENT, d.repayment());
        values.put(LOAN.FIRST_INSTALMENT_DATE, d.firstInstalmentDate());
        values.put(LOAN.END_DATE, d.endDate());
        values.put(LOAN.NOTES, d.notes());
        return values;
    }

    void replaceProperties(long loanId, List<PropertyShare> shares) {
        dsl.deleteFrom(LOAN_PROPERTY).where(LOAN_PROPERTY.LOAN_ID.eq(loanId)).execute();
        for (PropertyShare share : shares) {
            dsl.insertInto(LOAN_PROPERTY).set(LOAN_PROPERTY.LOAN_ID, loanId)
                    .set(LOAN_PROPERTY.PROPERTY_ID, share.propertyId())
                    .set(LOAN_PROPERTY.SHARE_PERCENT, share.sharePercent()).execute();
        }
    }

    boolean propertyExists(long propertyId) {
        return dsl.fetchExists(PROPERTY, PROPERTY.ID.eq(propertyId));
    }

    boolean contactExists(long contactId) {
        return dsl.fetchExists(CONTACT, CONTACT.ID.eq(contactId));
    }

    List<StoredEvent> events(long loanId) {
        return dsl.selectFrom(LOAN_EVENT).where(LOAN_EVENT.LOAN_ID.eq(loanId))
                .orderBy(LOAN_EVENT.EVENT_DATE, LOAN_EVENT.ID)
                .fetch(r -> new StoredEvent(r.getId(), r.getEventDate(), EventType.valueOf(r.getType()),
                        r.getAmount(), r.getInterestRate(), r.getInstalment(), r.getVersion()));
    }

    long insertEvent(long loanId, LoanPlan.Event e) {
        return dsl.insertInto(LOAN_EVENT).set(LOAN_EVENT.LOAN_ID, loanId).set(LOAN_EVENT.EVENT_DATE, e.date())
                .set(LOAN_EVENT.TYPE, e.type().name()).set(LOAN_EVENT.AMOUNT, e.amount())
                .set(LOAN_EVENT.INTEREST_RATE, e.interestRate()).set(LOAN_EVENT.INSTALMENT, e.instalment())
                .returning(LOAN_EVENT.ID).fetchSingle(LOAN_EVENT.ID);
    }

    boolean deleteEvent(long loanId, long eventId, int version) {
        return dsl.deleteFrom(LOAN_EVENT).where(LOAN_EVENT.LOAN_ID.eq(loanId), LOAN_EVENT.ID.eq(eventId),
                LOAN_EVENT.VERSION.eq(version)).execute() == 1;
    }

    List<LinkedPayment> payments(long loanId) {
        return dsl.select(LOAN_PAYMENT.DUE_DATE, PAYMENT.ID, PAYMENT.BOOKING_DATE, PAYMENT.AMOUNT)
                .from(LOAN_PAYMENT).join(PAYMENT).on(PAYMENT.ID.eq(LOAN_PAYMENT.PAYMENT_ID))
                .where(LOAN_PAYMENT.LOAN_ID.eq(loanId)).orderBy(LOAN_PAYMENT.DUE_DATE)
                .fetch(r -> new LinkedPayment(r.value1(), r.value2(), r.value3(), r.value4()));
    }

    /** An outgoing payment not linked yet, for suggestions. */
    record PaymentCandidate(long id, LocalDate bookingDate, BigDecimal amount, String counterpartyName,
            String purpose) {

        @Override
        public String toString() {
            return "PaymentCandidate[id=" + id + ", redacted]";
        }
    }

    List<PaymentCandidate> outgoingPayments(BigDecimal amount, LocalDate from, LocalDate to) {
        return dsl.select(PAYMENT.ID, PAYMENT.BOOKING_DATE, PAYMENT.AMOUNT, PAYMENT.COUNTERPARTY_NAME, PAYMENT.PURPOSE)
                .from(PAYMENT)
                .where(PAYMENT.DIRECTION.eq("OUT"), PAYMENT.BOOKING_DATE.between(from, to),
                        PAYMENT.AMOUNT.eq(amount),
                        DSL.notExists(DSL.selectOne().from(LOAN_PAYMENT).where(LOAN_PAYMENT.PAYMENT_ID.eq(PAYMENT.ID))))
                .orderBy(PAYMENT.BOOKING_DATE)
                .fetch(r -> new PaymentCandidate(r.value1(), r.value2(), r.value3(), r.value4(), r.value5()));
    }

    boolean outgoingPaymentExists(long paymentId) {
        return dsl.fetchExists(PAYMENT, PAYMENT.ID.eq(paymentId), PAYMENT.DIRECTION.eq("OUT"));
    }

    void linkPayment(long loanId, LocalDate dueDate, long paymentId) {
        dsl.insertInto(LOAN_PAYMENT).set(LOAN_PAYMENT.LOAN_ID, loanId).set(LOAN_PAYMENT.DUE_DATE, dueDate)
                .set(LOAN_PAYMENT.PAYMENT_ID, paymentId)
                .onConflict(LOAN_PAYMENT.LOAN_ID, LOAN_PAYMENT.DUE_DATE).doUpdate()
                .set(LOAN_PAYMENT.PAYMENT_ID, paymentId).execute();
    }

    void unlinkPayment(long loanId, LocalDate dueDate) {
        dsl.deleteFrom(LOAN_PAYMENT).where(LOAN_PAYMENT.LOAN_ID.eq(loanId), LOAN_PAYMENT.DUE_DATE.eq(dueDate))
                .execute();
    }
}
