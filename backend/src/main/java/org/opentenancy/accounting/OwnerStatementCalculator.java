package org.opentenancy.accounting;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * The owner statement of one property and period (requirement 023, decisions 75-78), without database access.
 *
 * <ul>
 * <li>Cash basis: income is what tenants paid in the period (payments by booking date, without deposits), expenses
 * are bills paid in the period, payouts are payments to owners.</li>
 * <li>Owners: items of a unit with own owners go to them, everything else to the owners of the whole property, with
 * the shares valid on the item's date; a lease covering units of different owners is split by the number of
 * units.</li>
 * <li>Rounding: each line total is split HALF_UP to cents; the remainder goes to the largest share (the first of
 * equal ones by contact ID), so the shares add up to the line total.</li>
 * <li>Management fee: net monthly fee per unit type for every unit and month of the period, 19 % VAT on top.</li>
 * <li>Corrections: payments, bills and payouts dated before the period but after the first finalized statement are
 * compared with what the finalized statements reported; differences are corrections.</li>
 * </ul>
 */
final class OwnerStatementCalculator {

    static final BigDecimal VAT_RATE = new BigDecimal("0.19");
    private static final BigDecimal ZERO = BigDecimal.ZERO.setScale(2);

    private OwnerStatementCalculator() {
    }

    /** An ownership; {@code unitId} empty for the whole property. */
    record OwnershipFact(long ownerId, Long unitId, int numerator, int denominator, LocalDate validFrom,
            LocalDate validTo) {

        boolean validOn(LocalDate date) {
            return (validFrom == null || !validFrom.isAfter(date)) && (validTo == null || !validTo.isBefore(date));
        }

        boolean validIn(LocalDate from, LocalDate to) {
            return (validFrom == null || !validFrom.isAfter(to)) && (validTo == null || !validTo.isBefore(from));
        }
    }

    record UnitFact(long unitId, String type, String name) {
    }

    /** Part of a payment received for a lease, by category of the charges it paid (or CREDIT). */
    record IncomePart(String category, BigDecimal amount) {
    }

    record PaymentFact(long paymentId, LocalDate date, long leaseId, String leaseReference, List<Long> unitIds,
            List<IncomePart> parts) {

        BigDecimal total() {
            return parts.stream().map(IncomePart::amount).reduce(ZERO, BigDecimal::add);
        }
    }

    /** A paid bill; {@code unitId} set for unit-scoped bills only (building and property bills are common costs). */
    record BillFact(long billId, LocalDate date, Long unitId, long costTypeId, BigDecimal amount) {
    }

    record PayoutFact(long paymentId, LocalDate date, long ownerId, BigDecimal amount) {
    }

    /**
     * House money of a let unit of a WEG managed by the organization, paid from the collected rents (decision 115):
     * an expense of the unit's owners on the due date.
     */
    record HouseMoneyFact(long chargeId, LocalDate date, long unitId, BigDecimal amount) {
    }

    record FeeRule(String unitType, BigDecimal monthlyNet, LocalDate validFrom) {
    }

    /** The effect of an item on an owner's balance, as reported by a finalized statement or computed now. */
    record Item(SourceType sourceType, long sourceId, long ownerId, BigDecimal amount) {
    }

    enum SourceType {
        PAYMENT,
        BILL,
        PAYOUT
    }

    enum Kind {
        INCOME,
        EXPENSE,
        FEE,
        FEE_VAT,
        CORRECTION,
        PAYOUT,
        /** House money of a let WEG unit (decision 115), counted as expense. */
        HOUSE_MONEY
    }

    /**
     * A payment of the period on a bank account of the property that nobody assigned (requirement 213): it is not in
     * the statement, the check lists it.
     */
    record OpenPaymentFact(long paymentId, LocalDate date, BigDecimal amount, PaymentDirection direction) {
    }

    /** A recorded bill of the property without paid date, invoiced up to the end of the period (requirement 213). */
    record UnpaidBillFact(long billId, LocalDate date, BigDecimal amount) {
    }

