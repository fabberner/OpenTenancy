package org.opentenancy.accounting;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

import org.opentenancy.accounting.Allocator.Allocation;
import org.opentenancy.accounting.Allocator.OpenCharge;
import org.opentenancy.accounting.DepositRepository.ChargedDeposit;
import org.opentenancy.accounting.DepositRepository.Deduction;
import org.opentenancy.accounting.DepositRepository.DepositInfo;
import org.opentenancy.accounting.DepositRepository.Draft;
import org.opentenancy.accounting.DepositRepository.Interest;
import org.opentenancy.accounting.DepositRepository.Settlement;
import org.opentenancy.communication.DepositLetters;
import org.opentenancy.jurisdiction.Jurisdiction;
import org.opentenancy.shared.api.ConcurrentModificationException;
import org.opentenancy.shared.api.ConflictException;
import org.opentenancy.shared.api.FieldValidationException;
import org.opentenancy.shared.api.ProblemCodes;
import org.jooq.Condition;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Deposit management (requirement 072, decision 241): interest, the overview and the settlement at the end of the
 * lease.
 *
 * <ul>
 *   <li>Received: for cash and savings accounts the paid amount of the deposit charges; without charges (before
 *       the accounting start) the whole amount once the date of receipt is entered. Guarantees and sureties hold
 *       no money.</li>
 *   <li>Balance = received + recorded interest. The deposit is no income (requirement 071).</li>
 *   <li>Finalizing offsets the deductions from the balance with a payment of source DEPOSIT on the lease account,
 *       so the open items are paid and dunning stops; other deductions become charges first. The retention is
 *       released at most once: it pays the open back payments of utility statements, the rest is paid out.</li>
 * </ul>
 */
@Service
@Transactional(readOnly = true)
class DepositService {

    static final String SOURCE = "DEPOSIT";

    enum Status {
        AGREED,
        PARTLY_RECEIVED,
        RECEIVED,
        SETTLEMENT_IN_PROGRESS,
        REPAID,
        KEPT
    }

    private final DepositRepository deposits;
    private final PaymentRepository payments;
    private final ChargeRepository charges;
    private final DepositLetters letters;
    private final Clock clock;

    DepositService(DepositRepository deposits, PaymentRepository payments, ChargeRepository charges,
            DepositLetters letters, Clock clock) {
        this.deposits = deposits;
        this.payments = payments;
        this.charges = charges;
        this.letters = letters;
        this.clock = clock;
    }

    LocalDate today() {
        return LocalDate.now(clock);
    }

    // Account of one deposit

    /** A deposit with its money, interest, settlement and what a settlement may offset. */
    record Account(DepositInfo deposit, BigDecimal received, BigDecimal interest, BigDecimal balance, Status status,
            List<Interest> interestEntries, boolean settlementPossible, Settlement settlement,
            DepositCalculation.Result calculation, List<OpenCharge> openItems, List<String> tenantIbans) {
    }

    Account account(long leaseId) {
        DepositInfo deposit = require(leaseId);
        ChargedDeposit charged = deposits.chargedDeposits(Set.of(leaseId)).get(leaseId);
        BigDecimal received = received(deposit, charged);
        BigDecimal interest = deposit.money() ? deposits.interest(deposit.id()).stream().map(Interest::amount)
                .reduce(BigDecimal.ZERO, BigDecimal::add) : BigDecimal.ZERO;
        Optional<Settlement> settlement = deposits.settlement(deposit.id());
        BigDecimal balance = received.add(interest);
        DepositCalculation.Result calculation = settlement
                .map(s -> DepositCalculation.settle(balance, s.deductions().stream().map(Deduction::amount)
                        .toList(), s.retentionAmount()))
                .orElse(null);
        return new Account(deposit, received, interest, balance,
                status(deposit, received, settlement.orElse(null)), deposits.interest(deposit.id()),
                settlementPossible(deposit), settlement.orElse(null), calculation, openItems(leaseId),
                deposits.tenantIbans(leaseId));
    }

