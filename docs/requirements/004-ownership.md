# Feature: Assign owners to properties and units

- **Phase:** 1 – Master data, step 5
- **Status:** Done

## Goal
A user records who owns a property or a single unit, with share and period. Property managers need this to manage on behalf of several owners (owner statements, letters later); private landlords record themselves or their co-owners.

## Users and roles
`ADMIN` and `MANAGER` may create, change and delete (decision 16); `ACCOUNTANT` and `READONLY` read. Ownerships of archived properties are read-only.

## Flow (main scenario)
1. On the property detail page the user sees an "Owners" section: owner, scope (whole property or unit), share, period. Former ownerships are shown greyed out after the current ones.
2. The user adds an ownership: selects an existing contact (search by name), the scope (whole property or one of its units), the share as a fraction (e.g. 1/2) and the period.
3. If the current shares of a scope do not add up to 1/1, the section shows a warning, e.g. "Shares of the whole property add up to 1/2" (decision 13).
4. On the contact detail page a section "Ownership" lists the properties and units the contact owns, with links.

## Fields
**Ownership:** `ownerContactId` (required), scope: `propertyId` (always) and optional `unitId` (a unit of this property; empty = whole property), `shareNumerator` and `shareDenominator` (integers 1 to 10,000, numerator ≤ denominator; stored as fraction, never as decimal), `validFrom`, `validTo` (optional dates, from ≤ to).

## Rules
- The same contact cannot own the same scope twice in overlapping periods.
- The share check considers the ownerships valid today, separately for the whole property and for each unit with own ownerships. It is a warning only.
- Deleting a contact that owns something is rejected with a clear message (decision 11, 409).
- A unit with ownerships cannot be deleted (409); the ownerships must be ended or deleted first.
- Deleting a property (only possible without units) also deletes its property-level ownerships.
- Owners of the whole property and of single units may be mixed in one property (decision 17).

## Implementation notes
- The overlap check runs in the service while the property row is locked (`SELECT … FOR NO KEY UPDATE`), so concurrent changes cannot both pass it. A database exclusion constraint would need the `btree_gist` extension, which managed PostgreSQL offerings do not always allow.
- The contacts module does not know who references contacts: owners (and later leases) reference them with `ON DELETE RESTRICT`, and the contact service turns the violation into `409 CONTACT_IN_USE`.
- "Today" for the status (current, future, former) and the share totals is the date in Europe/Berlin.

## Acceptance criteria
- [x] Ownerships of another organization return 404; owners can only be contacts of the own organization.
- [x] Fractions, period and overlap are validated in the UI and in the API.
- [x] The warning appears for shares that do not add up to 1/1 and disappears when they do.
- [x] The contact detail page lists the contact's ownerships.
- [x] Deleting a contact with ownerships and a unit with ownerships is rejected with a clear message.
- [x] Read-only roles and archived properties show no edit actions.
- [x] Demo data: a property owned by two persons (1/2 each), a commercial building owned by a company, units with different owners.

## Not included
Creating a new contact from the ownership dialog (create it under "Contacts" first), owner statements and owner letters, WEG management (owners' association, co-ownership shares for allocation), ownership history reports.
