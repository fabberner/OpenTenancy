package org.opentenancy.accounting;

import static org.opentenancy.jooq.Tables.BUILDING;
import static org.opentenancy.jooq.Tables.CHARGE;
import static org.opentenancy.jooq.Tables.COMMUNITY_BANK_ACCOUNT;
import static org.opentenancy.jooq.Tables.DIRECT_DEBIT_LINE;
import static org.opentenancy.jooq.Tables.DIRECT_DEBIT_RUN;
import static org.opentenancy.jooq.Tables.LEASE;
import static org.opentenancy.jooq.Tables.MANAGED_BANK_ACCOUNT;
import static org.opentenancy.jooq.Tables.MANAGED_BANK_ACCOUNT_PROPERTY;
import static org.opentenancy.jooq.Tables.ORGANIZATION;
import static org.opentenancy.jooq.Tables.PAYMENT;
import static org.opentenancy.jooq.Tables.SEPA_MANDATE;
import static org.opentenancy.jooq.Tables.UNIT;
import static org.opentenancy.jooq.Tables.UNIT_ACCOUNT;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

import org.opentenancy.shared.api.PageQuery;
import org.opentenancy.shared.api.PageResponse;
import org.jooq.Condition;
import org.jooq.DSLContext;
import org.jooq.Record1;
import org.jooq.Record;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Repository;

/** SEPA mandates and direct debit runs (requirement 181). Requires the tenant to be bound. */
@Repository
class DirectDebitRepository {

    private final DSLContext dsl;

    DirectDebitRepository(DSLContext dsl) {
        this.dsl = dsl;
    }

    enum MandateStatus {
        PENDING, ACTIVE, SUSPENDED, REVOKED
    }

    enum RunStatus {
        DRAFT, CREATED, SUBMITTED
    }

    enum LineStatus {
        PLANNED, COLLECTED, RETURNED
    }

    record MandateData(String debtorName, String iban, String bic, LocalDate signedOn) {

        @Override
        public String toString() {
            return "MandateData[redacted]";
        }
    }

    record Mandate(long id, Debtor debtor, MandateData data, String reference, MandateStatus status,
            LocalDate revokedOn, LocalDate lastUsedOn, String lastReturnReason, Long documentId,
            BigDecimal notifiedAmount, LocalDate notifiedOn, int version) {

        @Override
        public String toString() {
            return "Mandate[id=" + id + ", status=" + status + ", redacted]";
        }
    }

    // Creditor identifiers

    Optional<String> organizationCreditorId() {
        return dsl.select(ORGANIZATION.CREDITOR_ID).from(ORGANIZATION)
                .where(ORGANIZATION.ID.eq(DSL.field("current_tenant_id()", Long.class)))
                .fetchOptional(ORGANIZATION.CREDITOR_ID).filter(java.util.Objects::nonNull);
    }

    void setOrganizationCreditorId(String creditorId) {
        dsl.update(ORGANIZATION).set(ORGANIZATION.CREDITOR_ID, creditorId)
                .where(ORGANIZATION.ID.eq(DSL.field("current_tenant_id()", Long.class))).execute();
    }

    String organizationName() {
        return dsl.select(DSL.coalesce(ORGANIZATION.SENDER_NAME, ORGANIZATION.NAME)).from(ORGANIZATION)
                .where(ORGANIZATION.ID.eq(DSL.field("current_tenant_id()", Long.class))).fetchOne(Record1::value1);
    }

    record Account(long id, String name, String iban, String bic, String creditorId) {
    }

    Optional<Account> account(long id) {
        return dsl.selectFrom(MANAGED_BANK_ACCOUNT).where(MANAGED_BANK_ACCOUNT.ID.eq(id))
                .fetchOptional(r -> new Account(r.getId(), r.getName(), r.getIban(), r.getBic(), r.getCreditorId()));
    }

    List<Account> accounts() {
        return dsl.selectFrom(MANAGED_BANK_ACCOUNT).orderBy(MANAGED_BANK_ACCOUNT.NAME)
                .fetch(r -> new Account(r.getId(), r.getName(), r.getIban(), r.getBic(), r.getCreditorId()));
    }

