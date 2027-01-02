# Open source publication – the switch

Requirement 101, decisions 258 and 304 (name OpenTenancy, requirement 103). Everything for the publication is prepared and merged privately; this page is the one
step that makes it public. It is done **only on the maintainer's "Veröffentlichen"** (Q-O1).

## Prepared (merged)

- `SECURITY.md`, `CONTRIBUTING.md` (fork and pull request, CLA), `CLA.md` (requirement 106), `CODE_OF_CONDUCT.md` (Contributor Covenant 2.1), `NOTICE`.
- Issue and pull request templates in `.github/`.
- Workflow `cla.yml` (CLA Assistant Lite): the first pull request of a person asks for the CLA signature; signatures in the branch `cla-signatures`.
- CI runs on pull requests only for the changed areas, and in full on `main` and weekly; "CI · result" is its one required check (requirement 106).
- `scripts/github-settings.sh`: features, merge button, security reporting, approval of outside workflows, labels (`.github/labels.tsv`), branch protection.
- **"About" and source link (AGPL-3.0 § 13):**
  - `GET /api/v1/system/about` returns version, license (`APP_LICENSE`) and the source of the running version (`SOURCE_URL`, at the tag of a release);
  - "Your menu" › "About", the help footer of staff and portal, and the desktop app's "About" link to it.
- **Release workflow:**
  - macOS signing and notarization as soon as the Apple secrets exist;
  - update files for `electron-updater` (off until `DESKTOP_UPDATES`);
  - the Homebrew cask job (off until `HOMEBREW_TAP`);
  - checksums `SHA256SUMS`.
- **Website:**
  - own repository `fabberner/OpenTenancyWebsite` (ADR-065), which stays private; the built website runs on an own nginx on a rented server at Hostinger (decided 2026-12-26), not on GitHub Pages;
  - the download page lists the packages of the newest release when built with `WEBSITE_RELEASES=1`;
  - address `https://opentenancy.org` (no base path).
- **Repository check (2026-11-30):** gitleaks over the whole history (no leaks), no file over 2 MB, demo data fictitious (the imprint names the maintainer on purpose).

## Prepared (open pull request #188 "Publication: AGPL-3.0", merged at the switch)

- `LICENSE` with the text of the AGPL-3.0 (from gnu.org).
- `APP_LICENSE` default `AGPL-3.0-only`; SPDX `AGPL-3.0-only` in the `package.json` files and the backend jar manifest.
- `docs/release.md` and the self-hosting handbook without the login to the registry (the images are public).
- Website privacy policy: Hostinger as host. Please review this text before the switch.
- "What's new" and website: "Open source".

## The switch, step by step

1. **Last check:**
   - CI green on `main`, including "Security · …" and "Licenses · check";
   - `gitleaks git --config .gitleaks.toml .` without findings;
   - `cd backend && ./gradlew checkLicenses` and `cd frontend && npm run licenses:check` green.
