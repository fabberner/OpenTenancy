package org.opentenancy.condominium;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.opentenancy.condominium.CommunityStatementCalculator.Advances;
import org.opentenancy.condominium.CommunityStatementCalculator.Input;
import org.opentenancy.condominium.CommunityStatementCalculator.LineInput;
import org.opentenancy.condominium.CommunityStatementCalculator.LineKind;
import org.opentenancy.condominium.CommunityStatementCalculator.Part;
import org.opentenancy.condominium.CommunityStatementCalculator.Result;
import org.opentenancy.condominium.CommunityStatementCalculator.StatementKey;
import org.opentenancy.condominium.CommunityStatementCalculator.UnitResult;
import org.junit.jupiter.api.Test;

/** Hand-calculated examples of the WEG annual statement (requirement 030, `phase-6.md`). */
class CommunityStatementCalculatorTest {

    private static final List<Long> UNITS = List.of(1L, 2L, 3L, 4L);
    /** Co-ownership shares W1 300, W2 250, W3 250, W4 200 of 1,000. */
    private static final Map<Long, BigDecimal> MEA = basis(300, 250, 250, 200);
    private static final Map<Long, BigDecimal> PER_UNIT = basis(1, 1, 1, 1);

    /**
     * Reference example 2027: insurance 2,400, caretaker 4,000 (all labour), electricity 1,400 by MEA; management
     * fee 1,200 per unit; reserve 3,600 by MEA. Advances due 3,540 / 3,000 / 3,000 / 2,460, W4 paid 11 months.
     *
     * <pre>
     *                      W1        W2        W3        W4      Total
     * Insurance          720.00    600.00    600.00    480.00   2,400.00
     * Caretaker        1,200.00  1,000.00  1,000.00    800.00   4,000.00
     * Electricity        420.00    350.00    350.00    280.00   1,400.00
     * Management fee     300.00    300.00    300.00    300.00   1,200.00
     * Reserve          1,080.00    900.00    900.00    720.00   3,600.00
     * Allocated        3,720.00  3,150.00  3,150.00  2,580.00  12,600.00
     * Advances due     3,540.00  3,000.00  3,000.00  2,460.00  12,000.00
     * Settlement         180.00    150.00    150.00    120.00     600.00
     * </pre>
     */
    @Test
    void referenceExample() {
        Result result = CommunityStatementCalculator.calculate(new Input(UNITS, List.of(
                cost("insurance", "2400", "2400", "0", StatementKey.CO_OWNERSHIP_SHARE, MEA),
                cost("caretaker", "4000", "4000", "4000", StatementKey.CO_OWNERSHIP_SHARE, MEA),
                cost("electricity", "1400", "1400", "0", StatementKey.CO_OWNERSHIP_SHARE, MEA),
                new LineInput("fee", LineKind.FEE, null, null, "Verwaltervergütung", List.of(new Part(
                        StatementKey.UNITS, money("1200"), BigDecimal.ZERO, BigDecimal.ZERO, PER_UNIT))),
                new LineInput("reserve", LineKind.RESERVE, null, 9L, "Erhaltungsrücklage", List.of(new Part(
                        StatementKey.CO_OWNERSHIP_SHARE, money("3600"), BigDecimal.ZERO, BigDecimal.ZERO, MEA)))),
                Map.of(1L, new Advances(money("3540"), money("3540")), 2L, new Advances(money("3000"), money("3000")),
                        3L, new Advances(money("3000"), money("3000")),
                        4L, new Advances(money("2460"), money("2255")))));

        assertThat(result.units()).extracting(UnitResult::allocatedTotal)
                .containsExactly(money("3720"), money("3150"), money("3150"), money("2580"));
        assertThat(result.units()).extracting(UnitResult::settlement)
                .containsExactly(money("180"), money("150"), money("150"), money("120"));
        assertThat(result.allocatedTotal()).isEqualByComparingTo("12600");
        assertThat(result.settlement()).isEqualByComparingTo("600");
        // W4's open 205.00 is no part of the settlement; paid is shown for information.
        assertThat(result.units().get(3).advancesPaid()).isEqualByComparingTo("2255");
        // Apportionable: operating costs 7,800 by MEA (W1 2,340.00); § 35a: caretaker 4,000 (W1 1,200.00).
        assertThat(result.units().get(0).apportionable()).isEqualByComparingTo("2340");
        assertThat(result.units().get(0).laborCost()).isEqualByComparingTo("1200");
        assertThat(result.units().get(3).apportionable()).isEqualByComparingTo("1560");
    }