    void setAccountCreditorId(long id, String creditorId) {
        dsl.update(MANAGED_BANK_ACCOUNT).set(MANAGED_BANK_ACCOUNT.CREDITOR_ID, creditorId)
                .where(MANAGED_BANK_ACCOUNT.ID.eq(id)).execute();
    }

    // Mandates

    List<Mandate> mandates(Debtor debtor) {
        Condition of = debtor.isLease() ? SEPA_MANDATE.LEASE_ID.eq(debtor.id())
                : SEPA_MANDATE.UNIT_ACCOUNT_ID.eq(debtor.id());
        return dsl.selectFrom(SEPA_MANDATE).where(of).orderBy(SEPA_MANDATE.ID.desc())
                .fetch(DirectDebitRepository::toMandate);
    }

    Optional<Mandate> mandate(long id) {
        return dsl.selectFrom(SEPA_MANDATE).where(SEPA_MANDATE.ID.eq(id)).fetchOptional(DirectDebitRepository::toMandate);
    }

    long insertMandate(Debtor debtor, MandateData d, String reference, MandateStatus status) {
        return dsl.insertInto(SEPA_MANDATE).set(SEPA_MANDATE.LEASE_ID, debtor.leaseId())
                .set(SEPA_MANDATE.UNIT_ACCOUNT_ID, debtor.unitAccountId())
                .set(SEPA_MANDATE.DEBTOR_NAME, d.debtorName()).set(SEPA_MANDATE.IBAN, d.iban())
                .set(SEPA_MANDATE.BIC, d.bic()).set(SEPA_MANDATE.SIGNED_ON, d.signedOn())
                .set(SEPA_MANDATE.REFERENCE, reference).set(SEPA_MANDATE.STATUS, status.name())
                .returning(SEPA_MANDATE.ID).fetchOne(SEPA_MANDATE.ID);
    }

    boolean updateMandate(long id, int version, MandateData d, MandateStatus status) {
        return dsl.update(SEPA_MANDATE).set(SEPA_MANDATE.DEBTOR_NAME, d.debtorName()).set(SEPA_MANDATE.IBAN, d.iban())
                .set(SEPA_MANDATE.BIC, d.bic()).set(SEPA_MANDATE.SIGNED_ON, d.signedOn())
                .set(SEPA_MANDATE.STATUS, status.name())
                .where(SEPA_MANDATE.ID.eq(id), SEPA_MANDATE.VERSION.eq(version)).execute() == 1;
    }

    boolean setMandateStatus(long id, int version, MandateStatus status, LocalDate revokedOn) {
        return dsl.update(SEPA_MANDATE).set(SEPA_MANDATE.STATUS, status.name()).set(SEPA_MANDATE.REVOKED_ON, revokedOn)
                .where(SEPA_MANDATE.ID.eq(id), SEPA_MANDATE.VERSION.eq(version)).execute() == 1;
    }

    void setMandateDocument(long id, long documentId) {
        dsl.update(SEPA_MANDATE).set(SEPA_MANDATE.DOCUMENT_ID, documentId).where(SEPA_MANDATE.ID.eq(id)).execute();
    }

    void notified(long id, BigDecimal amount, LocalDate on) {
        dsl.update(SEPA_MANDATE).set(SEPA_MANDATE.NOTIFIED_AMOUNT, amount).set(SEPA_MANDATE.NOTIFIED_ON, on)
                .where(SEPA_MANDATE.ID.eq(id)).execute();
    }

    void used(long id, LocalDate on) {
        dsl.update(SEPA_MANDATE).set(SEPA_MANDATE.LAST_USED_ON, on).where(SEPA_MANDATE.ID.eq(id)).execute();
    }

    void returned(long id, String reason, boolean suspend) {
        var update = dsl.update(SEPA_MANDATE).set(SEPA_MANDATE.LAST_RETURN_REASON, reason);
        if (suspend) {
            update = update.set(SEPA_MANDATE.STATUS, MandateStatus.SUSPENDED.name());
        }
        update.where(SEPA_MANDATE.ID.eq(id)).execute();
    }

