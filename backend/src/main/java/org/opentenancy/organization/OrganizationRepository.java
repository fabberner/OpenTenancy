package org.opentenancy.organization;

import static org.opentenancy.jooq.Tables.ORGANIZATION;

import java.time.LocalDate;
import java.util.Optional;

import org.jooq.DSLContext;
import org.springframework.stereotype.Repository;

/**
 * Requires the tenant to be bound; row-level security restricts access to the own organization.
 * Audit fields and version are maintained by the database trigger (ADR-013).
 */
@Repository
class OrganizationRepository {

    private final DSLContext dsl;

    OrganizationRepository(DSLContext dsl) {
        this.dsl = dsl;
    }

    Optional<Organization> find(long id) {
        return dsl.selectFrom(ORGANIZATION)
                .where(ORGANIZATION.ID.eq(id))
                .fetchOptional(r -> new Organization(r.getId(), r.getName(), r.getAccountingStartDate(),
                        r.getSenderName(), r.getReplyToEmail(), r.getLanguage(), r.getOwnerPortalCharts(),
                        r.getSessionTimeoutMinutes(), r.getColourScheme(), r.getShowLettersInPortal(), r.getVersion()));
    }

    /** Empty if the organization does not exist or has a different version. */
    Optional<Organization> update(long id, int expectedVersion, String name, LocalDate accountingStartDate,
            String senderName, String replyToEmail, String language, boolean ownerPortalCharts,
            int sessionTimeoutMinutes, String colourScheme, boolean showLettersInPortal) {
        return dsl.update(ORGANIZATION)
                .set(ORGANIZATION.NAME, name)
                .set(ORGANIZATION.ACCOUNTING_START_DATE, accountingStartDate)
                .set(ORGANIZATION.SENDER_NAME, senderName)
                .set(ORGANIZATION.REPLY_TO_EMAIL, replyToEmail)
                .set(ORGANIZATION.LANGUAGE, language)
                .set(ORGANIZATION.OWNER_PORTAL_CHARTS, ownerPortalCharts)
                .set(ORGANIZATION.SESSION_TIMEOUT_MINUTES, sessionTimeoutMinutes)
                .set(ORGANIZATION.COLOUR_SCHEME, colourScheme)
                .set(ORGANIZATION.SHOW_LETTERS_IN_PORTAL, showLettersInPortal)
                .where(ORGANIZATION.ID.eq(id))
                .and(ORGANIZATION.VERSION.eq(expectedVersion))
                .returning()
                .fetchOptional(r -> new Organization(r.getId(), r.getName(), r.getAccountingStartDate(),
                        r.getSenderName(), r.getReplyToEmail(), r.getLanguage(), r.getOwnerPortalCharts(),
                        r.getSessionTimeoutMinutes(), r.getColourScheme(), r.getShowLettersInPortal(), r.getVersion()));
    }
}
