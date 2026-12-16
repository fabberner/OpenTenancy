# Feature: Roles, permissions and user administration for teams

- **Phase:** 5 – Professional management, item 1
- **Status:** Done

## Goal
A property management company works with a team: administrators, property managers, clerks, accountants and read-only users (e.g. trainees, auditors). The administrator invites colleagues, gives them roles and removes access when someone leaves – without touching Keycloak. Each role sees exactly the actions it may perform; approvals with legal or financial effect stay with the roles responsible for them (Q1, Q2).

## Users and roles
Only `ADMIN` manages users, invitations and roles. Every user sees their own profile and roles.

## Roles (Q1)
| Role | Meant for | In short |
|---|---|---|
| `ADMIN` | owner of the account, office management | everything, plus organization settings, users, DATEV settings, audit log |
| `MANAGER` | property manager (Objektbetreuer) | all business functions including approvals and bulk functions |
| `CLERK` (new) | clerk (Sachbearbeiter) | prepares everything a manager does, but does not approve (see matrix) |
| `ACCOUNTANT` | accounting | payments, bills, dunning, statements, owner statements, DATEV export |
| `READONLY` | trainees, auditors, owners' advisors | reads everything except sensitive personal data |

A user may have several roles; the permissions add up.

## Permission matrix (Q2)
W = create/change, A = approve (action with legal or financial effect), R = read; "–" = not visible.

| Area | ADMIN | MANAGER | CLERK | ACCOUNTANT | READONLY |
|---|---|---|---|---|---|
| Properties, units, owners, contacts, meters, components | W | W | W | R | R |
| Sensitive contact fields (decision 10) | R | R | R | – | – |
| Leases (create, edit, activate) | W | W | W | R | R |
| Rent increases: prepare | W | W | W | R | R |
| Rent increases: declare, record consent | A | A | – | R | R |
| Charges, payments, imports, bills | W | W | R | W | R |
| Dunning: drafts | W | W | R | W | R |
| Dunning: approve | A | A | – | A | R |
| Utility statements: calculate | W | W | W | W | R |
| Utility statements: finalize, send, correct | A | A | – | A | R |
| Owner statements (item 2): create | W | W | W | W | R |
| Owner statements: finalize, send | A | A | – | A | R |
| DATEV export (item 3) | A | – | – | A | – |
| Tickets, tasks, handover protocols | W | W | W | tasks only | R |
| Letters and emails | W | W | W | W | R |
| Letter templates | W | W | – | – | R |
| Bulk functions (item 5) | A | A | – | statements only | – |
| Organization settings, users, bank accounts, DATEV settings | W | – | – | bank accounts | – |
| Audit log (item 4) | R | – | – | – | – |

## Flow (main scenario)
1. "Settings → Users" lists the organization's users: name, email, roles, status (active, invited, deactivated), last login.
2. The administrator invites a colleague: email address and roles. The application sends an invitation email (outbox, ADR-014) with a link valid for 7 days (Q3).
3. The colleague opens the link, registers or logs in with Keycloak and lands in the organization with the given roles.
4. The administrator changes roles or deactivates a user; a deactivated user gets 403 on the next request (within one minute at the latest, Q4).
5. Each property can have a responsible user (Q5): the property list can be filtered by "my properties"; generated tasks of the property are assigned to that user.

## Edge cases and error cases
- The last active `ADMIN` cannot be deactivated or lose the `ADMIN` role (409 `LAST_ADMIN`).
- An administrator cannot deactivate themselves.
- An invitation for an email that already belongs to a user of the organization is rejected (409); one belonging to a user of another organization too (a login belongs to one organization, ADR-003) – the message does not reveal which organization.
- Expired or already used invitation links show a clear page "invitation no longer valid".
- Invitations can be withdrawn and sent again (new link, the old one becomes invalid).
- A deactivated user can be reactivated; users are never deleted (their name stays in histories and the audit log).

## Data
**AppUser (additions):** `email` (from the token, shown to `ADMIN` only), `status` (ACTIVE, DEACTIVATED), `lastLoginAt`.
**UserRole:** role `CLERK` added.
**Invitation:** `email`, `roles`, `tokenHash` (SHA-256 of the random token; the token itself only in the email), `expiresAt`, `status` (OPEN, ACCEPTED, WITHDRAWN), `acceptedUserId`.
**Property (addition):** `responsibleUserId` (optional).

