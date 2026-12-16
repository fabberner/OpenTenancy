# Feature: Purchase and sale (change of owner) as a process

- **Phase:** 10 – Portal self-service and processes, item 6
- **Status:** Done

## Goal
When a unit, a co-owner's share or a whole property is sold, the management has to:
- change the ownerships at the right date;
- inform the tenants about their new landlord;
- pass on the deposits;
- settle the owner statement and, for WEG units, the house money;
- give the buyer access and documents.

Today the ownerships have to be ended and created by hand, and nothing reminds of the rest. A wizard records the sale and changes the ownerships in one step. The process "Change of owner" leads through the remaining steps with deadlines.

## Users and roles
- **ADMIN and MANAGER** record sales (`MASTER_DATA_WRITE` and `PROCESS_RUN`). The other process steps follow requirement 062.
- **Owners:** the buyer gets portal access by invitation, as every owner does (requirement 032). The seller keeps access to the data up to the transfer until the account is deactivated automatically.

## Flow (main scenario)
1. On the property page (tab "Owners"), the ownership section, or the unit page, the user clicks "Record sale".
2. **Wizard, step 1 – what is sold:**
   - one or more units of the property, a share of the whole property, or the whole property (Q28);
   - per item, the seller's ownership, preselected with the current owners. With several co-owners, the user chooses which one sells and which share.
3. **Wizard, step 2 – buyer:**
   - an existing contact or a new one (the contact form, with the usual checks);
   - several buyers with their shares (e.g. ½ and ½).

   The shares of the buyers together must equal the share sold.
4. **Wizard, step 3 – dates (Q24):**
   - the date of the purchase contract;
   - the transfer of benefits and burdens (required), which may be in the past;
   - optionally the land register entry, if it is already known.
5. **Wizard, step 4 – check:** a summary of what changes, with:
   - the seller's ownership ends on the day before the transfer;
   - the buyer's ownership starts on the transfer date;
   - for WEG units: the unit accounts split at the transfer date (decision 106), with the seller's balance at the transfer;
   - for rental units: the current leases of the units and their deposits;
   - warnings: an open owner statement draft covering the transfer, open house money arrears of the seller, running processes on the units.
6. Confirming saves the sale and the changed ownerships in one transaction and starts the process "Change of owner" on the sale. The sale gets its own page, linked from the units and the ownership section.
7. **Process "Change of owner"** (shipped template, object OWNERSHIP_CHANGE; reference date: transfer date unless stated otherwise):
   1. Purchase contract on file – `UPLOAD_DOCUMENT(CONTRACT)`, +7
   2. WEG only, and only if required by the declaration of division: administrator consent (§ 12 WEG) – `WRITE_LETTER(WEG_SALE_CONSENT)`, from the contract date +14 (Q27)
   3. Land register entry date recorded – the date field on the sale page, completed when the date is set, +90
   4. Inform the tenants about the change of landlord (§ 566 BGB) – `WRITE_LETTER(CHANGE_OF_LANDLORD)` to all current leases of the units, as a serial letter; reference: land register entry +14; waits for step 3 (Q25)
   5. Pass the deposits on to the buyer (§ 566a BGB): list of the deposits of the leases, with the note of the handover – `NONE`, +30
   6. Final owner statement for the seller up to the transfer – `OWNER_STATEMENT`, +60 (rental units)
   7. Utility statements: periods ended before the transfer are settled for the seller, the running period for the buyer – `NONE`, +30 (a hint with the periods concerned, Q26)
   8. WEG: final house money and arrears of the seller's unit account – `OPEN_PAGE(unit account)`, +30
   9. Invite the buyer to the owner portal and share the documents – `PORTAL_INVITE`, +14
   10. Update the management contract and the owner's bank account for payouts (optional) – `NONE`, +30
8. The tenant letter `CHANGE_OF_LANDLORD` names:
   - the new owner as landlord from the land register entry;
   - that the management, the bank account and the payment reference stay the same;
   - that the lease continues unchanged and the deposit passes to the buyer.

   It is written per lease in the correspondence language, archived and shared.

## Rules
- **Ownership change at the transfer** (Q24): the seller's ownership gets `validTo` = transfer − 1 day; the buyer's ownership starts on the transfer date. With a partial sale of a share, the seller keeps an ownership with the reduced share from the transfer, i.e. a new row. The share check (decision 13) runs for the transfer date and warns if the shares do not add up to 1/1.
- **The past and the future:**
  - a transfer date in the past is allowed (sales are often recorded later). Owner statements and unit accounts that are already final are not changed; the check lists them ("Owner statement 2027 is final and covers the transfer – correct it if necessary");
  - a transfer date in the future is allowed too, and the ownerships change on that date.
