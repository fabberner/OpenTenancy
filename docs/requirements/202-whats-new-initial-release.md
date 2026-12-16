# Feature: "What's new" starts with the initial release

- **Status:** Approved (2026-12-12); done

## Goal
- **Today:** "What's new" (help chapter `whats-new.md`, also the website page) lists 110 entries since the first phases, many of them small improvements and fixes.
- **Afterwards (decision 579):** the state of development up to 12 December 2026 is one entry, "Initial release (2026.12.0-alpha.13)", summarising what the application does in ten areas; from then on "What's new" lists new features and noticeable changes only, never bug fixes.

## Rules
- The entry names the version of the release, as `release.yml` requires; its notes are this section.
- A pull request that only fixes bugs adds no "What's new" entry; it still updates the help where a described behaviour changes (`no-docs` only without visible change).
- The earlier entries stay in the git history.

## Tests
- `help-content.spec.ts` (anchors in both languages, order of the dated entries, links), `website/scripts/whats-new.test.mjs` (same sections in both languages), the website build.