    int countMandates(Debtor debtor) {
        return dsl.fetchCount(SEPA_MANDATE, debtor.isLease() ? SEPA_MANDATE.LEASE_ID.eq(debtor.id())
                : SEPA_MANDATE.UNIT_ACCOUNT_ID.eq(debtor.id()));
    }

    /**
     * The house money of the latest month charged to a unit account: the planned amount of a month whose charges are
     * not generated yet.
     */
    BigDecimal latestHouseMoney(long unitAccountId) {
        Condition houseMoney = CHARGE.UNIT_ACCOUNT_ID.eq(unitAccountId)
                .and(CHARGE.TYPE.eq(ChargeType.HOUSE_MONEY.name()));
        LocalDate latest = dsl.select(DSL.max(CHARGE.PERIOD_FROM)).from(CHARGE).where(houseMoney).fetchOne(0,
                LocalDate.class);
        if (latest == null) {
            return BigDecimal.ZERO;
        }
        BigDecimal sum = dsl.select(DSL.sum(CHARGE.AMOUNT)).from(CHARGE).where(houseMoney,
                CHARGE.PERIOD_FROM.eq(latest)).fetchOne(0, BigDecimal.class);
        return sum == null ? BigDecimal.ZERO : sum;
    }

    /** The reference of the lease or unit account, e.g. "M-000001" or "WE-01". */
    String debtorReference(Debtor debtor) {
        return debtor.isLease()
                ? dsl.select(LEASE.REFERENCE).from(LEASE).where(LEASE.ID.eq(debtor.id())).fetchOne(LEASE.REFERENCE)
                : dsl.select(UNIT_ACCOUNT.REFERENCE).from(UNIT_ACCOUNT).where(UNIT_ACCOUNT.ID.eq(debtor.id()))
                        .fetchOne(UNIT_ACCOUNT.REFERENCE);
    }

    /** Active mandates of the debtors whose rent or house money is paid to the account. */
    List<Mandate> activeMandatesForAccount(long bankAccountId) {
        var properties = DSL.select(MANAGED_BANK_ACCOUNT_PROPERTY.PROPERTY_ID).from(MANAGED_BANK_ACCOUNT_PROPERTY)
                .where(MANAGED_BANK_ACCOUNT_PROPERTY.BANK_ACCOUNT_ID.eq(bankAccountId));
        var communities = DSL.select(COMMUNITY_BANK_ACCOUNT.COMMUNITY_ID).from(COMMUNITY_BANK_ACCOUNT)
                .where(COMMUNITY_BANK_ACCOUNT.BANK_ACCOUNT_ID.eq(bankAccountId));
        var leases = DSL.select(LEASE.ID).from(LEASE).where(LEASE.PROPERTY_ID.in(properties));
        var unitAccounts = DSL.select(UNIT_ACCOUNT.ID).from(UNIT_ACCOUNT)
                .join(UNIT).on(UNIT.ID.eq(UNIT_ACCOUNT.UNIT_ID)).join(BUILDING).on(BUILDING.ID.eq(UNIT.BUILDING_ID))
                .where(UNIT_ACCOUNT.COMMUNITY_ID.in(communities).or(BUILDING.PROPERTY_ID.in(properties)));
        // An account without properties or communities is used for all (requirement 115, decision 339).
        boolean forAll = !dsl.fetchExists(properties) && !dsl.fetchExists(communities);
        Condition debtors = forAll ? DSL.trueCondition()
                : SEPA_MANDATE.LEASE_ID.in(leases).or(SEPA_MANDATE.UNIT_ACCOUNT_ID.in(unitAccounts));
        return dsl.selectFrom(SEPA_MANDATE)
                .where(SEPA_MANDATE.STATUS.eq(MandateStatus.ACTIVE.name()), debtors)
                .orderBy(SEPA_MANDATE.ID).fetch(DirectDebitRepository::toMandate);
    }

    // Runs

    record Run(long id, long bankAccountId, String bankAccountName, LocalDate month, LocalDate collectionDate,
            RunStatus status, String messageId, Instant fileCreatedAt, BigDecimal total, int lines, int returned,
            Instant createdAt, int version) {
    }

