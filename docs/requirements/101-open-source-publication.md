# Feature: Open source publication

- **Phase:** 17 – Distribution, item 5
- **Status:** Prepared (2026-11-30); the switch waits for "Veröffentlichen"
- **Superseded in part:** the DCO: contributions come with a CLA (requirement 106, decision 305); support as time allows instead of time and material (decision 581).

## Goal
- **Today:** the repository and the images are private (decision 258).
- **Afterwards:** the software is published under **AGPL-3.0**, with everything that belongs to it:
  - license texts and notices;
  - a link to the source in the application;
  - a security reporting address and contribution rules with DCO;
  - public images and desktop packages, signed where the systems require it;
  - a Homebrew cask;
  - the website online with downloads.

## When
Decision 258: after a longer test phase. **This item prepares everything so that the publication is one step.** Making the repository and the packages public happens **only when you say so** ("Veröffentlichen"), and it is a stop point of the phase (Q-O1).

## Users and roles
- **Maintainer** (you): decides the moment, holds the accounts (Apple, SignPath, domain, hosting).
- **Users:** see the license and the source link in the application.
- **Contributors:** sign their commits off (DCO).

## Flow
### Preparation (in this phase, all private)
1. **License:**
   - `LICENSE` with the AGPL-3.0 text;
   - a header comment in new files is not required (Q-O2);
   - `NOTICE` with the copyright holder (Fabian Berner) and the third-party notices (already generated, requirement 050).
2. **Source link (AGPL § 13):**
   - "About" in "Your menu", the help footer and the portal footer link to the source of the running version (repository at the tag of the version);
   - installations built from a fork can set their own source address (`SOURCE_URL`), because whoever changes the software must offer their changed source.
3. **`SECURITY.md`:** reporting address `opentenancy@outlook.de` (or a separate one, Q-O3), supported versions (the latest release), the expected answer time, no bug bounty.
4. **`CONTRIBUTING.md`:**
   - how to build and test (from CLAUDE.md and the developer docs);
   - DCO: every commit carries `Signed-off-by`, checked by a workflow on pull requests;
   - style, docs and language rules.
5. **`CODE_OF_CONDUCT.md`:** Contributor Covenant 2.1 (Q-O4).
6. **Repository check before the switch:**
   - gitleaks over the whole history (done in Phase 15, repeated);
   - no personal data in the history (the demo data are fictitious; the imprint names you on purpose);
   - large files;
   - the `.github` templates for issues and pull requests.
7. **Images:** the release workflow publishes to GHCR as before. On the switch the packages become public; `docs/release.md` and the self-hosting README drop the login step.
8. **Desktop signing:**
   - **Windows:** application to the SignPath Foundation (free for OSS; it needs the public repository, so it is filed at the switch). Until it is granted, Windows builds stay unsigned with a note.
   - **macOS:** an Apple Developer ID (99 USD per year, Q-O5) for signing and notarization in the release workflow; the secrets are stored in GitHub.
   - **Linux:** AppImage and `.deb` unsigned, with SHA-256 checksums in the release.
9. **Homebrew:** a tap repository `fabberner/homebrew-tap` with a cask for the macOS app; the release workflow updates the cask (version and checksum). Offered already in the test phase, unsigned (decision 580, requirement 203).
10. **Automatic updates of the desktop app:** `electron-updater` against the public GitHub releases, only with signed builds (macOS requires it).
11. **Website online (decision 259):**
    - hosting on GitHub Pages of the public repository, or the host you name (Q-O6);
    - the download page lists the images (installation package) and the desktop packages of the latest release;
    - the donation link once the channel is decided (still open since Phase 15).
12. **Liquibase:** replaced in item 1, so the license check has no exception left.

### Switch (on your "Veröffentlichen")
1. The last check (gitleaks, licenses, CI green).
2. `LICENSE` and the notices are merged.
3. Repository public; packages public; the SignPath application filed.
4. Release `YYYY.MM.0` (first one out of alpha, or the next alpha, Q-O7) with signed macOS builds and the cask.
5. Website deployed with the download.

## Edge cases and error cases
- **SignPath declines or takes long:** Windows builds stay unsigned. The help explains the SmartScreen warning.
- **A secret is found in the history:** it is revoked and the history is cleaned before the switch (`git filter-repo`), never after.
- **Forks:** whoever runs a changed version publicly must offer its source; the setting `SOURCE_URL` makes it easy.

