# Feature: Audit log

- **Phase:** 5 – Professional management, item 4
- **Status:** Done

## Goal
With several people working on the same data, the organization must be able to answer "who changed this, when, and what was it before?" – for a disputed rent amount, a deleted bank account or a changed IBAN. Every change of business data is recorded with old and new values; important events without a data change (exports, logins of administrators, emails sent) are recorded too. The audit fields of ADR-013 only show the last change; the audit log shows all of them (`AuditEntry` in the domain model).

## Users and roles
Only `ADMIN` reads the audit log (Q15). Nobody can change or delete entries through the application.

## Flow (main scenario)
1. "Settings → Audit log" lists entries newest first: time, user, action (created, changed, deleted, event), object (e.g. "Lease M-000003", "Contact #42"), changed fields. Filters: period, user, object type, action; search by object ID.
2. Opening an entry shows the fields with old and new value.
3. Detail pages of leases, contacts, properties, units, bills and payments get a "History" tab for `ADMIN` with the entries of the record and its child records (e.g. rent terms of a lease).

## Rules
- **What is recorded (Q15):** inserts, updates and deletes of all tenant-scoped tables, except technical tables (outbox, ShedLock, generated jOOQ metadata) and the audit log itself; events: user invited, roles changed, user deactivated (also as data change), DATEV export, owner statement finalized and sent, utility statement sent, email sent, bulk operation started and finished.
- **Values:** changed columns only, with old and new value; audit fields and `version` are left out. Sensitive values are masked (Q16): `dateOfBirth`, `placeOfBirth`, `nationality`, `idCardNumber` → "changed"; IBANs → last four characters; long texts (letter and template texts, protocol contents) → "changed" with length; file contents are never recorded (documents are separate objects).
- **Who:** the acting user (`app.user_id`, ADR-013) or "system" for jobs and migrations.
- **Retention (Q17):** entries are kept for 10 years, then deleted by a monthly job; entries of a contact that is anonymized under the deletion concept are anonymized with it (deletion concept, later).
- **Immutable:** the application role may only insert and read; `UPDATE` and `DELETE` on the table are revoked (the retention job runs as the owner role through a `SECURITY DEFINER` function).

## Data
**AuditEntry:** `tenantId`, `occurredAt`, `userId`, `action` (INSERT, UPDATE, DELETE, EVENT), `tableName` / `eventType`, `recordId`, `parentTable`, `parentId` (e.g. the lease of a rent term, for the history tab), `changes` (JSON: field → [old, new]), `transactionId`.

## Implementation plan
- **Database (ADR-017):** one generic trigger function `audit_log_row()` (`AFTER INSERT OR UPDATE OR DELETE … FOR EACH ROW`) on every audited table, writing `audit_entry` with the JSON difference of `to_jsonb(OLD)` and `to_jsonb(NEW)` minus excluded columns, masked columns from a configuration table `audit_column_rule` (table, column, rule MASK / LAST4 / LENGTH / EXCLUDE); the parent reference from a small mapping per table. A changeset adds the trigger to all existing tables in a `DO $$ FOREACH` loop like the audit field trigger; `AuditLogCoverageTest` (like `AuditFieldsCoverageTest`) fails the build for a new table without trigger unless listed as exception.
- **Partitioning:** `audit_entry` is partitioned by month (`PARTITION BY RANGE (occurred_at)`), partitions created ahead by the monthly job, so the retention job drops whole partitions.
- **Backend (`shared.audit` + module `organization` for the API):** `AuditEvents.record(type, recordRef, details)` for events; `AuditLogQuery` (paged, filters); object names resolved per table for display (lease reference, property name; contacts by number only – no names in the list, Q16).
- **API:** `/audit-log` (paged, filters), `/audit-log/{id}`, `/audit-log/records/{table}/{id}` (history with children); all `AUDIT_READ`.
- **Frontend:** audit log page with filters and detail dialog, "History" tab component reused on the detail pages; i18n en/de (field names via the existing form labels where available).
- **Tests:** trigger tests per action (insert, update with changed columns only, delete), masking rules, parent references, events, immutability (application role cannot update or delete), coverage test, retention job, performance (generating a year of charges for 500 leases stays within twice the time without the trigger), isolation, roles; Vitest; E2E: change a lease rent and see old and new value in the history tab.

## Implementation notes
- **Database** (changeset `0046`): `audit_entry` partitioned by month (`audit_entry_YYYYMM`, plus a default partition as safety net), each partition with row-level security; the trigger function `audit_log_row()` runs as owner (`SECURITY DEFINER`) and writes only changed columns without audit fields, `version` and `tenant_id`; rules in `audit_column_rule` (MASK, LAST4, LENGTH, EXCLUDE) and child-to-parent references in `audit_parent` (e.g. rent terms → lease, addresses → contact, buildings → property). The application role may insert and read only (`UPDATE`, `DELETE`, `TRUNCATE` revoked; partitions not accessible directly).
- **Not logged** (and listed in `AuditLogCoverageTest`): calculation results that are rewritten on every calculation (`owner_statement_line`, `owner_statement_item`, `utility_statement_line`) — their inputs are logged; technical tables without tenant.
- **Events:** every event of the list (invitations, role changes, deactivation, DATEV exports, statements finalized and sent, emails sent) changes a table and is therefore logged by the trigger; no separate event API was needed (deviation from the plan, same result).
- **Partitions and retention:** `audit_maintain()` creates the partitions of the next three months and drops partitions older than ten years; called at start and every night (`AuditJob`, ShedLock).
- **Display:** objects are named by their short name where one exists (lease reference, property, unit, building, cost type, bank account, invoice number, user); contacts by number. Field names are the column names in words.
- **Permission** `AUDIT_READ` (ADMIN). The audit log page is under Settings; lease, contact and property pages have a "History" panel, loaded when opened.

## Acceptance criteria
- [x] Every change of business data appears with user, time, old and new value; unchanged updates (only `version`) create no entry.
- [x] Sensitive values are masked as defined; no file contents or long texts are copied into the log.
- [x] The application cannot change or delete entries; the retention job removes entries older than 10 years.
- [x] A new table without the audit trigger fails the build.
- [x] Only administrators see the audit log and the history tabs.

## Not included
Read access logging (who viewed which record), restoring old values with one click, export of the audit log, alerts on suspicious activity, login history (kept by Keycloak).

## Open questions
Q15–Q17 – see `phase-5.md`.