    record Input(LocalDate from, LocalDate to, List<OwnershipFact> ownerships, List<UnitFact> units,
            List<PaymentFact> payments, List<BillFact> bills, List<PayoutFact> payouts, List<FeeRule> fees,
            Map<Long, BigDecimal> openingBalances, List<PaymentFact> earlierPayments, List<BillFact> earlierBills,
            List<PayoutFact> earlierPayouts, List<Item> reported, List<HouseMoneyFact> houseMoney,
            List<OpenPaymentFact> openPayments, List<UnpaidBillFact> unpaidBills) {

        @SuppressWarnings("java:S107") // The statement needs all of these facts.
        Input(LocalDate from, LocalDate to, List<OwnershipFact> ownerships, List<UnitFact> units,
                List<PaymentFact> payments, List<BillFact> bills, List<PayoutFact> payouts, List<FeeRule> fees,
                Map<Long, BigDecimal> openingBalances, List<PaymentFact> earlierPayments, List<BillFact> earlierBills,
                List<PayoutFact> earlierPayouts, List<Item> reported, List<HouseMoneyFact> houseMoney) {
            this(from, to, ownerships, units, payments, bills, payouts, fees, openingBalances, earlierPayments,
                    earlierBills, earlierPayouts, reported, houseMoney, List.of(), List.of());
        }

        @SuppressWarnings("java:S107") // The statement needs all of these facts.
        Input(LocalDate from, LocalDate to, List<OwnershipFact> ownerships, List<UnitFact> units,
                List<PaymentFact> payments, List<BillFact> bills, List<PayoutFact> payouts, List<FeeRule> fees,
                Map<Long, BigDecimal> openingBalances, List<PaymentFact> earlierPayments, List<BillFact> earlierBills,
                List<PayoutFact> earlierPayouts, List<Item> reported) {
            this(from, to, ownerships, units, payments, bills, payouts, fees, openingBalances, earlierPayments,
                    earlierBills, earlierPayouts, reported, List.of());
        }
    }

    /** At most this many open payments and unpaid bills are listed each; the rest is counted (requirement 213). */
    static final int LISTED_CHECKS = 20;

    /** One line of an owner's share: the line total and the owner's part of it. */
    record Line(Kind kind, String category, Long leaseId, Long billId, Long paymentId, Long costTypeId,
            Integer unitCount, LocalDate itemDate, int shareNumerator, int shareDenominator, BigDecimal total,
            BigDecimal share) {
    }

    record OwnerShare(long ownerId, BigDecimal openingBalance, BigDecimal income, BigDecimal expenses,
            BigDecimal managementFee, BigDecimal managementFeeVat, BigDecimal corrections, BigDecimal payouts,
            BigDecimal closingBalance, List<Line> lines) {
    }

    /** A finding for the check tab; parameters contain no personal data. */
    record Warning(String code, Map<String, String> params) {
    }

    record Result(List<OwnerShare> shares, List<Item> items, List<Warning> warnings) {
    }

    /** One owner's share of a distribution. */
    record Share(long ownerId, int numerator, int denominator) {
    }

    static Result calculate(Input input) {
        return new Calculation(input).run();
    }

    /** Splits {@code amount} by the shares (normalized to their sum), remainder to the largest share. */
    static Map<Long, BigDecimal> split(BigDecimal amount, List<Share> shares) {
        BigInteger lcm = BigInteger.ONE;
        for (Share share : shares) {
            BigInteger den = BigInteger.valueOf(share.denominator());
            lcm = lcm.divide(lcm.gcd(den)).multiply(den);
        }
        List<BigInteger> weights = new ArrayList<>();
        BigInteger sum = BigInteger.ZERO;
        for (Share share : shares) {
            BigInteger weight = lcm.divide(BigInteger.valueOf(share.denominator()))
                    .multiply(BigInteger.valueOf(share.numerator()));
            weights.add(weight);
            sum = sum.add(weight);
        }
        Map<Long, BigDecimal> result = new LinkedHashMap<>();
        BigDecimal assigned = ZERO;
        int largest = 0;
        for (int i = 0; i < shares.size(); i++) {
            BigDecimal part = amount.multiply(new BigDecimal(weights.get(i)))
                    .divide(new BigDecimal(sum), 2, RoundingMode.HALF_UP);
            result.merge(shares.get(i).ownerId(), part, BigDecimal::add);
            assigned = assigned.add(part);
            if (weights.get(i).compareTo(weights.get(largest)) > 0) {
                largest = i;
            }
        }
        result.merge(shares.get(largest).ownerId(), amount.subtract(assigned), BigDecimal::add);
        return result;
    }

    /** Whether the shares add up to exactly 1. */
    static boolean complete(List<Share> shares) {
        BigInteger num = BigInteger.ZERO;
        BigInteger den = BigInteger.ONE;
        for (Share share : shares) {
            BigInteger d = BigInteger.valueOf(share.denominator());
            num = num.multiply(d).add(BigInteger.valueOf(share.numerator()).multiply(den));
            den = den.multiply(d);
        }
        return num.equals(den);
    }

    private static final class Calculation {

