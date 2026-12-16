package org.opentenancy.accounting;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.opentenancy.shared.api.ConcurrentModificationException;
import org.opentenancy.shared.api.ConflictException;
import org.opentenancy.shared.api.FieldValidationException;
import org.opentenancy.shared.api.PageQuery;
import org.opentenancy.shared.api.PageResponse;
import org.opentenancy.shared.api.ProblemCodes;
import org.opentenancy.tenancy.LeaseBilling;
import org.opentenancy.tenancy.LeaseBillingQuery;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** Charges of leases: generation, corrections and manual charges (requirement 007). */
@Service
@Transactional
class ChargeService {

    private final ChargeRepository charges;
    private final LeaseBillingQuery leases;
    private final PaymentService payments;
    private final Clock clock;

    ChargeService(ChargeRepository charges, LeaseBillingQuery leases, PaymentService payments, Clock clock) {
        this.charges = charges;
        this.leases = leases;
        this.payments = payments;
        this.clock = clock;
    }

    /** Sums of a lease's account: charges due up to today and payments assigned to the lease. */
    record Balance(BigDecimal charged, BigDecimal paid) {

        BigDecimal open() {
            return charged.subtract(paid);
        }
    }

    LocalDate today() {
        return LocalDate.now(clock);
    }

    /**
     * Brings the lease's charges up to date: missing months are generated, differences in months already charged
     * become corrections due today (decision 25). Existing charges are never deleted and their amounts never
     * changed; only an unpaid rent charge that is not yet due follows a new due date of the lease (decision 220).
     * Returns the number of new charges.
     */
    int generate(long leaseId) {
        LocalDate today = today();
        LeaseBilling lease = leases.lockActivated(leaseId).orElse(null);
        if (lease == null) {
            return 0;
        }
        YearMonth accountingStart = charges.accountingStart().map(YearMonth::from).orElse(null);
        Map<TargetCharge.Key, TargetCharge> targets = new HashMap<>();
        for (TargetCharge target : ChargeGenerator.targets(lease, accountingStart, YearMonth.from(today))) {
            targets.put(target.key(), target);
        }
        Map<TargetCharge.Key, BigDecimal> existing = new HashMap<>();
        Map<TargetCharge.Key, Charge> generated = new HashMap<>();
        Map<TargetCharge.Key, BigDecimal> paid = new HashMap<>();
        for (Charge charge : charges.findGenerated(leaseId)) {
            TargetCharge.Key key = new TargetCharge.Key(charge.type(), charge.rentComponentType(),
                    YearMonth.from(charge.periodFrom()));
            if (accountingStart != null && key.month().isBefore(accountingStart)) {
                continue;
            }
            existing.merge(key, charge.amount(), BigDecimal::add);
            paid.merge(key, charge.paidAmount(), BigDecimal::add);
            if (charge.origin() == ChargeOrigin.GENERATED) {
                generated.put(key, charge);
            }
        }
        recalculateDeposit(lease, accountingStart, YearMonth.from(today), targets, generated, paid, existing);
        Set<TargetCharge.Key> keys = new LinkedHashSet<>(targets.keySet());
        keys.addAll(existing.keySet());
        int created = 0;
        for (TargetCharge.Key key : keys) {
            TargetCharge target = targets.get(key);
            BigDecimal targetAmount = target == null ? BigDecimal.ZERO : target.amount();
            BigDecimal current = existing.getOrDefault(key, BigDecimal.ZERO);
            Charge reference = generated.get(key);
            if (target != null && reference != null && key.type() == ChargeType.RENT
                    && !target.dueDate().equals(reference.dueDate()) && reference.dueDate().isAfter(today)
                    && reference.paidAmount().signum() == 0) {
                // A new due date of the lease moves the charge of a month that is not yet due (decision 220).
                charges.moveDueDate(reference.id(), target.dueDate());
            }
            if (target != null && !existing.containsKey(key)) {
                charges.insert(leaseId, key.type(), key.rentComponentType(), ChargeOrigin.GENERATED,
                        target.periodFrom(), target.periodTo(), target.amount(), target.dueDate(),
                        target.description());
                created++;
            } else if (targetAmount.compareTo(current) != 0) {
                LocalDate from = target != null ? target.periodFrom()
                        : reference != null ? reference.periodFrom() : key.month().atDay(1);
                LocalDate to = target != null ? target.periodTo()
                        : reference != null ? reference.periodTo() : key.month().atEndOfMonth();
                charges.insert(leaseId, key.type(), key.rentComponentType(), ChargeOrigin.CORRECTION, from, to,
                        targetAmount.subtract(current), today, null);
                created++;
            }
        }
        // Credit of the tenant (overpayments, payments recorded before their charges) pays open charges.
        payments.allocateCredit(leaseId);
        return created;
    }

