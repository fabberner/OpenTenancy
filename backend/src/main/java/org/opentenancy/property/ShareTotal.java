package org.opentenancy.property;

import java.math.BigInteger;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * The sum of the current shares of one scope: the whole property ({@code unitId} empty) or one unit
 * (requirement 004). Shares that do not add up to 1/1 are only a warning (decision 13).
 */
record ShareTotal(Long unitId, String unitName, BigInteger numerator, BigInteger denominator) {

    ShareTotal {
        Objects.requireNonNull(numerator);
        Objects.requireNonNull(denominator);
    }

    boolean complete() {
        return numerator.equals(denominator);
    }

    /** The reduced fraction, e.g. "3/4" or "1/1". */
    String fraction() {
        return numerator + "/" + denominator;
    }

    /**
     * Totals of the ownerships valid on the given day, per scope in the order of the ownerships; scopes
     * without current ownerships have no total.
     */
    static List<ShareTotal> of(List<Ownership> ownerships, LocalDate day) {
        Map<Long, Sum> sums = new LinkedHashMap<>();
        for (Ownership ownership : ownerships) {
            OwnershipData data = ownership.data();
            if (OwnershipStatus.of(data, day) == OwnershipStatus.CURRENT) {
                sums.computeIfAbsent(data.unitId(), unitId -> new Sum(ownership.unitName()))
                        .add(data.shareNumerator(), data.shareDenominator());
            }
        }
        List<ShareTotal> totals = new ArrayList<>();
        sums.forEach((unitId, sum) -> totals.add(new ShareTotal(unitId, sum.unitName, sum.numerator,
                sum.denominator)));
        return totals;
    }

    /** Exact fraction arithmetic: the common denominator of many shares can exceed the range of long. */
    private static final class Sum {

        private final String unitName;
        private BigInteger numerator = BigInteger.ZERO;
        private BigInteger denominator = BigInteger.ONE;

        Sum(String unitName) {
            this.unitName = unitName;
        }

        void add(int shareNumerator, int shareDenominator) {
            BigInteger otherDenominator = BigInteger.valueOf(shareDenominator);
            BigInteger newNumerator = numerator.multiply(otherDenominator)
                    .add(BigInteger.valueOf(shareNumerator).multiply(denominator));
            BigInteger newDenominator = denominator.multiply(otherDenominator);
            BigInteger gcd = newNumerator.gcd(newDenominator);
            numerator = newNumerator.divide(gcd);
            denominator = newDenominator.divide(gcd);
        }
    }
}
