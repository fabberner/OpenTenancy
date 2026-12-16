# Phase 5 – Professional management (phase run)

- **Status:** Done (2026-11-19)
- **Procedure:** phase run, see `docs/roadmap.md` ("Procedure per phase")

## Items and order
| # | Requirement | Depends on | New ADRs |
|---|---|---|---|
| 1 | `022-roles-and-permissions.md` – roles ADMIN, MANAGER, CLERK (new), ACCOUNTANT, READONLY with a permission matrix (prepare vs. approve), user administration with invitations, deactivation, responsible user per property | organization, email (019) | ADR-016 |
| 2 | `023-owner-statements.md` – owner statements on cash basis with owner shares, management fee, payouts and carried-forward balance; owner report (rent roll, vacancy, arrears, tickets) as PDF | 1, payments, bills, ownership | – |
| 3 | `024-datev-export.md` – DATEV posting batch and debtor/creditor master data per DATEV client, account mapping, repeat-export warnings | 1, 2 (payouts) | – |
| 4 | `025-audit-log.md` – change history of all business tables with old and new values (database trigger), events, masking, retention, history tabs | 1 | ADR-017 |
| 5 | `026-bulk-functions.md` – index and comparative rent increases, utility statements and prepayment acceptance for many leases/properties, with preview and background execution | 1, rent increases (010), statements (015, 016), letters (019) | ADR-018 |

Each item is one branch and one pull request, merged when CI is green.

## Result
Plan #42; items: 1 roles and permissions #43, 2 owner statements #44, 3 DATEV export #45, 4 audit log #46, 5 bulk functions #47. Deviations are listed in the implementation notes of each requirement; demo data has no final owner statement and no seeded finished bulk run (the E2E tests produce both).

## Cross-cutting design
- **Modules:** users, invitations and permissions in `organization`; owner statements and DATEV (sub-package `datev`) in `accounting`; the audit log in a new module `audit` (trigger and events; reads only its own table); bulk runs as infrastructure in `shared.bulk`, with one action per kind in the module that owns the service (`tenancy`, `accounting`).
- **Permissions** (ADR-016): code checks permissions, not roles; one mapping role → permissions; `/me` returns the permissions to the frontend. Every new endpoint of items 2–5 gets its permission from the matrix in requirement 022.
- **Approvals:** actions with legal or financial effect (declare a rent increase, approve dunning, finalize and send statements, DATEV export, bulk runs) are separate permissions, so a clerk prepares and a manager or accountant approves.
- **Personal data:** the DATEV master data file contains names and addresses of tenants and vendors for the tax advisor (covered by the data processing agreement with the tax advisor); posting texts carry references only. The audit log masks sensitive fields and long texts. Owner reports name tenants (the owner is the landlord).
- **Demo data:** per item, so that organization A shows users of all roles, a final owner statement, a DATEV client, history entries and a finished bulk run.

## Reference examples (used across the requirements)

### Owner statement, first quarter 2027 ("Wohnanlage Lindenhof")
Owners: A and B own the whole property, 1/2 each; C owns unit WE 03 alone. Management fee 25.00 € net per apartment and month, VAT 19 %.

| | Whole property (A, B) | WE 03 (C) |
|---|--:|--:|
| Income: WE 01 base rent 3 × 800.00 + prepayments 3 × 200.00 | 3,000.00 | |
| Income: WE 02 base rent 3 × 650.00 + prepayments 3 × 150.00 | 2,400.00 | |
| Income: WE 03 base rent 3 × 700.00 + prepayments 3 × 180.00 | | 2,640.00 |
| Deposit WE 02 received 1,950.00 (trust money, not income) | – | |
| Expenses: building insurance 1,190.00 + caretaker 3 × 238.00 | −1,904.00 | |
| Expenses: repair in WE 03 (unit-scoped bill) | | −297.50 |
| Management fee: 2 × 3 × 25.00 = 150.00 + VAT 28.50 / 3 × 25.00 = 75.00 + VAT 14.25 | −178.50 | −89.25 |
| **Result** | **3,317.50** | **2,253.25** |

