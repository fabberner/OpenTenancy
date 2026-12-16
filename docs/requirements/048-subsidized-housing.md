# Feature: Subsidized housing – WBS check and end of the binding

- **Phase:** 8 – Usability and quality, item 7
- **Status:** Approved; done

## Goal
Apartments can be marked as subsidized with the end of the binding, and a task reminds six months before the end (requirement 002, 017). Two things are missing: (1) a subsidized apartment may only be let to a tenant with a valid housing entitlement certificate (WBS) – nobody checks this today; (2) after the binding ends the apartment stays "subsidized" forever. Afterwards leases of subsidized apartments are checked against the WBS (warning only), and the end of the binding is confirmed by the management or an owner, after which the apartment loses the status.

## Users and roles
- WBS warnings: all staff users see them; details of the WBS only with `PERSONAL_DATA_READ`.
- Exemption: `MASTER_DATA_WRITE`.
- Confirming the end of the binding (Q14): staff with `SUBSIDY_CONFIRM` (ADMIN, MANAGER) or a current owner of the unit in the owner portal; one confirmation is enough.

## Flow (main scenario)
**WBS check (Q11, Q12)**
1. A lease of a subsidized apartment is created or changed (parties, persons, start, contract date).
2. The lease page shows warnings above the tabs when the check fails: "No WBS of a lease party", "WBS not valid on the contract date", "Household of the WBS (1) smaller than the persons of the lease (2)", "Unit (2.5 rooms, 58.25 m²) larger than the WBS allows (2 rooms, 50 m²)".
3. A task "Check WBS – Lindenhof WE 02" is created for the responsible user and done automatically when the warnings are gone.
4. The lease list marks such leases with a warning icon.
5. **Exemption (Q13):** "Record exemption" on the lease: date, reason (e.g. "Freistellung nach § 7 WoBindG, Bescheid vom …"), optional document → the warnings disappear and the exemption is shown.

**End of the binding (Q14, Q15)**
6. From the day after "binding until" the unit shows "Binding ended – confirmation pending"; the existing reminder task is replaced by "Confirm end of the subsidy binding".
7. A manager opens the unit and chooses **Confirm end** → "Binding ended" or "Binding extended until …", optional note.
   - Ended: the unit is no longer subsidized; "Binding ended on 31/10/2026, confirmed by … on 05/11/2026" stays visible on the unit; no WBS checks for new leases.
   - Extended: new date, unit stays subsidized, reminder six months before the new date.
8. Alternatively an owner sees in the owner portal on their unit "The subsidy binding ended on 31/10/2026 – please confirm" with the same two choices; the management gets a task "Subsidy binding confirmed by owner – please check" (Q15). When staff confirms, owners with portal access get an email notification (link only).

## Edge cases and error cases
- Lease started before the unit became subsidized, or while it was not subsidized: not checked.
- Several parties: one valid WBS of any party is enough; household size counts against the persons of the lease.
- WBS states neither rooms nor m²: the size check is skipped.
- Both sides confirm at almost the same time: the first wins; the second sees "already confirmed by … on …" (optimistic locking on the unit).
- Confirming before the binding date: not possible (button hidden, API 409).
- Unit types other than apartment: no subsidy (as today).

## Data
**Unit:** `subsidyEndedOn` (date), `subsidyEndConfirmedAt`, `subsidyEndConfirmedBy` (user) or `subsidyEndConfirmedByPortalAccount`, `subsidyEndNote` (500).
**LeaseSubsidyExemption:** `leaseId`, `grantedOn`, `reason` (1000), `documentId` (optional).

