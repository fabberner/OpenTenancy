# Feature: SonarQube in the pipeline

- **Phase:** 18 – Identity and publication, item 6
- **Status:** Approved (2026-11-30); done

## Goal
- **Today:** CLAUDE.md requires code conforming to SonarQube's "Sonar way", but nothing checks it except SonarLint in the editor.
- **Afterwards:** SonarQube Cloud analyses every pull request and `main`; the quality gate "Sonar way" on new code is a required check. Before the publication the existing code is scanned once locally and its bugs, vulnerabilities and security hotspots are fixed.

## Users and roles
- **Maintainer:** creates the SonarQube Cloud organization with the GitHub login at the switch (free for public repositories) and stores the token.
- **Contributors:** see the analysis on their pull request.

## Flow
1. **Local scan now (private):**
   - SonarQube Community Build in Docker (`infra/sonarqube/compose.yml`, not part of the product);
   - backend with the Gradle plugin and JaCoCo coverage, frontend, desktop and website with the scanner and lcov coverage;
   - the result as a report in `docs/developer/sonar-baseline.md` (counts per type and severity).
2. **Fixing (Q-S1):** all bugs, vulnerabilities and security hotspots of the scan are fixed or marked with a reason ("won't fix" only with a comment in the code); code smells stay and are handled when the code is touched.
3. **Pipeline (prepared, switched on at the publication):**
   - job "Quality · SonarQube" in `ci.yml` after the tests, using their coverage reports; runs when the variable `SONAR_ENABLED` is set and `SONAR_TOKEN` exists;
   - projects: one SonarQube Cloud project with the modules backend, frontend, desktop, website (`sonar-project.properties`);
   - pull request decoration on GitHub; the quality gate is a required check from the switch on.
4. **Pull requests from forks:** SonarQube Cloud analyses them without the token through its GitHub app (the app is installed at the switch).

## Edge cases and error cases
- **Generated code** (jOOQ, the API client, `openapi.yaml`) is excluded from the analysis and the coverage.
- **Tests and E2E** count as test code, not as code to analyse for smells.
- **Coverage on new code:** "Sonar way" demands 80 % on new code; the item measures the current coverage and, if 80 % on new code would block normal pull requests, documents the reason before the switch (no lower gate without your consent).

## Data
None.

## Implementation plan
- `infra/sonarqube/compose.yml` and a script `scripts/sonar-local.sh` (starts, scans, writes the report).
- Gradle: `org.sonarqube` plugin, JaCoCo report XML; frontend/desktop: lcov from Vitest (already produced or switched on).
- `sonar-project.properties` with modules and exclusions.
- `ci.yml` job, `docs/publication.md` steps (organization, token, GitHub app, required check), CLAUDE.md command.
- Fixes in their own commits per area.

## Acceptance criteria
- [ ] The local scan runs with one command and writes the baseline report.
- [ ] No open bug, vulnerability or security hotspot of the first scan without a reason.
- [ ] The CI job is in place and switched off until `SONAR_ENABLED`; the switch checklist names the steps.

## User documentation
None (`no-docs`, `no-website`); developer docs: how to run the local scan.

## Not included
- A self-hosted SonarQube server in operation (only the local one-off scan).
- Fixing all code smells of the existing code.

## Open questions
Q-S1, see `phase-18.md`.

## Implementation notes (2026-12-01)
- **Local scan:** `scripts/sonar-local.sh` (SonarQube Community Build 26.11 in `infra/sonarqube/compose.yml`, scanner image 12.5, Gradle task `sonarLibraries` for the Java libraries, `npm run test:coverage` with `@vitest/coverage-v8` in frontend and desktop), report by `scripts/sonar-report.mjs` into `docs/developer/sonar-baseline.md`. The image has no `wget`/`curl`, so the script waits for the status page instead of a health check.
- **First scan:** 118 reliability and 12 security findings, no hotspots, 22 maintainability findings; coverage 74.8 %.
- **Fixed (real defects among them):**
  - two version checks compared boxed `Integer` objects with `!=` (housing entitlement, subsidy exemption): a change with a version above 127 was refused as a conflict – regression test with version 150 (fails without the fix);
  - a stream used `findFirst` only for its side effect (process step done by a task) – a plain loop now;
  - years of the cost report were sorted as text; a constant conditional; a repository method called `finalize`;
  - regular expressions with super-linear backtracking on configured addresses and letter subjects (`Strings.stripTrailing`/`strip` instead), possessive quantifiers in the template checker, the person name and the e-mail parser; the CSS `url(…)` check of templates now matches quoted and unquoted addresses without backtracking (tests for all forms);
  - four tables without header cells (DATEV history and accounts, owner statement summary and lines) got column headers for screen readers (`.pm-visually-hidden`);
  - the desktop pages have a default `lang`; their async starts are explicitly `void`; a failed start of Electron exits;
  - `prepare-local` checks the PostgreSQL download with SHA-512 instead of SHA-1.
- **Accepted with a reason** (`sonar-project.properties`, or `NOSONAR` in the code for the three CSRF decisions): records carrying `byte[]`, layout tables and fonts of the PDF templates, label texts set by script in the desktop pages, hidden file inputs behind a labelled button, regular expressions over our own help files, the template in the user's own browser and the website's "What's new", the 20 MB upload limit, system tools from `PATH`, root in the installer and the database image (which drops root itself).
- **Result:** 0 reliability, 0 security findings, 0 hotspots; the 22 maintainability findings stay for when the code is touched (decision 325).
- **CI:** job "Quality · SonarQube" (SonarQube Cloud, off until `SONAR_ENABLED` and `SONAR_TOKEN`), with the JaCoCo data of the backend test jobs as artifacts; the quality gate decides through "CI · result". **Deviation:** pull requests from forks have no token and are analysed after the merge on `main` (SonarQube Cloud's automatic analysis would replace the CI analysis with its coverage).
- **Found on the way:** `TenantMeterReadingIntegrationTest` failed on the 1st and 2nd of a month (the fixture's leases start on the 1st, the reading request lies two days back); the test moves the two leases' start before the reading date.
