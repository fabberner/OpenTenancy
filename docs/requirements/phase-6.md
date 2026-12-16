# Phase 6 – Portals and extensions (phase run)

- **Status:** Approved (2026-11-19); answers recorded as decisions 89–116 in `domain-model.md`
- **Procedure:** phase run, see `docs/roadmap.md` ("Procedure per phase")
- **Scope decided on 2026-11-19:** tenant and owner portal with access by email invitation and by access code in a letter; own heating cost calculation; complete WEG management (community, budget and house money, annual statement, owners' meetings and resolution register). The bank connection (FinTS/PSD2) is postponed and moves to "Later" in the roadmap.

## Items and order
| # | Requirement | Depends on | New ADRs |
|---|---|---|---|
| 1 | `027-tenant-portal.md` – portal accounts (invitation by email or access code), tenant portal: leases, rent account, shared documents, utility statements, damage reports with photos and status | contacts, leases, tickets (018), documents (005), letters (019) | ADR-019 |
| 2 | `028-heating-costs.md` – own heating and hot water cost calculation per HeizkostenV from meter readings: consumption share, hot water split, tenant change, estimates, CO₂ cost split | meters (013), statements (015, 016) | – |
| 3 | `029-weg-community-and-house-money.md` – owners' association (WEG) per property, co-ownership shares, allocation keys, budget (Wirtschaftsplan), house money charges per unit, payments and dunning | ownership (004), payments (008, 009), letters (019) | ADR-020 |
| 4 | `030-weg-annual-statement.md` – annual statement (Jahresabrechnung) with individual statements per unit, settlement amount, reserves, asset report (Vermögensbericht) | 3, bills (012), heating (2) | – |
| 5 | `031-weg-meetings-and-resolutions.md` – owners' meetings (invitation, agenda, attendance, proxies, votes, minutes), written resolutions, resolution register (Beschlusssammlung), advisory board | 3, letters (019), documents | – |
| 6 | `032-owner-portal.md` – owner portal: rental owners (owner statements, reports, documents, tickets) and WEG owners (house money account, budget, individual statements, invitations, minutes, resolution register) | 1, owner statements (023), 3–5 | – |

Each item is one branch and one pull request, merged when CI is green. The WEG management is split into three items (3–5) so each pull request stays reviewable.

## Cross-cutting design
- **Modules:** portal accounts and the portal API in a new module `portal` (reads through query interfaces of the other modules, like the dashboard); heating costs in `accounting` (part of the utility statement calculation); WEG in a new module `condominium` (community, budget, house money, annual statement, meetings, resolutions), reusing `accounting` for charges, payments and dunning through a unit account (ADR-020).
- **Portal security (ADR-019):** portal users are not employees. They get a `portal_account` linked to one contact, never an `app_user` with roles; their token gets the role `PORTAL` only. The employee API (`/api/**`) stays closed to them; the portal API (`/api/v1/portal/**`) is closed to employees. Every portal query is restricted twice: by the organization (RLS, as everywhere) and by the contact's relations (lease parties, ownerships), checked in one place (`PortalScope`). A portal user only sees documents explicitly shared with the portal.
- **Access by invitation or letter code:** the organization invites a contact by email (link valid 30 days) or prints an access code into a letter (valid 90 days); the person registers in Keycloak (self-registration with email verification, as for colleagues in Phase 5) or logs in, and enters the code. One person can be tenant and owner with the same login; one login belongs to one contact of one organization.
- **Frontend:** the portal is a separate area of the same Angular application (`/portal/...`) with its own simple navigation and layout, shown instead of the staff navigation for portal logins; mobile-first (tenants use phones). Staff see "Portal" actions on contact, lease and document pages.
- **Permissions (ADR-016):** new permissions `PORTAL_INVITE` (invite, access codes, share documents: ADMIN, MANAGER, CLERK) and `PORTAL_ADMIN` (deactivate portal accounts: ADMIN, MANAGER); WEG permissions `CONDOMINIUM_WRITE` (community, budget, meetings, resolutions: ADMIN, MANAGER, CLERK prepares) and the existing approvals (`ACCOUNTING_APPROVE` for statements and dunning, `LEASE_APPROVE` is not used by WEG). Details per requirement.
- **Personal data:** portal accounts hold no personal data beyond the link to the contact; the portal never shows other tenants or owners (statements show totals, not names of others; WEG lists of owners appear only where the law requires them – attendance list and vote results in the minutes, see Q24). Photos of damage reports are documents of the ticket and follow its retention.
- **Audit log:** all new tables get the audit trigger (ADR-017); portal actions are recorded with the portal account as actor (new column `portal_account_id` in the audit log, since portal users are not `app_user`).
- **Demo data:** per item: portal logins `tenant.a` (Schulz, M-000001) and `owner.a` (owner of Lindenhof and of a WEG unit) in the Keycloak dev realm; heating with allocator readings for Lindenhof 2025; a WEG "Ahornweg 5" with four units, budget 2027, house money, a held meeting with resolutions and a draft annual statement.

## Reference examples (used across the requirements)

### Heating costs per HeizkostenV, 2025 (combined system, three flats)
Flats A 60 m², B 90 m², C 50 m² (heated area 200 m²); consumption share 70 % for heating and hot water. Gas 30,000 kWh, total heating costs (gas, maintenance, metering service, electricity of the system) **6,000.00 €**. The heat meter of the hot water preparation measured **6,000 kWh** = 20 % of the energy (§ 9 (2) HeizkostenV) → hot water **1,200.00 €**, heating **4,800.00 €**.

| | A | B | C | Total |
|---|--:|--:|--:|--:|
| Heat cost allocator units | 1,200 | 2,000 | 800 | 4,000 |
| Heating 70 % by consumption (3,360.00 ÷ 4,000 = 0.84 €/unit) | 1,008.00 | 1,680.00 | 672.00 | 3,360.00 |
| Heating 30 % by area (1,440.00 ÷ 200 = 7.20 €/m²) | 432.00 | 648.00 | 360.00 | 1,440.00 |
| Hot water m³ | 20 | 30 | 10 | 60 |
| Hot water 70 % by consumption (840.00 ÷ 60 = 14.00 €/m³) | 280.00 | 420.00 | 140.00 | 840.00 |
| Hot water 30 % by area (360.00 ÷ 200 = 1.80 €/m²) | 108.00 | 162.00 | 90.00 | 360.00 |
| **Total** | **1,828.00** | **2,910.00** | **1,262.00** | **6,000.00** |

**Tenant change in C on 30 June** (interim reading: C1 500 units and 6 m³, C2 300 units and 4 m³): consumption shares by readings; the area share of heating by degree days (§ 9b (2), January–June = 170 + 150 + 130 + 80 + 40 + 13⅓ = 583⅓ ‰), the area share of hot water by days (181 of 365).

| C | Heating consumption | Heating area | Hot water consumption | Hot water area | Total |
|---|--:|--:|--:|--:|--:|
| C1 (1 Jan – 30 Jun) | 420.00 | 210.00 | 84.00 | 44.63 | **758.63** |
| C2 (1 Jul – 31 Dec) | 252.00 | 150.00 | 56.00 | 45.37 | **503.37** |

### WEG "Ahornweg 5", budget and annual statement 2027
Four units with co-ownership shares (MEA) W1 300, W2 250, W3 250, W4 200 of 1,000. Keys: operating costs and reserve by MEA, management fee per unit.

| Budget 2027 | W1 | W2 | W3 | W4 | Total |
|---|--:|--:|--:|--:|--:|
| Operating costs by MEA (insurance 2,400, caretaker 3,600, electricity 1,200) | 2,160.00 | 1,800.00 | 1,800.00 | 1,440.00 | 7,200.00 |
| Management fee per unit (4 × 12 × 25.00) | 300.00 | 300.00 | 300.00 | 300.00 | 1,200.00 |
| Reserve contribution by MEA | 1,080.00 | 900.00 | 900.00 | 720.00 | 3,600.00 |
| **Year** | **3,540.00** | **3,000.00** | **3,000.00** | **2,460.00** | **12,000.00** |
| **House money per month** | **295.00** | **250.00** | **250.00** | **205.00** | 1,000.00 |

Annual statement 2027: actual operating costs 7,800.00 (insurance 2,400, caretaker 4,000, electricity 1,400), management fee 1,200.00, reserve contributions 3,600.00 as planned; W4 paid only eleven months (205.00 open).

| Individual statements | W1 | W2 | W3 | W4 | Total |
|---|--:|--:|--:|--:|--:|
| Operating costs by MEA | 2,340.00 | 1,950.00 | 1,950.00 | 1,560.00 | 7,800.00 |
| Management fee | 300.00 | 300.00 | 300.00 | 300.00 | 1,200.00 |
| Reserve contribution | 1,080.00 | 900.00 | 900.00 | 720.00 | 3,600.00 |
| Allocated total | 3,720.00 | 3,150.00 | 3,150.00 | 2,580.00 | 12,600.00 |
| Advance payments due (Soll) | 3,540.00 | 3,000.00 | 3,000.00 | 2,460.00 | 12,000.00 |
| **Settlement amount (Abrechnungsspitze)** | **180.00** | **150.00** | **150.00** | **120.00** | **600.00** |

The owners resolve only on the settlement amounts (§ 28 (2) WEG); W4's unpaid 205.00 stays an open advance claim and appears in the asset report as a receivable, not in the settlement. Reserve: 20,000.00 on 1 January + 3,600.00 contributions due − 5,000.00 roof repair (by resolution) = **18,600.00** on 31 December. W4's open 205.00 contains a reserve share; it is not deducted from the reserve but shown as an open claim (Q21).

### Vote with head and share principle
Owners A (W1), B (W2 and W3), C (W4). Resolution "renew the roof": A yes, B no, C yes.
- **Head principle** (default, § 25 (2) WEG, one vote per owner): 2 yes, 1 no → **accepted**.
- **Share principle** (if the declaration of division says so): yes 300 + 200 = 500, no 500 → tie → **rejected** (a majority needs more yes than no).

## Domain questions
Please answer or confirm the recommendations; they are recorded as decisions 89 ff. in `domain-model.md`.

### Portal access
- **Q1 – Portal accounts:** a portal account belongs to exactly one contact; it is created by an invitation by email (link valid 30 days) or by an access code printed into a letter (valid 90 days, can be placed in any letter template via `{{portal.accessCode}}`); the person registers in Keycloak or logs in and enters the code. One login can be tenant and owner. Staff can deactivate a portal account at any time; it is deactivated automatically 6 months after the last lease or ownership of the contact ended (statements of the last period arrive later).
  *Recommendation: as proposed.*
- **Q2 – Who may invite:** ADMIN, MANAGER and CLERK invite by email, create access codes and share documents (new permission `PORTAL_INVITE`); only ADMIN and MANAGER deactivate portal accounts (new permission `PORTAL_ADMIN`).
  *Recommendation: as proposed.*

### Tenant portal
- **Q3 – Content:** leases of the contact (current and ended, until the account is deactivated) with units, rent components and deposit; rent account (charges, payments, balance – like the staff view without internal notes); utility statements with PDF; documents shared with the portal; own damage reports.
  *Recommendation: as proposed.*
- **Q4 – Sharing documents:** documents are shared explicitly with a "visible in the portal" flag; documents generated for the tenant (letters, utility statements, handover protocols, rent increase declarations) are shared automatically when sent; documents uploaded by staff are not shared unless the flag is set. Dunning letters are letters and are shared too.
  *Recommendation: as proposed.*
- **Q5 – Damage reports:** the tenant reports with title, description, place (own unit or a common area of the building), up to 5 photos (images, 10 MB each) and "urgent" yes/no; the ticket is created with status NEW and source PORTAL, the reporter is the contact. The tenant sees the status and comments marked "visible to reporter"; internal events (vendor, cost limit, bills) stay hidden. The tenant can add comments and photos while the ticket is open.
  *Recommendation: as proposed.*
- **Q6 – Contact data:** the tenant may change phone numbers and the email address for notifications directly (recorded in the audit log); name, address and bank account changes are sent as a message that creates a task for the property's responsible user.
  *Recommendation: as proposed.*
- **Q7 – Notifications:** emails to the portal user when a document is shared and when the status of their ticket changes; each can be switched off in the portal. The email contains no content, only a link (no personal data by email beyond the salutation).
  *Recommendation: as proposed.*

### Heating costs (HeizkostenV)
- **Q8 – Supported systems:** central heating for one property (or building) with heat cost allocators or heat meters per unit and hot water meters per unit; combined systems split by a heat meter for the hot water (mandatory since 2014, § 9 (2)); without that meter the formula of § 9 (2) (2.5 × m³ × (60 °C − 10 °C), or 32 kWh per m² if the volume is unknown) with a warning. District heating and gas floor heating per flat are not calculated (gas per flat is billed by the supplier directly).
  *Recommendation: as proposed.*
- **Q9 – Shares and area:** consumption share 50–70 % per property and cost type (default 70 %, the value required for older buildings by § 7 (1) sentence 2); the rest by heated area, which is the unit area unless a heated area is entered per unit (e.g. without unheated conservatory).
  *Recommendation: as proposed.*
- **Q10 – Fuel costs:** gas, electricity and district heating by the bills of the period; oil and pellets by stock: opening stock + purchases − closing stock, valued first-in-first-out from the purchase bills (§ 7 (2) "costs of the consumed fuel").
  *Recommendation: as proposed.*
- **Q11 – Tenant change (§ 9b):** an interim reading is required (the move-out meter readings of the handover protocol are used); the area shares are split by degree days for heating (fixed table, 1,000 ‰ per year) and by days for hot water; without an interim reading the whole share of the unit is split this way and the statement warns.
  *Recommendation: as proposed.*
- **Q12 – Missing readings (§ 9a):** for a failed device the consumption is estimated by hand (previous period or comparable rooms) with a reason; if estimates cover more than 25 % of the heated area, the statement warns and the costs must be allocated by area only (§ 9a (2)) – the program then does this for that period.
  *Recommendation: as proposed.*
- **Q13 – CO₂ cost split (CO2KostAufG):** for residential leases with gas, oil or pellets the CO₂ costs shown on the fuel bills are split between tenant and landlord by the ten-step model (kg CO₂ per m² living area and year: < 12 → tenant 100 %, … ≥ 52 → tenant 5 %); commercial leases 50 : 50. The landlord's share is deducted in the tenant statement and appears in the owner statement. Please check the steps with your metering service once.
  *Recommendation: include it* – without the split the tenant may cut their heating costs by 3 % (§ 7 (4) CO2KostAufG).
- **Q14 – Not included:** monthly consumption information (§ 6a, needs remote-read devices – the metering service sends it), rating factors per radiator (readings are entered as rated units), import of metering service files, the tenant's 15 % cut (§ 12) is not calculated (it is a tenant right, not a statement rule).
  *Recommendation: as proposed.*

### WEG community, budget and house money
- **Q15 – Community and shares:** a property can be marked as condominium (WEG) and gets a community with name, own bank account(s) (in the community's name, § 9a WEG), the total of co-ownership shares from the declaration of division (e.g. 1,000) and per unit its share (MEA); units are separate ownership (Sondereigentum) with their owners from `Ownership`. Rental management for single units of the same property (Sondereigentumsverwaltung) keeps working as today.
  *Recommendation: as proposed.*
- **Q16 – Allocation keys:** per cost type of the community: MEA (default, § 16 (2) WEG), units, area, consumption (meters) or direct per unit; a changed key is valid from a date and refers to its resolution.
  *Recommendation: as proposed.*
- **Q17 – Budget and house money:** the budget (Wirtschaftsplan) per calendar year lists costs per cost type with key, management fee and reserve contributions; once resolved (link to the resolution), it gives each unit a monthly house money, due on the 3rd working day of the month (as rent). It stays valid after the year until a new budget is resolved, if the resolution says so ("Fortgeltung"); otherwise no charges are generated and a task reminds the manager.
  *Recommendation: as proposed.*
- **Q18 – Unit accounts (ADR-020):** house money, special levies (Sonderumlagen) and settlement amounts are charges on a unit account per unit and owner period (payment reference W-000001); payments are matched and dunned with the existing functions (dunning letters to the owner). An owner change ends the account on the transfer date (date of entry in the land register, entered by hand) and opens a new one; arrears stay with the former owner.
  *Recommendation: as proposed.*
- **Q19 – Special levies:** a resolved amount split by a key and due on a date, charged to the current owners.
  *Recommendation: as proposed.*

### WEG annual statement
- **Q20 – Statement basis:** income and expenses of the community bank accounts in the calendar year (cash basis, as the courts require for the total statement), except heating and hot water, which are allocated by HeizkostenV for the consumption period (item 2); allocation per cost type by its key; per unit the allocated costs minus the advances due (Soll) give the settlement amount on which the owners resolve (§ 28 (2) WEG). Each individual statement shows the share of costs apportionable to tenants (BetrKV) and the § 35a labour costs, so letting owners can use it for their tenant statements and tax return.
  *Recommendation: as proposed.*
- **Q21 – Reserve and asset report:** reserve contributions are allocated as due (Soll); withdrawals by resolution reduce the reserve, are not allocated as costs; the asset report (§ 28 (4) WEG) shows per reserve opening balance, contributions due, withdrawals, closing balance, plus bank balances at year end, open claims (advances, levies, settlements) and open liabilities (unpaid bills). Open claims are not deducted from the reserve.
  *Recommendation: as proposed.*
- **Q22 – Owner change:** the individual statement of a unit goes to the owner at the time of the resolution, who owes the settlement amount (since 2020); the advances of the former owner are shown separately for information; arrears stay with the former owner's unit account.
  *Recommendation: as proposed.*

### WEG meetings and resolutions
- **Q23 – Meetings and votes:** invitation in text form (email to owners with email address, otherwise letter) at least 3 weeks before (§ 24 (4) WEG; the program warns if later); agenda items with proposed resolution and required majority (simple majority of votes cast – also for changing cost keys, § 16 (2); qualified: more than 2/3 of votes cast and more than half of all shares, for sharing the costs of structural changes among all owners, § 21 (2); unanimous, e.g. for agreements); voting principle per community: head (default), unit or share, as in the declaration of division; joint owners have one vote together; abstentions are not counted; proxies in text form are recorded; attendance in person or online (if resolved, § 23 (1)).
  *Recommendation: as proposed.*
- **Q24 – Minutes and resolution register:** the minutes PDF is generated from the meeting (attendance, votes per item, results) and signed outside the program (signed scan uploaded; signers per § 24 (6): chair, one owner, chair of the advisory board); each resolution enters the register (§ 24 (7)) immediately with consecutive number per community, date, place, wording and result; court decisions and written resolutions are entered too; entries are annotated (challenged, annulled, revoked), never deleted. Owners see the register and the minutes in the portal; the minutes contain owner names because the law requires them.
  *Recommendation: as proposed.*
- **Q25 – Written resolutions (§ 23 (3)):** a proposal is sent to all owners; each consent is recorded with date and form (text form); the resolution passes when all owners consented, or by majority if a prior resolution allows it for this matter.
  *Recommendation: as proposed.*
- **Q26 – Advisory board:** members (owners) with chair and term; they sign the minutes and can be given access to the community's bills in the portal (§ 29 (2) WEG: they check the budget and statement).
  *Recommendation: as proposed, bills only for advisory board members.*

### Owner portal and owner statements
- **Q27 – Rental owners in a WEG:** if the management also lets a unit for its owner, the house money of that unit is paid from the collected rents and appears as an expense in the owner statement (the payout is reduced accordingly); this replaces decision 76's open point "common costs of unit owners follow with WEG management".
  *Recommendation: as proposed.*
- **Q28 – Owner portal content:** rental owners see their properties and units, final owner statements with reports, documents of their properties shared with owners, open tickets of their properties (status only); WEG owners see their unit accounts, budget, individual statements, invitations, minutes, resolution register and community documents shared with owners; advisory board members additionally the community's bills.
  *Recommendation: as proposed.*
