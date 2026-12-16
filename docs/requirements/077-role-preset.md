# Feature: "All roles" for small management companies

- **Phase:** 13 – Statements, users and developer documentation, item 4
- **Status:** Approved (2026-11-28); done

## Goal
In a small management company one person is administrator, manager and accountant at once. The application should make this obvious and quick. Combining roles already works: a user can have several roles and their permissions add up (decision 246).

## Users and roles
Administrators (`USER_ADMIN`), in the invitation dialog and the role dialog.

## Flow (main scenario)
1. The invitation dialog and the role dialog get a checkbox **"All roles"** above the role list, which ticks ADMIN, MANAGER, CLERK and ACCOUNTANT.
   - READONLY is left out, because it adds nothing to the other roles.
   - Unticking one role clears "All roles".
2. A hint under the roles: "A user can have several roles. Their permissions add up – for example administrator and manager for the owner of a small management company."
3. The user list shows such users with the chip "All roles" instead of four chips.

## Rules
- **Display only:** nothing changes in the backend. `RolePermissions` stays the permission matrix (ADR-016).
- **The last active administrator** cannot lose ADMIN, as today.

## Edge cases and error cases
- **A user with all four roles plus READONLY:** shown as "All roles".

## Data
None.

## Implementation plan
- **Frontend:** checkbox and hint in `user-roles-dialog` and the invitation dialog, chip in the user list; Transloco de/en.
- **Tests:** Vitest (ticking, unticking, chip); E2E: invite with "All roles" and check the roles of the invitation.

## Acceptance criteria
- [ ] Given the invitation dialog, when "All roles" is ticked, then ADMIN, MANAGER, CLERK and ACCOUNTANT are selected.
- [ ] Given one role is unticked afterwards, then "All roles" is cleared.
- [ ] Given a user with the four roles, then the user list shows the chip "All roles".

## User documentation
- **Help:** `users-and-roles.md#roles` (sentence and screenshot of the dialog).
- "What's new".

## Not included
Per-user permission checkboxes, property restrictions, custom roles (decision 246).

## Implementation notes
- **Frontend:** `ALL_ROLES`, `hasAllRoles` and `roleChips` in `user-roles-dialog.ts`; the checkbox "All roles" (indeterminate while only some of the four roles are ticked; unticking it clears the four and keeps READONLY), the hint on combining roles, one chip "All roles" in the user list and the invitation list. No backend change.
- **Tests:** Vitest `user-roles-dialog.spec.ts` (ticking, unticking, invitation body, chips), E2E `users.spec.ts` (invitation with all roles, withdrawn again).
- **Help:** `users-and-roles#roles` with a screenshot of the invitation dialog, What's new.