## Implementation plan
- **Database:** changeset adding the unit columns (check: confirmed by user xor portal account); table `lease_subsidy_exemption` (RLS, audit fields and trigger).
- **Backend:**
  - `tenancy`: `SubsidyCheck` (pure function: unit facts, lease facts, WBS facts → list of `LeaseWarning`), used by the lease detail and list responses (warnings `WBS_MISSING`, `WBS_NOT_VALID`, `WBS_HOUSEHOLD_TOO_SMALL`, `WBS_UNIT_TOO_LARGE`); exemption endpoints.
  - `property`: `POST /units/{id}/subsidy-end` (`SUBSIDY_CONFIRM`) with `{ outcome: ENDED|EXTENDED, extendedUntil, note, version }`; status `BINDING_END_PENDING` computed in unit responses.
  - `portal`: owner endpoint `POST /portal/units/{id}/subsidy-end` checked by `PortalScope` (current owner of the unit), audit actor = portal account.
  - `tickets`: task generator kinds `WBS_CHECK`, `SUBSIDY_END_CONFIRM`, `SUBSIDY_END_CONFIRMED_BY_OWNER`; existing `SUBSIDY_BINDING` unchanged until the date.
  - Notification email to owners via the existing portal notification (decision 95).
- **Frontend:** lease warnings and exemption dialog; unit status chip and confirmation dialog; owner portal card on the unit; i18n.
- **Tests:** `SubsidyCheckTest` with the reference cases A–E of `phase-8.md` and the edge cases; integration tests for confirmation by staff and by owner (permission, scope: other owner's unit 404, before date 409, double confirmation 409), tasks created and closed, exemption removes warnings, portal email; Vitest; E2E: lease of the demo subsidized apartment without WBS shows the warning, exemption removes it; owner confirms the pending end in the portal.

## Implementation notes
- Changeset `0065`: unit columns for the confirmed end (`subsidy_ended_on`, confirmed at/by user or portal account, note), table `lease_subsidy_exemption` (RLS, audit, parent lease), task kinds `WBS_CHECK`, `SUBSIDY_END_CONFIRM`, `SUBSIDY_END_CONFIRMED_BY_OWNER`; dev seed `0066` lets the binding of W1 in "Ahornweg 5" (owner.a) end last month.
- `SubsidyCheck` (pure rules, reference cases A–E as unit tests) and `SubsidyChecks` (facts: subsidized units of the lease, contract date or start, persons on that day, WBS of the tenants via `DocumentValidity`, exemption). Leases starting after the binding are not checked.
- Endpoints: `GET /leases/{id}/subsidy-check`, `GET /leases/subsidy-warnings` (IDs for the list icon), `PUT/DELETE /leases/{id}/subsidy-exemption` (`MASTER_DATA_WRITE`); `POST /properties/{p}/units/{u}/subsidy-end` (`SUBSIDY_CONFIRM`: ADMIN, MANAGER); portal `GET /portal/subsidy-ends`, `POST /portal/units/{u}/subsidy-end` (current owners of the unit or the whole property, otherwise 404).
- Unit responses carry `subsidyEndPending` (subsidized and binding before today) instead of a stored status.
- Tasks: `SUBSIDY_END_CONFIRM` from the day after the binding until confirmed; `WBS_CHECK` due on the check date until the warnings are gone; an owner's confirmation creates a task for the responsible user, a staff confirmation emails the owners with portal access.

## Acceptance criteria
- [x] Leases of subsidized apartments show warnings and a task when no valid WBS fits (missing, expired at the contract date, household too small, unit too large) – reference cases A–E.
- [x] An exemption with reason removes the warnings.
- [x] After the binding date the unit shows "confirmation pending"; one confirmation by a manager or an owner ends or extends the binding; the ended binding stays visible with who and when.
- [x] Owners can confirm only for their own units; the other side is informed.

## User documentation
Units chapter "Subsidized housing" `{#subsidized}` extended (end of binding, confirmation); leases chapter "WBS check" `{#wbs-check}`, "Exemption" `{#exemption}`; owner portal chapter "Confirming the end of a subsidy binding" `{#subsidy-end}` (with mobile screenshot); tasks table; legal background (WoBindG, WoFG and state laws; binding after early repayment; "not legal advice"); "What's new" entry.

## Not included
Maximum rent during the binding (cost rent) and the cost rent calculator ("Later" in the roadmap); reports to the housing office; occupancy rights (Belegungsrechte) of the municipality.

## Open questions
Q11–Q15 – see `phase-8.md`.
