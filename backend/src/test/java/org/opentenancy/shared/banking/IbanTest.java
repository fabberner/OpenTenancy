package org.opentenancy.shared.banking;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class IbanTest {

    @ParameterizedTest
    @ValueSource(strings = {"DE89370400440532013000", "de89 3704 0044 0532 0130 00", "AT611904300234573201",
            "GB29NWBK60161331926819", "CH9300762011623852957"})
    void acceptsValidIbans(String iban) {
        assertThat(Iban.isValid(iban)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"DE89370400440532013001", "DE8937040044", "XX89370400440532013000", "DE89-3704-0044",
            ""})
    void rejectsWrongChecksumsAndFormats(String iban) {
        assertThat(Iban.isValid(iban)).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {" de89 3704 0044 0532 0130 00 "})
    void normalizesSpacesAndCase(String iban) {
        assertThat(Iban.normalize(iban)).isEqualTo("DE89370400440532013000");
    }

    @Test
    void showsOnlyTheEndWhenNotComplete() {
        assertThat(Iban.shown("DE89370400440532013000", true)).isEqualTo("DE89370400440532013000");
        assertThat(Iban.shown("DE89370400440532013000", false)).isEqualTo("…3000");
        assertThat(Iban.shown(null, false)).isNull();
    }
}
