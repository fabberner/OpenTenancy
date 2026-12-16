package org.opentenancy.finance;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * Linear depreciation of a building (AfA, § 7 (4) EStG; requirement 071, decision 239); a pure calculation.
 *
 * <ul>
 *   <li>Basis: purchase price including incidental costs minus the land share, unless set by hand; modernization
 *       costs (Herstellungskosten) are added from the year they were paid.</li>
 *   <li>Suggested rate by the year of completion: 2.5 % before 1925, 3 % from 2023, otherwise 2 %.</li>
 *   <li>In the year of acquisition only the months from the month of acquisition count (pro rata temporis).</li>
 *   <li>Co-owners (requirement 213, decision 601): a month counts for an owner if they held a share of the whole
 *       property on at least one day of it, with the highest share of that month; the owner's depreciation is the
 *       yearly amount × the sum of the monthly shares ÷ 12 (§ 7 (1) sentence 4 EStG, R 7.4 (8) EStR).</li>
 * </ul>
 */
public final class Depreciation {

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
    private static final BigDecimal TWELVE = BigDecimal.valueOf(12);

    private Depreciation() {
    }

    /** The data of a building; {@code rate} and {@code basisOverride} may be empty. */
    @Schema(name = "DepreciationData")
    public record Data(LocalDate acquisitionDate, BigDecimal acquisitionCost, BigDecimal landShare,
            Integer completionYear, BigDecimal rate, BigDecimal basisOverride) {
    }

    /** A share of the whole property an owner held from/to a day; {@code null} bounds are open. */
    public record Holding(int numerator, int denominator, LocalDate validFrom, LocalDate validTo) {

        boolean validOn(LocalDate day) {
            return (validFrom == null || !validFrom.isAfter(day)) && (validTo == null || !validTo.isBefore(day));
        }
    }

    public static BigDecimal suggestedRate(Integer completionYear) {
        if (completionYear == null) {
            return new BigDecimal("2.0");
        }
        if (completionYear < 1925) {
            return new BigDecimal("2.5");
        }
        return completionYear >= 2023 ? new BigDecimal("3.0") : new BigDecimal("2.0");
    }

    public static BigDecimal rate(Data data) {
        return data.rate() != null ? data.rate() : suggestedRate(data.completionYear());
    }

    public static BigDecimal basis(Data data) {
        return data.basisOverride() != null ? data.basisOverride()
                : data.acquisitionCost().subtract(data.landShare());
    }

    /**
     * Depreciation of a year: (basis + modernization paid up to the year) × rate, in the year of acquisition by
     * months; nothing before the acquisition.
     */
    public static BigDecimal ofYear(Data data, int year, BigDecimal modernization) {
        if (year < data.acquisitionDate().getYear()) {
            return BigDecimal.ZERO.setScale(2);
        }
        BigDecimal yearly = yearly(data, modernization);
        if (year == data.acquisitionDate().getYear()) {
            int months = 13 - data.acquisitionDate().getMonthValue();
            return yearly.multiply(BigDecimal.valueOf(months)).divide(TWELVE, 2, RoundingMode.HALF_UP);
        }
        return yearly.setScale(2, RoundingMode.HALF_UP);
    }

    /**
     * The yearly amount of a building before any split: (basis + modernization) × rate, not rounded. The months of
     * the year of acquisition and of a co-owner are counted by {@link #monthsShare}.
     */
    public static BigDecimal yearly(Data data, BigDecimal modernization) {
        return basis(data).add(modernization).multiply(rate(data)).divide(HUNDRED, 10, RoundingMode.HALF_UP);
    }

    /**
     * The owner's months of a year, each weighted with the share held in it (decision 601): a month counts if the
     * owner held a share on at least one of its days, with the highest share held on a day of that month (several
     * holdings on one day add up). Months before {@code acquisition} (the month of the building's acquisition) do
     * not count; {@code acquisition} may be null. Example: 1/2 from January to 14 April → 4 × 1/2 = 2.
     */
    public static BigDecimal monthsShare(List<Holding> holdings, int year, LocalDate acquisition) {
        BigDecimal sum = BigDecimal.ZERO;
        for (int month = 1; month <= 12; month++) {
            YearMonth yearMonth = YearMonth.of(year, month);
            if (acquisition != null && yearMonth.isBefore(YearMonth.from(acquisition))) {
                continue;
            }
            BigDecimal highest = BigDecimal.ZERO;
            for (LocalDate day = yearMonth.atDay(1); !day.isAfter(yearMonth.atEndOfMonth()); day = day.plusDays(1)) {
                BigDecimal share = BigDecimal.ZERO;
                for (Holding h : holdings) {
                    if (h.validOn(day)) {
                        share = share.add(BigDecimal.valueOf(h.numerator()).divide(BigDecimal.valueOf(h.denominator()),
                                MathContext.DECIMAL128));
                    }
                }
                highest = highest.max(share);
            }
            sum = sum.add(highest);
        }
        return sum;
    }

    /** The owner's depreciation of a year: yearly amount × months share ÷ 12, rounded half up to cents. */
    public static BigDecimal ofOwner(BigDecimal yearly, BigDecimal monthsShare) {
        return yearly.multiply(monthsShare).divide(TWELVE, 2, RoundingMode.HALF_UP);
    }

    /** The part of a maintenance bill deducted in a year when it is spread over n years (§ 82b EStDV). */
    public static BigDecimal spreadPart(BigDecimal amount, int paidYear, Integer spreadYears, int year) {
        int years = spreadYears == null ? 1 : spreadYears;
        if (year < paidYear || year >= paidYear + years) {
            return BigDecimal.ZERO.setScale(2);
        }
        BigDecimal part = amount.divide(BigDecimal.valueOf(years), 2, RoundingMode.HALF_UP);
        // The last year takes the rounding remainder, so the parts add up to the amount.
        return year == paidYear + years - 1 ? amount.subtract(part.multiply(BigDecimal.valueOf(years - 1L))) : part;
    }
}
