package org.opentenancy.contacts;

import static org.opentenancy.jooq.Tables.CONTACT;

import java.util.Locale;
import java.util.regex.Pattern;

import org.jooq.DSLContext;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The VAT identification numbers of service providers, learned from e-invoices (requirement 182, decision 518): a
 * vendor without a number gets the one of its first recorded e-invoice, unless another contact already has it.
 */
@Service
@Transactional
public class VendorVatIds {

    private static final Pattern VAT_ID = Pattern.compile("[A-Z]{2}[0-9A-Z+*.]{2,18}");

    private final DSLContext dsl;

    VendorVatIds(DSLContext dsl) {
        this.dsl = dsl;
    }

    /** The number without spaces in capitals, or null if it is no VAT identification number. */
    public static String normalize(String vatId) {
        if (vatId == null) {
            return null;
        }
        String normalized = vatId.replaceAll("\\s", "").toUpperCase(Locale.ROOT);
        return VAT_ID.matcher(normalized).matches() ? normalized : null;
    }

    /** Remembers the number with the contact if it has none and no other contact has it. Returns whether it did. */
    public boolean remember(long contactId, String vatId) {
        String normalized = normalize(vatId);
        if (normalized == null || dsl.fetchExists(CONTACT, CONTACT.VAT_ID.eq(normalized))) {
            return false;
        }
        return dsl.update(CONTACT).set(CONTACT.VAT_ID, normalized)
                .where(CONTACT.ID.eq(contactId), CONTACT.VAT_ID.isNull()).execute() > 0;
    }
}
