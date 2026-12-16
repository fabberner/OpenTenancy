# Feature: Manage contacts

- **Phase:** 1 – Master data, step 4
- **Status:** Done

## Goal
A user can record persons and companies once (ADR-008) and use them later as tenants, owners, guarantors and service providers. Contacts contain personal data and are handled according to GDPR.

## Users and roles
`ADMIN` and `MANAGER` may create, change and delete (decision 16). `ACCOUNTANT` and `READONLY` have read access, but do **not** see the sensitive fields (decision 10).

## Flow (main scenario)
1. The user opens "Contacts" and sees a paginated list: name, kind, email, phone, city of the current address. The list is searchable (name, company, email, city) and sortable by name.
2. The user creates a person or a company with name and contact details.
3. On the detail page the user adds addresses (current, previous, forwarding) and bank accounts.
4. The user edits or deletes the contact.

## Fields
**Contact:** `kind` (PERSON or COMPANY, required).
- Person: `salutation` (MR, MS, NONE), `academicTitle` (max 50), `firstName` (max 100), `lastName` (required, max 100).
- Company: `companyName` (required, max 200).
- Both: `email` (valid address, max 200), `phoneLandline`, `phoneMobile` (max 30, free text), `description` (max 2000).
- Sensitive (persons only, all optional): `dateOfBirth` (in the past), `placeOfBirth` (max 100), `nationality` (ISO 3166-1 alpha-2), `idCardNumber` (max 30).

**ContactAddress:** `type` (CURRENT, PREVIOUS, FORWARDING), address (as for properties, decision 14), `validFrom`, `validTo` (optional dates).

**BankAccount:** `iban` (required, format and checksum checked, stored without spaces, shown in groups of four), `bic` (optional, 8 or 11 characters), `accountHolder` (optional, max 200; empty means the contact's name).

## Rules
- A contact has at most one CURRENT address. Setting a new current address does not change the old one automatically; the user changes its type to PREVIOUS.
- `validFrom` is not after `validTo`.
- The same IBAN cannot be stored twice for one contact.
- Deleting a contact is possible as long as it is not referenced (decision 11). In this step nothing references contacts yet; the check is added with owners (step 5) and leases (Phase 2).

## GDPR
- Sensitive fields are not returned by the API to `ACCOUNTANT` and `READONLY` and are not shown in lists.
- No personal data in logs: the backend does not log request bodies; the nginx access log of the frontend container logs paths without query strings, because search terms can contain names.
- The purpose of the sensitive fields and the retention period after a lease ends are still open (domain model, question 4) and are handled with the deletion concept.

## Acceptance criteria
- [x] Contacts of another organization return 404.
- [x] Kind-dependent required fields, email, IBAN (checksum) and BIC are validated in the UI and in the API.
- [x] The list is paginated, searchable and sortable by name.
- [x] `ACCOUNTANT` and `READONLY` get no sensitive fields from the API (test) and see no edit actions.
- [x] A second CURRENT address is rejected with a clear message.
- [x] Audit fields record who created and changed a contact.
- [x] Demo data: persons and companies for organization A, one contact for organization B.

## Not included
Roles of a contact (tenant, owner, ...; follow from later relations), contact persons of companies, duplicate detection, import, letters and mailings, anonymization after the retention period.
