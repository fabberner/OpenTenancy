# Feature: New design of the reports

- **Phase:** 15 – Website, quality and usability, item 4
- **Status:** Done (2026-11-29)

## Goal
- **Match the application:** the reports (`/reports`: letting, rents, costs, finances; requirement 068) look like the rest of the application and up to date, especially like the dashboard (decision 262).
- **No change in content:** the figures, filters and exports stay as they are.

## Users and roles
As today: everyone with access to the reports; owners see their charts in the portal (requirement 073), which get the same design.

## Flow (main scenario)
1. **Design draft first:**
   - I build the new design on the "letting" tab and take screenshots, light and dark, desktop and phone;
   - you approve it or ask for changes. **This is the one planned stop of the phase**, agreed with recommendation F6.
2. **After the approval,** all four tabs and the owner portal charts get the design:
   - **Filter bar** like the lists (requirement 043): property, period, comparison, as chips; kept in the URL as today.
   - **Key figures** on top as Material 3 cards with a trend against the previous period (e.g. vacancy rate, rent received, arrears).
   - **Charts:**
     - in cards with a title, a short explanation and the actions "Export PNG", "Export Excel/CSV" in a menu;
     - Chart.js themed from the application's colour tokens (one shared theme in `core/charts`), following light/dark mode;
     - grid lines, fonts and tooltips like Material;
     - the colours come from one checked palette (contrast in both modes).
   - **Tables** below the charts with the shared list styles (sorting, sticky header, number alignment, sums).
   - **Responsive:** cards in a grid, one column on phones.
   - **States:** loading skeletons instead of empty charts; "no data for this period" with a hint.

## Edge cases and error cases
- Long property names, many cost types (legend in the card, collapsible), periods without data, negative values (income and expenses).
- Print: the reports print cleanly (one card per section, no menus).

## Data
None; the report API stays unchanged.

## Acceptance criteria
- [ ] The design draft is approved before the other tabs are changed.
- [ ] All four tabs and the owner portal charts use the shared chart theme; no chart has its own colours.
- [ ] The charts follow the appearance without reloading.
- [ ] Unit tests for the chart theme; the existing E2E report tests pass; new screenshots of the help.
- [ ] The axe check of item 6 passes on the reports.

## User documentation
- "Reports" and "Portal owner" (de/en): new screenshots, texts where labels change.
- "What's new" entry.

## Not included
New reports or figures; a dashboard editor.

## Implementation notes (2026-11-29)
- The design draft (letting tab) was approved by the owner on 2026-11-29 ("Passt so").
- **Palette:** the previous eight series colours failed the colour-vision check (olive and red, ΔE 1.4 for deuteranopia). They were replaced by a validated categorical palette in fixed order, with its own step per mode (worst adjacent CVD ΔE 9.1 light / 8.4 dark, normal vision ≥ 19). Four light slots are below 3:1 on the surface, so every chart keeps its table view, legend and tooltips.
- **Reserved colours:** payment states use their own status colours (`--pm-status-*`), never series colours. "Other" folds use the neutral colour, and the result line uses the text colour (`ink`). Charts never repeat a colour: more than seven groups are folded into "Other …" (`foldSeries`, sorted by absolute size so expenses below the axis count correctly).
- **Charts:**
  - lines have straight segments, because smoothing overshot the values;
  - counts have whole ticks;
  - the legend shows from two series on, and a page can switch it off where it shows its own (the rent matrix status legend);
  - a loading placeholder is shown while the data load.
- **Key figures of costs** use the last complete calendar year (the current year has only some months) and compare it with the year before.
- **Filter bar:** chips (property, owner, period with quick choices and a custom month range). The URL parameters are unchanged.
- The colours also changed on the dashboard and in the owner portal (one palette). The affected help and website screenshots were regenerated.
