package org.opentenancy.contacts;

import java.util.List;
import java.util.Locale;

/** The changeable values of a contact, normalized to its kind (see {@link #forKind()}). */
record ContactData(ContactKind kind, Salutation salutation, String academicTitle, String firstName, String lastName,
        String companyName, String email, String phoneLandline, String phoneMobile, PersonalDetails personalDetails,
        String description, boolean serviceProvider, List<String> trades, String emergencyPhone,
        String correspondenceLanguage, String vatId) {

    ContactData {
        personalDetails = personalDetails == null ? PersonalDetails.NONE : personalDetails;
        // Trades and an emergency number only for service providers (requirements 045, 174).
        trades = serviceProvider && trades != null ? trades.stream().distinct().toList() : List.of();
        emergencyPhone = serviceProvider ? emergencyPhone : null;
        // Requirement 182: the VAT identification number without spaces, e.g. "DE123456789".
        vatId = vatId == null || vatId.isBlank() ? null
                : vatId.replaceAll("\\s", "").toUpperCase(Locale.ROOT);
    }

    /** Persons have no company name; companies have no person fields (requirement 003). */
    ContactData forKind() {
        if (kind == ContactKind.PERSON) {
            return new ContactData(kind, salutation == null ? Salutation.NONE : salutation, academicTitle, firstName,
                    lastName, null, email, phoneLandline, phoneMobile, personalDetails, description, serviceProvider,
                    trades, emergencyPhone, correspondenceLanguage, vatId);
        }
        return new ContactData(kind, null, null, null, null, companyName, email, phoneLandline, phoneMobile,
                PersonalDetails.NONE, description, serviceProvider, trades, emergencyPhone,
                correspondenceLanguage, vatId);
    }

    /** Never print personal data, e.g. in exception messages or logs. */
    @Override
    public String toString() {
        return "ContactData[" + kind + ", redacted]";
    }
}
