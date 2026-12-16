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
import static org.opentenancy.shared.security.Permission.DOCUMENT_INBOX;
import static org.opentenancy.shared.security.Permission.DONATION_NOTICE;
import static org.opentenancy.shared.security.Permission.FINANCE_READ;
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

import java.util.Collection;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

import org.opentenancy.shared.security.Permission;

/**
 * The permission matrix of requirement 022 (decisions 70 and 71, ADR-016): which role may do what. A user's
 * permissions are the union of the permissions of their roles. Reading is open to every role.
 */
public final class RolePermissions {

    private static final Map<Role, Set<Permission>> MATRIX = new EnumMap<>(Role.class);

    static {
        MATRIX.put(Role.ADMIN, EnumSet.allOf(Permission.class));
        MATRIX.put(Role.MANAGER, EnumSet.of(MASTER_DATA_WRITE, LEASE_APPROVE, ACCOUNTING_WRITE, ACCOUNTING_APPROVE,
                STATEMENT_PREPARE, METER_READING_WRITE, TASK_WRITE, LETTER_WRITE, TEMPLATE_WRITE,
                PERSONAL_DATA_READ, BULK_EXECUTE, PORTAL_INVITE, PORTAL_ADMIN, CONDOMINIUM_WRITE,
                SELECTION_LISTS_WRITE, CONTACT_IMPORT, CONTACT_EXPORT, AUDIT_READ, SUBSIDY_CONFIRM, REQUEST_DECIDE,
                REQUEST_DECIDE_LEGAL, PROCESS_RUN, PROCESS_TEMPLATE_WRITE, SALE_RECORD, FINANCE_READ,
                REPORT_EXPORT, DOCUMENT_INBOX, DONATION_NOTICE));
        // Prepares everything a manager does, but approves nothing and does not change accounting data.
        MATRIX.put(Role.CLERK, EnumSet.of(MASTER_DATA_WRITE, STATEMENT_PREPARE, METER_READING_WRITE, TASK_WRITE,
                LETTER_WRITE, PERSONAL_DATA_READ, PORTAL_INVITE, CONDOMINIUM_WRITE, CONTACT_IMPORT, REQUEST_DECIDE,
                PROCESS_RUN, DOCUMENT_INBOX));
        MATRIX.put(Role.ACCOUNTANT, EnumSet.of(ACCOUNTING_WRITE, ACCOUNTING_APPROVE, STATEMENT_PREPARE,
                METER_READING_WRITE, TASK_WRITE, LETTER_WRITE, ACCOUNTING_SETTINGS, DATEV_EXPORT, BULK_EXECUTE,
                PROCESS_RUN, FINANCE_READ, REPORT_EXPORT, DOCUMENT_INBOX));
        // Reading is open to every role; financing data only to the roles that work with it (decision 236).
        MATRIX.put(Role.READONLY, EnumSet.of(FINANCE_READ));
    }

    private RolePermissions() {
    }

    /** The union of the permissions of the roles. */
    public static Set<Permission> of(Collection<Role> roles) {
        Set<Permission> permissions = EnumSet.noneOf(Permission.class);
        roles.forEach(role -> permissions.addAll(MATRIX.get(role)));
        return permissions;
    }

    /** The roles that grant the permission. */
    public static Set<Role> withPermission(Permission permission) {
        Set<Role> roles = EnumSet.noneOf(Role.class);
        MATRIX.forEach((role, permissions) -> {
            if (permissions.contains(permission)) {
                roles.add(role);
            }
        });
        return roles;
    }
}
