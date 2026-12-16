# Feature: New layout of the utility statement

- **Phase:** 13 – Statements, users and developer documentation, item 2
- **Status:** Approved (2026-11-28), from the mock-up shown in the conversation of 2026-11-28 (decision 244); done

## Goal
- **Understandable on page one:** tenants understand their utility statement without asking. The result is on page one: how much, by when, where to.
- **Checkable:** every position can be checked with a calculator.
- **Self-contained pages:** heating and the tax certificate (§ 35a EStG) have pages of their own.

## Users and roles
- **Tenants** receive the letter: by post, by email, or in the portal.
- **Staff** generate it as today: requirement 015, sending 038.
- **Administrators** change the template (`TEMPLATE_DESIGN`, requirement 056).

## Flow (main scenario)
The statement letter of a lease becomes four parts, built from the template `UTILITY_STATEMENT` (de/en):

1. **Page 1 – letter and result:**
   - letterhead (letter layout) and address;
   - title "Ihre Nebenkostenabrechnung 2026", period, property;
   - **result box:**
     - "Nachzahlung" in the payment colour or "Guthaben" in green, with the large amount;
     - "bitte bis zum … überweisen" (back payment) or "wir überweisen bis zum … auf Ihr Konto IBAN …" (credit);
     - beside it: your costs, your prepayments, the result, last year's costs;
   - **one sentence on the change:** "Ihre Kosten waren um 4,1 % höher als im Vorjahr, vor allem durch …" names the position with the largest change in euros. There is no sentence without a previous final statement;
   - payment details as a table: recipient, IBAN, reference;
   - new prepayment: previous and new amount, as a table (requirement 015, "New prepayment"), with one sentence how it was calculated;
   - greeting and table of contents.
2. **Page 2 – operating costs:**
   - one row per position (requirement 074) with: position and key in words, costs of the building, shares of the building, your shares, **your amount** (highlighted column), previous year;
   - positions combining cost types show them as small print;
   - changes against the previous year from 3 % (setting, requirement 076) are marked;
   - the sum;
   - "What the keys mean": one sentence per key used, with the tenant's own numbers;
   - "Your data in this statement": area, persons, lease period in the period.
3. **Page 3 – heating and hot water** (only if the statement has heating costs):
   - the costs of the system (fuel with kWh, maintenance, electricity, metering);
   - the hot water share (§ 9 HeizkostenV);
   - **two boxes, heating and hot water:** share by area and by consumption, each as a formula "costs ÷ total × yours";
   - the CO₂ split (requirement 041) in one sentence and a line;
   - the tenant's meters with start, end and consumption;
   - § 12 note.

   If a metering service settled heating, the page shows its amount and refers to its attached statement.
4. **Page 4 – tax certificate and explanations:**
   - § 35a: household services and craftsmen's services in two boxes with their sums;
   - "Good to know": period, prepayments as charged, inspection of receipts, objections with the tenant's own deadline (§ 556 (3) BGB, Germany only);
   - contact: the responsible person, phone and email of the organization, and the portal.

