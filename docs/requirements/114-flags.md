# Feature: Flags next to languages, nationalities and countries

- **Phase:** 19 – Design and usability, item 7
- **Status:** Implemented (2026-12-01); done

## Goal
- **Today:** languages, nationalities and countries are plain text in selections and lists.
- **Afterwards:** each entry shows its flag before the name, so entries are found faster.

## Users and roles
All users; no permission changes.

## Flow
1. **Where:**
   - **Selections:** contact form (nationality, correspondence language), property and address forms (country), the language of document templates and letters, the language menu in the toolbar and the portal.
   - **Display:** contact detail (nationality, language), property detail (country), template lists (language), the language of a letter or dispatch.
2. **What is shown:** a small flag (4:3, 20 × 15 px, rounded 2 px, thin border so white flags stay visible on light backgrounds) before the name. The flag is decoration (`alt=""`); the name stays the text.
3. **Languages:**
   - A language has no flag of its own; the flag of a country stands for it (Q-F1).
   - Recommendation: German → Germany, English → United Kingdom.
   - Future languages get a country in the language list.

## Edge cases and error cases
- **No flag:**
  - Codes without a flag (unknown, "stateless", historic codes) show an empty placeholder of the same width, so names stay aligned.
  - Missing files are a test failure, not a broken image.
- **Dark mode:** the border uses `outline-variant`.
- **Data protection (GDPR):**
  - The flags are bundled in the application (SVG files from the `flag-icons` package, MIT license, license check and notice).
  - No CDN requests.
  - Only the flags of codes the application uses are copied: the ISO 3166-1 list of nationalities and countries, about 250 small files loaded on demand as images. No icon font, so nothing is loaded at start.

## Data
None (the codes exist already: ISO 3166-1 alpha-2 for nationality and country, language codes for languages).

## Acceptance criteria
- [ ] The selections and displays listed show the flag before the name, in light and dark mode.
- [ ] For every country code of the nationality and country selection there is a flag file (unit test).
- [ ] No request leaves the application's origin (existing E2E check of external requests).
- [ ] License check green; the third-party notices list `flag-icons`.

## User documentation
- **Help:** screenshots of the contact form and detail change with item 1; no text change.
- **What's new:** "Flags" (short, together with item 1).

## Not included
- Flags in PDF letters.
- Choosing a country per language by the user.

## Open questions
Q-F1, see `phase-19.md`.

## Implementation plan
- **Dependency:** `flag-icons` as a dev dependency; an `angular.json` asset glob copies `flags/4x3/*.svg` to `assets/flags/`. The licenses are regenerated.
- **Component:** `pm-flag` (`code` input, language→country map in `core/i18n/languages.ts`). It is used in `mat-option` and in display templates through a `pm-country` / `pm-language` pipe or component that renders flag plus name.
- **Tests:** unit tests (mapping, placeholder, file existence for all codes); the axe test unchanged.

## Implementation notes (2026-12-01)
- **Files:** the 4:3 SVGs of `flag-icons` 7.6 (MIT) are copied by an asset glob of `angular.json` to `flags/` (271 files, 2.6 MB in the build, loaded lazily only when shown). All 249 country codes of the backend (`Locale.getISOCountries()`) have a flag (unit test).
- **Component:** `pm-flag` (`core/i18n/flag.ts`) with `country` or `language` input; decorative (`alt=""`), with a thin outline for white flags in light mode.
- **Places:** language menu (staff and portal), contact form (nationality with the flag also in the closed field, correspondence language), address country, contact page (nationality now as flag and country name instead of the code, language), organization settings, letter templates (dialog and list), document templates, users list, selection lists (country), property page (foreign country).
- **What's new:** an entry of its own now ("Flags"); the plan bundled it with the new look of item 1, which waits for the approval of the design.