## Data
None; configuration `SOURCE_URL` (default: the public repository).

## Implementation plan
- **Files:** `LICENSE`, `NOTICE`, `SECURITY.md`, `CONTRIBUTING.md`, `CODE_OF_CONDUCT.md`, `.github/ISSUE_TEMPLATE/*`, `.github/pull_request_template.md`.
- **Workflow `dco.yml`:** checks `Signed-off-by` on every commit of a pull request.
- **Source link:**
  - backend: `/api/v1/installation` returns `sourceUrl` (configuration plus the version tag);
  - frontend: "About" dialog (version, license, source, third-party notices), help footer, portal footer.
- **Release workflow:** macOS signing and notarization (secrets), Windows signing step prepared for SignPath (off until granted), checksums, cask update into the tap.
- **Desktop:** `electron-updater` switched on for signed builds.
- **Website:**
  - GitHub Pages workflow (or the chosen host);
  - the download page reads the latest release at build time;
  - imprint and privacy policy checked for the online operation (hosting provider named).
- **Tests:**
  - unit tests of the about dialog;
  - E2E: the source link shows the version tag;
  - a DCO workflow test run on a pull request;
  - website build with the download page.

## Acceptance criteria
- [ ] All files of the publication exist and are reviewed: license, notices, security, contributing, code of conduct, templates.
- [ ] The application shows license and source link of the running version in "About", in the help and in the portal.
- [ ] Pull requests without `Signed-off-by` fail the DCO check.
- [ ] The release workflow can sign and notarize macOS builds and update the cask (tested with a test release once the Apple account exists).
- [ ] The website builds with the download page; it goes online on the switch.
- [ ] **On your "Veröffentlichen":** repository and packages are public, the first public release exists, and the website is online.

## User documentation
- "About" and license in the help chapter "Installation and operation".
- "What's new": "Open source".
- Website: license, download, contributing.

## Not included
- A foundation or a company.
- A support contract text.

## Open questions
Q-O1 to Q-O7, see `phase-17.md`.

## Implementation notes (2026-11-30)
- **Everything prepared is listed with the switch in `docs/publication.md`.** The pull request "Publication: AGPL-3.0" completes the license files and notices; it is merged at the switch together with the public images and the website.
- **"About":** `GET /api/v1/system/about` (open without login, like the version) returns:
  - the version;
  - the SPDX license from `APP_LICENSE` (default `AGPL-3.0-only`);
  - the source from `SOURCE_URL`: the repository at `tree/v<version>` for a release, the repository itself for other builds.
- **Where it appears:** "Your menu" › "About" for staff and portal, the help footer (shared by staff and portal help) and the desktop app's own "About".
- **DCO:** `.github/scripts/check-dco.sh` compares the sign-off with the author's email as fixed text (GitHub's noreply addresses contain "+"); Dependabot is exempt.
- **macOS signing:** electron-builder signs when `CSC_LINK` is set and notarizes with `--config.mac.notarize=true`; without the secrets the workflow turns the certificate search off. Untested until the Apple account exists (acceptance criterion: test release).
- **Updates:** `electron-updater` checks only when the build was made with `pmUpdates=true` (variable `DESKTOP_UPDATES`). macOS needs zip packages for updates, so the release has a zip next to each DMG; the two `latest-mac.yml` of the macOS runners are merged with `yq`.
- **Homebrew:** the cask template is `packaging/homebrew/opentenancy.rb`; the job fills in version and checksums and pushes it to the tap.
- **Website:**
  - `website.yml` builds with `WEBSITE_RELEASES=1` and deploys to GitHub Pages;
  - the base path comes from `configure-pages` (`/propertymanager` on github.io);
  - the download list is tested with a stubbed GitHub answer.
- **Windows signing (deviation):** no SignPath step yet. The action and its signing policy come from SignPath after the application, so the step is added then (listed as open in `docs/publication.md`).
- **License list of the desktop app:** aligned with the frontend's (Python-2.0 and BlueOak-1.0.0 for dependencies of `electron-updater`).
- **E2E:** "About" names version, license and the source of the running version (portal user); the license E2E searched for Liquibase's FSL, which is gone since requirement 097, and now searches for Bouncy Castle.
