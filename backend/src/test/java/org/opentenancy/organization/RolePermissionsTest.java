package org.opentenancy.organization;

import static org.opentenancy.shared.security.Permission.ACCOUNTING_APPROVE;
import static org.opentenancy.shared.security.Permission.ACCOUNTING_SETTINGS;
import static org.opentenancy.shared.security.Permission.ACCOUNTING_WRITE;
import static org.opentenancy.shared.security.Permission.AUDIT_READ;
import static org.opentenancy.shared.security.Permission.BULK_EXECUTE;
import static org.opentenancy.shared.security.Permission.CONDOMINIUM_WRITE;
import static org.opentenancy.shared.security.Permission.CONTACT_EXPORT;
import static org.opentenancy.shared.security.Permission.CONTACT_IMPORT;
import static org.opentenancy.shared.security.Permission.DATEV_EXPORT;
import static org.opentenancy.shared.security.Permission.FINANCE_READ;
import static org.opentenancy.shared.security.Permission.DOCUMENT_INBOX;
import static org.opentenancy.shared.security.Permission.DONATION_NOTICE;
import static org.opentenancy.shared.security.Permission.REPORT_EXPORT;
import static org.opentenancy.shared.security.Permission.LEASE_APPROVE;
import static org.opentenancy.shared.security.Permission.LETTER_WRITE;
import static org.opentenancy.shared.security.Permission.MASTER_DATA_WRITE;
import static org.opentenancy.shared.security.Permission.METER_READING_WRITE;
import static org.opentenancy.shared.security.Permission.PERSONAL_DATA_READ;
import static org.opentenancy.shared.security.Permission.PORTAL_ADMIN;
import static org.opentenancy.shared.security.Permission.PORTAL_INVITE;
import static org.opentenancy.shared.security.Permission.PROCESS_RUN;
import static org.opentenancy.shared.security.Permission.PROCESS_TEMPLATE_WRITE;
import static org.opentenancy.shared.security.Permission.SALE_RECORD;
import static org.opentenancy.shared.security.Permission.REQUEST_DECIDE;
import static org.opentenancy.shared.security.Permission.REQUEST_DECIDE_LEGAL;
import static org.opentenancy.shared.security.Permission.SELECTION_LISTS_WRITE;
import static org.opentenancy.shared.security.Permission.STATEMENT_PREPARE;
import static org.opentenancy.shared.security.Permission.SUBSIDY_CONFIRM;
import static org.opentenancy.shared.security.Permission.TASK_WRITE;
import static org.opentenancy.shared.security.Permission.TEMPLATE_WRITE;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import org.opentenancy.shared.security.Permission;
import org.junit.jupiter.api.Test;

/** The permission matrix of requirement 022, row by row (decisions 70 and 71). */
class RolePermissionsTest {

    @Test
    void administratorsMayDoEverything() {
        assertThat(RolePermissions.of(List.of(Role.ADMIN))).isEqualTo(EnumSet.allOf(Permission.class));
    }

    @Test
    void managersApproveButDoNotAdministerTheOrganization() {
        assertThat(RolePermissions.of(List.of(Role.MANAGER))).containsExactlyInAnyOrder(MASTER_DATA_WRITE,
                LEASE_APPROVE, ACCOUNTING_WRITE, ACCOUNTING_APPROVE, STATEMENT_PREPARE, METER_READING_WRITE,
                TASK_WRITE, LETTER_WRITE, TEMPLATE_WRITE, PERSONAL_DATA_READ, BULK_EXECUTE, PORTAL_INVITE, PORTAL_ADMIN,
                CONDOMINIUM_WRITE, SELECTION_LISTS_WRITE, CONTACT_IMPORT, CONTACT_EXPORT, AUDIT_READ, SUBSIDY_CONFIRM,
                REQUEST_DECIDE, REQUEST_DECIDE_LEGAL, PROCESS_RUN, PROCESS_TEMPLATE_WRITE, SALE_RECORD, FINANCE_READ,
                REPORT_EXPORT, DOCUMENT_INBOX, DONATION_NOTICE);
    }

    @Test
    void clerksPrepareButApproveNothing() {
        Set<Permission> clerk = RolePermissions.of(List.of(Role.CLERK));

        assertThat(clerk).containsExactlyInAnyOrder(MASTER_DATA_WRITE, STATEMENT_PREPARE, METER_READING_WRITE,
                        TASK_WRITE, LETTER_WRITE, PERSONAL_DATA_READ, PORTAL_INVITE, CONDOMINIUM_WRITE, CONTACT_IMPORT,
                        REQUEST_DECIDE, PROCESS_RUN, DOCUMENT_INBOX)
                .doesNotContain(LEASE_APPROVE, ACCOUNTING_APPROVE, ACCOUNTING_WRITE, TEMPLATE_WRITE,
                        PORTAL_ADMIN, SELECTION_LISTS_WRITE, CONTACT_EXPORT, REQUEST_DECIDE_LEGAL);
    }

    @Test
    void accountantsKeepTheBooksButNotTheMasterData() {
        assertThat(RolePermissions.of(List.of(Role.ACCOUNTANT))).containsExactlyInAnyOrder(ACCOUNTING_WRITE,
                ACCOUNTING_APPROVE, STATEMENT_PREPARE, METER_READING_WRITE, TASK_WRITE, LETTER_WRITE,
                ACCOUNTING_SETTINGS, DATEV_EXPORT, BULK_EXECUTE, PROCESS_RUN, FINANCE_READ, REPORT_EXPORT,
                DOCUMENT_INBOX);
    }

    @Test
    void readersChangeNothingButSeeFinancingData() {
        // Decision 236: read-only users see financing data, nothing else is granted.
        assertThat(RolePermissions.of(List.of(Role.READONLY))).containsExactly(FINANCE_READ);
    }

    @Test
    void permissionsOfSeveralRolesAddUp() {
        assertThat(RolePermissions.of(List.of(Role.CLERK, Role.ACCOUNTANT)))
                .contains(MASTER_DATA_WRITE, ACCOUNTING_APPROVE, PERSONAL_DATA_READ, ACCOUNTING_SETTINGS)
                .doesNotContain(LEASE_APPROVE, TEMPLATE_WRITE);
    }
}
