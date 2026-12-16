package org.opentenancy.organization;

import org.springframework.stereotype.Component;

/** Whether a login is staff of an organization (ADR-019: a login is either staff or portal user). */
@Component
public class StaffLogins {

    private final AppUserRepository users;

    StaffLogins(AppUserRepository users) {
        this.users = users;
    }

    /** Works without tenant context. */
    public boolean isStaff(String subject) {
        return users.resolve(subject).isPresent();
    }
}
