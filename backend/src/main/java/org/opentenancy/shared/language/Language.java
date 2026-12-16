package org.opentenancy.shared.language;

import java.util.Locale;
import java.util.Optional;

/** A language of letters, documents and emails (requirement 057, decision 161): German and English for now. */
public enum Language {

    DE("de", Locale.GERMANY),
    /** British English (decision 164). */
    EN("en", Locale.UK);

    private final String code;
    private final Locale locale;

    Language(String code, Locale locale) {
        this.code = code;
        this.locale = locale;
    }

    /** ISO 639-1 code as stored in the database ({@code de}, {@code en}). */
    public String code() {
        return code;
    }

    public Locale locale() {
        return locale;
    }

    /** The language of a stored code; empty for null or unknown codes. */
    public static Optional<Language> of(String code) {
        if (code == null) {
            return Optional.empty();
        }
        for (Language language : values()) {
            if (language.code.equalsIgnoreCase(code)) {
                return Optional.of(language);
            }
        }
        return Optional.empty();
    }

    public static Language of(Locale locale) {
        return Locale.ENGLISH.getLanguage().equals(locale.getLanguage()) ? EN : DE;
    }
}