        private final Input input;
        private final Map<Long, UnitFact> units = new HashMap<>();
        private final Set<Warning> warnings = new LinkedHashSet<>();
        /** Aggregated lines: key → total; the distribution is part of the key. */
        private final Map<LineKey, BigDecimal> totals = new LinkedHashMap<>();
        private final List<Item> items = new ArrayList<>();
        private final Map<Long, List<Line>> extraLines = new TreeMap<>();

        Calculation(Input input) {
            this.input = input;
            input.units().forEach(u -> units.put(u.unitId(), u));
        }

        Result run() {
            input.payments().forEach(p -> {
                for (Allocation a : payment(p)) {
                    for (IncomePart part : a.parts()) {
                        add(new LineKey(Kind.INCOME, part.category(), p.leaseId(), null, null, null, null,
                                a.shares()), part.amount());
                    }
                    effects(SourceType.PAYMENT, p.paymentId(), a.total(), a.shares(), items);
                }
            });
            input.bills().forEach(b -> distribution(b.unitId(), b.date()).ifPresent(shares -> {
                add(new LineKey(Kind.EXPENSE, null, null, b.billId(), null, b.costTypeId(), b.date(), shares),
                        b.amount());
                effects(SourceType.BILL, b.billId(), b.amount().negate(), shares, items);
            }));
            // House money is charged by the community, not corrected later: no items (decision 115).
            input.houseMoney().forEach(h -> distribution(h.unitId(), h.date()).ifPresent(shares -> add(
                    new LineKey(Kind.HOUSE_MONEY, null, null, null, null, null, h.date(), shares), h.amount())));
            fees();
            input.payouts().forEach(p -> {
                extraLines.computeIfAbsent(p.ownerId(), k -> new ArrayList<>()).add(new Line(Kind.PAYOUT, null, null,
                        null, p.paymentId(), null, null, p.date(), 1, 1, p.amount(), p.amount()));
                items.add(new Item(SourceType.PAYOUT, p.paymentId(), p.ownerId(), p.amount().negate()));
            });
            corrections();
            List<Warning> all = new ArrayList<>(warnings);
            all.addAll(checks());
            return new Result(shares(), items, List.copyOf(all));
        }

        /**
         * Payments nobody assigned and bills nobody paid (requirement 213): one line each, at most
         * {@link #LISTED_CHECKS} of a kind and then one line with the number of the others. They are not in the
         * figures.
         */
        private List<Warning> checks() {
            List<Warning> checks = new ArrayList<>();
            List<OpenPaymentFact> payments = input.openPayments();
            payments.stream().limit(LISTED_CHECKS).forEach(p -> checks.add(new Warning("OPEN_PAYMENT", Map.of(
                    "date", p.date().toString(), "amount", p.amount().setScale(2).toPlainString(),
                    "direction", p.direction().name()))));
            if (payments.size() > LISTED_CHECKS) {
                checks.add(new Warning("OPEN_PAYMENTS_MORE",
                        Map.of("count", String.valueOf(payments.size() - LISTED_CHECKS))));
            }
            List<UnpaidBillFact> bills = input.unpaidBills();
            bills.stream().limit(LISTED_CHECKS).forEach(b -> checks.add(new Warning("UNPAID_BILL", Map.of(
                    "date", b.date().toString(), "amount", b.amount().setScale(2).toPlainString(),
                    "billId", String.valueOf(b.billId())))));
            if (bills.size() > LISTED_CHECKS) {
                checks.add(new Warning("UNPAID_BILLS_MORE",
                        Map.of("count", String.valueOf(bills.size() - LISTED_CHECKS))));
            }
            return checks;
        }

        /** A payment's parts with their owners; split by units if the lease's units belong to different owners. */
        private record Allocation(List<IncomePart> parts, List<Share> shares) {

            BigDecimal total() {
                return parts.stream().map(IncomePart::amount).reduce(ZERO, BigDecimal::add);
            }
        }

