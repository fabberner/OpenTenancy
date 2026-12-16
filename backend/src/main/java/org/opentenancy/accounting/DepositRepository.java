package org.opentenancy.accounting;

import static org.opentenancy.jooq.Tables.BANK_ACCOUNT;
import static org.opentenancy.jooq.Tables.CHARGE;
import static org.opentenancy.jooq.Tables.CONTACT;
import static org.opentenancy.jooq.Tables.DEPOSIT;
import static org.opentenancy.jooq.Tables.DEPOSIT_DEDUCTION;
import static org.opentenancy.jooq.Tables.DEPOSIT_INTEREST;
import static org.opentenancy.jooq.Tables.DEPOSIT_SETTLEMENT;
import static org.opentenancy.jooq.Tables.LEASE;
import static org.opentenancy.jooq.Tables.LEASE_PARTY;
import static org.opentenancy.jooq.Tables.LEASE_UNIT;
import static org.opentenancy.jooq.Tables.PAYMENT_ALLOCATION;
import static org.opentenancy.jooq.Tables.PROPERTY;
import static org.opentenancy.jooq.Tables.UNIT;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

import org.jooq.Condition;
import org.jooq.DSLContext;
import org.jooq.Record1;
import org.jooq.Record2;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Repository;

/** Deposits, their interest and settlements (requirement 072). Requires the tenant to be bound. */
@Repository
class DepositRepository {

    /** The user of the request, as the audit trigger records it. */
    private static final org.jooq.Field<Long> CURRENT_USER = DSL.field("current_app_user_id()", Long.class);

    private final DSLContext dsl;

    DepositRepository(DSLContext dsl) {
        this.dsl = dsl;
    }

    /** A deposit with what the settlement needs of its lease. */
    record DepositInfo(long id, long leaseId, String leaseReference, long propertyId, String propertyName,
            String countryCode, String type, BigDecimal amount, int instalments, LocalDate receivedDate,
            LocalDate returnedDate, BigDecimal returnedAmount, LocalDate leaseEndDate, LocalDate moveOutDate) {

        boolean money() {
            return "CASH".equals(type) || "SAVINGS_ACCOUNT".equals(type);
        }

        @Override
        public String toString() {
            return "DepositInfo[id=" + id + ", leaseId=" + leaseId + ", redacted]";
        }
    }

    Optional<DepositInfo> ofLease(long leaseId) {
        return deposits(DEPOSIT.LEASE_ID.eq(leaseId)).stream().findFirst();
    }

    List<DepositInfo> deposits(Condition condition) {
        return dsl.select(DEPOSIT.ID, DEPOSIT.LEASE_ID, LEASE.REFERENCE, LEASE.PROPERTY_ID, PROPERTY.NAME,
                        PROPERTY.COUNTRY_CODE, DEPOSIT.TYPE, DEPOSIT.AMOUNT, DEPOSIT.INSTALMENTS,
                        DEPOSIT.RECEIVED_DATE, DEPOSIT.RETURNED_DATE, DEPOSIT.RETURNED_AMOUNT, LEASE.END_DATE,
                        LEASE.MOVE_OUT_DATE)
                .from(DEPOSIT).join(LEASE).on(LEASE.ID.eq(DEPOSIT.LEASE_ID))
                .join(PROPERTY).on(PROPERTY.ID.eq(LEASE.PROPERTY_ID))
                .where(condition).orderBy(PROPERTY.NAME, LEASE.REFERENCE, DEPOSIT.ID)
                .fetch(r -> new DepositInfo(r.value1(), r.value2(), r.value3(), r.value4(), r.value5(), r.value6(),
                        r.value7(), r.value8(), r.value9().intValue(), r.value10(), r.value11(), r.value12(),
                        r.value13(), r.value14()));
    }

    /** Agreed and paid amounts of the deposit charges per lease; leases without deposit charges are missing. */
    record ChargedDeposit(BigDecimal charged, BigDecimal paid) {
    }

    Map<Long, ChargedDeposit> chargedDeposits(Collection<Long> leaseIds) {
        var paid = DSL.select(DSL.coalesce(DSL.sum(PAYMENT_ALLOCATION.AMOUNT), BigDecimal.ZERO))
                .from(PAYMENT_ALLOCATION).where(PAYMENT_ALLOCATION.CHARGE_ID.eq(CHARGE.ID)).asField("paid");
        Map<Long, ChargedDeposit> result = new HashMap<>();
        dsl.select(CHARGE.LEASE_ID, CHARGE.AMOUNT, paid).from(CHARGE)
                .where(CHARGE.LEASE_ID.in(leaseIds), CHARGE.TYPE.eq(ChargeType.DEPOSIT.name()))
                .forEach(r -> result.merge(r.value1(), new ChargedDeposit(r.value2(), (BigDecimal) r.value3()),
                        (a, b) -> new ChargedDeposit(a.charged().add(b.charged()), a.paid().add(b.paid()))));
        return result;
    }

