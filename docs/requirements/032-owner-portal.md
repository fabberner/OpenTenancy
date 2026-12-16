# Feature: Owner portal

- **Phase:** 6 – Portals and extensions, item 6
- **Status:** Done

## Goal
Owners – those who let their property or units through the management, and members of an owners' association (WEG) – find their statements, reports, documents and the community's resolutions themselves at any time, instead of asking the management for copies. The management sends less paper and answers fewer questions.

## Users and roles
- **Owners** (contacts with an `Ownership`) with a portal account (access as in requirement 027: invitation by email or access code); one login can be tenant and owner.
- **Advisory board members** of a community additionally see the community's bills and bank statements (Q26).
- **Staff:** as in requirement 027 (`PORTAL_INVITE`, `PORTAL_ADMIN`).

## Flow (main scenario)
1. The owner is invited (contact page, ownership list or community owner list) and registers as in requirement 027.
2. **Home:** the owner's properties and units (current ownerships), the latest documents, and per WEG unit the balance of the unit account and the next meeting.
3. **Rental (owner statements):** final owner statements with owner report as PDF (requirement 023), documents of the property shared with owners, open tickets of the property with status (no internal details), current vacancy and arrears summary of the report period.
4. **WEG:** per community the unit account (house money, levies, settlements, payments, balance), the active budget with the unit's amounts, individual statements and asset reports of finalized annual statements, meeting invitations with attachments, minutes, the resolution register, community documents shared with owners, the advisory board.
5. **Advisory board:** additionally the community's bills (with documents) and the transactions of the community bank accounts of the selected year (§ 29 (2) WEG audit).
6. **Profile and notifications:** as in requirement 027 (emails on new documents, invitations and statements).

## Rules
- Visibility follows the ownerships: current owners see everything of their property or unit and community; former owners see the documents of their ownership period until the account is deactivated (6 months after the end, Q1). A unit owner in a WEG does not see the other units' accounts or individual statements; the total statement, asset report, minutes and register are community documents and visible to all owners of the community.
- Owner statements and reports are shared automatically when sent (requirement 023); WEG documents (invitations, minutes, statements, register exports) when sent; other documents by the "visible in portal" flag with audience (tenants of the lease, owners of the property/community) set per document.
- **Rental owners in a WEG (Q27):** if a unit is let by the management and belongs to a community managed by the same organization, the house money of the unit is paid from the collected rents: it is an expense of the owner statement (requirement 023 extended), and the owner sees both the owner statement and the unit account.
- Tickets of the property are shown with title, status and dates only; the owner cannot comment (they contact the management).

## Edge cases and error cases
- An owner with shares in a whole property and units of a WEG → both areas are shown.
- Ownership ended during a statement period → the owner statement of that period is still visible (it names them).
- Community managed by another organization → nothing of the WEG is shown (only what this organization manages).
- Joint owners of a unit → each can have their own portal account and sees the same unit.

## Data
- **Document:** `portalAudience` (NONE, TENANTS, OWNERS, BOTH) replaces the boolean of requirement 027 (migration: `portalVisible` → TENANTS).
- **OwnerStatement:** house money of let WEG units as expense lines (kind HOUSE_MONEY).
- No new account tables: portal accounts from requirement 027.

## Implementation plan
- **Backend (`portal` + query interfaces in `accounting`, `condominium`, `property`, `tickets`, `documents`):** `PortalScope` extended by ownerships and communities (and advisory board membership); endpoints `/portal/properties`, `/portal/owner-statements` (+ PDF), `/portal/communities`, `/portal/communities/{id}/unit-accounts/{unitAccountId}`, `/portal/communities/{id}/budget`, `/portal/communities/{id}/statements` (own individual statements, total statement, asset report), `/portal/communities/{id}/meetings`, `/portal/communities/{id}/resolutions`, `/portal/communities/{id}/bills` (advisory board only); owner statement calculation with house money of let WEG units; document audience.
- **Frontend:** portal area extended: owner home, rental section, WEG section per community (account, budget, statements, meetings, register, documents), advisory board section; staff: audience selector on documents, invite buttons on ownership and community owner lists; i18n en/de.
- **Tests:** isolation per owner, unit and community (incl. `PortalScopeCoverageTest` for the new endpoints), former owner visibility, advisory board access, owner statement with house money (hand-calculated example extending the Phase 5 reference, assuming Lindenhof were a WEG and WE 03 owed 205.00 house money per month: owner C's quarter result 2,253.25 − 3 × 205.00 = 1,638.25), document audience migration; Vitest; E2E: `owner.a` sees the owner statement of Lindenhof and the unit account, budget, minutes and register of "Ahornweg 5".

## Acceptance criteria
- [x] An owner sees only their properties, units and communities; never other units' accounts or individual statements.
- [x] Owner statements, WEG statements, invitations and minutes are visible as soon as they are sent.
- [x] Advisory board members see the community's bills; other owners do not.
- [x] House money of let WEG units appears as an expense in the owner statement.

## Implementation notes
- **Database** (changeset `0059`): `document.portal_audience` (NONE, TENANTS, OWNERS, BOTH) replaces `portal_visible` (migrated to TENANTS); owner statement lines of kind HOUSE_MONEY. Demo data `0060`: the portal login `owner.a` (Keycloak dev realm) is Olivia Ahorn, owner of W1 of "WEG Ahornweg 5" and chair of its advisory board.
- **Scope:** `PortalScope` adds the contact's ownerships (current and former) and the WEG communities on their properties; `PortalDocumentScope` has a tenant part (TENANTS/BOTH), the personal part (own contact and tickets), an owner part (OWNERS/BOTH of owned properties or units with the common documents; for ended ownerships only documents shared until the end) and, for advisory board members, the bills of the community's property. All new endpoints are listed in `PortalIsolationIntegrationTest.COVERED` and tested by `OwnerPortalIntegrationTest`.
- **Endpoints:** `/portal/properties`, `/portal/owner-statements` (+ `/{shareId}/letter`), `/portal/communities` (+ `/{id}`, `/{id}/resolutions`, `/{id}/audit` for the advisory board), `/portal/unit-accounts/{id}`; query facades `property.PortalOwnershipQuery.ownerships`, `accounting.PortalOwnerStatements`, `condominium.PortalCommunityQuery`.
- **Automatic sharing with owners:** individual and total annual statements on finalizing, meeting invitations (with the attached annual statement), minutes and signed minutes; staff share other property or unit documents with owners by a second switch next to the tenant switch.
- **Owner statements (decision 115):** house money of the property's WEG units that are let (an activated lease in the month charged) and due in the period is an expense of the unit's owners (line kind HOUSE_MONEY, part of the expenses); for a WEG property only unit bills remain owner expenses, the community's bills reach the owners through house money and the annual statement. House money creates no correction items.
- **Deviations from the plan:** owner statements are listed when final (not only after sending); owners are invited from the contact page (no extra invite buttons on the ownership and community owner lists); the demo owner `owner.a` is only a WEG owner – the rental owner part is covered by the integration test, because the Lindenhof owners are used by other demos and tests; the advisory board audit shows bills and transactions of a selectable year in the community page instead of a separate section.

## Not included
Online voting, owner-to-owner messaging, payouts or SEPA from the portal, uploading documents by owners, owner self-registration without invitation or code, portals for communities managed by other companies.

## Open questions
Q26–Q28 – see `phase-6.md`.
