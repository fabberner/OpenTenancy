package org.opentenancy.shared.validation;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** Phone numbers are checked and stored in the international format (ADR-023). */
class PhoneNumbersTest {

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "030 1234567        | +49 30 1234567",
            "030/1234567        | +49 30 1234567",
            "(030) 123 45 67    | +49 30 1234567",
            "0171 7654321       | +49 171 7654321",
            "0171-7654321       | +49 171 7654321",
            "+49 (0)171 7654321 | +49 171 7654321",
            "0049 171 7654321   | +49 171 7654321",
            "+49 171 7654321    | +49 171 7654321",
            "+43 664 1234567    | +43 664 1234567",
            "+41 44 668 18 00   | +41 44 668 18 00"})
    void normalizesValidNumbers(String input, String expected) {
        assertThat(PhoneNumbers.isValid(input)).isTrue();
        assertThat(PhoneNumbers.normalize(input)).isEqualTo(expected);
    }

    @ParameterizedTest
    @ValueSource(strings = {"see note", "123", "0171 12", "0800-FLOWERS", "+49 171 7654321 ext", "1234567890123456789"})
    void keepsInvalidNumbersUnchanged(String input) {
        assertThat(PhoneNumbers.isValid(input)).isFalse();
        assertThat(PhoneNumbers.normalize(input)).isEqualTo(input);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "  "})
    void emptyIsValid(String input) {
        assertThat(PhoneNumbers.isValid(input)).isTrue();
        assertThat(PhoneNumbers.isValid(null)).isTrue();
        assertThat(PhoneNumbers.normalize(null)).isNull();
    }
}
