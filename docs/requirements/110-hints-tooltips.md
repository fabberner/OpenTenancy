# Feature: Short field hints and tooltips

- **Phase:** 19 – Design and usability, item 3
- **Status:** Implemented (2026-12-01); done

## Goal
- **Today:** many fields carry long hints below them. Of 204 hint texts, 99 have more than 80 characters, for example „Ab diesem Monat wird die Miete gestellt; frühere Monate bestehender Verträge nicht. Leer: ab Beginn jedes Vertrags.“ They push the fields apart unevenly. Icon buttons have tooltips only in some places.
- **Afterwards:**
  - **Fields:** hints are short, at most about 60 characters. The full explanation sits behind an info icon at the end of the field.
  - **Buttons:** every icon button without a visible label shows a tooltip.

## Users and roles
All users; no permission changes.

## Flow
1. **Field with a long hint:**
   - Below the field remains a short hint (or none).
   - At the end of the field an info button (`info` icon) shows the full text as a tooltip, on hover, on keyboard focus and on tap.
   - The full text is also linked to the field with `aria-describedby`, so screen readers read it with the field.
2. **Field with a short hint:** unchanged.
3. **Icon buttons:** every `matIconButton` without visible text gets `matTooltip` with the same text as its `aria-label`.
4. **Other tooltips where they help (Q-T1):**
   - truncated texts in tables (full text in the tooltip);
   - status chips (what the status means);
   - disabled buttons (why they are disabled, if the reason is known).

## Edge cases and error cases
- **Touch:** Material tooltips open by long press. The info button therefore opens the tooltip on a normal tap, using a small directive that calls `show()` on click.
- **Errors:**
  - Validation messages (`mat-error`) are not shortened or moved; they keep priority over the hint.
  - The info button stays reachable while an error is shown.
- **Texts in both languages:** the short hint and the full text are two Transloco keys (`…hint` and `…info`); the language test checks that both exist in `en.json` and `de.json`.

## Data
None.

## Acceptance criteria
- [ ] No hint below a field is longer than 80 characters (unit test over `en.json` and `de.json`, keys `*hint*`, with an explicit list of exceptions for hints in dialogs that are not below a field).
- [ ] Each long explanation is reachable by hover, keyboard and tap, and read by screen readers.
- [ ] Every icon button without text has a tooltip (unit test scanning the templates: `matIconButton` without `matTooltip` fails).
- [ ] axe tests green.

## User documentation
- **Help:** none changes in substance; the help keeps the full explanations. Screenshots are taken with item 1.
- **What's new:** "Shorter field hints, tooltips" (one entry together with item 1).

## Not included
- A rewrite of the texts' content; the shortening keeps the meaning.
- Tooltips on every text link.

## Open questions
Q-T1, see `phase-19.md`.

## Implementation plan
- **Component:** `pm-field-info` (info button with tooltip, tap support and `aria-describedby`), used as `matSuffix`.
- **Texts:** a script lists all hint keys over 80 characters. Each one is split into a short hint and an `…info` text (both languages), and the template is adapted. Around 99 keys, done per page area.
- **Tests:** template scan test for icon buttons; length test for hints; unit test for the component (tap shows the tooltip, `aria-describedby` set).

## Implementation notes (2026-12-01)
- **Scope found:** the 99 long "hint" texts of the plan include paragraphs that are not below a field. Below fields (`mat-hint`) 65 hints are used; 14 were longer than 80 characters. 8 got a short hint plus `pm-field-info` with the full text (`…Info` keys), 6 only a shorter wording.
- **`pm-field-info`:** info button as `matSuffix`, tooltip on hover, focus and tap (`toggle()` on click), `aria-label` "More about …"; the tooltip describes the button for screen readers (Material's `aria-describedby` on the button, not on the field – deviation, the text is one Tab away).
- **Icon buttons:** 63 icon buttons without tooltip got one with the text of their `aria-label`.
- **Tests:** `hints.spec.ts` scans all templates – hints below fields ≤ 80 characters in both languages, every info text in both languages, every icon button with a tooltip; `field-info.spec.ts`.
- **Not done (deviation from decision 330):** tooltips on status chips, truncated table texts and disabled buttons. The chips are page-specific without explanations of the statuses; they need their texts first and stay for a later item.