    // Interest

    record Interest(long id, LocalDate date, BigDecimal amount, int version) {
    }

    List<Interest> interest(long depositId) {
        return dsl.selectFrom(DEPOSIT_INTEREST).where(DEPOSIT_INTEREST.DEPOSIT_ID.eq(depositId))
                .orderBy(DEPOSIT_INTEREST.INTEREST_DATE, DEPOSIT_INTEREST.ID)
                .fetch(r -> new Interest(r.getId(), r.getInterestDate(), r.getAmount(), r.getVersion()));
    }

    Map<Long, BigDecimal> interestSums(Collection<Long> depositIds) {
        return dsl.select(DEPOSIT_INTEREST.DEPOSIT_ID, DSL.sum(DEPOSIT_INTEREST.AMOUNT)).from(DEPOSIT_INTEREST)
                .where(DEPOSIT_INTEREST.DEPOSIT_ID.in(depositIds)).groupBy(DEPOSIT_INTEREST.DEPOSIT_ID)
                .fetchMap(Record2::value1, Record2::value2);
    }

    long insertInterest(long depositId, LocalDate date, BigDecimal amount) {
        return dsl.insertInto(DEPOSIT_INTEREST).set(DEPOSIT_INTEREST.DEPOSIT_ID, depositId)
                .set(DEPOSIT_INTEREST.INTEREST_DATE, date).set(DEPOSIT_INTEREST.AMOUNT, amount)
                .returning(DEPOSIT_INTEREST.ID).fetchSingle(DEPOSIT_INTEREST.ID);
    }

    boolean deleteInterest(long depositId, long id, int version) {
        return dsl.deleteFrom(DEPOSIT_INTEREST).where(DEPOSIT_INTEREST.ID.eq(id),
                DEPOSIT_INTEREST.DEPOSIT_ID.eq(depositId), DEPOSIT_INTEREST.VERSION.eq(version)).execute() == 1;
    }

    // Settlement

    record Deduction(String kind, Long chargeId, String reason, BigDecimal amount, Long handoverProtocolId,
            Long ticketId) {

        @Override
        public String toString() {
            return "Deduction[kind=" + kind + ", redacted]";
        }
    }

    /** A stored settlement; amounts as calculated when it was saved or finalized. */
    record Settlement(long id, long depositId, String status, BigDecimal balance, BigDecimal offsetAmount,
            BigDecimal retentionAmount, String retentionReason, BigDecimal payoutAmount, String payoutIban,
            LocalDate guaranteeReturnedDate, BigDecimal guaranteeClaimAmount, Long letterDocumentId,
            OffsetDateTime finalizedAt, BigDecimal releaseOffsetAmount, BigDecimal releasePayoutAmount,
            Long releaseLetterDocumentId, OffsetDateTime releasedAt, List<Deduction> deductions, int version) {

        @Override
        public String toString() {
            return "Settlement[id=" + id + ", status=" + status + ", redacted]";
        }
    }

    Optional<Settlement> settlement(long depositId) {
        return dsl.selectFrom(DEPOSIT_SETTLEMENT).where(DEPOSIT_SETTLEMENT.DEPOSIT_ID.eq(depositId))
                .fetchOptional(r -> new Settlement(r.getId(), r.getDepositId(), r.getStatus(), r.getBalance(),
                        r.getOffsetAmount(), r.getRetentionAmount(), r.getRetentionReason(), r.getPayoutAmount(),
                        r.getPayoutIban(), r.getGuaranteeReturnedDate(), r.getGuaranteeClaimAmount(),
                        r.getLetterDocumentId(), r.getFinalizedAt(), r.getReleaseOffsetAmount(),
                        r.getReleasePayoutAmount(), r.getReleaseLetterDocumentId(), r.getReleasedAt(),
                        deductions(r.getId()), r.getVersion()));
    }

    /** Status of the settlements per deposit, for the overview. */
    Map<Long, Settlement> settlements(Collection<Long> depositIds) {
        return dsl.selectFrom(DEPOSIT_SETTLEMENT).where(DEPOSIT_SETTLEMENT.DEPOSIT_ID.in(depositIds))
                .fetch(r -> new Settlement(r.getId(), r.getDepositId(), r.getStatus(), r.getBalance(),
                        r.getOffsetAmount(), r.getRetentionAmount(), r.getRetentionReason(), r.getPayoutAmount(),
                        r.getPayoutIban(), r.getGuaranteeReturnedDate(), r.getGuaranteeClaimAmount(),
                        r.getLetterDocumentId(), r.getFinalizedAt(), r.getReleaseOffsetAmount(),
                        r.getReleasePayoutAmount(), r.getReleaseLetterDocumentId(), r.getReleasedAt(), List.of(),
                        r.getVersion()))
                .stream().collect(Collectors.toMap(Settlement::depositId, s -> s));
    }

