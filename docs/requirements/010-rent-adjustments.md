# Feature: Rent adjustments with deadline checks

- **Phase:** 2 – Tenancies and payments, item 5
- **Status:** Done

## Goal
The user knows for every lease when and by how much the rent may be increased, records the increase with the legally relevant dates, and the new rent is charged from the effective date automatically. Wrong dates and amounts in rent increases are a frequent cause of invalid increases; the system computes them.

## Users and roles
`ADMIN` and `MANAGER` record and change rent increases and the price index (Q2, Q17); `ACCOUNTANT` and `READONLY` read.

## Flow (main scenario)
1. **Stepped rent** (§ 557a BGB, `rentType` STEPPED): when creating or editing the lease, the user enters the steps (date and new base rent). They are stored as future rent terms with reason STEP and charged automatically from their date (item 2).
2. **Index rent** (§ 557b BGB, `rentType` INDEX): the lease stores the base index month and value. The page "Rent adjustments" shows for every index lease the earliest possible effective date and the new rent from the latest index value. The user creates the increase, enters the date the tenant received the declaration; the system sets the effective date and creates the rent term.
3. **Comparative rent** (§ 558 BGB, `rentType` STANDARD): the page shows the earliest date for a declaration and the earliest effective date, the maximum increase under the capping limit (Q18) and the rent per m². The user enters the new base rent, the justification (e.g. rent index field and value), the date of receipt; the system computes the consent deadline and the effective date. When the tenant consents, the user records the consent and the rent term is created; on refusal or no answer the increase is closed as REJECTED.
4. Under "Settings → Price index" the user maintains the monthly consumer price index values (Q17).
5. The lease page lists all increases with status and dates.

## Data
**Lease (additions):** `indexBaseMonth`, `indexBaseValue` (INDEX only).
**Property (addition):** `cappingLimitPercent` (20 or 15, default 20; Q18).
**PriceIndexValue** (per organization): `month` (first day of the month), `value` (one decimal place, base 2020 = 100).
**RentIncrease:** `leaseId`, `kind` (INDEX, COMPARATIVE_RENT), `status` (DRAFT, DECLARED, AGREED, EFFECTIVE, REJECTED, CANCELLED), `currentBaseRent`, `newBaseRent`, `indexOldMonth`, `indexOldValue`, `indexNewMonth`, `indexNewValue` (INDEX), `justification` (COMPARATIVE_RENT, max 2000), `receivedDate` (date the tenant received the declaration), `consentDeadline`, `consentDate`, `effectiveDate`, `rentTermId` (created term).
Stepped rents need no own entity: they are rent terms with reason STEP.

## Rules
- **Stepped rent:** steps at least one year apart, each as an amount (not a percentage); the first step at least one year after the start. During a stepped rent, index and comparative rent increases are not offered.
- **Index rent:** the rent (apart from increases under §§ 559–560) must have been unchanged for at least one year at the effective date; the effective date is the start of the month after next following receipt (§ 557b (3)).
  Example: index base 117.4, new index 121.8, base rent 800.00: 800.00 × 121.8 ÷ 117.4 = 829.9829… → **829.98**. Declaration received on 20 May 2027 → effective from **1 July 2027**.
  The new rent is computed from the index change, rounded HALF_UP to cents; the user can enter a lower amount, never a higher one.
- **Comparative rent:**
  - The declaration can be made at the earliest one year after the last increase took effect (§ 558 (1) sentence 2); the new rent takes effect at the earliest 15 months after the last increase.
  - Effective date: start of the third calendar month after receipt; consent deadline: end of the second calendar month after receipt (§ 558b (1), (2)).
    Example: declaration received on 10 March 2027 → consent deadline **31 May 2027**, effective from **1 June 2027**.
  - Capping limit (§ 558 (3)): the rent may not rise by more than 20 % (15 %) within three years; increases under §§ 559–560 are not counted.
    Example: rent three years before the effective date 700.00, current rent 760.00, limit 20 %: maximum 700.00 × 1.20 = 840.00, so the increase is at most **80.00** to 840.00.
  - The comparative rent itself (rent index) is not checked; the justification is required.