## Implementation plan
- **Permissions instead of roles in code (ADR-016):** an enum `Permission` (e.g. `MASTER_DATA_WRITE`, `LEASE_APPROVE`, `ACCOUNTING_WRITE`, `ACCOUNTING_APPROVE`, `DATEV_EXPORT`, `BULK_EXECUTE`, `USER_ADMIN`, `AUDIT_READ`, `PERSONAL_DATA_READ` …) and one mapping `RolePermissions` (role → permissions, the matrix above, unit-tested row by row). `UserAuthenticationConverter` grants the permissions as authorities; `@PreAuthorize` uses `hasAuthority(...)` through the existing `Permissions` constants, so the 133 annotations change mechanically. `GET /me` returns the permissions; the frontend `CurrentUserService` reads them instead of deriving them from roles.
- **Backend (`organization`):** changeset `user_role` check with `CLERK`, `app_user` additions, `invitation` (RLS, audit fields), `property.responsible_user_id`; `InvitationService` (create, withdraw, accept: binds the Keycloak subject of the accepting login to a new `app_user`), `UserAdministrationService` (roles, deactivate, last-admin rule); the authentication cache (Q4) is a 60-second cache of subject → user, roles and status.
- **Accepting an invitation:** `POST /invitations/{token}/acceptance` is the one endpoint a logged-in user without organization may call; it looks up the invitation through a `SECURITY DEFINER` function by token hash (like the login lookup in changeset 0003) and creates the user in the invitation's organization.
- **Keycloak:** the realm allows self-registration with email verification (Q3); the dev realm keeps its demo users, plus `clerk.a`.
- **API:** `/users` (list with roles and status; `ADMIN`), `/users/{id}/roles` (put), `/users/{id}/deactivation`, `/users/{id}/reactivation`, `/invitations` (list, create, withdraw, resend), `/invitations/{token}/acceptance`; `GET /me` with permissions; property dialog with responsible user.
- **Frontend:** users page (list, invite dialog, role editor, deactivate), invitation landing page (`/invitation/:token`), permission-based visibility of all actions, property filter "my properties"; i18n en/de.
- **Tests:** `RolePermissionsTest` (matrix), controller security tests per permission (each endpoint group: allowed role 2xx, forbidden role 403), invitation lifecycle (expiry, withdraw, reuse, other organization), last-admin rule, deactivation takes effect, isolation; Vitest; E2E: admin invites a colleague, the colleague accepts (via Mailpit link) and sees the clerk's actions only.

## Implementation notes
- **Permissions** (`shared.security.Permission`, `organization.RolePermissions`): `MASTER_DATA_WRITE`, `LEASE_APPROVE`, `ACCOUNTING_WRITE`, `ACCOUNTING_APPROVE`, `STATEMENT_PREPARE`, `METER_READING_WRITE`, `TASK_WRITE`, `LETTER_WRITE`, `TEMPLATE_WRITE`, `ACCOUNTING_SETTINGS` (own bank accounts, dunning settings), `PERSONAL_DATA_READ`, `ORGANIZATION_ADMIN`, `USER_ADMIN`. The authentication carries roles (`ROLE_…`, for the filter chain) and permissions (for `@PreAuthorize`); `GET /me` returns both, the frontend `CurrentUserService` shows actions by permission only.
- **Changes against the roles before Phase 5:** managers no longer change own bank accounts and dunning settings (`ACCOUNTING_SETTINGS`: administrators and accountants); clerks see sensitive contact fields (decision 71). Dunning approval is `ACCOUNTING_APPROVE`; finalizing, sending, emailing and correcting statements and accepting new prepayments too; creating, calculating and writing letters of runs is `STATEMENT_PREPARE` (clerks included).
- **Deactivation takes effect immediately:** roles and status are read from the database on every request (as before), so no cache is needed; a deactivated user gets 403 on the next request.
- **Invitations:** the email (German, like the other emails) contains `<app.public-url>/invitation?token=…`; the token is 32 random bytes, the database keeps its SHA-256 hash, lookup without organization through the `SECURITY DEFINER` function `find_invitation`. Looking up and accepting send the token in the request body (`POST /invitations/lookup`, `POST /invitations/acceptance`), so it never appears in a URL the backend logs; these two endpoints are open to every authenticated login. A login that already belongs to an organization gets `409 ALREADY_MEMBER`. Invitation emails are not listed among the letters' emails.
- **Keycloak:** the dev realm allows self-registration; email verification is off there because the dev Keycloak has no mail server – production realms enable it (decision 72). The demo user `clerk.a` was added; an existing local Keycloak container must be recreated to import the changed realm (`docker compose -f infra/docker-compose.yml up -d --force-recreate keycloak`).
- **Users and roles get audit fields** (changeset `0040`); the exceptions in `AuditFieldsCoverageTest` are gone. Opening the app records name, email and last login at most once per hour.
- **Responsible user:** `property.responsible_user_id` (active users only); `GET /properties?responsibleUserId=` for "my properties"; new generated tasks are assigned to the active responsible user of their property, existing tasks keep their assignee.

## Acceptance criteria
- [x] Every endpoint is protected by the permission of the matrix; the security tests cover each permission with an allowed and a forbidden role (`PermissionIntegrationTest`, every role against one endpoint per permission).
- [x] A clerk can prepare a dunning run, a rent increase and a statement but not approve, declare or finalize them (403, actions hidden).
- [x] An invited colleague joins the organization with the given roles through the invitation link; expired and withdrawn links are rejected.
- [x] A deactivated user loses access (immediately); the last administrator cannot be removed.
- [x] Generated tasks of a property with a responsible user are assigned to that user.
- [x] Demo data: users of all five roles in organization A, one open invitation.

## Not included
Access restricted to assigned properties or owners (Q5), custom roles or per-user permission overrides, two-factor policy (configured in Keycloak), single sign-on with company directories, owner and tenant logins (Phase 6).

## Open questions
Q1–Q5 – see `phase-5.md`.