    /**
     * Rounding: 100.00 by MEA 1/1/1 gives 33.33 each and 0.01 to the largest basis (the first of equal ones):
     * 33.34 / 33.33 / 33.33. With bases 3/2/2: 42.857.. → 42.86, 28.571.. → 28.57 twice, sum 100.00.
     */
    @Test
    void roundingDifferenceGoesToTheLargestBasis() {
        assertThat(CommunityStatementCalculator.distribute(money("100"), basis3(1, 1, 1)).values())
                .containsExactly(money("33.34"), money("33.33"), money("33.33"));
        assertThat(CommunityStatementCalculator.distribute(money("100"), basis3(2, 3, 2)).values())
                .containsExactly(money("28.57"), money("42.86"), money("28.57"));
        // 10.00 by 1/1/1: 3.33 ×3 = 9.99 → the first (largest of equal) gets 3.34.
        assertThat(CommunityStatementCalculator.distribute(money("10"), basis3(1, 1, 1)).values())
                .containsExactly(money("3.34"), money("3.33"), money("3.33"));
    }

    /**
     * Key change on 1 July 2027 (181 days MEA, 184 days per unit): 3,650.00 → 1,810.00 by MEA (W1 543.00, W2 452.50,
     * W3 452.50, W4 362.00) and 1,840.00 per unit (460.00 each): W1 1,003.00, W2 912.50, W3 912.50, W4 822.00.
     */
    @Test
    void keyChangeSplitsByDays() {
        List<BigDecimal> parts = CommunityStatementCalculator.splitByDays(money("3650"), List.of(181L, 184L));
        assertThat(parts).containsExactly(money("1810"), money("1840"));
        Result result = CommunityStatementCalculator.calculate(new Input(UNITS, List.of(new LineInput("garden",
                LineKind.COST, 5L, null, "Gartenpflege", List.of(
                        new Part(StatementKey.CO_OWNERSHIP_SHARE, parts.get(0), parts.get(0), BigDecimal.ZERO, MEA),
                        new Part(StatementKey.UNITS, parts.get(1), parts.get(1), BigDecimal.ZERO, PER_UNIT)))),
                Map.of()));

        assertThat(result.units()).extracting(UnitResult::allocatedTotal)
                .containsExactly(money("1003"), money("912.50"), money("912.50"), money("822"));
        assertThat(result.lines().getFirst().keys()).containsExactly(StatementKey.CO_OWNERSHIP_SHARE,
                StatementKey.UNITS);
    }

    /**
     * Credit and late budget: costs 1,000.00 by MEA, W1 paid advances due 400.00 → settlement −100.00 (credit of
     * 300.00 − 400.00); W2 without advances (budget activated late) → settlement = allocated 250.00. Direct costs
     * 80.00 of W3 only.
     */
    @Test
    void creditWithoutAdvancesAndDirectCosts() {
        Result result = CommunityStatementCalculator.calculate(new Input(UNITS, List.of(
                cost("water", "1000", "1000", "0", StatementKey.CO_OWNERSHIP_SHARE, MEA),
                cost("key", "80", "0", "0", StatementKey.DIRECT, Map.of(3L, money("80")))),
                Map.of(1L, new Advances(money("400"), money("400")))));

        assertThat(result.units()).extracting(UnitResult::settlement)
                .containsExactly(money("-100"), money("250"), money("330"), money("200"));
        assertThat(result.units().get(2).lines()).hasSize(2);
        assertThat(result.units().get(1).lines()).hasSize(1);
    }

    /** No unit has a basis (e.g. consumption without readings): the line is marked undistributed. */
    @Test
    void lineWithoutBasisIsUndistributed() {
        Result result = CommunityStatementCalculator.calculate(new Input(UNITS, List.of(
                cost("water", "500", "500", "0", StatementKey.CONSUMPTION, Map.of())), Map.of()));

        assertThat(result.lines().getFirst().undistributed()).isTrue();
        assertThat(result.allocatedTotal()).isEqualByComparingTo("0");
    }

    /**
     * Consumption key (requirement 213, L39): water 2,000.00 by consumption, W1 41.000 m³, W2 35.000, W3 35.000, W4
     * 9.000 (total 120.000). 2,000.00 × 41 ÷ 120 = 683.333… → 683.33; × 35 ÷ 120 = 583.333… → 583.33 (twice);
     * × 9 ÷ 120 = 150.00; sum 1,999.99, the 0.01 goes to the largest basis W1: 683.34 / 583.33 / 583.33 / 150.00.
     */
    @Test
    void consumptionKey() {
        Map<Long, BigDecimal> m3 = new LinkedHashMap<>();
        m3.put(1L, new BigDecimal("41.000"));
        m3.put(2L, new BigDecimal("35.000"));
        m3.put(3L, new BigDecimal("35.000"));
        m3.put(4L, new BigDecimal("9.000"));
        Result result = CommunityStatementCalculator.calculate(new Input(UNITS, List.of(
                cost("water", "2000", "2000", "0", StatementKey.CONSUMPTION, m3)), Map.of()));

        assertThat(result.units()).extracting(UnitResult::allocatedTotal)
                .containsExactly(money("683.34"), money("583.33"), money("583.33"), money("150.00"));
        assertThat(result.allocatedTotal()).isEqualByComparingTo("2000.00");
        assertThat(result.lines().getFirst().totalBasis()).isEqualByComparingTo("120.000");
        assertThat(result.lines().getFirst().keys()).containsExactly(StatementKey.CONSUMPTION);
        assertThat(result.lines().getFirst().undistributed()).isFalse();
    }

