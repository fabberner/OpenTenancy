# Feature: Documentation – professional management

- **Phase:** 7 – User documentation, item 7
- **Status:** Done

## Goal
Administrators and managers can run a team (users, roles), produce owner statements, export to DATEV, read the audit log and use bulk runs.

## Chapters
| Chapter (id) | Sections |
|---|---|
| `users-and-roles` | invite colleagues, roles and the permission matrix, several roles per user, deactivate, last administrator |
| `owner-statements` | periods, cash basis, unit owners and whole-property owners, management fee, owner payouts, owner report, finalizing, later bookings as corrections |
| `datev-export` | clients (per organization or per owner), accounts, export, repeated export, test import with the tax advisor, commercial leases without tax keys |
| `audit-log` | what is recorded, filters, history tabs, masking, retention |
| `bulk-runs` | rent increases and utility statements for many leases, preview, background run, stop and retry, completion task, limit of 1,000 items |

## Good to know (special cases and decisions to document)
- Roles ADMIN, MANAGER, CLERK (prepares, does not approve), ACCOUNTANT, READONLY; roles add up; the complete permission matrix as a table generated from `RolePermissions` (decisions 70, 71).
- Invitation link valid 7 days; self-registration with email verification; deactivation within one minute; the last administrator cannot be removed (decisions 72, 73).
- Owner statements on cash basis; later bookings of a finalized period appear as corrections in the next one; unit owners get the income and unit costs of their units, common costs go to the whole-property owners (decisions 75, 76).
- Owner payouts are outgoing payments linked by hand, no SEPA files (decision 77).
- Management fee per unit type and property, vacant units included, 19 % VAT on top (decision 78).
- DATEV: accrual basis, debtor per lease, creditor per vendor, no shipped accounts; repeated exports allowed with a warning; no VAT for commercial leases yet (decisions 80–83).
- Audit log only for ADMIN; sensitive fields masked; kept 10 years (decisions 84–86).
- Bulk runs: preview first, at most 1,000 items, scope (decisions 87, 88).
- House money of a let WEG unit is an expense in the owner statement (decision 115).

## Screenshots (both languages)
User list with roles dialog, invitation, owner statement with report, DATEV export with warnings, audit log with filter, bulk run preview and progress.

## Context help
Users, owner statements, DATEV export, audit log, bulk runs.

## Implementation plan
As in requirement 034: chapters from requirements 022–026 and the decisions above; the permission matrix table generated from `RolePermissions` into both languages by a small script and checked by a test (so it cannot drift); worked example of an owner statement with management fee; screenshot scenarios in `frontend/help-screenshots/management.spec.ts`; `HelpLinkComponent` in the listed pages; glossary terms.

## Acceptance criteria
- [x] Users, owner statements, DATEV, audit log and bulk runs are described in both languages with screenshots.
- [x] The permission table in the help matches `RolePermissions` (checked by a test).
- [x] Every special case listed above appears under "Good to know" with its source comment.
- [x] The "?" buttons of the listed pages open the matching sections.

## Implementation notes
- Chapters `users-and-roles`, `owner-statements`, `datev-export`, `audit-log` and `bulk-runs` in both languages with the reference examples of `phase-5.md` (owner statement Q1 2027, comparative rent bulk proposal).
- The permission table of "Users and roles" lists every `Permission` with the roles of `RolePermissions`; the backend test `HelpPermissionMatrixTest` reads the Markdown of both languages and fails if the table differs from the matrix.
- Permissions as implemented: owner statements are prepared with `STATEMENT_PREPARE` (incl. clerks), finalized and sent with `ACCOUNTING_APPROVE`, fees and payouts with `ACCOUNTING_WRITE`.
- "?" buttons on the users, owner statements, DATEV, audit log and bulk runs pages.
- Since GitHub Actions could not run (usage limit of the account, 2026-11-20), this item was verified locally: backend build, frontend lint, format, unit tests and build, and the affected E2E tests against a fresh demo database.

## Not included
Keycloak administration (installation topic).
