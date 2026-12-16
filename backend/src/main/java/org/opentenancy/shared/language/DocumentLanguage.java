package org.opentenancy.shared.language;

import java.util.Locale;

/**
 * The language of the letter, document or email being created (requirement 057, ADR-028). The code that knows the
 * recipient binds it; formatting, texts, salutations and templates below read it. Without a binding, German.
 */
public final class DocumentLanguage {

    private static final ScopedValue<Language> CURRENT = ScopedValue.newInstance();

    private DocumentLanguage() {
    }

    public static Language current() {
        return CURRENT.isBound() ? CURRENT.get() : Language.DE;
    }

    public static Locale locale() {
        return current().locale();
    }

    public static LetterFormat format() {
        return LetterFormat.of(current());
    }

    /** Runs the operation with documents in the given language. */
    public static <T, X extends Throwable> T call(Language language, ScopedValue.CallableOp<T, X> operation)
            throws X {
        return ScopedValue.where(CURRENT, language).call(operation);
    }

    /** Runs the operation with documents in the given language. */
    public static void run(Language language, Runnable operation) {
        ScopedValue.where(CURRENT, language).run(operation);
    }
}
