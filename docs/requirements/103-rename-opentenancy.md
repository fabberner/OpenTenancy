# Feature: The product is called OpenTenancy

- **Phase:** 18 – Identity and publication, item 2
- **Status:** Approved (2026-11-30); done
- **Superseded in part:** the transfer to `opentenancy/opentenancy`: the repository is `fabberner/OpenTenancy` (requirement 201, decision 578).

## Goal
- **Today:** the product is called "Property Manager" (German UI: „Hausverwaltung"), a generic name that can be neither found nor protected (decision 289 kept it until a product name exists).
- **Afterwards (decision 304):** it is called **OpenTenancy** wherever users and contributors see it, before the publication, because a rename later would break links, images, packages and update channels.

## Users and roles
- **All users:** see the new name in the application, the help, the emails, the desktop app and the website.
- **Operators:** the NAS changes to the new image names with the next update, without manual steps.
- **Maintainer:** registers the domains and creates the GitHub organization (stop point).

## Flow
1. **Name in the application:** page titles, the shell, "About", login pages (Keycloak theme and the login page of the local app), emails (product name in footers, not the sender, which is the organization), PDFs where the product is named, the portal.
2. **Subtitle (Q-N2):** „Hausverwaltung für Vermieter" / "Property management for landlords" on the login pages, the website and the store-like texts (Homebrew, desktop installers); the name itself is not translated.
3. **Desktop app (Q-N4):**
   - product name "OpenTenancy", bundle id `org.opentenancy.desktop`, executable and package names `opentenancy`;
   - the data folder becomes "OpenTenancy"; an existing "Property Manager" folder (settings, local installation) is moved on the first start;
   - the update channel points to the new repository.
4. **Repository and packages (Q-N3), prepared in code, done with the switch:**
   - repository `opentenancy/opentenancy` (transfer of `fabberner/propertymanager`; GitHub redirects the old address);
   - images `ghcr.io/opentenancy/opentenancy-<part>`; `update.sh` knows the old names and changes over (`PM_IMAGES`);
   - Homebrew tap `opentenancy/homebrew-tap`, cask `opentenancy`;
   - `SOURCE_URL`, links in `SECURITY.md`, `CONTRIBUTING.md`, website, help, `NOTICE`.
5. **Docs:** README, CLAUDE.md, vision, the developer docs; earlier requirements and ADRs keep their history and are not rewritten.
6. **What stays (Q-N1):** Java packages, Gradle project, database and role names, Keycloak realm and client ids, environment variables (`PM_*`, `APP_*`), the installation folder on the NAS. They are not visible to users and changing them would need migrations of existing installations.

## Edge cases and error cases
- **Domains or organization not yet there:** the code uses the new names; the transfer and the image location are steps of the switch checklist (`docs/publication.md`). Until then the release workflow keeps pushing to the current location (variable `IMAGE_NAMESPACE`).
- **Bookmarks and old links:** GitHub redirects the repository; the website keeps a redirect from the old GitHub Pages path once.
- **The NAS during the change:** `update.sh` pulls the new image names; if they are not there yet (no release since), it keeps the old ones.
- **Help screenshots** show the new name; they are regenerated (as every visible change).

## Data
None. Organization names (e.g. „Hausverwaltung Berner") are data of the users and stay.

## Implementation plan
- ADR-042: product name and the rule which names change (visible) and which stay (internal).
- Transloco keys for the product name in one place (`app.name`, `app.subtitle`); a search for "Property Manager", „Hausverwaltung" (as product name), `propertymanager` and `property-manager` in visible texts, workflows and packaging.
- Desktop: `electron-builder` config, `installations.ts` folder move with a unit test, i18n.
- Workflows: `IMAGE_NAMESPACE` and image names, Homebrew cask file renamed, release notes.
- Keycloak themes (server and self-hosting), local login page, mail templates.
- Website: name, title, meta, Open Graph.
- Tests: unit tests for the folder move and the name keys; E2E expectations of titles; a check (lint rule or test) that no visible text contains "Property Manager" any more.

## Acceptance criteria
- [ ] No page, email, PDF, login page, help chapter or website page shows "Property Manager" or „Hausverwaltung" as the product name.
- [ ] The desktop app is called OpenTenancy, keeps the settings and installations of an existing "Property Manager" folder, and its packages are named `opentenancy`.
- [ ] `update.sh` on an installation with the old image names updates to the new ones (self-hosting update test).
- [ ] The switch checklist lists the repository transfer, the image location and the tap.

## User documentation
- All help chapters with the product name (both languages), screenshots regenerated.
- "What's new": "Property Manager is now called OpenTenancy".
- Website: name, texts, screenshots.

## Not included
- New icon and colors (item 3).
- Internal names (Q-N1).

## Open questions
Q-N1 to Q-N5, see `phase-18.md`.

## Implementation notes (2026-12-01)
- **ADR-042** names the rule: what users and contributors see changes, internal identifiers stay (decision 313).
- **Application:** `app.name` "OpenTenancy" and `app.subtitle` in both languages, page title, copyright line, "About OpenTenancy" with the subtitle; Keycloak realm `displayName` (new installations by the realm file, existing ones by `update.sh`); the local login page shows the name and the subtitle.
- **Images:** the release workflow publishes to `ghcr.io/<owner of the repository>/opentenancy-<part>`, so the names follow the transfer by themselves. `update.sh` changes an installation with the old default names over as soon as the version exists under the new ones and keeps the names of each version for a rollback (`.update-backup/<version>.images`).
- **Desktop:** product name, bundle id `org.opentenancy.desktop`, executable and packages `opentenancy`; the old folder "Property Manager" or „Hausverwaltung" (the folder followed the language before) is moved once; backups are named `opentenancy-…`, older `property-manager-…` files are still listed and restorable.
- **Homebrew:** cask `opentenancy` in the tap `<owner>/homebrew-tap`.
- **Check:** the help content test fails when a help chapter (except the history in "What's new") or a translation names the product by its old name.
- **Tests:** update test with the old image names for version A and the new ones for B and C (change over, realm name, back to the old names by the rollback); desktop unit tests for the folder move and old backup names; local login integration test; about dialog test.
- **Screenshots:** regenerated in item 4 together with the new demo data and the icon of item 3, instead of three times in a row; until then some help pictures still show the old name in the title bar (deviation in order, not in content).
- **Found on the way (backups, requirement 082):** when the document storage gave no answer, the documents job wrote `"files":` without a number, so the status file could not be built (`jq: invalid JSON text passed to --argjson`, seen once in the update test). The count is now 0 then. `pm-backup` upgrades the stanza only when the database answers with a newer version than the stanza.
