# Feature: First release and NAS update

- **Phase:** 17 – Distribution, item 2
- **Status:** Approved (2026-11-30)

## Goal
- **Today:** the release workflow was checked locally (requirement 091), but no release exists. The NAS runs images built by hand.
- **Afterwards:**
  - the first private alpha `2026.12.0-alpha.1` is published by the release workflow;
  - the NAS runs it, updated with `update.sh`;
  - later updates follow the same path.

## Prerequisite
**GitHub Actions works again** (blocked since 2026-11-20, expected early December). Until then this item waits; the phase continues with items 3–5, and this item is done as soon as Actions runs.

## Users and roles
- **Maintainer** (you): asks for the release ("Release 2026.12.0-alpha.1"), as `docs/release.md` says.
- **Claude:** runs the checklist and updates the NAS over SSH (user `claude`).

## Flow
Follows the checklist "First release" in `docs/release.md`:
1. A full CI run on `main` is green, including "E2E · browsers", "Security · …" and "Website · build"; open findings are fixed first.
2. The branch protection of `main` requires these checks (pending since Phase 14).
3. "What's new" gets the version heading in both languages.
4. Tag `v2026.12.0-alpha.1`, push, watch the run.
5. Check GHCR (four private packages with the tags) and the pre-release.
6. **NAS:**
   - a personal access token with `read:packages` (Q-R1);
   - `docker login ghcr.io`;
   - `./update.sh 2026.12.0-alpha.1`;
   - check the login, the backup status page and a few pages.
7. Write the result into `docs/release.md` (date, run, anything that went wrong).

## Edge cases and error cases
- **A step of the workflow fails:** see "When it fails" in `docs/release.md`. The version number is not reused; the next attempt is `alpha.2`.
- **`update.sh` fails on the NAS:** it restores the previous version by itself (requirement 084); the cause is fixed before the next attempt.
- **No backup target on the NAS:** `--without-backup` (Q-R2).

## Data
None.

## Acceptance criteria
- [ ] The release `2026.12.0-alpha.1` exists as pre-release, with notes and private images for `linux/amd64` and `linux/arm64`.
- [ ] The NAS runs `2026.12.0-alpha.1` (`/api/v1/installation` reports the version), and the data are unchanged.
- [ ] `docs/release.md` records the first release.

## User documentation
"What's new" gets the version heading; nothing else changes.

## Not included
A public release (item 5), desktop builds in the release (items 3 and 4 add them).

## Open questions
Q-R1 and Q-R2, see `phase-17.md`.
