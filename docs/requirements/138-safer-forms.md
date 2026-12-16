# Feature: Safer and shorter forms

- **Phase:** 22 – One interface and global search, item 8
- **Status:** Approved (2026-12-02, phase 22); done

## Goal
Long forms are split into steps, and no form loses input without asking.

## Users and roles
All staff and portal users who edit data.

## Flow (main scenario)
1. **New lease as an assistant (decision 371):** four steps in the dialog – Property and units → Period and terms (use, rent type, notice, due date, dates) → Tenants (and guarantors) → Check (summary with all values, "Create lease"). "Back" keeps the input; on phones the dialog fills the screen. Editing an existing lease stays one form with sections.
2. **Other long forms:** forms that need to scroll at 800 px window height become assistants the same way when they create something; today these are "New lease", "New property" (with first building) and "Record sale". Edit forms stay single forms.
3. **Unsaved changes:** a dialog or page with changed input asks before it closes (Esc, click outside, "Cancel", navigation, closing the tab): "Discard changes?" with "Keep editing" (default) and "Discard". One mechanism for all forms.

## Edge cases and error cases
- **Saving fails in the last step:** the assistant stays on "Check", shows the message and marks the step with the field.
- **Session expired while editing:** the input stays in the dialog; after sign-in again the user can save.

## Data
None.

## Acceptance criteria
- [ ] New lease in four steps; validation per step; created lease identical to today's (E2E).
- [ ] Each of the three assistants has unit tests for step validation.
- [ ] Every form dialog with changes asks before closing (unit test of the shared guard over all dialogs; E2E for one dialog and one page).

## User documentation
- **Help:** "Leases › New lease" (steps, screenshots per step), "Properties", "Sales"; "Getting started › Forms" (the question before closing).
- **What's new:** "Step by step to a new lease; no lost input".

## Not included
- Drafts saved on the server.

## Open questions
None.

## Implementation plan
- `core/forms/unsaved-changes.ts`: `DirtyAware` interface, `MatDialog` close interception (`disableClose` + backdrop/Esc handler) and a route `canDeactivate` guard; `beforeunload` while dirty.
- `lease-form-dialog` split into `mat-stepper` steps (linear); same for property and sale.

## Implementation notes (2026-12-03)
- **New lease:** four steps in the dialog (step bar, "Next" checks the fields of the step, "Back", summary with rent total, "Create lease"); the steps are hidden, not removed, so fields keep server errors – a refused unit ("already leased") takes the user back to step 1. Editing stays one form.
- **Deviation:** "New property" fits the screen (only the hint below the capping limit scrolls) and "Record sale" was an assistant already (`sale-wizard.ts`), so both stay as they are.
- **Unsaved changes:** `core/forms/unsaved-changes.ts` – every dialog (except the confirmation itself) asks before Esc, a click beside it or a `mat-dialog-close` button closes it while a form in it is `ng-dirty`; no dialog registers. On pages only editing forms marked `data-unsaved` count (organization settings, letter layout, process template, portal profile, damage report, new request): a route guard added to all routes asks before leaving, `beforeunload` before closing the tab. Search and period forms are `data-unsaved-ignore`. The page check renders once first, because a form marked pristine just before a navigation still had its `ng-dirty` class.
- **Tests:** unit tests of the assistant and the guard; E2E tests that closed changed dialogs now confirm the question (leases, cost types, ownerships, subsidized housing); the help screenshot scripts use an `escape()` helper that confirms it.