- **WEG unit accounts:** they split at the transfer date, as today (decision 106). The wizard calls the existing split; house money arrears stay with the seller's account; a settlement resolved after the transfer is charged to the buyer (decision 110).
- **Leases:** leases, rent accounts and payment references do not change (Q25). Owner statements split the income and expenses by the booking date, as today (requirement 023).
- **Organization as seller or buyer:** an organization that owns property itself is recorded as a contact (as today); nothing changes for it (Q28).
- **Undo:** a sale can be undone (cancelled) only while the process has no completed step other than step 1. Undoing restores the ownerships and the unit accounts and cancels the process. Afterwards, the ownerships must be corrected by hand.

## Edge cases and error cases
- **Overlapping sale:** a unit with another sale after the transfer date (a later sale already recorded) is refused: "A later sale of W3 exists".
- **Shares do not match:** the share sold is larger than the seller's share, so the wizard refuses; the buyers' shares do not equal it, so the wizard refuses.
- **Vacant unit:** no tenant letter step ("no current lease"); the step is skipped automatically with this reason.
- **Garage leased with a sold flat** (lease over two units, only one sold): the lease gets the letter, and the owner statement splits the lease by units (requirement 023, with a warning).
- **Seller with portal access:** the seller sees the sold unit's data up to the transfer and is deactivated 6 months after their last ownership ended (decision 89).
- **WEG community setting:** the community gets the checkbox "Sale needs the administrator's consent (§ 12 WEG)". Without it, step 2 is skipped automatically.

## Data
- **Sale** (new, tenant-scoped):
  - `propertyId`, `contractDate`, `transferDate`, `landRegisterDate`;
  - `status` (RECORDED, CANCELLED);
  - `processId`, `description`;
  - audit fields.
- **SaleItem:** `saleId`, `unitId` (null = whole property), `sellerOwnershipId`, `soldShareNumerator`, `soldShareDenominator`, `remainingOwnershipId`.
- **SaleBuyer:** `saleItemId`, `buyerOwnershipId`.
- **Community:** new `saleConsentRequired` (boolean, default false).
- **Templates:** letter templates `CHANGE_OF_LANDLORD` (category TENANT) and `WEG_SALE_CONSENT` (category CONTACT), each in German and English; the variables `sale.transferDate`, `sale.landRegisterDate`, `sale.buyers`, `sale.sellers` and `sale.units`.
- **Process object type** OWNERSHIP_CHANGE, with `saleId` on `process`.

## Implementation plan
- **Database:** changeset `0080-sales.xml`: `sale`, `sale_item` and `sale_buyer` (RLS, audit, foreign keys to ownership, unit and property within the organization), `community.sale_consent_required` and `process.sale_id`.
- **Backend:**
  - `property.SaleService`: plan (the check of the wizard, pure parts in `SalePlan`), record (ownerships, the unit account split through `condominium`, the process start), set the land register date, undo;
  - `SaleController` (`/properties/{id}/sales`, `/sales/{id}`, `/sales/{id}/plan`, `/sales/{id}/land-register-date`, `/sales/{id}/cancellation`);
  - the shipped process template `OWNER_CHANGE` (requirement 062) with the automatic skips (vacant, no consent needed, no WEG, no rental);
  - the letter templates in `ShippedTemplates`;
  - the event `SaleChanged`.
- **Frontend:**
  - the wizard dialog `sale-wizard` (four steps, Material stepper);
  - the sale page with the process section;
  - links from the ownership section, the unit page and the property page;
  - the community form checkbox;
  - Transloco keys.
- **Tests:**
  - `SalePlan` (pure), hand-calculated:
    - **unit sold:** W3 with owner A 1/1, transfer 16.04.2027: A ends 15.04.2027, B starts 16.04.2027;
    - **co-owner share sold:** whole property A ½ and C ½, A sells ½ to B: A ends 15.04., C unchanged, B ½ from 16.04.;
    - **partial share:** A 2/3 sells 1/3 to B: A 1/3 from 16.04. (new row), B 1/3 from 16.04.;
    - a later sale exists; shares do not match;
  - **owner statement over the transfer**, by hand: rent 900.00 € received on 03.04.2027 and 03.05.2027, a bill of 300.00 € paid on 20.04.2027; the statement April–May gives A 900.00 €; B 900.00 € − 300.00 € = 600.00 € (cash basis, booking date);
  - WEG: the unit account splits at 16.04.2027, and arrears of 250.00 € stay on A's account;
  - undo;
  - tenant letters for all current leases;
  - Vitest for the wizard;
  - E2E: `manager.a` sells Lindenhof W3 to a new contact, sees the changed ownerships, sets the land register date, writes the tenant letter from the step, and the process shows its progress.

## Acceptance criteria
- [ ] Given W3 owned by A and a sale to B with transfer 16.04.2027, then A's ownership ends on 15.04.2027, B's starts on 16.04.2027, and the process "Change of owner" is running.
- [ ] Given a WEG unit, then the unit account splits at the transfer date and arrears stay with the seller.
- [ ] Given the land register date is set, then the step "Inform the tenants" becomes open with a deadline 14 days later, and the serial letter goes to all current leases of the sold units.
- [ ] Given a vacant unit or a community without consent requirement, then the steps concerned are skipped automatically with the reason.
- [ ] Given a final owner statement covering the transfer, then the check names it and nothing final is changed.
- [ ] Given a sale with only step 1 done, when it is undone, then the ownerships and unit accounts are as before.