    private List<Deduction> deductions(long settlementId) {
        return dsl.selectFrom(DEPOSIT_DEDUCTION).where(DEPOSIT_DEDUCTION.SETTLEMENT_ID.eq(settlementId))
                .orderBy(DEPOSIT_DEDUCTION.POSITION, DEPOSIT_DEDUCTION.ID)
                .fetch(r -> new Deduction(r.getKind(), r.getChargeId(), r.getReason(), r.getAmount(),
                        r.getHandoverProtocolId(), r.getTicketId()));
    }

    /** The draft's input: what the user entered and the amounts calculated from it. */
    record Draft(BigDecimal balance, BigDecimal offset, BigDecimal retention, String retentionReason,
            BigDecimal payout, String payoutIban, LocalDate guaranteeReturnedDate, BigDecimal guaranteeClaim,
            List<Deduction> deductions) {

        @Override
        public String toString() {
            return "Draft[redacted]";
        }
    }

    /** Inserts or updates the draft and replaces its deductions; false on a concurrent change. */
    boolean saveDraft(long depositId, Integer version, Draft draft) {
        Long id;
        if (version == null) {
            id = dsl.insertInto(DEPOSIT_SETTLEMENT).set(DEPOSIT_SETTLEMENT.DEPOSIT_ID, depositId)
                    .set(draftValues(draft)).onConflictDoNothing().returning(DEPOSIT_SETTLEMENT.ID)
                    .fetchOptional(DEPOSIT_SETTLEMENT.ID).orElse(null);
        } else {
            id = dsl.update(DEPOSIT_SETTLEMENT).set(draftValues(draft))
                    .where(DEPOSIT_SETTLEMENT.DEPOSIT_ID.eq(depositId), DEPOSIT_SETTLEMENT.VERSION.eq(version),
                            DEPOSIT_SETTLEMENT.STATUS.eq("DRAFT"))
                    .returning(DEPOSIT_SETTLEMENT.ID).fetchOptional(DEPOSIT_SETTLEMENT.ID).orElse(null);
        }
        if (id == null) {
            return false;
        }
        dsl.deleteFrom(DEPOSIT_DEDUCTION).where(DEPOSIT_DEDUCTION.SETTLEMENT_ID.eq(id)).execute();
        int position = 0;
        for (Deduction d : draft.deductions()) {
            dsl.insertInto(DEPOSIT_DEDUCTION).set(DEPOSIT_DEDUCTION.SETTLEMENT_ID, id)
                    .set(DEPOSIT_DEDUCTION.KIND, d.kind()).set(DEPOSIT_DEDUCTION.CHARGE_ID, d.chargeId())
                    .set(DEPOSIT_DEDUCTION.REASON, d.reason()).set(DEPOSIT_DEDUCTION.AMOUNT, d.amount())
                    .set(DEPOSIT_DEDUCTION.HANDOVER_PROTOCOL_ID, d.handoverProtocolId())
                    .set(DEPOSIT_DEDUCTION.TICKET_ID, d.ticketId()).set(DEPOSIT_DEDUCTION.POSITION, position++)
                    .execute();
        }
        return true;
    }

    private static Map<org.jooq.Field<?>, Object> draftValues(Draft d) {
        Map<org.jooq.Field<?>, Object> values = new HashMap<>();
        values.put(DEPOSIT_SETTLEMENT.BALANCE, d.balance());
        values.put(DEPOSIT_SETTLEMENT.OFFSET_AMOUNT, d.offset());
        values.put(DEPOSIT_SETTLEMENT.RETENTION_AMOUNT, d.retention());
        values.put(DEPOSIT_SETTLEMENT.RETENTION_REASON, d.retentionReason());
        values.put(DEPOSIT_SETTLEMENT.PAYOUT_AMOUNT, d.payout());
        values.put(DEPOSIT_SETTLEMENT.PAYOUT_IBAN, d.payoutIban());
        values.put(DEPOSIT_SETTLEMENT.GUARANTEE_RETURNED_DATE, d.guaranteeReturnedDate());
        values.put(DEPOSIT_SETTLEMENT.GUARANTEE_CLAIM_AMOUNT, d.guaranteeClaim());
        return values;
    }

