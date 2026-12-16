package org.opentenancy.shared.validation;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Formats of names, house numbers, email addresses and dates of birth; the frontend uses the same patterns. */
class FormatConstraintsTest {

    private final PersonName.Validator names = new PersonName.Validator();
    private final HouseNumber.Validator houseNumbers = new HouseNumber.Validator();
    private final PlausibleBirthDate.Validator birthDates = new PlausibleBirthDate.Validator();

    @ParameterizedTest
    @ValueSource(strings = {"Erika", "Jean-Luc", "O'Brien", "O’Brien", "von der Heide", "Hans J.", "Ludwig II.", "Zoë",
            "Łukasz", "José María", "Müller-Lüdenscheidt"})
    void acceptsNames(String name) {
        assertThat(names.isValid(name, null)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"Muster1", "M@x", "-Erika", "Erika--", "  ", "Erika!", "O''"})
    void rejectsNames(String name) {
        assertThat(names.isValid(name, null)).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"1", "12", "12a", "12 a", "12-14", "3/1", "12a-c", "7.1"})
    void acceptsHouseNumbers(String houseNumber) {
        assertThat(houseNumbers.isValid(houseNumber, null)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"a", "fünf", "-12", "12!", "12,5"})
    void rejectsHouseNumbers(String houseNumber) {
        assertThat(houseNumbers.isValid(houseNumber, null)).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"erika@example.com", "erika.musterfrau+portal@mail.example.com", "a@b.co"})
    void acceptsEmailAddresses(String email) {
        assertThat(email).matches(EmailAddress.REGEXP);
    }

    @ParameterizedTest
    @ValueSource(strings = {"erika@example", "erika@example.c", "erika example@example.com", "erika@@example.com",
            "@example.com", "erika@.com"})
    void rejectsEmailAddresses(String email) {
        assertThat(email).doesNotMatch(EmailAddress.REGEXP);
    }

    @Test
    void datesOfBirthAreNotBefore1900() {
        assertThat(birthDates.isValid(LocalDate.of(1900, 1, 1), null)).isTrue();
        assertThat(birthDates.isValid(LocalDate.of(1899, 12, 31), null)).isFalse();
        assertThat(birthDates.isValid(null, null)).isTrue();
    }
}