## User documentation
- Chapter `ownership`: new section "Change of owner" `{#owner-change}`: the wizard, dates (benefits and burdens, land register), what changes, undo, partial sales, legal background (§§ 566, 566a BGB, § 12 WEG, utility statements around a sale; not legal advice).
- Chapter `processes`: the template "Change of owner".
- Chapters `weg-house-money` (split at the sale) and `owner-statements` (sale during the period).
- Screenshots: `ownership-sale-wizard`, `ownership-sale-page`.
- "What's new": "Record sales with a guided change of owner".

## Not included
- Purchase price, real estate transfer tax, notary costs.
- A legal check of the pre-emption right (§ 577 BGB): the wizard only asks and adds the step (Q29).
- Splitting a utility statement between seller and buyer.
- Handing over the management to another company, or taking it over (a separate process if needed).
- Mortgage and land charge data.

## Open questions
Q24–Q29 – see `phase-10.md`.

## Implementation notes
- **Module:** the sale lives in a new module `sales` instead of `property`: condominium already depends on property, so `property` could not call the unit account split. `sales` uses public facades of the other modules: `property.OwnershipChanges`, `condominium.UnitAccountChanges`, `communication.SaleLetters` and `processes.SaleProcesses`.
- **Database:** changeset `0080-sales.xml` with `sale`, `sale_item` (with `seller_previous_valid_to` and `unit_account_split` for undoing) and `sale_buyer` (RLS, audit, foreign keys within the organization); `community.sale_consent_required`; `process.sale_id` (the running-process index includes it); letter categories `SALE` and `SALE_CONSENT`.
- **Pure logic:** `SalePlan` with exact fractions; `SalePlanTest` holds the hand-calculated examples (unit sold, co-owner's share, partial share 2/3 − 1/3, two buyers, mismatching shares, seller not owning at the transfer).
- **Recording:** the check (`POST /properties/{id}/sales/check`) and the record (`POST /properties/{id}/sales`) run the same plan; the record ends the seller's ownership on the day before the transfer, creates the remaining and the buyers' ownerships, splits the WEG unit accounts and starts the process in one transaction. A later recorded sale of the same scope (unit or whole property) with a transfer on or after the date is refused (`LATER_SALE_EXISTS`).
- **Process:** shipped template `OWNER_CHANGE` (object OWNERSHIP_CHANGE, reference TRANSFER). Steps can have their own reference date (`CONTRACT_DATE`, `LAND_REGISTER`) and a `condition` (`WEG`, `WEG_CONSENT`, `LET`, `PRE_EMPTION`); the sale passes the conditions that do not hold, and those steps are skipped automatically with the reason in the organization's language. Entering the land register date sends the signal `LAND_REGISTER` and moves the open steps that count from it; the tenant letter step waits for it.
- **Letters:** `CHANGE_OF_LANDLORD` (category SALE, to every lease of the sold units, in the tenants' language, archived and shared) and `WEG_SALE_CONSENT` (category SALE_CONSENT, to the seller) with the placeholders `sale.transferDate`, `sale.landRegisterDate`, `sale.buyers`, `sale.sellers`, `sale.units`; both complete their step through a sale signal.
- **Undo:** possible while no step after the first is done (skipped ones do not count) and the buyer's unit account has no bookings; restores the seller's `validTo`, deletes the new ownerships and unit accounts, cancels the process.
- **Owner statement over the transfer:** covered by `SaleIntegrationTest` with the hand-calculated example (rent 900.00 on 03.04. and 03.05., a bill of 300.00 for the unit paid on 20.04., transfer 16.04.: seller 900.00 income; buyer 900.00 income and 300.00 expenses). The bill belongs to the unit: bills of the whole property go to the owners of the whole property only (requirement 023).
- **Frontend:** the wizard `pm-sale-wizard` (Material stepper: what is sold, buyers with their parts of what is sold, dates, check), the sale page `/sales/:id` with land register date, leases and deposits, letters, undo and the process section, the section "Sales" in the owners tab of the property and on the unit page, and the community checkbox.
- **Deviations:**
  - new permission `SALE_RECORD` (ADMIN, MANAGER) instead of `MASTER_DATA_WRITE` and `PROCESS_RUN`, because clerks have both and the plan names only administrators and managers;
  - the consent letter goes to the (first) seller; there is no recipient choice;
  - the step "Invite the buyer to the owner portal" is manual (links to the buyers on the sale page), as are the deposit, owner statement and utility statement steps;
  - the buyers' parts are entered once for the whole sale and applied to each item (e.g. 1/2 and 1/2 of each unit sold);
  - the sale page shows the leases running at the transfer or later; a lease over a sold and an unsold unit gets the letter (as planned), the owner statement warning for such leases is the existing one.

