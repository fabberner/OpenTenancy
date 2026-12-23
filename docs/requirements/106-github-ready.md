# Feature: GitHub repository ready for the public

- **Phase:** 18 – Identity and publication, item 5
- **Status:** Approved (2026-11-30); done

## Goal
- **Today:**
  - contributions need a DCO sign-off (requirement 101), which does not allow licensing contributions commercially;
  - every pull request runs all CI jobs, also when only docs or the website changed;
  - the repository settings for outside contributors, issues and discussions are not set; the website uses the github.io address.
- **Afterwards (decisions 305, 307):**
  - contributors sign a **CLA** once, so OpenTenancy can stay AGPL-3.0 and still be licensed commercially;
  - CI runs only the jobs for what changed, and nothing runs without your approval for outside contributors;
  - issues and discussions are set up, the website runs on `opentenancy.org`.

## Users and roles
- **Contributors:** fork, open a pull request, sign the CLA by a comment the first time.
- **Maintainer:** approves workflow runs of outside contributors, merges; is the only one who can push.
- **Users:** report bugs and wishes as issues, ask questions in discussions.

## Flow
### Contributions
1. **How changes come in:** nobody but the maintainer can push. Others fork the repository and open a pull request (`CONTRIBUTING.md` explains it; the PR template exists).
2. **CLA (Q-G1):**
   - text `CLA.md` based on the Apache Individual Contributor License Agreement, with the explicit right of the maintainer to license contributions under other terms, including commercial licenses (Q-G2);
   - workflow `cla.yml` (CLA Assistant Lite): on the first pull request of a person it asks for the comment "I have read the CLA Document and I hereby sign the CLA"; signatures are stored in the branch `cla-signatures` of the repository; the check is required;
   - bots (Dependabot) and the maintainer are exempt;
   - `dco.yml` and its script are removed; `CONTRIBUTING.md`, `NOTICE` and the website say CLA instead of DCO.
3. **Outside workflows (Q-G4):** setting "Require approval for all outside collaborators"; workflows of forks never get secrets (`pull_request`, never `pull_request_target` with checkout of the fork).

### CI only where needed (Q-G3)
1. `ci.yml` gets a first job "Changes" (path filter, `dorny/paths-filter` pinned by commit) that sets outputs for backend, frontend, desktop, website, infra, docs.
2. Jobs depend on it and run only when their area or a shared file (workflows, `backend/openapi.yaml` for the frontend) changed; E2E runs when backend or frontend changed.
3. Required checks stay valid: skipped jobs count as passed on GitHub; the "Test report" job summarises.
4. On `main` after a merge and weekly (Sunday night), everything runs.
5. Desktop packages are built only by the release workflow (already so); "Desktop · local app" only when desktop or backend changed.

### Issues, discussions, labels (Q-G5)
- Issues on with the existing forms (bug, feature) and a link to Discussions for questions; blank issues off.
- Discussions on with the categories Q&A, Ideas, Announcements.
- Labels: `area:*` (backend, frontend, desktop, website, docs, infra), `type:*` (bug, feature, chore), `good first issue`, `help wanted`, plus the existing `no-docs`, `no-website`; created by a script (`.github/labels.yml` and a workflow or `gh` script).

### Website domain (Q-W3)
- `website/public/CNAME` with `opentenancy.org`; the base path becomes `/`; `WEBSITE_SITE` `https://opentenancy.org`.
- DNS (you, at the registrar): the `A`/`AAAA` records of GitHub Pages for `opentenancy.org`, `CNAME` `www`; `opentenancy.de` forwards to `https://opentenancy.org/de/`.
- HTTPS enforced in the Pages settings.

### Releases
- Already in place (`release.yml`): GitHub releases with notes, images and desktop packages; no change except the names (item 2).

### Settings as code
- `docs/publication.md` lists every repository setting to set at the switch (features, merge button only "merge commit", auto-delete branches, private vulnerability reporting, Actions approval, Pages, branch protection with the required checks including "CLA").
- A script `scripts/github-settings.sh` sets what the API allows, so the switch is reproducible.

