package org.opentenancy.sales;

import java.math.BigInteger;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import org.opentenancy.shared.api.FieldValidationException;

/**
 * What a sale changes in the ownerships (requirement 063, Q24, Q28): the seller's ownership ends the day before the
 * transfer of benefits and burdens; a seller who sells only part of the share keeps the rest from the transfer as a
 * new ownership; the buyers own from the transfer. The share sold must not exceed the seller's share, and the buyers'
 * shares must add up to it. Pure: exact fractions, no database.
 */
final class SalePlan {

    private SalePlan() {
    }

    /** An exact, reduced fraction such as 1/3. */
    record Fraction(BigInteger numerator, BigInteger denominator) implements Comparable<Fraction> {

        static Fraction of(long numerator, long denominator) {
            if (denominator <= 0 || numerator < 0) {
                throw new IllegalArgumentException("Invalid fraction");
            }
            return reduce(BigInteger.valueOf(numerator), BigInteger.valueOf(denominator));
        }

        private static Fraction reduce(BigInteger n, BigInteger d) {
            BigInteger gcd = n.gcd(d);
            return gcd.signum() == 0 ? new Fraction(BigInteger.ZERO, BigInteger.ONE)
                    : new Fraction(n.divide(gcd), d.divide(gcd));
        }

        Fraction plus(Fraction other) {
            return reduce(numerator.multiply(other.denominator).add(other.numerator.multiply(denominator)),
                    denominator.multiply(other.denominator));
        }

        Fraction minus(Fraction other) {
            return reduce(numerator.multiply(other.denominator).subtract(other.numerator.multiply(denominator)),
                    denominator.multiply(other.denominator));
        }

        boolean isZero() {
            return numerator.signum() == 0;
        }

        int intNumerator() {
            return numerator.intValueExact();
        }

        int intDenominator() {
            return denominator.intValueExact();
        }

        @Override
        public int compareTo(Fraction other) {
            return numerator.multiply(other.denominator).compareTo(other.numerator.multiply(denominator));
        }

        @Override
        public String toString() {
            return numerator + "/" + denominator;
        }
    }

    /** The seller's ownership as stored. */
    record Seller(long ownershipId, Long unitId, long contactId, Fraction share, LocalDate validFrom,
            LocalDate validTo) {
    }

    record Buyer(long contactId, Fraction share) {
    }

    /** One thing sold: a unit (or the whole property, unitId null) from one seller to one or more buyers. */
    record Item(Seller seller, Fraction sold, List<Buyer> buyers) {
    }

    /** A new ownership the sale creates. */
    record NewOwnership(Long unitId, long contactId, Fraction share, LocalDate validFrom, LocalDate validTo,
            boolean remaining) {
    }

    /** The changes of one item: the seller's ownership ends, the remaining share and the buyers start. */
    record ItemPlan(Item item, LocalDate sellerEnds, NewOwnership remaining, List<NewOwnership> buyers) {
    }

    /**
     * Plans the ownership changes; throws a {@link FieldValidationException} naming the item if the seller does not
     * own on the transfer, sells more than owned, or the buyers' shares differ from the share sold.
     */
    static List<ItemPlan> plan(List<Item> items, LocalDate transfer) {
        if (items.isEmpty()) {
            throw new FieldValidationException("items", "NotEmpty");
        }
        List<ItemPlan> plans = new ArrayList<>();
        for (int i = 0; i < items.size(); i++) {
            Item item = items.get(i);
            Seller seller = item.seller();
            String field = "items[" + i + "]";
            boolean startsBefore = seller.validFrom() == null || seller.validFrom().isBefore(transfer);
            boolean lastsUntil = seller.validTo() == null || !seller.validTo().isBefore(transfer);
            if (!startsBefore || !lastsUntil) {
                throw new FieldValidationException(field + ".sellerOwnershipId", "OwnedAtTransfer");
            }
            if (item.sold().isZero() || item.sold().compareTo(seller.share()) > 0) {
                throw new FieldValidationException(field + ".soldShare", "AtMostSellerShare");
            }
            if (item.buyers().isEmpty()) {
                throw new FieldValidationException(field + ".buyers", "NotEmpty");
            }
            Fraction bought = item.buyers().stream().map(Buyer::share)
                    .reduce(Fraction.of(0, 1), Fraction::plus);
            if (bought.compareTo(item.sold()) != 0) {
                throw new FieldValidationException(field + ".buyers", "SharesEqualSold");
            }
            Fraction rest = seller.share().minus(item.sold());
            NewOwnership remaining = rest.isZero() ? null
                    : new NewOwnership(seller.unitId(), seller.contactId(), rest, transfer, seller.validTo(), true);
            List<NewOwnership> buyers = item.buyers().stream()
                    .map(b -> new NewOwnership(seller.unitId(), b.contactId(), b.share(), transfer, null, false))
                    .toList();
            plans.add(new ItemPlan(item, transfer.minusDays(1), remaining, buyers));
        }
        return plans;
    }
}
