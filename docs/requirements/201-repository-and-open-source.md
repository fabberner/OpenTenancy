# Feature: Repository fabberner/OpenTenancy and open source on the website

- **Status:** Approved (2026-12-12); done

## Goal
- **Today:** the website calls OpenTenancy only "free" and open source "soon"; every link to the source code and the image names point to `opentenancy/opentenancy` in a GitHub organization that does not exist.
- **Afterwards (decision 578):** the repository is `https://github.com/fabberner/OpenTenancy` (a new repository with the state of `main` as initial commit, no organization; `fabberner/propertymanager` stays private); the website says "free and open source under the AGPL-3.0" and links to the source code.

## Names
| Before | After |
|---|---|
| repository `opentenancy/opentenancy` | `fabberner/OpenTenancy` |
| images `ghcr.io/opentenancy/opentenancy-*` | `ghcr.io/fabberner/opentenancy-*` (GitHub keeps packages with the repository owner) |
| Homebrew tap `opentenancy/homebrew-tap` | `fabberner/homebrew-tap` (`brew install --cask fabberner/tap/opentenancy`) |

Changed with it: the source link of the application (`app.source-url`) and of the desktop app, the `org.opencontainers.image.source` labels, the default `OT_IMAGES` of `setup.sh`, `update.sh` and `compose.yml`, the Homebrew cask, the issue template, the README badge, `scripts/github-settings.sh`, the website's release query and the publication steps (new repository instead of transfer, requirement 203).

## Website
- Footer, start page (below the buttons and in the card "Open Source"), download page and support page: "free and open source under the AGPL-3.0" with a link "Source code on GitHub".
- The download list links the source code always, also before the first release.

## Edge cases
- Until the repository is public, the links lead visitors to a 404 page; the website is not online before the publication either.
- Existing installations with `ghcr.io/opentenancy/opentenancy` in `.env` (the NAS) get `OT_IMAGES` changed by hand; there is no automatic change-over (test installations only, decision 572).

## Tests
- Backend `SystemControllerTest` and `SystemVersionIntegrationTest`, desktop `updates.spec.ts`, frontend `about-dialog.spec.ts`, `help-page.spec.ts` and the E2E help test with the new address; website `release.test.mjs` and `downloads.test.mjs`.