    record Line(long id, long runId, long mandateId, Debtor debtor, String debtorName, String mandateReference,
            List<Long> chargeIds, BigDecimal amount, boolean included, String sequenceType, String endToEndId,
            LineStatus status, String returnReason, Long paymentId, int version) {

        @Override
        public String toString() {
            return "Line[id=" + id + ", status=" + status + ", redacted]";
        }
    }

    long insertRun(long bankAccountId, LocalDate month, LocalDate collectionDate) {
        return dsl.insertInto(DIRECT_DEBIT_RUN).set(DIRECT_DEBIT_RUN.BANK_ACCOUNT_ID, bankAccountId)
                .set(DIRECT_DEBIT_RUN.MONTH, month).set(DIRECT_DEBIT_RUN.COLLECTION_DATE, collectionDate)
                .returning(DIRECT_DEBIT_RUN.ID).fetchOne(DIRECT_DEBIT_RUN.ID);
    }

    void insertLine(long runId, Mandate mandate, List<Long> chargeIds, BigDecimal amount, String sequenceType,
            String endToEndId) {
        dsl.insertInto(DIRECT_DEBIT_LINE).set(DIRECT_DEBIT_LINE.RUN_ID, runId)
                .set(DIRECT_DEBIT_LINE.MANDATE_ID, mandate.id())
                .set(DIRECT_DEBIT_LINE.CHARGE_IDS, chargeIds.toArray(Long[]::new))
                .set(DIRECT_DEBIT_LINE.AMOUNT, amount).set(DIRECT_DEBIT_LINE.SEQUENCE_TYPE, sequenceType)
                .set(DIRECT_DEBIT_LINE.END_TO_END_ID, endToEndId).execute();
    }

    Optional<Run> run(long id) {
        return runs().where(DIRECT_DEBIT_RUN.ID.eq(id)).fetchOptional(DirectDebitRepository::toRun);
    }

    PageResponse<Run> list(PageQuery query) {
        List<Run> items = runs().orderBy(DIRECT_DEBIT_RUN.MONTH.desc(), DIRECT_DEBIT_RUN.ID.desc())
                .limit(query.size()).offset(query.offset()).fetch(DirectDebitRepository::toRun);
        return PageResponse.of(items, query, dsl.fetchCount(DIRECT_DEBIT_RUN));
    }

    List<Line> lines(long runId) {
        return lineSelect().where(DIRECT_DEBIT_LINE.RUN_ID.eq(runId)).orderBy(SEPA_MANDATE.DEBTOR_NAME,
                DIRECT_DEBIT_LINE.ID).fetch(DirectDebitRepository::toLine);
    }

    Optional<Line> lineByEndToEnd(String endToEndId) {
        return lineSelect().where(DIRECT_DEBIT_LINE.END_TO_END_ID.eq(endToEndId))
                .fetchOptional(DirectDebitRepository::toLine);
    }

    /** The lines of the payment information block of a created run (batch booked by the bank). */
    List<Line> linesOfBlock(String paymentInformationId) {
        int dash = paymentInformationId.lastIndexOf('-');
        if (dash < 0) {
            return List.of();
        }
        String messageId = paymentInformationId.substring(0, dash);
        String block = paymentInformationId.substring(dash + 1);
        Optional<Long> runId = dsl.select(DIRECT_DEBIT_RUN.ID).from(DIRECT_DEBIT_RUN)
                .where(DIRECT_DEBIT_RUN.MESSAGE_ID.eq(messageId)).fetchOptional(DIRECT_DEBIT_RUN.ID);
        if (runId.isEmpty()) {
            return List.of();
        }
        List<Line> included = lines(runId.get()).stream().filter(Line::included).toList();
        List<String> sequences = included.stream().map(Line::sequenceType).distinct().toList();
        int index;
        try {
            index = Integer.parseInt(block) - 1;
        } catch (NumberFormatException _) {
            return List.of();
        }
        if (index < 0 || index >= sequences.size()) {
            return List.of();
        }
        String sequence = sequences.get(index);
        return included.stream().filter(l -> l.sequenceType().equals(sequence)).toList();
    }

