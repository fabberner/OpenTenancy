package org.opentenancy.sales;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import java.util.List;

import org.opentenancy.sales.SalePlan.Buyer;
import org.opentenancy.sales.SalePlan.Fraction;
import org.opentenancy.sales.SalePlan.Item;
import org.opentenancy.sales.SalePlan.ItemPlan;
import org.opentenancy.sales.SalePlan.Seller;
import org.opentenancy.shared.api.FieldValidationException;
import org.junit.jupiter.api.Test;

/** The hand-calculated examples of requirement 063 (transfer of benefits and burdens on 16.04.2027). */
class SalePlanTest {

    private static final LocalDate TRANSFER = LocalDate.of(2027, 4, 16);
    private static final long A = 1;
    private static final long B = 2;
    private static final long C = 3;
    private static final long W3 = 30;

    private static Seller seller(long ownership, Long unit, long contact, int n, int d) {
        return new Seller(ownership, unit, contact, Fraction.of(n, d), LocalDate.of(2020, 1, 1), null);
    }

    @Test
    void aUnitSoldWhole() {
        // W3 owned by A 1/1, sold to B: A ends 15.04.2027, B starts 16.04.2027.
        ItemPlan plan = SalePlan.plan(List.of(new Item(seller(10, W3, A, 1, 1), Fraction.of(1, 1),
                List.of(new Buyer(B, Fraction.of(1, 1))))), TRANSFER).getFirst();
        assertThat(plan.sellerEnds()).isEqualTo(LocalDate.of(2027, 4, 15));
        assertThat(plan.remaining()).isNull();
        assertThat(plan.buyers()).singleElement().satisfies(b -> {
            assertThat(b.contactId()).isEqualTo(B);
            assertThat(b.unitId()).isEqualTo(W3);
            assertThat(b.share()).hasToString("1/1");
            assertThat(b.validFrom()).isEqualTo(TRANSFER);
            assertThat(b.validTo()).isNull();
        });
    }

    @Test
    void aCoOwnersShareSold() {
        // Whole property A 1/2 and C 1/2; A sells 1/2 to B. A ends 15.04., C is not touched, B 1/2 from 16.04.
        ItemPlan plan = SalePlan.plan(List.of(new Item(seller(11, null, A, 1, 2), Fraction.of(1, 2),
                List.of(new Buyer(B, Fraction.of(1, 2))))), TRANSFER).getFirst();
        assertThat(plan.sellerEnds()).isEqualTo(LocalDate.of(2027, 4, 15));
        assertThat(plan.remaining()).isNull();
        assertThat(plan.buyers()).singleElement().satisfies(b -> {
            assertThat(b.unitId()).isNull();
            assertThat(b.share()).hasToString("1/2");
        });
        assertThat(plan.buyers()).noneMatch(b -> b.contactId() == C);
    }

    @Test
    void aPartOfTheShareSold() {
        // A owns 2/3 and sells 1/3 to B: A keeps 2/3 − 1/3 = 1/3 from 16.04. (a new row), B 1/3 from 16.04.
        ItemPlan plan = SalePlan.plan(List.of(new Item(seller(12, null, A, 2, 3), Fraction.of(1, 3),
                List.of(new Buyer(B, Fraction.of(1, 3))))), TRANSFER).getFirst();
        assertThat(plan.remaining()).satisfies(r -> {
            assertThat(r.contactId()).isEqualTo(A);
            assertThat(r.share()).hasToString("1/3");
            assertThat(r.validFrom()).isEqualTo(TRANSFER);
            assertThat(r.remaining()).isTrue();
        });
        assertThat(plan.buyers().getFirst().share()).hasToString("1/3");
    }

    @Test
    void twoBuyersShareTheUnit() {
        // 1/2 + 1/2 = 1/1; shares are compared exactly (2/4 equals 1/2).
        ItemPlan plan = SalePlan.plan(List.of(new Item(seller(10, W3, A, 1, 1), Fraction.of(1, 1),
                List.of(new Buyer(B, Fraction.of(2, 4)), new Buyer(C, Fraction.of(1, 2))))), TRANSFER).getFirst();
        assertThat(plan.buyers()).extracting(b -> b.share().toString()).containsExactly("1/2", "1/2");
    }

    @Test
    void sharesThatDoNotMatchAreRefused() {
        assertThatThrownBy(() -> SalePlan.plan(List.of(new Item(seller(12, null, A, 1, 3), Fraction.of(1, 2),
                List.of(new Buyer(B, Fraction.of(1, 2))))), TRANSFER))
                .isInstanceOfSatisfying(FieldValidationException.class,
                        e -> assertThat(e.code()).isEqualTo("AtMostSellerShare"));
        assertThatThrownBy(() -> SalePlan.plan(List.of(new Item(seller(10, W3, A, 1, 1), Fraction.of(1, 1),
                List.of(new Buyer(B, Fraction.of(1, 2))))), TRANSFER))
                .isInstanceOfSatisfying(FieldValidationException.class,
                        e -> assertThat(e.code()).isEqualTo("SharesEqualSold"));
    }

    @Test
    void theSellerMustOwnAtTheTransfer() {
        Seller ended = new Seller(10, W3, A, Fraction.of(1, 1), LocalDate.of(2020, 1, 1), LocalDate.of(2027, 4, 15));
        Seller starting = new Seller(10, W3, A, Fraction.of(1, 1), TRANSFER, null);
        for (Seller seller : List.of(ended, starting)) {
            assertThatThrownBy(() -> SalePlan.plan(List.of(new Item(seller, Fraction.of(1, 1),
                    List.of(new Buyer(B, Fraction.of(1, 1))))), TRANSFER))
                    .isInstanceOfSatisfying(FieldValidationException.class,
                            e -> assertThat(e.code()).isEqualTo("OwnedAtTransfer"));
        }
    }
}