| Owner | Opening balance | Share of result | Payouts | Closing balance |
|---|--:|--:|--:|--:|
| A (1/2) | 120.00 | 1,658.75 | −1,500.00 | **278.75** (owed to A) |
| B (1/2) | 0.00 | 1,658.75 | −1,700.00 | **−41.25** (owed by B) |
| C (unit) | 0.00 | 2,253.25 | −2,200.00 | **53.25** (owed to C) |

Rounding: with shares 1/3 and 2/3 the result 3,317.50 splits into 1,105.83 (1,105.833…) and 2,211.67 (2,211.666…); with three shares of 1/3 a result of 100.00 splits into 33.34, 33.33 and 33.33 (the remainder 0.01 goes to the first of the largest shares).

### Comparative rent proposal (bulk run, effective 1 June 2027)
| Lease | Area | Current base rent | Rent 3 years before | Capping limit | Target | Proposal |
|---|--:|--:|--:|--:|--:|--:|
| 1 | 62.50 m² | 700.00 | 650.00 | 20 % → 780.00 | 12.00 €/m² → 750.00 | **750.00** |
| 2 | 80.00 m² | 760.00 | 700.00 | 20 % → 840.00 | 12.00 €/m² → 960.00 | **840.00** (capped) |
| 3 | 62.50 m² | 700.00 | 650.00 | 15 % → 747.50 | 12.00 €/m² → 750.00 | **747.50** (capped) |
| 4 | 70.00 m² | 700.00 | 700.00 | 20 % → 840.00 | + 5 % → 735.00 | **735.00** |

A lease whose last increase took effect less than 15 months before the effective date, or with a pending increase, is skipped with its reason.

### DATEV postings, March 2027 (lease M-000003, debtor 10003)
| Event | Amount | Debit | Credit | Date |
|---|--:|---|---|---|
| Base rent March | 800.00 | 10003 | revenue account "base rent" | 03.03.2027 (due date) |
| Utility prepayment March | 200.00 | 10003 | revenue account "utility prepayments" | 03.03.2027 |
| Payment received 1,000.00, allocated | 1,000.00 | financial account of the bank | 10003 | 04.03.2027 (booking date) |
| Caretaker bill R-2027-031 of vendor 70012 | 238.00 | expense account "caretaker" | 70012 | 31.03.2027 (invoice date) |

## Domain questions
**Answered on 2026-11-19: all recommendations taken** (recorded as decisions 70–88 in `domain-model.md`).

### Roles and users
- **Q1 – Roles:** five roles: ADMIN, MANAGER (property manager), CLERK (new: prepares, does not approve), ACCOUNTANT, READONLY; a user can have several roles.
  *Recommendation: as proposed.*
