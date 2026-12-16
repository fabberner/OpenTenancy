package org.opentenancy.shared.text;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class StringsTest {

    @Test
    void stripsACharacterAtTheEnd() {
        assertThat(Strings.stripTrailing("https://ot.example/", '/')).isEqualTo("https://ot.example");
        assertThat(Strings.stripTrailing("https://ot.example///", '/')).isEqualTo("https://ot.example");
        assertThat(Strings.stripTrailing("https://ot.example", '/')).isEqualTo("https://ot.example");
        assertThat(Strings.stripTrailing("///", '/')).isEmpty();
        assertThat(Strings.stripTrailing("", '/')).isEmpty();
    }

    @Test
    void stripsACharacterAtBothEnds() {
        assertThat(Strings.strip("--a-b--", '-')).isEqualTo("a-b");
        assertThat(Strings.strip("---", '-')).isEmpty();
        assertThat(Strings.strip("a", '-')).isEqualTo("a");
    }

    @Test
    void takesLinearTimeOnInputThatMadeTheRegularExpressionsSlow() {
        String slashes = "/".repeat(200_000) + "x";
        assertThat(Strings.stripTrailing(slashes, '/')).isEqualTo(slashes);
    }

    @Test
    void shortensATextAtAWord() {
        assertThat(Strings.shorten("Key at the neighbour", 30)).isEqualTo("Key at the neighbour");
        assertThat(Strings.shorten("Key  at\nthe   neighbour ", 30)).isEqualTo("Key at the neighbour");
        assertThat(Strings.shorten("Key at the neighbour", 12)).isEqualTo("Key at the…");
        assertThat(Strings.shorten("Key at the neighbour", 12)).hasSizeLessThanOrEqualTo(12);
        assertThat(Strings.shorten("Schlüsselübergabe", 10)).isEqualTo("Schlüssel…");
        assertThat(Strings.shorten("x".repeat(20), 20)).hasSize(20);
        assertThat(Strings.shorten(null, 10)).isNull();
    }
}
