package org.opentenancy.communication;

import static org.opentenancy.jooq.Tables.CONTACT;
import static org.opentenancy.jooq.Tables.LEASE_PARTY;
import static org.opentenancy.jooq.Tables.ORGANIZATION;

import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import org.opentenancy.shared.language.Language;
import org.opentenancy.shared.tenant.TenantContext;
import org.jooq.DSLContext;
import org.jooq.Record3;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * The language letters, documents and emails are written in (requirement 057, decisions 161, 162): the
 * correspondence language of the recipient, else the language of the organization. For several recipients (the
 * tenants of a lease, the owners of a unit) the first one decides.
 */
@Component
@Transactional(readOnly = true)
public class CorrespondenceLanguages {

    /** The language of a lease's tenants: the first one's, and whether the others differ (decision 162). */
    public record LeaseLanguage(Language language, boolean mixed) {
    }

    private final DSLContext dsl;
    private final Clock clock;

    CorrespondenceLanguages(DSLContext dsl, Clock clock) {
        this.dsl = dsl;
        this.clock = clock;
    }

    /** The language of the organization (default for contacts without their own). */
    public Language organization() {
        String code = dsl.select(ORGANIZATION.LANGUAGE).from(ORGANIZATION)
                .where(ORGANIZATION.ID.eq(TenantContext.currentTenant().orElseThrow()))
                .fetchOne(ORGANIZATION.LANGUAGE);
        return Language.of(code).orElse(Language.DE);
    }

    public Language forContact(long contactId) {
        return forContacts(List.of(contactId));
    }

    /** The language of the first contact (in the given order) or of the organization. */
    public Language forContacts(List<Long> contactIds) {
        if (contactIds.isEmpty()) {
            return organization();
        }
        String code = dsl.select(CONTACT.CORRESPONDENCE_LANGUAGE).from(CONTACT)
                .where(CONTACT.ID.eq(contactIds.getFirst())).fetchOne(CONTACT.CORRESPONDENCE_LANGUAGE);
        return Language.of(code).orElseGet(this::organization);
    }

    /** The language of the current (else all) tenants of a lease. */
    public Language forLease(long leaseId) {
        return lease(leaseId).language();
    }

    public LeaseLanguage lease(long leaseId) {
        LocalDate today = LocalDate.now(clock);
        List<Record3<String, LocalDate, LocalDate>> parties = dsl
                .select(CONTACT.CORRESPONDENCE_LANGUAGE, LEASE_PARTY.VALID_FROM, LEASE_PARTY.VALID_TO)
                .from(LEASE_PARTY).join(CONTACT).on(CONTACT.ID.eq(LEASE_PARTY.CONTACT_ID))
                .where(LEASE_PARTY.LEASE_ID.eq(leaseId), LEASE_PARTY.ROLE.eq("TENANT"))
                .orderBy(LEASE_PARTY.ID).fetch();
        List<String> current = new ArrayList<>();
        for (var r : parties) {
            boolean valid = (r.value2() == null || !r.value2().isAfter(today))
                    && (r.value3() == null || !r.value3().isBefore(today));
            if (valid) {
                current.add(r.value1());
            }
        }
        List<String> codes = current.isEmpty() ? parties.stream().map(Record3::value1).toList() : current;
        Language organization = organization();
        List<Language> languages = codes.stream().map(c -> Language.of(c).orElse(organization)).toList();
        if (languages.isEmpty()) {
            return new LeaseLanguage(organization, false);
        }
        return new LeaseLanguage(languages.getFirst(), languages.stream().distinct().count() > 1);
    }
}
