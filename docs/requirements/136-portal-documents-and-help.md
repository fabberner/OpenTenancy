# Feature: Portal documents and the statement explained

- **Phase:** 22 – One interface and global search, item 6
- **Status:** Approved (2026-12-02, phase 22); done

## Goal
Tenants and owners find their documents in one place – contract, statements, letters, house rules – and understand their utility statement without calling the management.

## Users and roles
Tenants and owners with a portal account. Administrators switch the automatic letters on or off for the organization.

## Flow (main scenario)
1. **Documents in categories:** the portal page "Documents" groups by Contract, Statements, Letters, House rules, Other, each newest first, with search (requirement 141).
2. **Letters automatically (decision 374):** every letter to a contact with a portal account appears in their portal when it is sent (post or email) – not only when shared explicitly. Organization setting "Show letters in the portal" (default on). Serial letters too. The portal email "new document" (decision 95) is sent for them.
3. **House rules always:** the current house rules of the property (requirement on house rules PDF) are shown to tenants of that property and to owners, without sharing them.
4. **Help "Understanding your utility statement" (portal help):** what the statement is, the period, how each cost is split (keys explained with an example), prepayments and the result, heating costs, deadlines and the right to inspect the receipts, what to do if something looks wrong (a request); with an annotated example statement (screenshot from the demo data). Linked from every statement in the portal documents.

## Edge cases and error cases
- **Letter to a former tenant:** shown while the portal account exists.
- **Setting switched off later:** letters already shown stay; new ones are not added.
- **No house rules:** the category is left out.

## Data
- `document.portal_category` is derived from the document kind (no new column if the kind suffices; otherwise a column, changeset).
- Organization setting `show_letters_in_portal` (boolean, default true; changeset).
- Letters are linked to the portal like shared documents (existing share table) when sent.

## Acceptance criteria
- [ ] A letter sent by post to Jonas Schulz appears in his portal under "Letters" (E2E); with the setting off it does not.
- [ ] Tenants and owners see the house rules of their property; others do not (integration test on access).
- [ ] The help chapter exists in both languages with an annotated screenshot; statements in the portal link to it.

## User documentation
- **Help (portal):** new chapter "Understanding your utility statement"; "Tenant portal › Documents" and "Owner portal › Documents" updated.
- **Help (staff):** "Letters" (letters appear in the portal), "Organization settings" (the switch).
- **What's new:** "Letters and house rules in the portal; the statement explained".

## Not included
- A guided explanation inside the statement PDF; requirement 148 adds a sentence with the link to the letter.

## Open questions
None.

## Implementation plan
- `LetterService` / `StatementSendingService`: share the generated letter PDF with portal accounts of the recipients when sent (if the setting is on).
- Portal documents endpoint: category; house rules of the leases'/units' properties added.
- Help chapter `portal-utility-statement.md` (de/en), listed with `area: 'portal'`; screenshot test.

## Implementation notes (2026-12-03)
- **Letters:** they were already shared with the portal when written (decision 92); new is the organization setting `show_letters_in_portal` (changeset `0116-letters-in-portal`, default on), honoured by `LetterService` for letters to leases and contacts – serial letters included.
- **House rules:** the current version is shared with tenants and owners (`PortalAudience.BOTH`); the changeset moves existing ones.
- **Categories:** the portal documents page groups the loaded documents into Contract, Statements, Letters (letters and confirmations), House rules and Other; statements link to the new chapter.
- **Help:** `portal-utility-statement.md` (de/en, portal area, tenants) with a worked example (three cost types, prepayments, additional payment). Deviation: a table with the example instead of an annotated screenshot – a statement PDF at screenshot size is not legible.