    boolean setIncluded(long lineId, int version, boolean included) {
        return dsl.update(DIRECT_DEBIT_LINE).set(DIRECT_DEBIT_LINE.INCLUDED, included)
                .where(DIRECT_DEBIT_LINE.ID.eq(lineId), DIRECT_DEBIT_LINE.VERSION.eq(version)).execute() == 1;
    }

    void setRunFile(long runId, String messageId, Instant at) {
        dsl.update(DIRECT_DEBIT_RUN).set(DIRECT_DEBIT_RUN.MESSAGE_ID, messageId)
                .set(DIRECT_DEBIT_RUN.FILE_CREATED_AT, at.atOffset(ZoneOffset.UTC))
                .set(DIRECT_DEBIT_RUN.STATUS, RunStatus.CREATED.name()).where(DIRECT_DEBIT_RUN.ID.eq(runId)).execute();
    }

    boolean setRunStatus(long runId, int version, RunStatus status) {
        return dsl.update(DIRECT_DEBIT_RUN).set(DIRECT_DEBIT_RUN.STATUS, status.name())
                .where(DIRECT_DEBIT_RUN.ID.eq(runId), DIRECT_DEBIT_RUN.VERSION.eq(version)).execute() == 1;
    }

    void deleteRun(long runId) {
        dsl.deleteFrom(DIRECT_DEBIT_RUN).where(DIRECT_DEBIT_RUN.ID.eq(runId)).execute();
    }

    void collected(long lineId, long paymentId) {
        dsl.update(DIRECT_DEBIT_LINE).set(DIRECT_DEBIT_LINE.STATUS, LineStatus.COLLECTED.name())
                .set(DIRECT_DEBIT_LINE.PAYMENT_ID, paymentId).where(DIRECT_DEBIT_LINE.ID.eq(lineId)).execute();
    }

    void lineReturned(long lineId, String reason) {
        dsl.update(DIRECT_DEBIT_LINE).set(DIRECT_DEBIT_LINE.STATUS, LineStatus.RETURNED.name())
                .set(DIRECT_DEBIT_LINE.RETURN_REASON, reason).where(DIRECT_DEBIT_LINE.ID.eq(lineId)).execute();
    }

    void paymentOfRun(long paymentId, long runId) {
        dsl.update(PAYMENT).set(PAYMENT.DIRECT_DEBIT_RUN_ID, runId).where(PAYMENT.ID.eq(paymentId)).execute();
    }

    private org.jooq.SelectOnConditionStep<Record> runs() {
        var total = DSL.field(DSL.select(DSL.coalesce(DSL.sum(DIRECT_DEBIT_LINE.AMOUNT), BigDecimal.ZERO))
                .from(DIRECT_DEBIT_LINE).where(DIRECT_DEBIT_LINE.RUN_ID.eq(DIRECT_DEBIT_RUN.ID),
                        DIRECT_DEBIT_LINE.INCLUDED.isTrue())).as("total");
        var lines = DSL.field(DSL.selectCount().from(DIRECT_DEBIT_LINE)
                .where(DIRECT_DEBIT_LINE.RUN_ID.eq(DIRECT_DEBIT_RUN.ID), DIRECT_DEBIT_LINE.INCLUDED.isTrue()))
                .as("lines");
        var returned = DSL.field(DSL.selectCount().from(DIRECT_DEBIT_LINE)
                .where(DIRECT_DEBIT_LINE.RUN_ID.eq(DIRECT_DEBIT_RUN.ID),
                        DIRECT_DEBIT_LINE.STATUS.eq(LineStatus.RETURNED.name()))).as("returned");
        return dsl.select(DIRECT_DEBIT_RUN.asterisk(), MANAGED_BANK_ACCOUNT.NAME, total, lines, returned)
                .from(DIRECT_DEBIT_RUN).join(MANAGED_BANK_ACCOUNT)
                .on(MANAGED_BANK_ACCOUNT.ID.eq(DIRECT_DEBIT_RUN.BANK_ACCOUNT_ID));
    }