## Rules
- **Data:** the template receives computed data only (ADR-027): positions with their lines, keys with explanation sentences, the result, the previous year per position, the heating page data, the § 35a groups, the deadlines.
- **Previous year:** the last final statement of the same lease covering the period one year earlier. If the lease is newer, there is no previous year column, and a "–" is shown.
- **Due date of a back payment:** the date of the letter plus 30 days (as today's text), shown as a date.
- **Credit payout:** to the IBAN of the tenant if recorded, otherwise "Bitte teilen Sie uns Ihre Bankverbindung mit".
- **Jurisdiction:** the § 35a page, the HeizkostenV references and the objection deadline appear only for Germany. Other jurisdictions get pages 1–3 without legal references.
- **Language:** de and en templates with the same structure; the tenant's correspondence language as today.
- **Organizations that changed the old template** keep their version, because changed templates are not replaced (requirement 056). The template list shows "a new shipped version is available" with a compare view (existing editor function).

## Edge cases and error cases
- **Lease ended during the period:** "Mietzeit im Abrechnungszeitraum" shows the dates and days, and the keys use them.
- **Zero result:** the box says "Ausgeglichen – keine Zahlung nötig".
- **Very many positions** (over 20): page 2 continues on a second page, with the header repeated.
- **No heating costs:** page 3 is left out and the numbering adapts.
- **No labour costs:** page 4 shows only the explanations.

## Data
No table change apart from requirement 074. Template variables are documented in the template editor (variable descriptions).

## Implementation plan
- **Backend:**
  - `StatementLetterData` (computes everything above, including the previous year and the change sentence);
  - new shipped templates `utility-statement-de.html` / `-en.html` with print CSS for A4 (page breaks, repeated table headers);
  - variable descriptions.
- **Frontend:** no new screens; the template list shows the new version.
- **Tests:**
  - integration test with the layout example: the PDF text contains "196,68 €" (see the implementation notes), "16.03.2027" (letter date 14.02.2027 + 30 days), the position "Wasser und Abwasser 469,28 €", the heating total "1.487,00 €", § 35a "475,20 €" and "68,33 €";
  - change sentence with the largest change;
  - credit wording;
  - no previous year;
  - no heating;
  - Austrian lease without § 35a;
  - English template;
  - screenshot test of the help pages.
- **Demo data:** the history changeset (requirement 068) provides final statements 2025 for the previous year column.

## Acceptance criteria
- [ ] Given the layout example, when the statement letter is generated, then page 1 shows the back payment 196,68 € (see the implementation notes), the due date, the payment table and the new prepayment 287,00 €.
- [ ] Given a previous final statement, then page 2 shows the previous year per position and marks changes from 3 %.
- [ ] Given a credit, then the box is green and names the tenant's IBAN or asks for it.
- [ ] Given a lease in Austria, then the letter has no § 35a page and no German legal references.
- [ ] Given an organization with a changed old template, then their template is kept and the new version is offered.
- [ ] The PDF prints on A4 portrait without cut tables.

## User documentation
- **Help:**
  - `utility-statements.md#send` with the four pages explained, and new screenshots of each page (de/en) generated from the demo data;
  - `templates.md` (new version of the template).
- "What's new" with a picture of page 1.

## Not included
- An interactive statement in the portal (the PDF stays the document), QR payment codes (GiroCode). GiroCode is noted for later.

## Implementation notes
- **Backend:**
  - `StatementLetterData` computes the content of the four pages from the stored statement lines (with their position snapshot of requirement 074), the previous year, the run's heating steps, the heating bills, the lease's heating and hot water meters, the current prepayments and the contact; `StatementLetters` merges it with the variables of the old layout, which stay for changed templates.
  - Previous year: the latest version of the lease's statement in the final run of the property starting one year earlier (`StatementRepository.previousYear`), compared by position name.
  - Contact: the responsible person of the property (name and email), otherwise the reply address of the organization; the portal is named only if a tenant of the lease has an active portal account. Phone numbers are not shown: neither users nor organizations have one.
  - New prepayment: previous and new amount; with separate heating prepayments split as `PrepaymentAdjustment` will apply it (new `current` and `split`).
  - § 35a: household services are the labour costs of the cost types street cleaning and waste, building cleaning, garden, caretaker and laundry (BetrKV 08, 09, 10, 14, 16); all other labour costs count as craftsmen's services.
  - Objection deadline: the end of the twelfth month after the letter date (§ 556 (3) BGB), Germany only.
  - Shipped template `utility-statement.html` rewritten (page breaks, repeated table header, A4); texts `statement.layout.*` (de/en); variable descriptions for the editor. The PDF font has no subscript two, so the letter writes "CO2".
- **Tests:** `StatementLetterLayoutIntegrationTest` renders the layout example (four pages, result, previous year and change sentence, position rows, heating formulas, § 35a groups, objection deadline), credit with and without IBAN, balanced, without heating outside Germany, English; `StatementSendingIntegrationTest` checks the minimum content in the new layout.
- **Help pictures:** generated from the layout example with `./gradlew integrationTest --tests '*StatementLetterLayoutIntegrationTest' -DstatementLetterImages=../frontend/public/help-content/images` (PDF pages rendered as PNG), not from the demo data: the browser-based screenshot tool cannot show PDF pages.
- **Deviations:**
  - The layout example's amounts follow the rounding of requirement 074: "Wasser und Abwasser" 469.28 € (not 469.29 €), operating costs 1,949.68 €, costs 3,436.68 € and the additional payment **196.68 €** (not 196.69 €). Heating 1,487.00 € and § 35a 475.20 € / 68.33 € are as in the mock-up.
  - The change sentence names the position with the largest change in euros ("vor allem bei der Position „Heizung und Warmwasser“"), not a cause such as gas prices, which the application does not know.
  - Changes against the previous year are marked from 3 % (constant until requirement 076 makes it a setting).
  - The demo data has final statements of two and three years ago without lines: a run of last year shows the previous year's total and the change sentence, the rows show "–".
