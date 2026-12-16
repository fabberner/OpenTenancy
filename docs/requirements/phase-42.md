# Phase 42 – Planned, not built (phase run)

- **Status:** Approved 2026-12-15 (decisions 601–653).
- **Procedure:** phase run; one branch and one PR per item, merged when the local checks are green; at the end a report with links to all PRs.
- **Scope:** An audit on 2026-12-15 compared requirements 001–211, the ADRs and the phase plans with the code and found 87 sub-tasks that were planned but never built or only partly built. The owner decided to build all of them. The list with weight and source is the audit sheet (rows L1–L87); each row belongs to exactly one item below.

## Items and order
| # | Item | Requirement | Gaps |
|---|---|---|---|
| 1 | Statements and taxes | 213 (`213-statement-gaps.md`) | L2, L7, L17, L18, L39 |
| 2 | Payments, dunning, deposits, loans, reports | 214 (`214-money-gaps.md`) | L8, L19, L20, L32, L33, L40, L58 |
| 3 | Owners and WEG | 215 (`215-owner-gaps.md`) | L1, L51, L53, L71 |
| 4 | Appointments and key register | 216 (`216-calendar-key-gaps.md`) | L3, L4, L5, L42, L43, L44, L75 |
| 5 | Templates, letters and bulk runs | 217 (`217-template-letter-gaps.md`) | L6, L9, L38, L41, L54, L55, L62, L68, L69 |
| 6 | Mailboxes, correspondence and Paperless | 218 (`218-mail-gaps.md`) | L24, L25, L26, L27, L46, L47, L48 |
| 7 | Documents, pictures, confirmations, portal | 219 (`219-document-gaps.md`) | L10, L11, L12, L45, L57 |
| 8 | Tenant requests and meter readings | 220 (`220-request-gaps.md`) | L28, L29, L30, L31, L56 |
| 9 | Lists, filters and small interface promises | 221 (`221-list-gaps.md`) | L16, L21, L22, L23, L34, L59, L60, L61 |
| 10 | Processes, setup, import, rent steps | 222 (`222-process-setup-gaps.md`) | L15, L49, L50, L52 |
| 11 | Desktop, apps, security and operation | 223 (`223-operation-gaps.md`) | L13, L14, L35, L36, L37, L63, L64, L65, L66 |
| 12 | Help, screenshots and website | 224 (`224-help-gaps.md`) | L67, L70, L72, L73, L74, L76, L77 |
| 13 | Tests, demo data and documentation | 225 (`225-test-doc-gaps.md`) | L78–L87 |

Item 13 goes last: its status corrections (L87) are only true once the other items are merged, so L87 is its final commit.

## Found while planning
Defects that the plans fix in passing (no new scope, but worth knowing):
- The depreciation of a property sold during the year goes entirely to the buyer, computed from the seller's purchase price; modernization keeps being depreciated for the seller after the sale (item 1, L7).
- A broken dunning template leaves a fee charge without a letter (`DunningService.approve`; item 5, L41).
- The template types "Backup problem" and "Backup solved" have no names, so the template list shows the raw key (item 5, L68).
- The key type dialog drops existing building or unit links of locks when saved (item 4, L43).
- After the app was closed, the offline walk-through cannot be reached on Android either (item 11, L35).
- Deleting a property removes its appointments silently; deleting a unit, lease, inspection or handover leaves them planned without a link (item 4).

## Stop points
- Item 11, L35 (iOS offline): a spike first; if it fails, the fallback of Q223.1 applies without asking again.
- Item 13, L78: if the performance test of the audit trigger fails, that is reported as a finding, not fixed here.

## Decisions taken on 2026-12-15
All open questions were answered as recommended.

