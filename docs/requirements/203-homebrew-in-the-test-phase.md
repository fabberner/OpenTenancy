# Feature: Homebrew in the test phase

- **Status:** Approved (2026-12-12); done

## Goal
- **Today:** the Homebrew cask (requirement 101) is prepared, but planned only after the macOS app is signed; the website and the help do not mention it.
- **Afterwards (decision 580):** the cask is offered already in the test phase, unsigned. The website and the help name `brew install --cask fabberner/tap/opentenancy`.

## Rules
- Tap `fabberner/homebrew-tap`, cask `opentenancy`. The release job "Release · Homebrew cask" writes version and checksums of both DMGs. It runs when the variable `HOMEBREW_TAP` is `true` (setup: `docs/publication.md` step 7).
- The cask shows caveats with the first start of an unsigned app ("Open Anyway" in "Privacy & Security"). It never removes the quarantine attribute itself.
- The download page lists "macOS with Homebrew" in the desktop group: with a release it shows the command, before that "After the test phase", like the other entries. The installation page shows the command in the macOS card.
- The help chapter "Installation and operation" names install and `brew upgrade --cask opentenancy`.
- **Repository (amends decision 578):** `fabberner/OpenTenancy` is created anew, with the state of `main` as initial commit, instead of renaming `fabberner/propertymanager`.

## Tests
- `website/scripts/downloads.test.mjs`: the Homebrew command appears with a release.
- The website build (`check-site.mjs`), `help-content.spec.ts`.
