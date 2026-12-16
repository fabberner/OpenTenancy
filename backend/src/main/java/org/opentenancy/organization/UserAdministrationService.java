package org.opentenancy.organization;

import java.util.List;
import java.util.Set;

import org.opentenancy.organization.AppUserRepository.UserAccount;
import org.opentenancy.organization.AppUserRepository.UserStatus;
import org.opentenancy.shared.api.ConcurrentModificationException;
import org.opentenancy.shared.api.ConflictException;
import org.opentenancy.shared.api.ProblemCodes;
import org.opentenancy.shared.logging.BusinessEvents;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Roles and status of the organization's users (requirement 022, decision 73). Users are deactivated, never deleted;
 * the organization always keeps an active administrator.
 */
@Service
class UserAdministrationService {

    private final AppUserRepository users;

    UserAdministrationService(AppUserRepository users) {
        this.users = users;
    }

    @Transactional(readOnly = true)
    List<UserAccount> accounts() {
        return users.findAccounts();
    }

    @Transactional
    UserAccount changeRoles(long userId, Set<Role> roles, int version) {
        users.lockOrganization();
        UserAccount account = find(userId, version);
        if (account.roles().contains(Role.ADMIN) && !roles.contains(Role.ADMIN)) {
            requireOtherAdmin(account);
        }
        users.touch(userId, version);
        users.replaceRoles(userId, roles);
        BusinessEvents.rolesChanged(userId, roles.stream().map(Role::name).sorted().toList().toString());
        return users.findAccount(userId).orElseThrow();
    }

    @Transactional
    UserAccount deactivate(long actingUserId, long userId, int version) {
        if (actingUserId == userId) {
            throw new ConflictException(ProblemCodes.CANNOT_DEACTIVATE_SELF, "You cannot deactivate yourself.");
        }
        users.lockOrganization();
        UserAccount account = find(userId, version);
        if (account.roles().contains(Role.ADMIN)) {
            requireOtherAdmin(account);
        }
        users.setStatus(userId, UserStatus.DEACTIVATED, version);
        return users.findAccount(userId).orElseThrow();
    }

    @Transactional
    UserAccount reactivate(long userId, int version) {
        find(userId, version);
        users.setStatus(userId, UserStatus.ACTIVE, version);
        return users.findAccount(userId).orElseThrow();
    }

    private UserAccount find(long userId, int version) {
        UserAccount account = users.findAccount(userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (account.version() != version) {
            throw new ConcurrentModificationException();
        }
        return account;
    }

    private void requireOtherAdmin(UserAccount account) {
        if (account.status() == UserStatus.ACTIVE && users.countOtherActiveAdmins(account.id()) == 0) {
            throw new ConflictException(ProblemCodes.LAST_ADMIN,
                    "The organization needs at least one active administrator.");
        }
    }
}