| # | Item | Question | Decision |
|---|---|---|---|
| 601 | 1 | Q213.1 | Depreciation in the year of a sale: the seller counts every month owned on at least one day, the month of transfer included; the buyer from the month of transfer (§ 7 (1) sentence 4 EStG, R 7.4 (8) EStR). |
| 602 | 1 | Q213.2 | A buyer from a recorded sale gets no depreciation from the seller's building data, with a hint; heirs entered by hand continue (§ 11d EStDV); depreciation data per owner later. |
| 603 | 1 | Q213.3 | Missing boundary meter readings and a missing fuel stock are errors that block step 2 until fixed or accepted with a note; after acceptance the calculation runs as today. |
| 604 | 1 | Q213.4 | A reading counts as missing when the nearest real reading is more than 7 days away. |
| 605 | 2 | Q214.1 | Only open incoming payments can be split, into 2–10 parts, onto leases and WEG unit accounts; the parts add up exactly. |
| 606 | 2 | Q214.2 | In "All payments" a split payment stays one row with status "Split" and its parts as a hint; the accounts show the parts. |
| 607 | 2 | Q214.3 | Annuity loans warn whenever debt remains at the end of the fixed interest (with the amount) and show an error notice when the plan never repays the loan. |
| 608 | 2 | Q214.4 | A deposit lowered below what was paid keeps today's correction (credit); refunds stay with the deposit settlement. |
| 609 | 2 | Q214.5 | Report comparison: 1–3 earlier years as dashed lines in the monthly charts and the previous year's value under the key figures; not in the export. |
| 610 | 3 | Q215.1 | Meeting invitations go only to the marked recipient of a unit, if one is marked. |
| 611 | 3 | Q215.2 | Written-resolution proposals keep going to every owner. |
| 612 | 3 | Q215.3 | The missing-budget task is listed from 1 December, due 31 December, and stays open until next year's budget is activated; a draft is not enough. |
| 613 | 3 | Q215.4 | Dunning letters of unit accounts are addressed to the owner (or the marked recipient), no longer to the property (`DunningService.java:484`); added to requirement 215. |
| 614 | 4 | Q216.1 | Deleting an object cancels its upcoming appointments after confirmation and tells invited contacts; past ones are kept; a property's appointments go with the property. |
| 615 | 4 | Q216.2 | Planning an appointment from a lease or handover protocol prefills the current tenants; they can be removed. |
| 616 | 4 | Q216.3 | The move-out step "Return keys" is optional and completes itself when the last key of the lease is returned. |
| 617 | 5 | Q217.1 | An access code letter for a tenant without an address of their own uses the unit address of their one current lease; refused only when there is neither. |
| 618 | 5 | Q217.2 | A template check whose test render exceeds 10 s is a warning when saving; the preview shows the error. |
| 619 | 6 | Q218.1 | The contact filter of the correspondence includes letters and emails of leases where the contact is a tenant. |
| 620 | 6 | Q218.2 | Taking over several emails opens the dialog once per email in turn, each prefilled from its sender, with Skip and Cancel. |
| 621 | 6 | Q218.3 | An email taken over twice offers "Open entry"; a second copy stays possible. |
| 622 | 6 | Q218.4 | Forward includes the original attachments, each removable. |
| 623 | 6 | Q218.5 | The E2E tests get a GreenMail container (Apache 2.0) in the local Compose stack. |
| 624 | 6 | Q218.6 | With the shared mailbox chosen as sender, all emails of the organization's outbox go through it; backup emails of the installation stay on the installation's server. |
| 625 | 6 | Q218.7 | A shared mailbox that cannot send has no fallback; emails are retried and reported as today, the overview names the mailbox. |
| 626 | 6 | Q218.8 | No copy of the application's emails in the mailbox's "Sent" folder. |
| 627 | 7 | Q219.1 | A document that already belongs to a bill shows "Belongs to bill …" with a link instead of "Record as bill". |
| 628 | 7 | Q219.2 | A lease contract is a lease document with category CONTRACT or a contract of the lease contract wizard; SEPA mandate forms are excluded. |
| 629 | 7 | Q219.3 | "Send a request" in the portal documents prefills the type "Other request" and the text "Regarding <subject> of <date>: ". |
| 630 | 8 | Q220.1 | The sublease surcharge note is stored with the permission and printed in the permission letter (§ 553 (2) BGB). |
| 631 | 8 | Q220.2 | The surcharge uses the existing rent component SUBLETTING_SURCHARGE. |
| 632 | 8 | Q220.3 | The 14-day registration deadline is shown for a move-in only. |
| 633 | 9 | Q221.1 | Every chip that shows a status from the API gets an explanation tooltip. |
| 634 | 9 | Q221.2 | A letter's status filter is the delivery status of email letters (Queued, Sent, Failed); post letters drop out when a status is chosen. |
| 635 | 9 | Q221.3 | The inspection plan's "Responsible" filter offers users only. |
| 636 | 9 | Q221.4 | The pinned note text in list tooltips is shown only with PERSONAL_DATA_READ; others see the count. |
| 637 | 9 | Q221.5 | A process belongs to a user for the assignee filter when an open or waiting step is assigned to them. |
| 638 | 10 | Q222.1 | Switching off a standard template in the setup assistant switches off both language versions. |
| 639 | 10 | Q222.2 | Hiding the setup card finishes the setup; the assistant stays under Settings › Organization. |
| 640 | 10 | Q222.3 | The workbook import keeps its contact rule (same email, else same name); the check names every match. |
| 641 | 10 | Q222.4 | A prepayment adjustment carries over to later rent steps whose prepayments equal the replaced ones. |
| 642 | 10 | Q222.5 | The lease dialog shows rent steps that already took effect read-only; they change with "Change rent" as today. |
| 643 | 11 | Q223.1 | iOS offline: a spike for a stored offline page first; if it fails, the help says that on iPhone and iPad a walk-through continues offline only while the app stays open and points to the web app. Android and the web app get "Site inspections on this device". |
| 644 | 11 | Q223.2 | The desktop app offers "Restore from backup" only when the database does not start; the log file is named in every case. |
| 645 | 11 | Q223.3 | Enter on the local login: no new details from the owner; a browser and page matrix is run and the item is closed with the recorded result if nothing fails. |
| 646 | 11 | Q223.4 | The restore-test warning moves from 35 to 36 days ("more than five weeks"). |
| 647 | 12 | Q224.1 | The sentence "applies to properties in Germany" goes into chapters that cite German law (17 plus the portal statement chapter); GDPR-only chapters stay; a test keeps the rule. |
| 648 | 12 | Q224.2 | The website gets a "Contribute" card with the CLA now. |
| 649 | 13 | Q225.1 | "erstellen" is allowed in labels for a fixed list of generated documents; requirement 194 is amended. |
| 650 | 13 | Q225.2 | "Manuelle Sollstellung" becomes "Sollstellung erfassen"/"Record charge", "Eigene Aufgabe" becomes "Aufgabe hinzufügen"/"Add task". |
| 651 | 13 | Q225.3 | The valid demo WBS goes to "Wohnung 1" of "Altbau Gartenstraße"; WE 02 keeps its warning. |
| 652 | 13 | Q225.4 | ADR-062 and the roadmap are amended to what was built instead of building stylelint and a row-actions component. |
| 653 | 13 | Q225.5 | The iPad is tested in the Xcode iPad simulator and requirement 153 is closed with that result. |

## Open questions
All answered on 2026-12-15.