    private org.jooq.SelectOnConditionStep<Record> lineSelect() {
        return dsl.select(DIRECT_DEBIT_LINE.asterisk(), SEPA_MANDATE.LEASE_ID, SEPA_MANDATE.UNIT_ACCOUNT_ID,
                        SEPA_MANDATE.DEBTOR_NAME, SEPA_MANDATE.REFERENCE)
                .from(DIRECT_DEBIT_LINE).join(SEPA_MANDATE).on(SEPA_MANDATE.ID.eq(DIRECT_DEBIT_LINE.MANDATE_ID));
    }

    private static Mandate toMandate(Record r) {
        Long leaseId = r.get(SEPA_MANDATE.LEASE_ID);
        Debtor debtor = leaseId != null ? Debtor.lease(leaseId) : Debtor.unitAccount(r.get(SEPA_MANDATE.UNIT_ACCOUNT_ID));
        return new Mandate(r.get(SEPA_MANDATE.ID), debtor, new MandateData(r.get(SEPA_MANDATE.DEBTOR_NAME),
                r.get(SEPA_MANDATE.IBAN), r.get(SEPA_MANDATE.BIC), r.get(SEPA_MANDATE.SIGNED_ON)),
                r.get(SEPA_MANDATE.REFERENCE), MandateStatus.valueOf(r.get(SEPA_MANDATE.STATUS)),
                r.get(SEPA_MANDATE.REVOKED_ON), r.get(SEPA_MANDATE.LAST_USED_ON), r.get(SEPA_MANDATE.LAST_RETURN_REASON),
                r.get(SEPA_MANDATE.DOCUMENT_ID), r.get(SEPA_MANDATE.NOTIFIED_AMOUNT), r.get(SEPA_MANDATE.NOTIFIED_ON),
                r.get(SEPA_MANDATE.VERSION));
    }

    private static Run toRun(Record r) {
        return new Run(r.get(DIRECT_DEBIT_RUN.ID), r.get(DIRECT_DEBIT_RUN.BANK_ACCOUNT_ID),
                r.get(MANAGED_BANK_ACCOUNT.NAME), r.get(DIRECT_DEBIT_RUN.MONTH), r.get(DIRECT_DEBIT_RUN.COLLECTION_DATE),
                RunStatus.valueOf(r.get(DIRECT_DEBIT_RUN.STATUS)), r.get(DIRECT_DEBIT_RUN.MESSAGE_ID),
                instant(r.get(DIRECT_DEBIT_RUN.FILE_CREATED_AT)), r.get("total", BigDecimal.class),
                r.get("lines", Integer.class), r.get("returned", Integer.class),
                instant(r.get(DIRECT_DEBIT_RUN.CREATED_AT)), r.get(DIRECT_DEBIT_RUN.VERSION));
    }

    private static Line toLine(Record r) {
        Long leaseId = r.get(SEPA_MANDATE.LEASE_ID);
        Debtor debtor = leaseId != null ? Debtor.lease(leaseId) : Debtor.unitAccount(r.get(SEPA_MANDATE.UNIT_ACCOUNT_ID));
        return new Line(r.get(DIRECT_DEBIT_LINE.ID), r.get(DIRECT_DEBIT_LINE.RUN_ID),
                r.get(DIRECT_DEBIT_LINE.MANDATE_ID), debtor, r.get(SEPA_MANDATE.DEBTOR_NAME),
                r.get(SEPA_MANDATE.REFERENCE), Arrays.asList(r.get(DIRECT_DEBIT_LINE.CHARGE_IDS)),
                r.get(DIRECT_DEBIT_LINE.AMOUNT), r.get(DIRECT_DEBIT_LINE.INCLUDED),
                r.get(DIRECT_DEBIT_LINE.SEQUENCE_TYPE), r.get(DIRECT_DEBIT_LINE.END_TO_END_ID),
                LineStatus.valueOf(r.get(DIRECT_DEBIT_LINE.STATUS)), r.get(DIRECT_DEBIT_LINE.RETURN_REASON),
                r.get(DIRECT_DEBIT_LINE.PAYMENT_ID), r.get(DIRECT_DEBIT_LINE.VERSION));
    }

    private static Instant instant(OffsetDateTime value) {
        return value == null ? null : value.toInstant();
    }
}