    /**
     * Owner change (requirement 213, L39; decision 110): reference example 2027, W2 sold on 01.07.2027. The old owner
     * owed 6 × 250.00 = 1,500.00 and paid 1,500.00, the new owner owed 1,500.00 and paid 1,250.00. The unit's
     * advances count together: due 3,000.00, paid 2,750.00. Settlement W2 3,150.00 − 3,000.00 = 150.00, as in the
     * reference example; the open 250.00 is no part of it.
     */
    @Test
    void ownerChangeCountsTheAdvancesOfBothOwners() {
        Advances oldOwner = new Advances(money("1500"), money("1500"));
        Advances newOwner = new Advances(money("1500"), money("1250"));
        Advances unit = new Advances(oldOwner.due().add(newOwner.due()), oldOwner.paid().add(newOwner.paid()));
        Result result = CommunityStatementCalculator.calculate(new Input(UNITS, List.of(
                cost("insurance", "2400", "2400", "0", StatementKey.CO_OWNERSHIP_SHARE, MEA),
                cost("caretaker", "4000", "4000", "4000", StatementKey.CO_OWNERSHIP_SHARE, MEA),
                cost("electricity", "1400", "1400", "0", StatementKey.CO_OWNERSHIP_SHARE, MEA),
                new LineInput("fee", LineKind.FEE, null, null, "Verwaltervergütung", List.of(new Part(
                        StatementKey.UNITS, money("1200"), BigDecimal.ZERO, BigDecimal.ZERO, PER_UNIT))),
                new LineInput("reserve", LineKind.RESERVE, null, 9L, "Erhaltungsrücklage", List.of(new Part(
                        StatementKey.CO_OWNERSHIP_SHARE, money("3600"), BigDecimal.ZERO, BigDecimal.ZERO, MEA)))),
                Map.of(1L, new Advances(money("3540"), money("3540")), 2L, unit,
                        3L, new Advances(money("3000"), money("3000")),
                        4L, new Advances(money("2460"), money("2460")))));

        UnitResult w2 = result.units().get(1);
        assertThat(w2.allocatedTotal()).isEqualByComparingTo("3150.00");
        assertThat(w2.advancesDue()).isEqualByComparingTo("3000.00");
        assertThat(w2.advancesPaid()).isEqualByComparingTo("2750.00");
        assertThat(w2.settlement()).isEqualByComparingTo("150.00");
    }

    @Test
    void reserveClosing() {
        // 20,000.00 + 3,600.00 contributions due − 5,000.00 roof repair = 18,600.00.
        assertThat(CommunityStatementCalculator.reserveClosing(money("20000"), money("3600"), money("5000")))
                .isEqualByComparingTo("18600");
    }

    private static LineInput cost(String id, String amount, String apportionable, String labor, StatementKey key,
            Map<Long, BigDecimal> basis) {
        return new LineInput(id, LineKind.COST, (long) id.hashCode(), null, id, List.of(new Part(key, money(amount),
                money(apportionable), money(labor), basis)));
    }

    private static Map<Long, BigDecimal> basis(int w1, int w2, int w3, int w4) {
        Map<Long, BigDecimal> basis = new LinkedHashMap<>();
        basis.put(1L, BigDecimal.valueOf(w1));
        basis.put(2L, BigDecimal.valueOf(w2));
        basis.put(3L, BigDecimal.valueOf(w3));
        basis.put(4L, BigDecimal.valueOf(w4));
        return basis;
    }

    private static Map<Long, BigDecimal> basis3(int a, int b, int c) {
        Map<Long, BigDecimal> basis = new LinkedHashMap<>();
        basis.put(1L, BigDecimal.valueOf(a));
        basis.put(2L, BigDecimal.valueOf(b));
        basis.put(3L, BigDecimal.valueOf(c));
        return basis;
    }

    private static BigDecimal money(String value) {
        return new BigDecimal(value).setScale(2);
    }
}
