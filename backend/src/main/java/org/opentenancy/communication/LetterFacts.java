package org.opentenancy.communication;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.opentenancy.shared.language.DocumentLanguage;
import org.opentenancy.shared.language.Language;

/**
 * Formatting of letter values: names, salutations, addresses, dates and amounts in the language of the document
 * (requirement 057, {@link DocumentLanguage}; German unless bound). Pure.
 */
final class LetterFacts {

    private LetterFacts() {
    }

    /** A recipient person or company as stored in the contacts. Personal data, never logged. */
    record Person(String kind, String salutation, String title, String firstName, String lastName,
            String companyName, String email) {

        boolean company() {
            return "COMPANY".equals(kind);
        }

        @Override
        public String toString() {
            return "Person[redacted]";
        }
    }

    record Address(String street, String houseNumber, String supplement, String zipCode, String city) {

        List<String> lines() {
            List<String> lines = new ArrayList<>();
            lines.add(street + " " + houseNumber);
            if (supplement != null && !supplement.isBlank()) {
                lines.add(supplement);
            }
            lines.add(zipCode + " " + city);
            return lines;
        }

        String singleLine() {
            return street + " " + houseNumber + ", " + zipCode + " " + city;
        }

        @Override
        public String toString() {
            return "Address[redacted]";
        }
    }

    /**
     * "Frau Dr. Mia Schulz" for the address block (English: "Ms Mia Schulz", with a title "Dr Mia Schulz"), the
     * company name for companies.
     */
    static String addressName(Person p) {
        if (p.company()) {
            return p.companyName();
        }
        if (english()) {
            String title = englishTitle(p.title());
            String prefix = title != null ? "" : switch (p.salutation() == null ? "" : p.salutation()) {
                case "MR" -> "Mr ";
                case "MS" -> "Ms ";
                default -> "";
            };
            return prefix + Stream.of(title, p.firstName(), p.lastName())
                    .filter(s -> s != null && !s.isBlank()).collect(Collectors.joining(" "));
        }
        String prefix = switch (p.salutation() == null ? "" : p.salutation()) {
            case "MR" -> "Herr ";
            case "MS" -> "Frau ";
            default -> "";
        };
        return prefix + Stream.of(p.title(), p.firstName(), p.lastName())
                .filter(s -> s != null && !s.isBlank()).collect(Collectors.joining(" "));
    }

    /** "Mia Schulz" without salutation, for running text. */
    static String plainName(Person p) {
        return p.company() ? p.companyName() : Stream.of(p.firstName(), p.lastName())
                .filter(s -> s != null && !s.isBlank()).collect(Collectors.joining(" "));
    }

    /**
     * The salutation line, one part per person (decision 130): "Sehr geehrte Frau Dr. Schulz, sehr geehrter Herr
     * Schulz," for MR and MS, "Guten Tag Kim Beispiel," for DIVERSE and no salutation; "Sehr geehrte Damen und
     * Herren," if a company is addressed or nobody. English (decision 164): "Dear Ms Schulz, dear Dr Schulz,",
     * "Dear Kim Beispiel,", "Dear Sir or Madam,".
     */
    static String salutation(List<Person> persons) {
        boolean english = english();
        if (persons.isEmpty() || persons.stream().anyMatch(Person::company)) {
            return english ? "Dear Sir or Madam," : "Sehr geehrte Damen und Herren,";
        }
        List<String> parts = new ArrayList<>();
        for (Person p : persons) {
            parts.add(english ? englishPart(p) : germanPart(p));
        }
        String line = String.join(", ", parts) + ",";
        return Character.toUpperCase(line.charAt(0)) + line.substring(1);
    }

    private static String germanPart(Person p) {
        return switch (p.salutation() == null ? "" : p.salutation()) {
            case "MR" -> "sehr geehrter Herr " + join(p.title(), p.lastName());
            case "MS" -> "sehr geehrte Frau " + join(p.title(), p.lastName());
            default -> "guten Tag " + join(p.title(), p.firstName(), p.lastName());
        };
    }

    private static String englishPart(Person p) {
        String title = englishTitle(p.title());
        return switch (p.salutation() == null ? "" : p.salutation()) {
            case "MR" -> "dear " + (title != null ? title : "Mr") + " " + p.lastName();
            case "MS" -> "dear " + (title != null ? title : "Ms") + " " + p.lastName();
            default -> "dear " + join(title, p.firstName(), p.lastName());
        };
    }

    /** British style: "Dr." becomes "Dr", "Prof. Dr." becomes "Prof"; null without title. */
    private static String englishTitle(String title) {
        if (title == null || title.isBlank()) {
            return null;
        }
        String first = title.strip().split("\\s+")[0];
        return first.endsWith(".") ? first.substring(0, first.length() - 1) : first;
    }

    private static boolean english() {
        return DocumentLanguage.current() == Language.EN;
    }

    private static String join(String... parts) {
        return Stream.of(parts).filter(s -> s != null && !s.isBlank()).collect(Collectors.joining(" "));
    }

    /** Date in letter texts (English spelled out, decision 164). */
    static String date(LocalDate date) {
        return DocumentLanguage.format().longDate(date);
    }

    static String month(LocalDate date) {
        return DocumentLanguage.format().month(date);
    }

    static String money(BigDecimal amount) {
        return DocumentLanguage.format().money(amount);
    }

    static String decimal(BigDecimal value, int decimals) {
        return DocumentLanguage.format().decimal(value, decimals);
    }

    /** Change of the index in percent, e.g. "+5,23 %". */
    static String percentChange(BigDecimal oldValue, BigDecimal newValue) {
        if (oldValue == null || newValue == null || oldValue.signum() == 0) {
            return null;
        }
        BigDecimal percent = newValue.subtract(oldValue).multiply(BigDecimal.valueOf(100))
                .divide(oldValue, 2, RoundingMode.HALF_UP);
        return (percent.signum() > 0 ? "+" : "") + decimal(percent, 2) + " %";
    }
}