- **Deadline overview:** the page "Rent adjustments" lists leases with the next possible date, filterable by kind and property; leases with subsidized units are excluded with a hint (Q16).
- The rent term is created with the effective date (INDEX: when the increase is declared; COMPARATIVE_RENT: when consent is recorded); the charges from that date follow from item 2, including corrections if the effective date is in the past.
- Only the base rent changes; prepayments are adjusted separately (Phase 3, § 560).

## Implementation notes
- **Statuses:** DRAFT → DECLARED (comparative rent, awaiting consent) → EFFECTIVE, or REJECTED / CANCELLED. Index increases become EFFECTIVE when the receipt of the declaration is recorded; the new rent term starts on the effective date. The planned AGREED status is not needed: consent leads straight to EFFECTIVE.
- **Index base:** the first index increase uses the index base of the lease (month and value, entered in the lease dialog); every further one the new index of the last effective increase.
- **Last change** for the waiting periods is the start of the latest rent term that is not a modernization increase.
- **Capping limit:** base rent valid three years before the effective date (or the initial rent for younger leases) × (100 % + limit) plus modernization increases within the three years. The maximum is recalculated when the declaration is recorded.
- **Steps:** STEP terms are only allowed for stepped leases and at least one year after the previous term; stepped leases get no index or comparative increases.
- One open increase per lease; increases of subsidized housing are rejected (cost rent not supported).
- Demo data: fictitious index values (not the official Destatis figures), the index lease M-000002, the stepped lease M-000006 with two future steps.
- Pages: "Rent adjustments" (`/leases/adjustments`, overview and price index), rent increases section on the lease page, capping limit in the property dialog.

## Implementation plan
- **Backend (`tenancy`):** changesets for `price_index_value`, `rent_increase`, lease and property additions; `RentIncreaseRules` (pure date and amount logic with the examples above, unit-tested), `RentIncreaseService`; `LeaseChanged` event triggers charge regeneration.
- **API:** `/price-index` (list, upsert), `GET /rent-adjustments` (overview, paged), `/leases/{id}/rent-increases` (list, create), `/leases/{id}/rent-increases/{incId}` (update, declare, consent, reject, cancel); steps through the rent term endpoints of item 1.
- **Frontend:** overview page "Rent adjustments", increase dialog with live calculation and shown dates, steps editor in the lease dialog, price index settings page, increases section on the lease page; i18n en/de.
- **Tests:** rules tests with the examples above plus month ends (receipt on 31 January, on 31 December, leap year), steps validation, capping limit with an earlier increase under § 559 excluded; integration tests (rent term and charges created on consent, isolation, roles); Vitest; E2E: index increase for the demo index lease from the overview to the new charge.
- **Demo data:** one stepped lease with two future steps, one index lease with index values, one standard lease eligible for a comparative rent increase.

## Acceptance criteria
- [x] Stepped rents are charged from their dates without user action.
- [x] The overview shows the next possible date for index and comparative rent increases with correct dates.
- [x] Effective dates, consent deadlines, index rents and capping limits match the hand-calculated examples.
- [x] A recorded consent creates the rent term; charges follow automatically.
- [x] Invalid increases (too early, above the capping limit, above the index change) are rejected with a clear message.
- [x] A reader sees the overview but no actions (403 on changes).

## Not included
Letters for rent increases (Q19, Phase 4), modernization increases (§ 559, recorded manually as rent term), prepayment adjustments (§ 560, Phase 3), rent index data, rent cap for new leases (§ 556d), cost rent of subsidized housing, automatic import of index values.

## Open questions
Q16, Q17, Q18, Q19 – see `phase-2.md`.