    /**
     * Replaces the deposit targets by the recalculated instalments: each instalment keeps at least what was paid on it
     * (requirement 214, L40, {@link DepositCalculation#recalculate}). Leases without deposit payments get the plain
     * targets of {@link ChargeGenerator}.
     */
    private static void recalculateDeposit(LeaseBilling lease, YearMonth accountingStart, YearMonth lastMonth,
            Map<TargetCharge.Key, TargetCharge> targets, Map<TargetCharge.Key, Charge> generated,
            Map<TargetCharge.Key, BigDecimal> paid, Map<TargetCharge.Key, BigDecimal> existing) {
        YearMonth startMonth = YearMonth.from(lease.startDate());
        if (lease.depositAmount() == null || accountingStart != null && startMonth.isBefore(accountingStart)) {
            return;
        }
        List<DepositCalculation.Existing> instalments = existing.entrySet().stream()
                .filter(entry -> entry.getKey().type() == ChargeType.DEPOSIT)
                .map(entry -> new DepositCalculation.Existing(
                        (int) startMonth.until(entry.getKey().month(), ChronoUnit.MONTHS),
                        entry.getValue(), paid.getOrDefault(entry.getKey(), BigDecimal.ZERO)))
                .filter(instalment -> instalment.index() >= 0)
                .toList();
        if (instalments.stream().allMatch(instalment -> instalment.paid().signum() == 0)) {
            return;
        }
        Map<Integer, BigDecimal> amounts = DepositCalculation.recalculate(lease.depositAmount(),
                lease.depositInstalments(), instalments);
        amounts.forEach((index, amount) -> {
            YearMonth month = startMonth.plusMonths(index);
            if (month.isAfter(lastMonth)) {
                return;
            }
            TargetCharge.Key key = new TargetCharge.Key(ChargeType.DEPOSIT, null, month);
            TargetCharge target = targets.get(key);
            if (amount.signum() == 0 && !existing.containsKey(key)) {
                targets.remove(key);
            } else if (target != null) {
                targets.put(key, new TargetCharge(target.type(), null, target.periodFrom(), target.periodTo(), amount,
                        target.dueDate(), target.description()));
            } else if (amount.signum() != 0) {
                Charge reference = generated.get(key);
                LocalDate day = reference != null ? reference.periodFrom() : month.atDay(1);
                targets.put(key, new TargetCharge(ChargeType.DEPOSIT, null, day, day, amount,
                        reference != null ? reference.dueDate() : day, null));
            }
        });
    }

    /** The leases the nightly job generates for. */
    @Transactional(readOnly = true)
    List<Long> activatedLeaseIds() {
        return leases.activatedLeaseIds();
    }

    @Transactional(readOnly = true)
    PageResponse<Charge> list(long leaseId, PageQuery query) {
        requireLease(leaseId);
        return charges.findByLease(leaseId, query);
    }

    @Transactional(readOnly = true)
    Balance balance(long leaseId) {
        requireLease(leaseId);
        return new Balance(charges.sumDue(leaseId, today()), payments.assigned(leaseId));
    }

    /** A manual charge of type OTHER, e.g. a key replacement. */
    Charge createManual(long leaseId, ManualCharge charge) {
        requireLease(leaseId);
        long id = charges.insert(leaseId, ChargeType.OTHER, null, ChargeOrigin.MANUAL, charge.periodFrom(),
                charge.periodTo(), charge.amount(), charge.dueDate(), charge.description());
        return charges.find(leaseId, id).orElseThrow();
    }

    /** Only manual charges can be changed, and only while nothing is allocated to them (requirement 008). */
    Charge updateManual(long leaseId, long chargeId, int version, ManualCharge charge) {
        requireManual(leaseId, chargeId);
        if (!charges.updateManual(leaseId, chargeId, version, charge.periodFrom(), charge.periodTo(),
                charge.amount(), charge.dueDate(), charge.description())) {
            throw new ConcurrentModificationException();
        }
        return charges.find(leaseId, chargeId).orElseThrow();
    }

    void deleteManual(long leaseId, long chargeId, int version) {
        requireManual(leaseId, chargeId);
        if (!charges.deleteManual(leaseId, chargeId, version)) {
            throw new ConcurrentModificationException();
        }
    }

    /** The fields of a manual charge; the period defaults to the due date. */
    record ManualCharge(BigDecimal amount, LocalDate dueDate, LocalDate periodFrom, LocalDate periodTo,
            String description) {

        ManualCharge {
            periodFrom = periodFrom == null ? dueDate : periodFrom;
            periodTo = periodTo == null ? periodFrom : periodTo;
            if (periodTo.isBefore(periodFrom)) {
                throw new FieldValidationException("periodTo", "ValidPeriod");
            }
        }
    }

    private void requireManual(long leaseId, long chargeId) {
        requireLease(leaseId);
        Charge charge = charges.find(leaseId, chargeId).orElseThrow(ChargeService::notFound);
        if (charge.origin() != ChargeOrigin.MANUAL) {
            throw new ConflictException(ProblemCodes.CHARGE_NOT_MANUAL,
                    "Generated charges cannot be changed; changes of the lease create corrections.");
        }
        if (charge.paidAmount().signum() != 0) {
            throw new ConflictException(ProblemCodes.CHARGE_PAID, "The charge is already paid in part or in full.");
        }
    }

    private void requireLease(long leaseId) {
        if (!leases.exists(leaseId)) {
            throw notFound();
        }
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND);
    }
}
