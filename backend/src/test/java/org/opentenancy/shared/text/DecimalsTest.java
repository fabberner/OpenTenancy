package org.opentenancy.shared.text;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Numbers from files and requests stay within a range that needs little memory. */
class DecimalsTest {

    @Test
    void readsUsualNumbers() {
        assertThat(Decimals.parse("-1234567.891")).isEqualByComparingTo("-1234567.891");
        assertThat(Decimals.parse("1E3")).isEqualByComparingTo("1000");
        assertThat(Decimals.parse("0")).isZero();
    }

    @ParameterizedTest
    @ValueSource(strings = {"1E600000000", "1E-600000000", "1E31", "abc", "",
            "1111111111111111111111111111111111111111111111111111111111111"})
    void refusesNumbersOutOfRange(String text) {
        assertThatThrownBy(() -> Decimals.parse(text)).isInstanceOf(NumberFormatException.class);
    }
}
