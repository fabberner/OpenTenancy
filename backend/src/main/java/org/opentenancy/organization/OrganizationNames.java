package org.opentenancy.organization;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** The name of an organization for other modules, e.g. in portal emails (requirement 027). */
@Component
public class OrganizationNames {

    private final OrganizationRepository organizations;

    OrganizationNames(OrganizationRepository organizations) {
        this.organizations = organizations;
    }

    /** The name of the organization; requires it to be the bound tenant (row-level security). */
    @Transactional(readOnly = true)
    public String name(long organizationId) {
        return organizations.find(organizationId).orElseThrow().name();
    }

    /** The language of the organization (de, en); the default UI and correspondence language (requirement 087). */
    @Transactional(readOnly = true)
    public String language(long organizationId) {
        return organizations.find(organizationId).map(Organization::language).orElse("de");
    }

    /** The colour scheme without a choice (requirement 126). */
    public static final String DEFAULT_SCHEME = "BLUE";

    /** The colour scheme of the organization for the staff area and the portal (requirement 126). */
    @Transactional(readOnly = true)
    public String colourScheme(long organizationId) {
        return organizations.find(organizationId).map(Organization::colourScheme).orElse(DEFAULT_SCHEME);
    }

    /** Whether letters appear in the portal of their recipients (requirement 136, decision 374). */
    @Transactional(readOnly = true)
    public boolean showLettersInPortal(long organizationId) {
        return organizations.find(organizationId).map(Organization::showLettersInPortal).orElse(true);
    }

    /** Minutes without activity until the automatic logout (requirement 113, decision 309). */
    @Transactional(readOnly = true)
    public int sessionTimeoutMinutes(long organizationId) {
        return organizations.find(organizationId).map(Organization::sessionTimeoutMinutes).orElse(30);
    }

    /** Whether owners of rented units see charts in the owner portal (requirement 073, decision 233). */
    @Transactional(readOnly = true)
    public boolean ownerPortalCharts(long organizationId) {
        return organizations.find(organizationId).map(Organization::ownerPortalCharts).orElse(false);
    }
}
