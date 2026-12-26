package org.opentenancy.organization;

import java.util.EnumSet;
import java.util.Set;

import org.opentenancy.shared.security.Permission;

/**
 * The authenticated application user: identity, organization (tenant), roles and their permissions (ADR-016).
 * Permissions of functions an installation does not offer (the portal and the server status in the desktop app,
 * requirement 100) are taken away.
 */
public record CurrentUser(long userId, long tenantId, Set<Role> roles, Set<Permission> permissions) {

    public CurrentUser {
        roles = Set.copyOf(roles);
        permissions = Set.copyOf(permissions);
    }

    public CurrentUser(long userId, long tenantId, Set<Role> roles) {
        this(userId, tenantId, roles, RolePermissions.of(roles));
    }

    /** The user without the permissions of functions the installation does not offer. */
    CurrentUser without(Set<Permission> disabled) {
        if (disabled.isEmpty()) {
            return this;
        }
        Set<Permission> remaining = permissions.isEmpty() ? EnumSet.noneOf(Permission.class) : EnumSet.copyOf(permissions);
        remaining.removeAll(disabled);
        return new CurrentUser(userId, tenantId, roles, remaining);
    }

    /** Whether complete IBANs of others are shown: to those who see personal data or book payments. */
    public boolean seesIbans() {
        return has(Permission.PERSONAL_DATA_READ) || has(Permission.ACCOUNTING_WRITE);
    }

    public boolean has(Permission permission) {
        return permissions.contains(permission);
    }
}
