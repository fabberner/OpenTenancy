package org.opentenancy.shared.language;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;

import org.junit.jupiter.api.Test;

/** Formats of letters per language, as in the table of requirement 057 (decision 164). */
class LetterFormatTest {

    private static final LocalDate DATE = LocalDate.of(2027, 1, 15);
    private static final BigDecimal AMOUNT = new BigDecimal("1234.56");

    @Test
    void german() {
        LetterFormat f = LetterFormat.of(Language.DE);
        assertThat(f.date(DATE)).isEqualTo("15.01.2027");
        assertThat(f.longDate(DATE)).isEqualTo("15.01.2027");
        assertThat(f.money(AMOUNT)).isEqualTo("1.234,56 €");
        assertThat(f.month(DATE)).isEqualTo("Januar 2027");
        assertThat(f.decimal(new BigDecimal("12.3456"), 3)).isEqualTo("12,346");
    }

    @Test
    void english() {
        LetterFormat f = LetterFormat.of(Language.EN);
        assertThat(f.date(DATE)).isEqualTo("15/01/2027");
        assertThat(f.longDate(DATE)).isEqualTo("15 January 2027");
        assertThat(f.money(AMOUNT)).isEqualTo("€1,234.56");
        assertThat(f.month(DATE)).isEqualTo("January 2027");
        assertThat(f.decimal(new BigDecimal("12.3456"), 3)).isEqualTo("12.346");
    }

    @Test
    void theDocumentLanguageIsGermanUnlessBound() {
        assertThat(DocumentLanguage.current()).isEqualTo(Language.DE);
        assertThat(DocumentLanguage.call(Language.EN, () -> DocumentLanguage.format().money(AMOUNT)))
                .isEqualTo("€1,234.56");
        assertThat(Language.of("EN")).contains(Language.EN);
        assertThat(Language.of("fr")).isEmpty();
    }
}