        private List<Allocation> payment(PaymentFact p) {
            List<Optional<List<Share>>> perUnit = new ArrayList<>();
            List<Long> unitIds = p.unitIds().isEmpty() ? java.util.Collections.singletonList(null) : p.unitIds();
            for (Long unitId : unitIds) {
                perUnit.add(distribution(unitId, p.date()));
            }
            if (perUnit.stream().distinct().count() == 1) {
                return perUnit.get(0).map(shares -> List.of(new Allocation(p.parts(), shares))).orElse(List.of());
            }
            warnings.add(new Warning("LEASE_SPLIT", Map.of("lease", p.leaseReference())));
            int n = unitIds.size();
            List<List<IncomePart>> partsPerUnit = new ArrayList<>();
            for (int i = 0; i < n; i++) {
                partsPerUnit.add(new ArrayList<>());
            }
            for (IncomePart part : p.parts()) {
                BigDecimal each = part.amount().divide(BigDecimal.valueOf(n), 2, RoundingMode.DOWN);
                BigDecimal first = part.amount().subtract(each.multiply(BigDecimal.valueOf(n - 1L)));
                for (int i = 0; i < n; i++) {
                    partsPerUnit.get(i).add(new IncomePart(part.category(), i == 0 ? first : each));
                }
            }
            List<Allocation> allocations = new ArrayList<>();
            for (int i = 0; i < n; i++) {
                List<IncomePart> parts = partsPerUnit.get(i);
                perUnit.get(i).ifPresent(shares -> allocations.add(new Allocation(parts, shares)));
            }
            return allocations;
        }

        private void fees() {
            Map<FeeKey, int[]> unitMonths = new LinkedHashMap<>();
            Map<FeeKey, BigDecimal> net = new LinkedHashMap<>();
            for (YearMonth month = YearMonth.from(input.from()); !month.isAfter(YearMonth.from(input.to()));
                    month = month.plusMonths(1)) {
                LocalDate first = month.atDay(1);
                for (UnitFact unit : input.units()) {
                    Optional<FeeRule> rule = input.fees().stream()
                            .filter(f -> f.unitType().equals(unit.type()) && !f.validFrom().isAfter(first))
                            .max(Comparator.comparing(FeeRule::validFrom));
                    if (rule.isEmpty() || rule.get().monthlyNet().signum() == 0) {
                        continue;
                    }
                    Optional<List<Share>> shares = distribution(unit.unitId(), first);
                    if (shares.isEmpty()) {
                        continue;
                    }
                    FeeKey key = new FeeKey(unit.type(), shares.get());
                    unitMonths.computeIfAbsent(key, k -> new int[1])[0]++;
                    net.merge(key, rule.get().monthlyNet(), BigDecimal::add);
                }
            }
            net.forEach((key, amount) -> {
                int count = unitMonths.get(key)[0];
                add(new LineKey(Kind.FEE, key.unitType(), null, null, count, null, null, key.shares()), amount);
                add(new LineKey(Kind.FEE_VAT, key.unitType(), null, null, count, null, null, key.shares()),
                        amount.multiply(VAT_RATE).setScale(2, RoundingMode.HALF_UP));
            });
        }

        private record FeeKey(String unitType, List<Share> shares) {
        }

        private void corrections() {
            List<Item> current = new ArrayList<>();
            input.earlierPayments().forEach(p -> payment(p)
                    .forEach(a -> effects(SourceType.PAYMENT, p.paymentId(), a.total(), a.shares(), current)));
            input.earlierBills().forEach(b -> distribution(b.unitId(), b.date())
                    .ifPresent(shares -> effects(SourceType.BILL, b.billId(), b.amount().negate(), shares, current)));
            input.earlierPayouts().forEach(p -> current.add(new Item(SourceType.PAYOUT, p.paymentId(), p.ownerId(),
                    p.amount().negate())));
            Map<ItemKey, BigDecimal> diff = new TreeMap<>();
            current.forEach(i -> diff.merge(ItemKey.of(i), i.amount(), BigDecimal::add));
            input.reported().forEach(i -> diff.merge(ItemKey.of(i), i.amount().negate(), BigDecimal::add));
            Map<String, LocalDate> dates = new HashMap<>();
            input.earlierPayments().forEach(p -> dates.put("PAYMENT:" + p.paymentId(), p.date()));
            input.earlierBills().forEach(b -> dates.put("BILL:" + b.billId(), b.date()));
            input.earlierPayouts().forEach(p -> dates.put("PAYOUT:" + p.paymentId(), p.date()));
            diff.forEach((key, amount) -> {
                if (amount.signum() == 0) {
                    return;
                }
                extraLines.computeIfAbsent(key.ownerId(), k -> new ArrayList<>()).add(new Line(Kind.CORRECTION,
                        key.type().name(), null, key.type() == SourceType.BILL ? key.sourceId() : null,
                        key.type() == SourceType.BILL ? null : key.sourceId(), null, null,
                        dates.get(key.type().name() + ":" + key.sourceId()), 1, 1, amount, amount));
                items.add(new Item(key.type(), key.sourceId(), key.ownerId(), amount));
            });
        }

