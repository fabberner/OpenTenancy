package org.opentenancy.organization;

import static org.opentenancy.jooq.Tables.APP_USER;
import static org.opentenancy.jooq.Tables.USER_ROLE;

import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.opentenancy.shared.security.Permission;
import org.jooq.DSLContext;
import org.springframework.stereotype.Component;

/**
 * The active staff of the current organization for other modules, e.g. the recipients of notifications (requirement
 * 144): who has a permission, and a user's email, language and permissions. Row-level security binds the
 * organization.
 */
@Component
public class StaffDirectory {

    /** An active user; the email is personal data and never logged. */
    public record StaffMember(long id, String email, String language, Set<Permission> permissions) {

        public boolean has(Permission permission) {
            return permissions.contains(permission);
        }

        @Override
        public String toString() {
            return "StaffMember[id=" + id + ", redacted]";
        }
    }

    private final DSLContext dsl;

    StaffDirectory(DSLContext dsl) {
        this.dsl = dsl;
    }

    /** The active users with the permission, by id. */
    public List<Long> activeWith(Permission permission) {
        List<String> roles = RolePermissions.withPermission(permission).stream().map(Role::name).toList();
        return dsl.selectDistinct(APP_USER.ID).from(APP_USER)
                .join(USER_ROLE).on(USER_ROLE.USER_ID.eq(APP_USER.ID))
                .where(APP_USER.STATUS.eq("ACTIVE"), USER_ROLE.ROLE.in(roles))
                .orderBy(APP_USER.ID)
                .fetch(APP_USER.ID);
    }

    /** The user if active, with the permissions of their roles. */
    public Optional<StaffMember> active(long userId) {
        return dsl.select(APP_USER.ID, APP_USER.EMAIL, APP_USER.LANGUAGE).from(APP_USER)
                .where(APP_USER.ID.eq(userId), APP_USER.STATUS.eq("ACTIVE"))
                .fetchOptional(r -> {
                    Set<Role> roles = EnumSet.noneOf(Role.class);
                    dsl.select(USER_ROLE.ROLE).from(USER_ROLE).where(USER_ROLE.USER_ID.eq(userId))
                            .fetch(USER_ROLE.ROLE).forEach(role -> roles.add(Role.valueOf(role)));
                    return new StaffMember(r.get(APP_USER.ID), r.get(APP_USER.EMAIL), r.get(APP_USER.LANGUAGE),
                            RolePermissions.of(roles));
                });
    }
}