## Edge cases and error cases
- **A contributor does not sign:** the check stays red, the pull request is not merged.
- **A company employee:** the individual CLA is enough when the employer allows it; a corporate CLA on request (not now).
- **Old commits:** all existing commits are from the maintainer (and Claude as co-author); no signature is needed for them.
- **Path filter misses a dependency:** the weekly full run and the run on `main` catch it; the filter list is in one place.

## Data
None.

## Implementation plan
- `CLA.md`, `cla.yml`; remove `dco.yml` and `check-dco.sh`; update `CONTRIBUTING.md`, PR template, `NOTICE`, website contribution text.
- `ci.yml`: "Changes" job, conditions, weekly schedule; same for `security.yml` (dependency scan only when lock files change, full weekly).
- `.github/labels.yml`, issue `config.yml` (discussions link), `scripts/github-settings.sh`.
- Website: `CNAME`, base path, site URL; the website test checks the CNAME.
- `docs/publication.md` and ADR-026 (CI structure) amended; decision 258 amended by 305.
- Tests: the workflows are checked with `actionlint` locally; the CI path filter with `act` on a docs-only and a frontend-only change.

## Acceptance criteria
- [ ] A pull request without signed CLA from an outside person fails the CLA check; after the comment it passes (tested with `act` and a test account at the switch).
- [ ] A pull request that changes only docs runs only the docs checks; one that changes only the frontend runs no backend job.
- [ ] `main` runs everything after a merge and weekly.
- [ ] The switch checklist names every setting, and the settings script sets them.
- [ ] The website builds for `https://opentenancy.org/`.

## User documentation
None in the application (`no-docs`); website: contribution section (CLA), `no-website` not needed.

## Not included
- A corporate CLA.
- Making the repository public (switch).

## Open questions
Q-G1 to Q-G5, Q-W3, see `phase-18.md`.

## Implementation notes (2026-12-01)
- **CLA:** `CLA.md` (Apache ICLA 2.2 with the right to license under other terms, the maintainer's promise to keep every contribution available under the AGPL-3.0, transfer to a successor, German law); `cla.yml` with CLA Assistant Lite 2.6.1 (pinned SHA), `pull_request_target` without checkout, signatures in `cla-signatures`, the maintainer and bots exempt. `dco.yml` and its script are gone; commits need no sign-off any more. The review of the text by a lawyer, recommended before the switch, is waived by the maintainer (2026-12-23, decision 322).
- **CI per area:** the job "Changes" runs `.github/scripts/changed-areas.sh` (git diff of the pull request; its own test `changed-areas-test.sh` runs first). Without a third-party action. Checked with `act` on a docs-only commit (nothing runs) and the frontend-only paginator commit (frontend, images and E2E run, no backend tests, no desktop, no website).
- **Deviation – one required check:** GitHub reports a skipped matrix job under its unexpanded name ("E2E · shard ${{ matrix.shard }}/3"), so a required check per job would block every pull request that skips it; the job "CI · result" sums up all jobs and is the one required check of `ci.yml`. `backup.yml` keeps its workflow-level path filter and is therefore not required (it runs on every change of `infra/` and the schema, and on `main`).
- **Security workflow:** the dependency scan runs on pull requests only when lock files, the Gradle build, Dockerfiles or `.trivyignore` change; always on `main` and weekly.
- **Deviation – website domain:** a `CNAME` file is ignored when Pages deploys from Actions; the custom domain is set in the Pages settings (by `scripts/github-settings.sh`), and `configure-pages` passes `https://opentenancy.org` with an empty base path to the build.
- **Settings as code:** `scripts/github-settings.sh [--dry-run]` sets features, merge button, security reporting, Dependabot security updates, approval of all outside contributors' workflows, labels (`.github/labels.tsv`, the issue forms use `type:bug` and `type:feature`), Pages, `WEBSITE_PAGES` and the branch protection. Discussion categories are set by hand.
- **Dependabot:** Liquibase 5 (FSL) is ignored (decision 285).
