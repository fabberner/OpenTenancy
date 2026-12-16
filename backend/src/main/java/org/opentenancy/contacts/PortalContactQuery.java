package org.opentenancy.contacts;

import static org.opentenancy.jooq.Tables.CONTACT;

import java.util.Optional;

import org.opentenancy.shared.api.ConcurrentModificationException;
import org.jooq.DSLContext;
import org.jooq.Record1;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * The portal user's own contact (requirement 027, decision 94): name and channels to show, and the channels the
 * portal user may change directly (phone numbers and email address); changes are recorded in the audit log with the
 * portal account as actor. Requires the tenant to be bound.
 */
@Component
public class PortalContactQuery {

    private final DSLContext dsl;

    PortalContactQuery(DSLContext dsl) {
        this.dsl = dsl;
    }

    /** Name and channels of the contact (personal data). */
    public record Profile(ContactKind kind, Salutation salutation, String academicTitle, String firstName,
            String lastName, String companyName, String displayName, String email, String phoneLandline,
            String phoneMobile, String correspondenceLanguage, int version) {

        @Override
        public String toString() {
            return "Profile[kind=" + kind + ", redacted]";
        }
    }

    /** New channels and the correspondence language (requirement 057); empty values remove them. */
    public record Channels(String email, String phoneLandline, String phoneMobile, String correspondenceLanguage) {

        @Override
        public String toString() {
            return "Channels[redacted]";
        }
    }

    @Transactional(readOnly = true)
    public Optional<Profile> profile(long contactId) {
        return dsl.selectFrom(CONTACT).where(CONTACT.ID.eq(contactId)).fetchOptional(r -> new Profile(
                ContactKind.valueOf(r.getKind()), r.getSalutation() == null ? null : Salutation.valueOf(r.getSalutation()),
                r.getAcademicTitle(), r.getFirstName(), r.getLastName(), r.getCompanyName(), r.getDisplayName(),
                r.getEmail(), r.getPhoneLandline(), r.getPhoneMobile(), r.getCorrespondenceLanguage(),
                r.getVersion()));
    }

    /** Changes the channels; throws if the contact was changed in between. */
    @Transactional
    public void updateChannels(long contactId, int version, Channels channels) {
        int updated = dsl.update(CONTACT)
                .set(CONTACT.EMAIL, channels.email())
                .set(CONTACT.PHONE_LANDLINE, channels.phoneLandline())
                .set(CONTACT.PHONE_MOBILE, channels.phoneMobile())
                .set(CONTACT.CORRESPONDENCE_LANGUAGE, channels.correspondenceLanguage())
                .where(CONTACT.ID.eq(contactId), CONTACT.VERSION.eq(version))
                .execute();
        if (updated == 0) {
            throw new ConcurrentModificationException();
        }
    }

    /** The correspondence language of the contact (de, en), if set (requirement 057). */
    @Transactional(readOnly = true)
    public Optional<String> correspondenceLanguage(long contactId) {
        return dsl.select(CONTACT.CORRESPONDENCE_LANGUAGE).from(CONTACT).where(CONTACT.ID.eq(contactId))
                .fetchOptional(Record1::value1);
    }

    /**
     * Sets the correspondence language, which is also the portal language of the contact's login (requirement 087,
     * decision 261); recorded in the audit log like the other channels.
     */
    @Transactional
    public void setCorrespondenceLanguage(long contactId, String language) {
        dsl.update(CONTACT).set(CONTACT.CORRESPONDENCE_LANGUAGE, language).where(CONTACT.ID.eq(contactId)).execute();
    }

    /** The email address of the contact, if any; for portal invitations and notifications. */
    @Transactional(readOnly = true)
    public Optional<String> email(long contactId) {
        return dsl.select(CONTACT.EMAIL).from(CONTACT).where(CONTACT.ID.eq(contactId))
                .fetchOptional(Record1::value1);
    }

    /** The name of the contact ("Last name, first name" or the company), if it exists. */
    @Transactional(readOnly = true)
    public Optional<String> displayName(long contactId) {
        return dsl.select(CONTACT.DISPLAY_NAME).from(CONTACT).where(CONTACT.ID.eq(contactId))
                .fetchOptional(Record1::value1);
    }
}
