package org.opentenancy.communication;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import org.opentenancy.communication.LetterFacts.Person;
import org.opentenancy.shared.language.DocumentLanguage;
import org.opentenancy.shared.language.Language;
import org.junit.jupiter.api.Test;

/** Salutations, names and formats of letters in German and English. */
class LetterFactsTest {

    private static final Person MIA = new Person("PERSON", "MS", null, "Mia", "Schulz", null, "mia@example.org");
    private static final Person JONAS = new Person("PERSON", "MR", "Dr.", "Jonas", "Schulz", null, null);
    private static final Person KIM = new Person("PERSON", "NONE", null, "Kim", "Beispiel", null, null);
    private static final Person ALEX = new Person("PERSON", "DIVERSE", "Dr.", "Alex", "Weber", null, null);
    private static final Person CAFE = new Person("COMPANY", null, null, null, null, "Café Linde GmbH", null);

    @Test
    void salutationNamesEveryTenantWithGender() {
        assertThat(LetterFacts.salutation(List.of(MIA, JONAS)))
                .isEqualTo("Sehr geehrte Frau Schulz, sehr geehrter Herr Dr. Schulz,");
        assertThat(LetterFacts.salutation(List.of(JONAS))).isEqualTo("Sehr geehrter Herr Dr. Schulz,");
        // Divers and no salutation: "Guten Tag" with the full name (decision 130).
        assertThat(LetterFacts.salutation(List.of(KIM))).isEqualTo("Guten Tag Kim Beispiel,");
        assertThat(LetterFacts.salutation(List.of(ALEX))).isEqualTo("Guten Tag Dr. Alex Weber,");
        assertThat(LetterFacts.salutation(List.of(MIA, KIM)))
                .isEqualTo("Sehr geehrte Frau Schulz, guten Tag Kim Beispiel,");
        assertThat(LetterFacts.salutation(List.of(CAFE))).isEqualTo("Sehr geehrte Damen und Herren,");
        assertThat(LetterFacts.salutation(List.of(MIA, CAFE))).isEqualTo("Sehr geehrte Damen und Herren,");
        assertThat(LetterFacts.salutation(List.of())).isEqualTo("Sehr geehrte Damen und Herren,");
    }

    @Test
    void namesForAddressAndText() {
        assertThat(LetterFacts.addressName(JONAS)).isEqualTo("Herr Dr. Jonas Schulz");
        assertThat(LetterFacts.addressName(KIM)).isEqualTo("Kim Beispiel");
        assertThat(LetterFacts.addressName(ALEX)).isEqualTo("Dr. Alex Weber");
        assertThat(LetterFacts.addressName(CAFE)).isEqualTo("Café Linde GmbH");
        assertThat(LetterFacts.plainName(MIA)).isEqualTo("Mia Schulz");
        assertThat(MIA.toString()).doesNotContain("Schulz");
    }

    @Test
    void germanFormats() {
        assertThat(LetterFacts.date(LocalDate.of(2027, 3, 1))).isEqualTo("01.03.2027");
        assertThat(LetterFacts.month(LocalDate.of(2026, 1, 1))).isEqualTo("Januar 2026");
        assertThat(LetterFacts.money(new BigDecimal("1234.5"))).isEqualTo("1.234,50\u00A0€");
        // 112.3 → 118.2: +5.25 %.
        assertThat(LetterFacts.percentChange(new BigDecimal("112.3"), new BigDecimal("118.2"))).isEqualTo("+5,25 %");
        assertThat(LetterFacts.percentChange(null, BigDecimal.ONE)).isNull();
        assertThat(LetterService.fileName(LocalDate.of(2026, 11, 19), "Terminankündigung für WE 01"))
                .isEqualTo("Brief-2026-11-19-Terminankuendigung-fuer-WE-01.pdf");
        // Separators at the start and end are dropped, also after cutting to 60 characters.
        assertThat(LetterService.fileName(LocalDate.of(2026, 11, 19), "  --Mieterhöhung!--  "))
                .isEqualTo("Brief-2026-11-19-Mieterhoehung.pdf");
        assertThat(LetterService.fileName(LocalDate.of(2026, 11, 19), "a".repeat(59) + " b"))
                .isEqualTo("Brief-2026-11-19-" + "a".repeat(59) + ".pdf");
    }

    /** English letters (requirement 057, decision 164), as in the table of the requirement. */
    @Test
    void englishSalutationsNamesAndFormats() {
        DocumentLanguage.run(Language.EN, () -> {
            assertThat(LetterFacts.salutation(List.of(MIA, JONAS))).isEqualTo("Dear Ms Schulz, dear Dr Schulz,");
            assertThat(LetterFacts.salutation(List.of(KIM))).isEqualTo("Dear Kim Beispiel,");
            assertThat(LetterFacts.salutation(List.of(ALEX))).isEqualTo("Dear Dr Alex Weber,");
            assertThat(LetterFacts.salutation(List.of(CAFE))).isEqualTo("Dear Sir or Madam,");
            assertThat(LetterFacts.salutation(List.of())).isEqualTo("Dear Sir or Madam,");
            assertThat(LetterFacts.addressName(MIA)).isEqualTo("Ms Mia Schulz");
            assertThat(LetterFacts.addressName(JONAS)).isEqualTo("Dr Jonas Schulz");
            assertThat(LetterFacts.addressName(KIM)).isEqualTo("Kim Beispiel");
            assertThat(LetterFacts.date(LocalDate.of(2027, 1, 15))).isEqualTo("15 January 2027");
            assertThat(LetterFacts.money(new BigDecimal("930"))).isEqualTo("€930.00");
        });
    }
}