        private record ItemKey(SourceType type, long sourceId, long ownerId) implements Comparable<ItemKey> {

            static ItemKey of(Item item) {
                return new ItemKey(item.sourceType(), item.sourceId(), item.ownerId());
            }

            @Override
            public int compareTo(ItemKey other) {
                return Comparator.comparing(ItemKey::type).thenComparingLong(ItemKey::sourceId)
                        .thenComparingLong(ItemKey::ownerId).compare(this, other);
            }
        }

        private static void effects(SourceType type, long sourceId, BigDecimal amount, List<Share> shares,
                List<Item> target) {
            split(amount, shares).forEach((owner, part) -> target.add(new Item(type, sourceId, owner, part)));
        }

        /** The owners of a unit (its own, else the whole property's) on a date; empty with a warning if none. */
        private Optional<List<Share>> distribution(Long unitId, LocalDate date) {
            List<OwnershipFact> own = unitId == null ? List.of() : input.ownerships().stream()
                    .filter(o -> unitId.equals(o.unitId()) && o.validOn(date)).toList();
            List<OwnershipFact> owners = !own.isEmpty() ? own : input.ownerships().stream()
                    .filter(o -> o.unitId() == null && o.validOn(date)).toList();
            String scope = !own.isEmpty() && unitId != null ? units.get(unitId).name() : "";
            if (owners.isEmpty()) {
                warnings.add(new Warning("NO_OWNER", Map.of("unit", unitId == null ? "" : units.get(unitId).name(),
                        "date", date.toString())));
                return Optional.empty();
            }
            List<Share> shares = owners.stream()
                    .map(o -> new Share(o.ownerId(), o.numerator(), o.denominator()))
                    .sorted(Comparator.comparingLong(Share::ownerId))
                    .toList();
            if (!complete(shares)) {
                warnings.add(new Warning("OWNER_SHARES", Map.of("unit", scope)));
            }
            return Optional.of(shares);
        }

        private record LineKey(Kind kind, String category, Long leaseId, Long billId, Integer unitCount,
                Long costTypeId, LocalDate itemDate, List<Share> shares) {
        }

        private void add(LineKey key, BigDecimal amount) {
            totals.merge(key, amount, BigDecimal::add);
        }

        private List<OwnerShare> shares() {
            Map<Long, List<Line>> lines = new TreeMap<>();
            totals.forEach((key, total) -> split(total, key.shares()).forEach((owner, part) -> {
                Share share = key.shares().stream().filter(s -> s.ownerId() == owner).findFirst().orElseThrow();
                lines.computeIfAbsent(owner, k -> new ArrayList<>()).add(new Line(key.kind(), key.category(),
                        key.leaseId(), key.billId(), null, key.costTypeId(), key.unitCount(), key.itemDate(),
                        share.numerator(), share.denominator(), total, part));
            }));
            extraLines.forEach((owner, extra) -> lines.computeIfAbsent(owner, k -> new ArrayList<>()).addAll(extra));
            Set<Long> owners = new TreeSet<>(lines.keySet());
            input.ownerships().stream().filter(o -> o.validIn(input.from(), input.to()))
                    .forEach(o -> owners.add(o.ownerId()));
            input.openingBalances().forEach((owner, balance) -> {
                if (balance.signum() != 0) {
                    owners.add(owner);
                }
            });
            List<OwnerShare> result = new ArrayList<>();
            for (long owner : owners) {
                List<Line> own = lines.getOrDefault(owner, List.of());
                BigDecimal opening = input.openingBalances().getOrDefault(owner, ZERO).setScale(2);
                BigDecimal income = sum(own, Kind.INCOME);
                BigDecimal expenses = sum(own, Kind.EXPENSE).add(sum(own, Kind.HOUSE_MONEY));
                BigDecimal fee = sum(own, Kind.FEE);
                BigDecimal vat = sum(own, Kind.FEE_VAT);
                BigDecimal corrections = sum(own, Kind.CORRECTION);
                BigDecimal payouts = sum(own, Kind.PAYOUT);
                BigDecimal closing = opening.add(income).subtract(expenses).subtract(fee).subtract(vat)
                        .add(corrections).subtract(payouts);
                result.add(new OwnerShare(owner, opening, income, expenses, fee, vat, corrections, payouts, closing,
                        own));
            }
            return result;
        }

        private static BigDecimal sum(List<Line> lines, Kind kind) {
            return lines.stream().filter(l -> l.kind() == kind).map(Line::share).filter(Objects::nonNull)
                    .reduce(ZERO, BigDecimal::add);
        }
    }
}
