# Feature: Service providers and service contracts

- **Phase:** 32 – Operations: service contracts, inspection plan and keys, item 1
- **Status:** Done (2026-12-06), approved 2026-12-06 (decisions 473–477)

## Goal
A management works with caretakers, cleaning, gardening, winter service, elevator and heating maintenance companies under contracts that run for years. Today these contracts live in folders: nobody notices the last day of notice, price increases are not traced, and a missing invoice shows up only in the utility statement. Afterwards service providers carry their trades, contracts are recorded per property with term, notice period and price history, OpenTenancy reminds before the last day of notice, and the statement check names contracts without a bill.

## Users and roles
- Write contracts and service provider data: `MASTER_DATA_WRITE` (ADMIN, MANAGER, CLERK) (decision 477).
- Read contracts including amounts: all staff roles (ADMIN, MANAGER, CLERK, ACCOUNTANT, READONLY).
- Portal users: nothing.

## Flow (main scenario)
1. **Trades (decision 473):** a contact marked as service provider has **several trades** (selection list `TRADE`, shipped values: plumbing, heating, electrical, roofing, painting, locksmith, gardening, cleaning, caretaker, elevator, chimney sweep, winter service, other; organizations add their own as before) and an **emergency phone** number. The existing single trade becomes the first entry of the list. The contact list filters by trade.
2. **Ticket contractor:** the contractor field of a ticket offers service providers, the ones with a trade matching the ticket type first ("Heating" → heating, "Water damage" → plumbing …), with a trade filter in the picker.
3. **Contracts (decision 474):** the property page gets the tab **"Contracts"** (group "Operations"), and "Operations → Contracts" lists all contracts of the organization (filters property, service provider, trade, status; search). A contract has:
   - service provider (contact, required), subject (e.g. "Caretaker service", required), trade (from the provider's trades), contract number;
   - scope: the property, optionally limited to buildings or units;
   - cost type (optional; for the statement check) and whether the costs are apportionable;
   - start date (required), minimum term (months, optional), notice period (number + unit days/weeks/months, "to the end of" month/quarter/year/term), automatic renewal (months, 0 = ends after the minimum term), or an end date (fixed term);
   - **amount**: gross amount per period (month, quarter, half year, year) with **valid from**; a price change adds a new amount row, older rows stay as history;
   - notes and documents (upload, category CONTRACT, linked to the contract).
4. **Derived dates:** OpenTenancy computes the current term end and the **last day of notice** (see rules) and shows them in the list and on the contract; status RUNNING, NOTICE_GIVEN (with date of notice and end date), ENDED.
5. **Reminder (decision 475):** a generated task "Last day of notice: <subject> (<provider>)" is due 30 days before the last day of notice (task kind `CONTRACT_NOTICE`), assigned to nobody, linked to the property; it closes itself when the contract is terminated, extended past that date or ends.
6. **Record notice:** "Record notice" on the contract stores the date of notice and the resulting end date (suggested from the rules, editable); the contract then ends on that date.
7. **Record bill (decision 476):** "Record bill" opens the bill dialog of requirement 012 prefilled with vendor, property, cost type, apportionable flag and the current amount for one period; the bill is linked to the contract (`bill.service_contract_id`) and listed on the contract.
8. **Statement check (decision 476):** the check tab of a utility statement run warns `CONTRACT_WITHOUT_BILL` for each contract with a cost type of the run that overlaps the period and has no linked bill and no bill of the same vendor and cost type in the period.

## Rules for terms and notice
- **Term end:** without minimum term and renewal the contract runs indefinitely and can be terminated at any time with the notice period. With a minimum term *m* months the first term ends at start + *m* months − 1 day; with automatic renewal *r* > 0 each further term ends *r* months later. A fixed end date ends the contract on that date without notice.
- **Last day of notice:** term end minus notice period (for "to the end of the term"); for "to the end of the month/quarter/year" the next possible end is the first month/quarter/year end that is at least the notice period away from today; the last day of notice is that end minus the notice period. Days count as calendar days. The UI says: "Calculated from the contract data – check the contract."
- **Hand examples (unit tests of `ContractTerms`):**
  - start 1 Jan 2026, minimum term 24 months, renewal 12 months, notice 3 months to the end of the term → term ends 31 Dec 2027, last day of notice 30 Sep 2027; on 1 Oct 2027 the next term ends 31 Dec 2028, last day 30 Sep 2028;
  - start 15 Mar 2026, no minimum term, notice 6 weeks to the end of a quarter, today 1 Dec 2026 → the next possible end is 31 Mar 2027 (31 Dec 2026 is only 30 days away), last day of notice 17 Feb 2027;
  - start 1 Apr 2025, minimum term 12 months, renewal 0, notice 1 month → ends 31 Mar 2026 by itself, no reminder;
  - fixed end date 30 Jun 2027 → no last day of notice, status ENDED after 30 Jun 2027.

## Edge cases and error cases
- A contact used by a contract cannot lose the service provider flag (`CONTACT_IS_CONTRACTOR`) and cannot be deleted (existing reference checks).
- Amount rows: valid-from dates are unique per contract; the first one is not before the start. Amounts in EUR, `BigDecimal`, ≥ 0.
- Scope units and buildings must belong to the contract's property.
- Deleting a contract with linked bills is refused (`CONTRACT_HAS_BILLS`); end it instead.
- The import/export (requirement 155) includes the new tables automatically (ADR-048).

## Data
- `contact.trades` (text[], replaces `contact.trade`; changeset moves existing values), `contact.emergency_phone`.
- `service_contract` (RLS, audit): `property_id`, `contact_id`, `subject`, `trade`, `contract_number`, `cost_type_id`, `apportionable`, `start_date`, `end_date`, `minimum_term_months`, `renewal_months`, `notice_amount`, `notice_unit` (DAYS, WEEKS, MONTHS), `notice_to` (TERM, MONTH, QUARTER, YEAR), `notice_date`, `notes`.
- `service_contract_scope` (contract, building or unit), `service_contract_amount` (`valid_from`, `amount`, `period` MONTH/QUARTER/HALF_YEAR/YEAR).
- `bill.service_contract_id` (nullable, `ON DELETE SET NULL` not needed because deleting is refused), `document.service_contract_id` (documents of the contract).
- Task kind `CONTRACT_NOTICE`; statement warning `CONTRACT_WITHOUT_BILL`.
- Module: `property` holds contracts (`ServiceContractService`, `ContractTerms` pure); contacts keep trades.

## API
- `GET/POST /service-contracts` (paged, filters), `GET/PUT/DELETE /service-contracts/{id}`, `POST /service-contracts/{id}/notice`, `POST /service-contracts/{id}/amounts`, `DELETE /service-contracts/{id}/amounts/{amountId}`, `GET /properties/{id}/service-contracts`.
- Contacts: `trades` (list) instead of `trade`, `emergencyPhone`; filter `trade` in the contact list.

## Acceptance criteria
- [x] Hand examples above as unit tests; reminder task created and closed (generator test).
- [x] A contract with two amounts shows the current one and the history; "Record bill" links the bill.
- [x] Statement check warns for a contract without bill, not when a bill of the vendor and cost type exists (integration test).
- [x] Trades: existing single trade migrated; several trades; ticket contractor picker sorts by matching trade.
- [x] READONLY reads, cannot write (integration test); E2E: create a contract, record a price change and a notice.

## User documentation
- **Help:** new chapter "Service contracts" (`service-contracts.md`, de/en: what for, who, create, price change, notice, reminder, bill, good to know: rules of the date calculation "not legal advice"); "Contacts" (trades, emergency phone); "Tickets" (contractor by trade); "Utility statements" (new check warning); screenshots of the list and the contract.
- **What's new** entry; website feature text (operations).

## Deviations from the plan
- **Ticket contractor:** tickets have no type, so the picker cannot sort by a matching trade; instead a "Contractor's trade" select limits the suggestions and every suggestion shows its trades.
- **Reminder:** like all generated tasks it goes to the property's responsible user (decision 74), not to nobody; it is due on the last day of notice and visible 30 days before.
- **Documents:** uploaded on the contract page as property documents of category CONTRACT and linked (`document.service_contract_id`); no own document owner.
- **Bills:** a bill keeps its contract link on updates without `serviceContractId`; the contract page lists the linked bills.
- **Shipped trades:** "Aufzug" and "Winterdienst" added to the existing list (which combines plumbing and heating as "Sanitär/Heizung").

## Not included
Contractor access/portal, ratings (decision 473), automatic bills, framework agreements across organizations, tendering.
