# Feature: Row actions and the wording of buttons

- **Phase:** 40 – One page structure, item 3
- **Status:** Approved 2026-12-09 (decisions 567–568; review proposals C5, D1); done

## Goal
Rows of every table offer their actions the same way, and buttons that do the same thing have the same kind of name.

## Users and roles
All staff, tenants and owners.

## Flow (main scenario)
1. **Row actions (decision 567):** `pm-row-actions` takes a list of actions; the most frequent one (marked `primary`) is an icon button with tooltip, all others are in the "⋮" menu; Delete and Discard only in the menu. Tasks (done; edit and discard in the menu), contact documents (preview; mail, edit, delete in the menu), units (edit; delete in the menu), users (roles; deactivate in the menu), invitations (menu with resend and withdraw) and all other tables move to it. Phone cards show the same.
2. **Wording (decision 568):** the labels in `de.json` and `en.json` follow one rule:
   - **New …** (Neue/r/s …): main action in the page header, creates a record of its own.
   - **Add …** (… hinzufügen): in a section, attaches something to the current record.
   - **Record …** (… erfassen): captures an event or a receipt (payment, bill, meter reading, termination, deposit).
   - **Create** (erstellen) only for generated files ("Create PDF"); "anlegen" goes.
   - Buttons are verbs in the infinitive: "Export" (Exportieren), "Import" (Importieren); "+ Change" (persons of a lease) becomes "Change".
   - Dialog titles repeat the button that opened them.

## Edge cases and error cases
- **Rows with one action only:** the icon, no menu.

## Data
None.

## Acceptance criteria
- [ ] Source test: no table row with more than one icon button outside `pm-row-actions`.
- [ ] Unit test over `de.json`: no button label with "anlegen"; "erstellen" only with "PDF"/"Datei"; labels of the keys `*.add`, `*.new`, `*.record` follow the rule (list of justified exceptions).

## User documentation
- **Help:** every chapter that quotes a changed label (UI labels are quoted exactly); screenshots.
- **What's new:** with requirement 192.

## Not included
- Texts other than buttons and dialog titles.

## Open questions
None.

## Implementation plan
- `core/list/row-actions.ts`; move table by table.
- Wording: one commit with the changes of `de.json`/`en.json`, the help chapters and the E2E tests that select by label.

## Implementation notes (2026-12-09)
- **Row actions:**
  - In 23 table cells with several icon buttons the first non-destructive action stays an icon. The others – with their conditions – moved into a "⋮" menu of the cell; the tooltip became the menu text. Done by a script, tasks and templates by hand.
  - Each cell declares its menu itself: menu items must belong to a menu of their own template.
  - The document rows keep the two sharing toggles (tenants, owners), because they show a state.
  - The unit tests find entries in menus through `testing/menu-items.ts` (`findWithMenus`).
- **Deviation:** no `pm-row-actions` component and no source test of it, for the same reason as the "More" menu of requirement 192.
- **Wording:**
  - 21 labels changed in German, 11 in English, e.g. "Neue Kostenart", "Zähler hinzufügen", "Neuer Termin", "Neues Ticket", "Exportieren".
  - "erstellen" stays for generated documents and files (confirmation, contract, house rules, key receipt, file, statement, proposals).
  - Help chapters quote the new labels.
  - The rules test refuses short German labels ending in "anlegen". Exceptions with reasons: sentences that name more than one action, the setup step, the submit buttons of the lease and user forms.

## Amendment (phase 42, requirement 225, decisions 649–650)
- "erstellen" is allowed in button labels that name a generated file or document: "PDF", "Datei" and the fixed list "Vorschläge", "Abrechnung", "Bestätigung", "Mietvertrag", "Hausordnung", "Schlüsselquittung", "Information", "Berichte"; the bare confirm buttons `contracts.wizard.create` and `ownerReports.createConfirm` are exceptions.
- The rules test (`core/interface-rules.spec.ts`) now also checks "erstellen" and the keys: `*.new` starts with "Neu", `*.record` ends with "erfassen", `*.add` is "Neue/r/s …", "… hinzufügen" or "… erfassen"; the exceptions name their reason.
- "Manuelle Sollstellung" became "Sollstellung erfassen" / "Record charge", "Eigene Aufgabe" became "Aufgabe hinzufügen" / "Add task".
