package org.opentenancy.shared.language;

import java.math.BigDecimal;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.text.NumberFormat;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Currency;

/**
 * Dates and amounts in letters per language (requirement 057, decision 164): German "15.01.2027" and "1.234,56 €";
 * English "15 January 2027" in running text, "15/01/2027" in tables and "€1,234.56". Pure.
 */
public final class LetterFormat {

    private static final Currency EURO = Currency.getInstance("EUR");
    private static final LetterFormat GERMAN = new LetterFormat(Language.DE);
    private static final LetterFormat ENGLISH = new LetterFormat(Language.EN);

    private final Language language;
    private final DateTimeFormatter shortDate;
    private final DateTimeFormatter longDate;
    private final DateTimeFormatter month;

    private LetterFormat(Language language) {
        this.language = language;
        boolean german = language == Language.DE;
        shortDate = DateTimeFormatter.ofPattern(german ? "dd.MM.yyyy" : "dd/MM/yyyy", language.locale());
        longDate = german ? shortDate : DateTimeFormatter.ofPattern("d MMMM yyyy", language.locale());
        month = DateTimeFormatter.ofPattern("MMMM yyyy", language.locale());
    }

    public static LetterFormat of(Language language) {
        return language == Language.EN ? ENGLISH : GERMAN;
    }

    public Language language() {
        return language;
    }

    /** Date in tables and short fields. */
    public String date(LocalDate date) {
        return date == null ? null : shortDate.format(date);
    }

    /** Date in running text (English spelled out). */
    public String longDate(LocalDate date) {
        return date == null ? null : longDate.format(date);
    }

    public String month(LocalDate date) {
        return date == null ? null : month.format(date);
    }

    /** The formatter of short dates. */
    public DateTimeFormatter dates() {
        return shortDate;
    }

    /** An amount in euro. */
    public String money(BigDecimal amount) {
        return amount == null ? null : currency().format(amount);
    }

    public String decimal(BigDecimal value, int decimals) {
        if (value == null) {
            return null;
        }
        NumberFormat format = NumberFormat.getNumberInstance(language.locale());
        format.setMinimumFractionDigits(decimals);
        format.setMaximumFractionDigits(decimals);
        return format.format(value);
    }

    private NumberFormat currency() {
        NumberFormat format = NumberFormat.getCurrencyInstance(language.locale());
        format.setCurrency(EURO);
        if (language == Language.EN && format instanceof DecimalFormat decimal) {
            DecimalFormatSymbols symbols = DecimalFormatSymbols.getInstance(language.locale());
            symbols.setCurrency(EURO);
            symbols.setCurrencySymbol("€");
            decimal.setDecimalFormatSymbols(symbols);
        }
        return format;
    }
}