- **Q2 – Permission matrix:** as in requirement 022. Approvals (declare rent increases and record consent, approve dunning, finalize and send utility and owner statements, DATEV export, bulk runs) only for ADMIN and MANAGER, in accounting matters also ACCOUNTANT. Change to decision 10: CLERK may see sensitive contact fields as well (clerks work with tenants' data).
  *Recommendation: as proposed.*
- **Q3 – Joining an organization:** the administrator invites by email; the link is valid 7 days; the colleague registers in Keycloak (self-registration with email verification enabled) or logs in, and accepts. A registered login without invitation sees "no organization" as today. Alternative: the backend creates the users in Keycloak through its admin API (needs a service account with user management rights for the realm).
  *Recommendation: invitation link with self-registration* – no Keycloak admin credentials in the application.
- **Q4 – Leaving:** users are deactivated, never deleted (names stay in histories); deactivation takes effect within one minute; the last administrator cannot be removed.
  *Recommendation: as proposed.*
- **Q5 – Property assignment:** each property can have a responsible user, used for the filter "my properties" and as assignee of the property's generated tasks. Access is **not** restricted by property (every user of the organization sees all properties); a restriction would touch every query and is deferred until a customer needs it.
  *Recommendation: as proposed.*

### Owner statements
- **Q6 – Basis and period:** cash basis (money received and paid in the period, like the owner's tax return); period month, quarter or year, chosen per statement; once finalized, later bookings of the period appear in the next statement as corrections.
  *Recommendation: as proposed.*
- **Q7 – Owners of units and of the whole property:** income and unit-scoped bills of units with own owners go to those owners; common costs (property and building bills) go to the whole-property owners only; shares on the booking date of each item. A unit owner within someone else's property is legally a condominium (WEG): their share of common costs comes with the WEG management (Phase 6). Alternative: split common costs by area among all units now.
  *Recommendation: as proposed.*
- **Q8 – Payouts:** outgoing bank payments are linked to an owner and property by hand (with a suggestion when the counterparty IBAN is a bank account of an owner); no SEPA transfer files.
  *Recommendation: as proposed.*
- **Q9 – Management fee:** net monthly fee per unit type and property (vacant units count), 19 % VAT on top, deducted in the statement; special fees (e.g. for supervising a renovation) are recorded as bills with the management company as vendor. Private landlords leave the fee empty.
  *Recommendation: as proposed.*
- **Q10 – Owner report:** appendix of the statement PDF: rent roll (unit, tenants, area, current rent components, received in the period, open), vacancy with lost base rent, arrears, open tickets, lease ends in the next six months. Sent with the statement by post or email.
  *Recommendation: as proposed.*

### DATEV
- **Q11 – DATEV clients:** by default one client for the whole organization (private landlord); a management company creates one client per owner (or owner group) with its properties, because each owner is a client of their tax advisor. Please ask your tax advisor for a test import of a generated file before the item counts as done in practice – we can check the format, not DATEV itself.
  *Recommendation: as proposed.*
- **Q12 – VAT on commercial leases:** decision 20 planned VAT "before the DATEV export". It touches rent components, charges, utility statements of opted leases and bills (net and input VAT) and would double this phase. Proposal: export without tax keys now; commercial leases with VAT option stay unsupported and are listed as a warning; VAT becomes its own item after Phase 5.
  *Recommendation: postpone VAT as proposed* (decision 20 is changed accordingly).
- **Q13 – Posting method:** accrual basis with personal accounts (a debtor per lease, a creditor per vendor), so DATEV shows open items per tenant; no shipped default accounts – the account mapping is entered together with the tax advisor (wrong defaults would be worse than none). Alternative: cash basis (payments only), simpler but without open items in DATEV.
  *Recommendation: accrual with personal accounts.*
- **Q14 – Repeat exports:** a period can be exported again from the current data; the application warns and lists postings added after the previous export; locking is done by the tax advisor in DATEV.
  *Recommendation: as proposed.*

### Audit log
- **Q15 – Scope and access:** all changes of business tables plus events (users and roles, exports, statements finalized and sent, emails sent, bulk runs); only ADMIN reads it, also as "History" tab on detail pages.
  *Recommendation: as proposed.*
- **Q16 – Masking:** sensitive contact fields only as "changed", IBANs with the last four characters, long texts with their length; the list shows contacts by number, not by name.
  *Recommendation: as proposed.*
- **Q17 – Retention:** 10 years (the longest retention period for accounting records, § 147 AO), then deleted automatically; entries about a contact are anonymized together with the contact once the deletion concept exists. Alternative: 10 years for accounting tables, 3 years for everything else.
  *Recommendation: 10 years for all* – simpler, and the log itself is only visible to administrators.

### Bulk functions
- **Q18 – Execution:** every bulk run starts with a preview; it then runs in the background item by item (own transaction per item), can be stopped, failed items can be retried; the user gets a task when it is done. At most 1,000 items per run.
  *Recommendation: as proposed* (ADR-018).
- **Q19 – Scope:** index rent increases (create, letters, receipt), comparative rent increases per property (target €/m² or percentage, capped; consent stays per lease), utility statements (create and calculate, finalize, letters, sending) and acceptance of proposed prepayments. Not included: changing prepayments by percentage outside statements, modernization increases, bulk master data changes.
  *Recommendation: as proposed.*
