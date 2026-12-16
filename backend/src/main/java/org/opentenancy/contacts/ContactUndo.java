package org.opentenancy.contacts;

import org.opentenancy.shared.audit.UndoTarget;
import org.opentenancy.shared.audit.UndoValues;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * Undo of a change of a contact's data (requirement 124), through {@link ContactService#update}. Personal details are
 * masked in the audit log and cannot be set back; the kind of contact is not changed back either.
 */
@Component
class ContactUndo implements UndoTarget {

    private static final Set<String> COLUMNS = Set.of("salutation", "academic_title", "first_name", "last_name",
            "company_name", "email", "phone_landline", "phone_mobile", "description", "service_provider", "trades",
            "emergency_phone",
            "correspondence_language");

    private final ContactService service;

    ContactUndo(ContactService service) {
        this.service = service;
    }

    @Override
    public String table() {
        return "contact";
    }

    @Override
    public Set<String> columns() {
        return COLUMNS;
    }

    @Override
    public void undo(long recordId, UndoValues v) {
        Contact contact = service.get(recordId).contact();
        ContactData d = contact.data();
        ContactData data = new ContactData(d.kind(), v.enumValue("salutation", Salutation.class, d.salutation()),
                v.text("academic_title", d.academicTitle()), v.text("first_name", d.firstName()),
                v.text("last_name", d.lastName()), v.text("company_name", d.companyName()), v.text("email", d.email()),
                v.text("phone_landline", d.phoneLandline()), v.text("phone_mobile", d.phoneMobile()),
                d.personalDetails(), v.text("description", d.description()),
                v.bool("service_provider", d.serviceProvider()), v.textList("trades", d.trades()),
                v.text("emergency_phone", d.emergencyPhone()),
                v.text("correspondence_language", d.correspondenceLanguage()),
                v.text("vat_id", d.vatId()));
        service.update(recordId, contact.version(), data);
    }
}
