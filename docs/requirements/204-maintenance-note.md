# Feature: A clear statement about maintenance

- **Status:** Approved (2026-12-13); done

## Goal
- **Today:** the website offers support and changes "on time and material"; nothing says how much maintenance users can expect.
- **Afterwards (decision 581):** README, website, the "About" dialog and the help say that OpenTenancy is a hobby project: questions, bugs and requests are answered as time allows, without fixed response times, guaranteed maintenance or warranty. Individual help or custom changes remain possible on request, as far as time permits.

## Rules
- README: a note below the website link and a section "Support".
- Website, page "Support": description, lead and the card "Questions and custom changes" (de/en); the donation card stays until the donations are decided.
- "About" dialog: a row "Website" with https://opentenancy.org and the note as hint; the help chapter "Installation and operation" (section "Version, license and source") says the same.

## Tests
- `about-dialog.spec.ts`: website link and note.
- `help-content.spec.ts`, the website build (`check-site.mjs`).