2. **Merge the pull request "Publication: AGPL-3.0"** (merged 2026-12-12; the license is named in the "What's new" entry of the initial release, decision 579).
3. **Repository:**
   - create the new repository `fabberner/OpenTenancy` (decision 578) and push the state of `main` as one initial commit, after the pull request "Publication: AGPL-3.0" (step 2) is in it – otherwise `LICENSE` still reserves all rights; then point the local clone at it with `git remote set-url origin https://github.com/fabberner/OpenTenancy.git`. The old repository `fabberner/propertymanager` stays private (its history, pull requests and decisions' PR numbers stay there). Secrets, variables and settings do not move: store them again (this list, steps 6–7, SonarQube below); the release workflow pushes the images to `ghcr.io/fabberner` – a package that already exists needs "Manage Actions access" for the new repository;
   - Settings › General › Danger zone › "Change visibility" › public;
   - `scripts/github-settings.sh` (as administrator): features (issues, discussions; no wiki, no projects), merge commits only, branches deleted after merge, private vulnerability reporting, Dependabot security updates, approval of workflows of all outside contributors, the labels, branch protection of `main` (checks "CI · result", "CLA · signed", "Security · secrets", "Security · dependencies" and the two docs checks);
   - Settings › Actions › Policies: an active policy only for the workflow `.github/workflows/cla.yml` that allows the events `pull_request_target` and `issue_comment`; without it GitHub blocks the CLA check in a public repository and no pull request can be merged. A run that was blocked cannot be repeated: push a commit, or close and reopen the pull request;
   - Settings › Discussions: categories "Q&A", "Ideas" and "Announcements" (not possible through the API);
   - picture (not possible through the API): the repository's social preview `docs/brand/social-preview.png` (Settings › General › Social preview);
   - no legal review of the CLA text: the maintainer read it and decided to go without one (2026-12-23, decision 322).
4. **Packages:** for each of `opentenancy-backend`, `-frontend`, `-postgres`, `-installer` and `-ocr` under `ghcr.io/fabberner` (made by the first release): Package settings › "Change visibility" › public.
5. **Website:**
   - own nginx on the rented server at Hostinger: the `A`/`AAAA` records of `opentenancy.org` and `www` point to it; set it up once as in `deploy/nginx/README.md` of the website repository (HTTPS certificate, log files kept for 14 days at most); `opentenancy.de` forwards to `https://opentenancy.org/`;
   - the repository `fabberner/OpenTenancyWebsite` **stays private** (decided 2026-12-25); no GitHub Pages and no GitHub Pro are needed for it;
   - while `fabberner/OpenTenancy` is private: secret `OT_APP_TOKEN` in the website repository, a fine-grained token with read access to the contents and releases of `fabberner/OpenTenancy` (the build fetches "What's new" and the newest release); not needed once `fabberner/OpenTenancy` is public;
   - build and upload the website as described there, and again after each release so that "What's new" and the download page are current.
6. **Signing:**
   - **SignPath Foundation:** apply with the public repository; until it is granted, Windows builds stay unsigned (the help explains SmartScreen).
   - **Apple Developer ID** (Q-O5): store the secrets `MAC_CERTIFICATE_P12_BASE64`, `MAC_CERTIFICATE_PASSWORD`, `APPLE_ID`, `APPLE_APP_SPECIFIC_PASSWORD` and `APPLE_TEAM_ID`; make a test release and check that `spctl -a -vv` accepts the app.
7. **Homebrew and updates:**
   - Homebrew already in the test phase, before signing (decision 580): create the public repository `fabberner/homebrew-tap`, a fine-grained token with write access to it as secret `HOMEBREW_TAP_TOKEN`, and the variable `HOMEBREW_TAP=true`; the next release writes `Casks/opentenancy.rb` (`brew install --cask fabberner/tap/opentenancy`). The help (chapter installation and operation) and the website name the command again only when the tap works;
   - after a signed release, set the variable `DESKTOP_UPDATES=true`.
8. **Release** of the next version (still `-alpha.N`, Q-O7) as in `docs/release.md`; then build and upload the website again (step 5), it does not update by itself.

## SonarQube Cloud (requirement 107)

After the repository is public:
1. Log in at <https://sonarcloud.io> with the GitHub account, import the GitHub account `fabberner` as organization (free plan for public projects) and the repository; project key `opentenancy`; switch off "Automatic Analysis" (CI analyses).
2. New code definition "Previous version"; quality gate "Sonar way".
3. Create a token, store it as secret `SONAR_TOKEN`, set the variable `SONAR_ENABLED=true`.
4. The job "Quality · SonarQube" in `ci.yml` analyses `main` and every pull request with the token; a failed quality gate fails "CI · result". Pull requests from forks are analysed after the merge.

## Open
- Donation channel: after the alpha (decision 306).
- The Windows signing step for SignPath is added to `release.yml` once the project is granted (the action and its policy come from SignPath).
