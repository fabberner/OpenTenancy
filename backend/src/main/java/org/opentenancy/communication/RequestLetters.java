package org.opentenancy.communication;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

import org.opentenancy.shared.language.DocumentLanguage;
import org.opentenancy.shared.language.LetterFormat;
import org.springframework.context.MessageSource;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Letters the application writes when a request is decided (requirement 061): permission letters to the tenants of
 * a lease, archived with the lease and shared with the portal.
 */
@Component
public class RequestLetters {

    /** Permission to take a person into the dwelling (§ 540 BGB, decision 174). */
    public static final String CO_RESIDENT_PERMISSION = "CO_RESIDENT_PERMISSION";
    /** Permission to sublet (§§ 540, 553 BGB, decision 176). */
    public static final String SUBLEASE_PERMISSION = "SUBLEASE_PERMISSION";
    /** Refusal to sublet, with the reason. */
    public static final String SUBLEASE_REFUSAL = "SUBLEASE_REFUSAL";

    private final LetterService letters;
    private final MessageSource messages;

    RequestLetters(LetterService letters, MessageSource messages) {
        this.letters = letters;
        this.messages = messages;
    }

    /**
     * What a permission letter says: the persons, the period (open-ended without {@code to}), the scope of a
     * sublease (PART or WHOLE, else null), conditions, the surcharge note of a sublease permission (decision 630) and
     * the reason of a refusal. Holds personal data.
     */
    public record Permission(String persons, LocalDate from, LocalDate to, String scope, String conditions,
            String surcharge, String reason) {

        @Override
        public String toString() {
            return "Permission[redacted]";
        }
    }

    /**
     * Writes the letter of the template to the tenants of the lease, in their language, with the placeholders
     * {@code permission.*} formatted in that language. Returns the archived document.
     */
    @Transactional
    public long writeToTenants(long leaseId, String templateCode, Permission permission) {
        return letters.writeGenerated(leaseId, templateCode, language -> values(permission));
    }

    private Map<String, String> values(Permission p) {
        LetterFormat format = DocumentLanguage.format();
        Locale locale = DocumentLanguage.locale();
        Map<String, String> values = new HashMap<>();
        values.put("permission.persons", p.persons());
        values.put("permission.period", p.to() == null
                ? messages.getMessage("permission.from", new Object[] {format.longDate(p.from())}, locale)
                : format.longDate(p.from()) + " – " + format.longDate(p.to()));
        values.put("permission.scope", p.scope() == null ? ""
                : messages.getMessage("permission.scope." + p.scope(), null, locale));
        values.put("permission.conditions", conditionsText(p.conditions(), p.surcharge(), locale));
        values.put("permission.reason", p.reason() == null ? "" : p.reason());
        return values;
    }

    /**
     * The text of {@code permission.conditions}: the conditions, and a surcharge note as its own paragraph after an
     * empty line ("Subletting surcharge: …", decision 630), so the shipped templates and own copies print it.
     */
    String conditionsText(String conditions, String surcharge, Locale locale) {
        boolean hasConditions = conditions != null && !conditions.isBlank();
        if (surcharge == null || surcharge.isBlank()) {
            return hasConditions ? conditions : "";
        }
        String note = messages.getMessage("permission.surcharge", new Object[] {surcharge.strip()}, locale);
        return hasConditions ? conditions + "\n\n" + note : note;
    }
}
