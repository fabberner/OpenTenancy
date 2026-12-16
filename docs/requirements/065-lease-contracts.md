# Feature: Lease contracts

- **Phase:** 11 – Jurisdictions and lease contracts, item 2
- **Status:** Done (2026-11-28)

## Goal
Today a lease is recorded after the contract was written elsewhere. Afterwards the management generates the lease contract from the data the application already has – parties, landlord, unit and building, rent, deposit, operating costs, term – also for draft and future leases, chooses optional clauses, describes the condition of the unit, previews and stores the contract as PDF on the lease. Each jurisdiction has its own template: Germany complete, Austria and Switzerland as framework.

## Users and roles
- Users with `LETTER_WRITE` and `PERSONAL_DATA_READ` (ADMIN, MANAGER, CLERK) generate contracts (Q14).
- ADMIN changes the contract templates (`TEMPLATE_DESIGN`, as all document templates).
- Every staff member sees the generated contracts (documents of the lease).

## Flow (main scenario)
1. On a lease (draft, future or active, not ended) the user clicks "Create lease contract".
2. **Wizard, step 1 – check:** the data the contract takes, with gaps marked: tenants with addresses, landlord (owners, represented by the organization, Q19), unit (rooms, area, floor, cellar/parking from the lease's units), start and term, rent components, deposit, allocable cost types and heating split of the property, bank account. Missing required data links to where it is entered ("The unit has no living area").
3. **Step 2 – clauses:** the template's optional clauses with a short explanation each (Q17); clauses that do not fit are not offered (e.g. cosmetic repairs without "renovated").
4. **Step 3 – condition and keys:** condition (renovated / partly / not renovated), free text, equipment (from the unit's components, editable), keys (number and kind) (Q18).
5. **Step 4 – attachments and language:** house rules, energy certificate, operating cost list, handover protocol (Q24); English translation for an English-speaking tenant (Q20).
6. **Preview** of the PDF with all clauses; "Create" stores it as a document of the lease, category `CONTRACT`, named "Lease contract <unit> <tenants> <date>.pdf", and offers download and sharing in the portal (after signing).
7. After signing the user clicks "Signed on …" on the contract; the lease's contract date is set if empty; the signed scan can be uploaded and replaces the unsigned PDF as the main contract document (the unsigned stays as version).

## Rules
- **Template choice:** by the property's jurisdiction (requirement 064) and the lease usage: residential DE, AT, CH; commercial leases are not offered (Q21).
- **Calculated content:** amounts, sums, rent per m², deposit instalments, index base, steps of stepped rent come from the backend (as all document templates, requirement 056). The template only shows.
- **Clause conditions** (examples): index clause if rent type INDEX; stepped rent clause with the rent terms as table if STEPPED; fixed-term clause if the lease has an end date (with the reason chosen in step 2); cosmetic repairs only if renovated; deposit clause with § 551 instalments in DE.
- **Warnings** reuse the existing ones (deposit above three rents, stepped rent steps less than one year apart) and do not block.
- **Versions:** generating again before signing creates a new version of the same document (Q23); after "signed" the button becomes "Create addendum" (opens the letter dialog).
- **Framework templates (AT, CH):** the same structure and variables with a notice box on the first page "No legally checked text for <country>. Insert your own clauses before use." (Q16). The wizard shows the same notice.

## Edge cases and error cases
- **Several units** in one lease (flat + parking): all listed in § 1; rent components per unit as recorded.
- **Several tenants and guarantors:** all tenants as parties; guarantors are not parties of the lease but get the surety clause and their own signature line if a surety deposit exists.
- **Owner is the organization itself** (decision 178): landlord = organization, no "represented by".
- **Several owners:** all named as landlords, represented by the organization.
- **No bank account** for the property: required data missing, the wizard stops at step 1.
- **Template broken** after an update (requirement 056): `TEMPLATE_BROKEN`, as for all document templates.
- **Lease ended:** no new contract; existing contracts stay.
- **Personal data:** the wizard shows only data the user may read; contact details need `PERSONAL_DATA_READ` – without it the user cannot generate a contract (message names the missing permission).

## Data
- Document type `LEASE_CONTRACT` (group CONTRACTS) with shipped templates `lease-contract.<jurisdiction>.<language>.html` (DE de, DE en translation, AT de, CH de).
- Template clauses: sections marked with `data-clause="<key>"`, `data-optional="true"`, `data-condition="<expression on the declared variables>"`; the template check (requirement 056) checks that every clause key is unique and every condition uses declared variables.
- Table `lease_contract`: lease, document, jurisdiction, language, template version (hash), chosen clauses (jsonb), condition (jsonb: state, text, equipment, keys), attachments (document IDs), `signed_on`, generated by/at; RLS, audit fields and trigger.
- New document category `HOUSE_RULES` (Q24).

## Implementation plan
- **Liquibase:** changeset for `lease_contract`, the category `HOUSE_RULES` in the check constraint; dev seed: a draft lease in Lindenhof with a generated contract.
- **Backend:**
  - `tenancy`: `LeaseContractService` (collects the data, checks required data, applies clause conditions, stores), `LeaseContractController` (`GET /leases/{id}/contract-draft` data + gaps + offered clauses, `POST /leases/{id}/contracts/preview`, `POST /leases/{id}/contracts`, `PUT /lease-contracts/{id}/signed`), `ContractData` builder per jurisdiction behind `LeaseContractLaw` (requirement 064 pattern);
  - `templates`: document type `LEASE_CONTRACT`, clause processing (remove unchosen or unmet clauses before rendering, number the remaining paragraphs), attachments appended to the PDF (PDFBox merge);
  - shipped templates: DE (German, English translation), AT and CH framework;
  - permissions `LETTER_WRITE` and `PERSONAL_DATA_READ`.
- **Frontend:** "Create lease contract" on the lease page (tab overview or documents), wizard with four steps and preview (as the sale wizard, own step navigation), "Signed on" action and status on the lease, template help in the template editor (clause markers).
- **Tests:** data builder with the reference example of `phase-11.md` (amounts, rent per m², deposit instalments); clause conditions (index, stepped, fixed term, renovated); framework notice for AT/CH; template check of clause markers; integration test generate → regenerate → sign; permissions; E2E: wizard on a draft lease, preview, create, document visible, signed; extracted text of the generated PDF checked against the expected paragraphs.

## Acceptance criteria
- [ ] Given the draft lease of the reference example, when the contract is created, then the PDF shows base rent 680.00 €, prepayments 140.00 € and 90.00 €, total 910.00 €, deposit 2,040.00 € in three instalments of 680.00 €, and the allocable cost types of Lindenhof.
- [ ] Given a lease with rent type INDEX, then the index clause with base month and value is included; given STEPPED, the steps are listed.
- [ ] Given condition "not renovated", then the cosmetic repairs clause is not offered.
- [ ] Given a property in Austria, then the Austrian framework template with its notice is used.
- [ ] Given missing required data, then the wizard names it and links to it, and nothing is generated.
- [ ] Given a signed contract, then the lease's contract date is set and "Create addendum" replaces "Create lease contract".
- [ ] Given a commercial lease, then "Create lease contract" is not offered.

## User documentation
- `leases.md#contract` (de/en): creating the lease contract, required data, clauses, condition, attachments, signing; screenshots of the wizard steps and the preview; "sample, not legal advice".
- `templates.md`: the contract template, clause markers, conditions.
- `jurisdictions.md`: contract templates per country.
- "What's new" entry.

## Implementation notes
- Changeset `0083`: table `lease_contract` (document, jurisdiction, language, translation, template hash, chosen clauses, condition, attachments, signed on, signed document; RLS, audit fields, audit parent `lease`), document category `HOUSE_RULES`.
- Backend (`tenancy`): `LeaseContractService` (draft with gaps and offered clauses, preview, create, sign), `LeaseContractRepository` (landlords as decision 213, tenants and guarantors with current address, units, allocable cost types with the property's keys, heating split, bank account, attachments), `LeaseContractData` (all amounts computed: total, base rent per m², deposit instalments, small repair limit of 8 % of the annual base rent), `LeaseContractClause`, `LeaseContractController` (`GET /leases/{id}/contract-draft`, `POST /leases/{id}/contracts/preview`, `POST /leases/{id}/contracts`, `PUT /leases/{id}/contracts/{contractId}/signed`).
- Templates: document types `LEASE_CONTRACT_DE`, `LEASE_CONTRACT_AT`, `LEASE_CONTRACT_CH` in the new group "Contracts"; texts `contract.*` in the message files (German and English); paragraphs numbered by CSS counters.
- Frontend: section "Lease contract" on the documents tab of residential leases that have not ended, wizard with four steps, preview in a new browser tab, "Signed on …", "Write addendum" after signing.
- Tests: `LeaseContractIntegrationTest` with the reference example (text of the PDF: 680.00, 140.00, 90.00, 910.00, 11.64 €/m², 2,040.00 in instalments of 680.00, small repairs 100.00 and 652.80), clause conditions, index rent, versions and signing, gaps and permissions, Austrian framework; `LeaseContractClauseTest`; Vitest for wizard and section; E2E `lease-contracts.spec.ts` on the demo draft lease of Deniz Yilmaz.
- **Deviations:**
  - One document type per jurisdiction instead of one type with a jurisdiction dimension; other countries have no template (gap `NO_TEMPLATE_FOR_COUNTRY`).
  - Clauses are an enum in code; the template shows them with plain conditions (`clauses.PETS`), because the restricted template language (ADR-027) allows no combined conditions or markers to parse. Combined conditions are computed flags (`statutoryIncrease`, `furtherAgreements`, `hasKeys` …).
  - Every generation stores a new document; the list marks older ones as "older version" (documents have no versions).
  - The bank account falls back to the organization's first account, as for statement letters; `NO_BANK_ACCOUNT` only when there is none at all.
  - The signed scan is uploaded as an ordinary document; the API can link it (`signedDocumentId`), the dialog only records the date.
  - The English translation is the same template rendered in English, appended to the German contract.
  - Parties appear with their display name ("Weber, Anna").
  - No demo contract in the dev data (PDFs are generated by the application); the demo draft lease of Deniz Yilmaz is used for trying it out.

## Not included
- Commercial lease contracts (Q21).
- Electronic signatures (Q22).
- Austrian and Swiss clause texts (Q16).
- Contracts for parking-only or garage-only leases as a separate short template (they use the residential template with fewer clauses; a short template is a later step).

## Open questions
See `phase-11.md`, Q14–Q24.
