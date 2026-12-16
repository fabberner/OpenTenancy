# Feature: Change history for managers, "last changed" for all staff

- **Phase:** 8 – Usability and quality, item 5
- **Status:** Done

## Goal
The audit log and the history of records exist (requirement 025), but only administrators may see them (decision 84). Property managers need the history in their daily work ("who changed the rent?"); the other staff roles at least need to see who last changed a record. Tenants and owners never see the history.

## Users and roles (Q7)
- ADMIN, MANAGER: audit log page (Settings › Audit log) and the history tabs with old and new values (`AUDIT_READ`, now also MANAGER).
- CLERK, ACCOUNTANT, READONLY: on detail pages the line "Created by … on … · Last changed by … on …"; no history.
- Portal users: nothing (the portal API returns no audit information).

## Flow (main scenario)
1. A manager opens a lease and the tab "History" (requirement 044) and sees the changes with user, time, old and new value.
2. A clerk opens the same lease and sees below the title "Created by Anna Admin on 12/03/2027 · Last changed by Max Manager on 18/11/2027 14:05".
3. Changes by jobs show "System", by portal users "Portal (tenant)" / "Portal (owner)" – never the name of a tenant or owner.

## Edge cases and error cases
- The user who made a change was deactivated: the name is still shown.
- Records created before the audit fields existed: "Created" line omitted.
- Masking (decision 85) stays as is for managers.

## Data
None (the audit fields `created_by`, `updated_by`, `created_at`, `updated_at` exist; they are exposed in the API).

## Implementation plan
- **Backend:** `RolePermissions`: `AUDIT_READ` for MANAGER; a shared response part `ChangeInfo { createdAt, createdBy, updatedAt, updatedBy }` (names resolved from `app_user`, "System" for jobs, "Portal" for portal accounts) added to the detail responses of properties, units, buildings, contacts, leases, tickets, bills, payments, documents (not to portal responses); `RolePermissionsTest` and the matrix in the help updated.
- **Frontend:** `pm-change-info` component below the page title (all staff), history tab only with `canReadAudit`; settings page shows the audit log entry for managers.
- **Changes of decisions:** decision 84 is replaced by decision 131 ff. (Q7); `docs/decisions.md` unchanged (no new architecture).
- **Tests:** permission tests (MANAGER may read the audit log, CLERK/ACCOUNTANT/READONLY get 403, portal endpoints contain no change info); detail responses contain `ChangeInfo` with resolved names, "System" and "Portal"; Vitest for the component; E2E: manager sees the history of a changed lease, clerk sees only the "last changed" line.

## Implementation notes
- `AUDIT_READ` also for MANAGER (decision 136, replaces 84): audit log page, settings link and history tabs follow the permission.
- Instead of adding change information to every detail response, one endpoint `GET /change-info/{table}/{id}` (property, contact, lease, ticket; staff API only, so never in the portal) reads the first INSERT and the latest entry of the record or its child records from the audit log; actors USER (with name), PORTAL, SYSTEM. Component `pm-change-info` below the title of the four detail pages. Records older than the audit log show only what the log has (for the demo data typically "last changed by System").
- Bills, payments and documents have no detail page, so they show no line (deviation from the list in the plan).

## Acceptance criteria
- [x] Managers see the audit log and the history tabs; administrators as before.
- [x] Clerks, accountants and read-only users see created/last changed (who, when) on detail pages, but no history.
- [x] Tenants and owners see no change information in the portal.

## User documentation
Audit log chapter: "Who may do it" (administrators and property managers) and new section "Created and last changed" `{#change-info}`; users and roles chapter: roles table; "What's new" entry.

## Not included
History for clerks; history in the portals; restoring old values.

## Open questions
Q7 – see `phase-8.md`.
