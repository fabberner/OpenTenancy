# Feature: Shorter and cheaper CI runs

- **Phase:** 21 – Usability, history and operation, item 9
- **Status:** Approved (2026-12-01, phase 21); done

## Goal
A pull request gets its result faster and uses fewer Actions minutes; the full browser and platform coverage still runs every night and after each merge.

## Users and roles
Developers and the project owner (Actions minutes are billed per minute, macOS ×10).

## Flow (main scenario)
1. **Pull requests** run: changes, backend compile/unit/integration/checks, frontend (one job: lint, unit tests, build), Chromium E2E (3 shards), the area jobs that changed (desktop, mobile checks, Android, website, self-hosting lint, licenses), docker images, access-log and test report.
2. **Nightly and on `main` only:** E2E in Firefox, WebKit and the phone profiles (`e2e-browsers`), the iOS build and tests (`mobile-ios`), SonarQube.
3. **iOS job** also in PRs, but only when `mobile/ios/**` changed (new area `ios` in `changed-areas.sh`).
4. **Caches:**
   - Docker build cache (`type=gha`) for the backend and frontend images;
   - Playwright browsers (`~/.cache/ms-playwright`, key from the Playwright version);
   - Gradle and npm caches stay.
5. **Merged jobs:** `frontend-lint`, `frontend-unit`, `frontend-build` become one job (one checkout, one `npm ci`).
6. **Report:** the nightly run opens or updates an issue "Nightly CI failed" when it is red (no email spam).

## Edge cases and error cases
- **Branch protection:** the `result` job still collects all PR jobs; nightly-only jobs are not required for merging.
- **Release workflow:** unchanged; it builds everything.

## Data
None.

## Acceptance criteria
- [ ] A PR that changes only the frontend runs no backend integration, no iOS, no Firefox/WebKit job.
- [ ] Nightly runs all jobs; a red nightly opens the issue.
- [ ] `changed-areas-test.sh` covers the area `ios`.
- [ ] Measured once Actions works again: PR wall time and billed minutes before/after in the PR description (target: −40 % minutes for a typical frontend PR).

## User documentation
None (label `no-docs`); `docs/developer` CI page updated.

## Not included
- Self-hosted runners; moving the repository to public (free minutes come with the open-source publication).

## Open questions
None.

## Changed on 2027-01-01
The nightly run became a weekly one (Monday, `23 2 * * 1`): `main` runs the same jobs after every merge, and every night
would have used up the included Actions budget. The job is called `weekly-report`, the issue "Weekly CI failed".

## Implementation notes (2026-12-01)
- **`ci.yml`:**
  - The weekly run became a nightly run (`23 2 * * *`).
  - `E2E · browsers` and SonarQube only run outside pull requests; iOS runs on the new area `ios`.
  - `frontend` replaces three jobs. Lint and unit tests run on a frontend change, the build on any app change.
  - Docker images are built with `docker/build-push-action` and the `gha` cache per image.
  - The Playwright browsers are cached under a key from the Playwright version in `package-lock.json`.
  - The new job `nightly-report` opens, comments on or closes the issue "Nightly CI failed" (`issues: write` for that job only).
- **`changed-areas.sh`:** the area `ios` (`mobile/ios/`); its test covers it, and `--all` sets nine areas.
- **Not measured yet:** wall time and minutes before and after wait for GitHub Actions (pending ops task); `actionlint` and the area test pass locally.
- **Docs:** CI section of the README.

## Implementation plan
- `ci.yml`: `if:` conditions with `github.event_name`, the `ios` output, cache steps, merged frontend job; `nightly` via the existing `schedule`.
- `.github/scripts/changed-areas.sh` and its test: area `ios`.
- Local check: `actionlint` and the changed-areas test; the first real run waits for Actions (pending ops task).