    boolean deleteDraft(long depositId, int version) {
        return dsl.deleteFrom(DEPOSIT_SETTLEMENT).where(DEPOSIT_SETTLEMENT.DEPOSIT_ID.eq(depositId),
                DEPOSIT_SETTLEMENT.VERSION.eq(version), DEPOSIT_SETTLEMENT.STATUS.eq("DRAFT")).execute() == 1;
    }

    boolean finalizeSettlement(long settlementId, int version, Long offsetPaymentId, Long letterDocumentId) {
        return dsl.update(DEPOSIT_SETTLEMENT).set(DEPOSIT_SETTLEMENT.STATUS, "FINAL")
                .set(DEPOSIT_SETTLEMENT.OFFSET_PAYMENT_ID, offsetPaymentId)
                .set(DEPOSIT_SETTLEMENT.LETTER_DOCUMENT_ID, letterDocumentId)
                .set(DEPOSIT_SETTLEMENT.FINALIZED_AT, OffsetDateTime.now())
                .set(DEPOSIT_SETTLEMENT.FINALIZED_BY, CURRENT_USER)
                .where(DEPOSIT_SETTLEMENT.ID.eq(settlementId), DEPOSIT_SETTLEMENT.VERSION.eq(version),
                        DEPOSIT_SETTLEMENT.STATUS.eq("DRAFT"))
                .execute() == 1;
    }

    boolean release(long settlementId, int version, BigDecimal offset, BigDecimal payout, Long paymentId,
            Long letterDocumentId) {
        return dsl.update(DEPOSIT_SETTLEMENT).set(DEPOSIT_SETTLEMENT.STATUS, "RETENTION_RELEASED")
                .set(DEPOSIT_SETTLEMENT.RELEASE_OFFSET_AMOUNT, offset)
                .set(DEPOSIT_SETTLEMENT.RELEASE_PAYOUT_AMOUNT, payout)
                .set(DEPOSIT_SETTLEMENT.RELEASE_PAYMENT_ID, paymentId)
                .set(DEPOSIT_SETTLEMENT.RELEASE_LETTER_DOCUMENT_ID, letterDocumentId)
                .set(DEPOSIT_SETTLEMENT.RELEASED_AT, OffsetDateTime.now())
                .set(DEPOSIT_SETTLEMENT.RELEASED_BY, CURRENT_USER)
                .where(DEPOSIT_SETTLEMENT.ID.eq(settlementId), DEPOSIT_SETTLEMENT.VERSION.eq(version),
                        DEPOSIT_SETTLEMENT.STATUS.eq("FINAL"))
                .execute() == 1;
    }

    /** Records the return of the deposit on the lease (date and the amount paid out so far). */
    void returned(long depositId, LocalDate date, BigDecimal amount) {
        dsl.update(DEPOSIT).set(DEPOSIT.RETURNED_DATE, date).set(DEPOSIT.RETURNED_AMOUNT, amount)
                .where(DEPOSIT.ID.eq(depositId)).execute();
    }

    // Names for the overview and the letter

    Map<Long, List<String>> unitNames(Collection<Long> leaseIds) {
        return dsl.select(LEASE_UNIT.LEASE_ID, UNIT.NAME).from(LEASE_UNIT).join(UNIT).on(UNIT.ID.eq(LEASE_UNIT.UNIT_ID))
                .where(LEASE_UNIT.LEASE_ID.in(leaseIds)).orderBy(UNIT.NAME)
                .fetchGroups(Record2::value1, Record2::value2);
    }

    Map<Long, List<String>> tenantNames(Collection<Long> leaseIds) {
        return dsl.select(LEASE_PARTY.LEASE_ID, CONTACT.DISPLAY_NAME).from(LEASE_PARTY)
                .join(CONTACT).on(CONTACT.ID.eq(LEASE_PARTY.CONTACT_ID))
                .where(LEASE_PARTY.LEASE_ID.in(leaseIds), LEASE_PARTY.ROLE.eq("TENANT"))
                .orderBy(CONTACT.DISPLAY_NAME).fetchGroups(Record2::value1, Record2::value2);
    }

    /** The IBANs of the tenants of the lease, to choose the payout account. */
    List<String> tenantIbans(long leaseId) {
        return dsl.selectDistinct(BANK_ACCOUNT.IBAN).from(LEASE_PARTY)
                .join(BANK_ACCOUNT).on(BANK_ACCOUNT.CONTACT_ID.eq(LEASE_PARTY.CONTACT_ID))
                .where(LEASE_PARTY.LEASE_ID.eq(leaseId), LEASE_PARTY.ROLE.eq("TENANT"))
                .orderBy(BANK_ACCOUNT.IBAN).fetch(Record1::value1);
    }
}
