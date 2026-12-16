package org.opentenancy.communication;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.opentenancy.shared.language.DocumentLanguage;
import org.opentenancy.shared.language.LetterFormat;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Letters of a sale (requirement 063): the change of landlord to the tenants of a lease (§ 566 BGB) and the
 * administrator's consent (§ 12 WEG) to a contact; archived and, for tenants, shared with the portal.
 */
@Component
public class SaleLetters {

    public static final String CHANGE_OF_LANDLORD = "CHANGE_OF_LANDLORD";
    public static final String WEG_SALE_CONSENT = "WEG_SALE_CONSENT";

    /** What the letters say about the sale; holds personal data (names of buyers and sellers). */
    public record SaleFacts(LocalDate transferDate, LocalDate landRegisterDate, List<String> buyers,
            List<String> sellers, List<String> units, String propertyName, String propertyAddress) {

        @Override
        public String toString() {
            return "SaleFacts[redacted]";
        }
    }

    private final LetterService letters;

    SaleLetters(LetterService letters) {
        this.letters = letters;
    }

    /** The change of landlord to the tenants of the lease, in their language; returns the archived document. */
    @Transactional
    public long writeToTenants(long leaseId, SaleFacts sale) {
        return letters.writeGenerated(leaseId, CHANGE_OF_LANDLORD, language -> values(sale));
    }

    /** The administrator's consent to the contact (usually the seller or the notary). */
    @Transactional
    public long writeConsent(long contactId, SaleFacts sale) {
        return letters.writeGeneratedToContact(contactId, WEG_SALE_CONSENT, language -> {
            Map<String, String> values = values(sale);
            values.put("property.name", sale.propertyName());
            values.put("property.address", sale.propertyAddress());
            return values;
        });
    }

    private static Map<String, String> values(SaleFacts sale) {
        LetterFormat format = DocumentLanguage.format();
        Map<String, String> values = new HashMap<>();
        values.put("sale.transferDate", format.longDate(sale.transferDate()));
        values.put("sale.landRegisterDate",
                sale.landRegisterDate() == null ? "–" : format.longDate(sale.landRegisterDate()));
        values.put("sale.buyers", String.join(", ", sale.buyers()));
        values.put("sale.sellers", String.join(", ", sale.sellers()));
        values.put("sale.units", String.join(", ", sale.units()));
        return values;
    }
}
