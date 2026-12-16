package org.opentenancy.contacts;

import org.opentenancy.shared.validation.PhoneNumbers;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Contacts made from the selected applicant of a listing and the further tenants entered with them (requirement 180,
 * decision 504).
 */
@Service
@Transactional
public class ApplicantContacts {

    private final ContactRepository contacts;

    ApplicantContacts(ContactRepository contacts) {
        this.contacts = contacts;
    }

    /** Creates a person and returns the contact ID. */
    public long createPerson(String firstName, String lastName, String email, String phone) {
        String normalized = phone == null || phone.isBlank() ? null : PhoneNumbers.normalize(phone);
        return contacts.insert(new ContactData(ContactKind.PERSON, Salutation.NONE, null, firstName, lastName, null,
                email == null || email.isBlank() ? null : email, null, normalized, PersonalDetails.NONE, null, false,
                null, null, null, null).forKind());
    }
}