    private DepositInfo require(long leaseId) {
        return deposits.ofLease(leaseId).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    static BigDecimal received(DepositInfo deposit, ChargedDeposit charged) {
        if (!deposit.money()) {
            return BigDecimal.ZERO;
        }
        if (charged != null) {
            return charged.paid();
        }
        return deposit.receivedDate() != null ? deposit.amount() : BigDecimal.ZERO;
    }

    static Status status(DepositInfo deposit, BigDecimal received, Settlement settlement) {
        if (settlement != null) {
            boolean held = "FINAL".equals(settlement.status()) && settlement.retentionAmount().signum() > 0;
            if ("DRAFT".equals(settlement.status()) || held) {
                return Status.SETTLEMENT_IN_PROGRESS;
            }
            if (!deposit.money()) {
                return settlement.guaranteeClaimAmount() != null ? Status.KEPT : Status.REPAID;
            }
            BigDecimal paidOut = settlement.payoutAmount()
                    .add(Objects.requireNonNullElse(settlement.releasePayoutAmount(), BigDecimal.ZERO));
            return paidOut.signum() > 0 ? Status.REPAID : Status.KEPT;
        }
        if (deposit.returnedDate() != null) {
            return Status.REPAID;
        }
        if (!deposit.money()) {
            return deposit.receivedDate() != null ? Status.RECEIVED : Status.AGREED;
        }
        if (received.signum() == 0) {
            return Status.AGREED;
        }
        return received.compareTo(deposit.amount()) < 0 ? Status.PARTLY_RECEIVED : Status.RECEIVED;
    }

    /** After the end of the lease or once the move-out is recorded. */
    private boolean settlementPossible(DepositInfo deposit) {
        return deposit.moveOutDate() != null
                || deposit.leaseEndDate() != null && !deposit.leaseEndDate().isAfter(today());
    }

    /** The open items of the tenant account a settlement may offset; deposit charges are left out. */
    private List<OpenCharge> openItems(long leaseId) {
        return payments.openCharges(leaseId).stream()
                .filter(c -> c.type() != ChargeType.DEPOSIT && c.open().signum() > 0)
                .sorted(Allocator.ORDER).toList();
    }

    // Interest

    @Transactional
    void addInterest(long leaseId, LocalDate date, BigDecimal amount) {
        DepositInfo deposit = require(leaseId);
        if (!deposit.money()) {
            throw new FieldValidationException("amount", "DepositHoldsMoney");
        }
        deposits.insertInterest(deposit.id(), date, amount);
    }

    @Transactional
    void deleteInterest(long leaseId, long interestId, int version) {
        if (!deposits.deleteInterest(require(leaseId).id(), interestId, version)) {
            throw new ConcurrentModificationException();
        }
    }

    // Overview

    record Row(DepositInfo deposit, List<String> unitNames, List<String> tenantNames, BigDecimal received,
            BigDecimal interest, BigDecimal balance, Status status) {
    }

    List<Row> overview(Long propertyId, Status status) {
        Condition condition = propertyId == null ? org.jooq.impl.DSL.noCondition()
                : org.opentenancy.jooq.Tables.LEASE.PROPERTY_ID.eq(propertyId);
        List<DepositInfo> all = deposits.deposits(condition);
        List<Long> leaseIds = all.stream().map(DepositInfo::leaseId).toList();
        List<Long> depositIds = all.stream().map(DepositInfo::id).toList();
        Map<Long, ChargedDeposit> charged = deposits.chargedDeposits(leaseIds);
        Map<Long, BigDecimal> interest = deposits.interestSums(depositIds);
        Map<Long, Settlement> settlements = deposits.settlements(depositIds);
        Map<Long, List<String>> units = deposits.unitNames(leaseIds);
        Map<Long, List<String>> tenants = deposits.tenantNames(leaseIds);
        List<Row> rows = new ArrayList<>();
        for (DepositInfo d : all) {
            BigDecimal received = received(d, charged.get(d.leaseId()));
            BigDecimal paidInterest = d.money() ? interest.getOrDefault(d.id(), BigDecimal.ZERO) : BigDecimal.ZERO;
            Settlement settlement = settlements.get(d.id());
            Status s = status(d, received, settlement);
            if (status == null || status == s) {
                rows.add(new Row(d, units.getOrDefault(d.leaseId(), List.of()),
                        tenants.getOrDefault(d.leaseId(), List.of()), received, paidInterest,
                        held(s, settlement, received.add(paidInterest)), s));
            }
        }
        return rows;
    }

    /**
     * What the management still holds: nothing once the deposit is repaid or kept, the retention while a final
     * settlement holds one, otherwise received plus interest.
     */
    static BigDecimal held(Status status, Settlement settlement, BigDecimal balance) {
        if (status == Status.REPAID || status == Status.KEPT) {
            return BigDecimal.ZERO;
        }
        if (settlement != null && "FINAL".equals(settlement.status())) {
            return settlement.retentionAmount();
        }
        return balance;
    }

    // Settlement

    /** What the user enters in the wizard. */
    record SettlementInput(List<Deduction> deductions, BigDecimal retention, String retentionReason,
            String payoutIban, LocalDate guaranteeReturnedDate, BigDecimal guaranteeClaim, Integer version) {

        @Override
        public String toString() {
            return "SettlementInput[redacted]";
        }
    }

    @Transactional
    Account saveDraft(long leaseId, SettlementInput input) {
        Account account = account(leaseId);
        requireOpen(account);
        List<Deduction> deductions = account.deposit().money() ? input.deductions() : List.of();
        BigDecimal retention = account.deposit().money() ? input.retention() : BigDecimal.ZERO;
        for (int i = 0; i < deductions.size(); i++) {
            Deduction d = deductions.get(i);
            if ("OPEN_ITEM".equals(d.kind())) {
                if (d.chargeId() == null) {
                    throw new FieldValidationException("deductions", "OpenItem");
                }
                OpenCharge open = account.openItems().stream().filter(c -> c.chargeId() == d.chargeId())
                        .findFirst().orElseThrow(() -> new FieldValidationException("deductions", "OpenItem"));
                if (d.amount().compareTo(open.open()) > 0) {
                    throw new FieldValidationException("deductions", "AtMostOpen");
                }
            }
        }
        DepositCalculation.Result result = DepositCalculation.settle(account.balance(),
                deductions.stream().map(Deduction::amount).toList(), retention);
        Draft draft = new Draft(account.balance(), result.offset(), result.retention(),
                blank(input.retentionReason()), result.payout(), blank(input.payoutIban()),
                input.guaranteeReturnedDate(), input.guaranteeClaim(), deductions);
        if (!deposits.saveDraft(account.deposit().id(), input.version(), draft)) {
            throw new ConcurrentModificationException();
        }
        return account(leaseId);
    }

    @Transactional
    void deleteDraft(long leaseId, int version) {
        Account account = account(leaseId);
        requireOpen(account);
        if (!deposits.deleteDraft(account.deposit().id(), version)) {
            throw new ConcurrentModificationException();
        }
    }

    private void requireOpen(Account account) {
        if (!account.settlementPossible()) {
            throw new ConflictException(ProblemCodes.DEPOSIT_SETTLEMENT_NOT_DUE,
                    "The deposit is settled after the end of the lease or the move-out.");
        }
        if (account.settlement() != null && !"DRAFT".equals(account.settlement().status())) {
            throw new ConflictException(ProblemCodes.DEPOSIT_SETTLEMENT_FINAL, "The settlement is final.");
        }
    }

    /**
     * Finalizes the draft: other deductions become charges, the deductions are offset from the deposit up to the
     * balance, the letter is written and, without retention, the deposit is marked as returned.
     */
    @Transactional
    Account finalizeSettlement(long leaseId, int version) {
        Account account = account(leaseId);
        requireOpen(account);
        Settlement s = Optional.ofNullable(account.settlement())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (s.version() != version) {
            throw new ConcurrentModificationException();
        }
        LocalDate today = today();
        DepositCalculation.Result result = account.calculation();
        List<Allocation> allocations = new ArrayList<>();
        List<DepositLetters.Line> lines = new ArrayList<>();
        for (int i = 0; i < s.deductions().size(); i++) {
            Deduction d = s.deductions().get(i);
            lines.add(new DepositLetters.Line(d.reason(), d.amount()));
            long chargeId = "OPEN_ITEM".equals(d.kind()) ? d.chargeId()
                    : charges.insert(leaseId, ChargeType.OTHER, null, ChargeOrigin.MANUAL, today, today, d.amount(),
                            today, d.reason());
            BigDecimal offset = result.offsets().get(i);
            if ("OPEN_ITEM".equals(d.kind())) {
                // The item may have been paid in part since the draft was saved.
                offset = offset.min(account.openItems().stream().filter(c -> c.chargeId() == chargeId)
                        .map(OpenCharge::open).findFirst().orElse(BigDecimal.ZERO));
            }
            if (offset.signum() > 0) {
                allocations.add(new Allocation(chargeId, offset));
            }
        }
        Long paymentId = offset(leaseId, today, allocations.stream().map(Allocation::amount)
                .reduce(BigDecimal.ZERO, BigDecimal::add), allocations, "Verrechnung Kaution");
        long letter = letters.writeSettlement(leaseId, new DepositLetters.Settlement(account.balance(), lines,
                result.retention(), s.retentionReason(), result.payout(), s.payoutIban(),
                Jurisdiction.of(account.deposit().countryCode()) == Jurisdiction.DE));
        if (!deposits.finalizeSettlement(s.id(), version, paymentId, letter)) {
            throw new ConcurrentModificationException();
        }
        if (result.retention().signum() == 0) {
            deposits.returned(account.deposit().id(),
                    account.deposit().money() ? today : Objects.requireNonNullElse(s.guaranteeReturnedDate(), today),
                    account.deposit().money() ? result.payout() : null);
        }
        return account(leaseId);
    }

    /** Releases the retention after the utility statement: offsets the open back payments, pays out the rest. */
    @Transactional
    Account release(long leaseId, int version) {
        Account account = account(leaseId);
        Settlement s = account.settlement();
        if (s == null || !"FINAL".equals(s.status()) || s.retentionAmount().signum() == 0) {
            throw new ConflictException(ProblemCodes.DEPOSIT_NO_RETENTION, "There is no retention to release.");
        }
        if (s.version() != version) {
            throw new ConcurrentModificationException();
        }
        LocalDate today = today();
        List<OpenCharge> backPayments = account.openItems().stream()
                .filter(c -> c.type() == ChargeType.STATEMENT_BALANCE && c.open().signum() > 0)
                .sorted(Comparator.comparing(OpenCharge::dueDate)).toList();
        BigDecimal open = backPayments.stream().map(OpenCharge::open).reduce(BigDecimal.ZERO, BigDecimal::add);
        DepositCalculation.Release release = DepositCalculation.release(s.retentionAmount(), open);
        Long paymentId = offset(leaseId, today, release.offset(), Allocator.allocate(release.offset(), backPayments),
                "Verrechnung Kautionseinbehalt");
        long letter = letters.writeRelease(leaseId, s.retentionAmount(), release.offset(), release.payout(),
                s.payoutIban());
        if (!deposits.release(s.id(), version, release.offset(), release.payout(), paymentId, letter)) {
            throw new ConcurrentModificationException();
        }
        deposits.returned(account.deposit().id(), today, s.payoutAmount().add(release.payout()));
        return account(leaseId);
    }

    /** The offset from the deposit as a payment of source DEPOSIT allocated to the charges; none for 0. */
    private Long offset(long leaseId, LocalDate day, BigDecimal amount, List<Allocation> allocations,
            String purpose) {
        if (amount.signum() == 0) {
            return null;
        }
        long paymentId = payments.insert(null, null, new StatementTransaction(day, day, amount, PaymentDirection.IN,
                null, null, purpose, null), SOURCE, leaseId);
        payments.insertAllocations(paymentId, allocations);
        payments.assignDebtor(paymentId, null, Debtor.lease(leaseId), PaymentStatus.ALLOCATED);
        return paymentId;
    }

    private static String blank(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }
}
