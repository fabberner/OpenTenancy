# Feature: License files and license check

- **Phase:** 8 – Usability and quality, item 9
- **Status:** Approved; done

## Goal
The repository has no license file, so the legal status of the code is unclear, and nobody checks the licenses of the more than a thousand dependencies. Afterwards the repository states that the software is licensed under the AGPL-3.0-only (decision 258), the third-party licenses are listed and shown in the application where licenses require it, and a check prevents dependencies with incompatible licenses.

## Users and roles
Developers (repository, CI); all users see the "Licenses" page (Q17).

## Flow (main scenario)
1. `LICENSE` in the repository root: the text of the GNU Affero General Public License 3.0 (Q17).
2. `THIRD-PARTY-NOTICES.md`: generated list of all backend (Gradle runtime classpath) and frontend (npm production dependencies) libraries with version, license and link; fonts (Liberation, SIL OFL) and Keycloak/Docker images mentioned.
3. The application has a page "Licenses" (link in the help and in the footer of the help page) listing the third-party notices of the frontend and backend.
4. `npm run licenses:check` and `./gradlew checkLicenses` fail for forbidden licenses (Q18); CI runs both (item 10); a documented allow-list for exceptions with reason.

## Edge cases and error cases
- Dependency without license information: fails the check until it is classified in the allow-list.
- Dual-licensed dependencies (e.g. "MIT OR GPL-3.0"): accepted when one allowed license is offered.

## Data
None.

## Implementation plan
- **Backend:** Gradle plugin `com.github.jk1.dependency-license-report` (Apache 2.0) with allowed-license JSON and a renderer for Markdown/JSON; task `checkLicenses` part of `check`.
- **Frontend:** `license-checker-rseidelsohn` (BSD-3) as dev dependency; script `licenses:check` (`--onlyAllow` list, `--production`) and `licenses:notices` producing JSON for the page; Angular build option `extractLicenses` stays on (3rdpartylicenses.txt).
- `scripts/third-party-notices` combining both into `THIRD-PARTY-NOTICES.md`; `package.json`/`build.gradle.kts` get `"license": "AGPL-3.0-only"` / the SPDX identifier in the jar manifest.
- **Page:** `pages/help/licenses-page.ts` reading the generated JSON (`public/licenses.json`).
- **Tests:** the checks themselves (a test fixture with a GPL dependency fails); Vitest for the page.
- First run: review the current dependency licenses and report findings (e.g. LGPL, MPL, EPL used by libraries) in the pull request.

## Implementation notes
- Backend: plugin `com.github.jk1.dependency-license-report` 3.1.5 with the default license normalizer; `checkLicenses` (alias of the plugin's `checkLicense`) is part of `check`; allowed licenses in `backend/config/licenses/allowed-licenses.json`, reasons and exceptions in `backend/config/licenses/README.md`. A library with several licenses passes when one is allowed.
- Frontend: `license-checker-rseidelsohn` 5.0.1; `npm run licenses:check` (`--production --excludePrivatePackages --onlyAllow …`), `npm run licenses:notices` runs `scripts/third-party-notices.mjs`, which writes `THIRD-PARTY-NOTICES.md` and `frontend/public/licenses.json` (no timestamps, excluded from Prettier). `package.json` has `"license": "AGPL-3.0-only"`.
- Page: `help/licenses` (staff and portal help), link "Licenses" at the end of the chapter list.
- Verification: removing an entry from the allow-list makes `checkLicenses` fail with the library named; `--onlyAllow "MIT"` makes the frontend check fail (exit 1). An automated fixture with a GPL dependency was not added – it would need a second Gradle/npm project; the manual checks are described in the pull request.
- **Findings of the first run** (182 backend libraries, 42 frontend packages): all permissive or weak copyleft (EPL 2.0, LGPL 2.1/3, MPL 1.1/2.0, GPL 2 with Classpath Exception for Jakarta APIs) – except **Liquibase 5 (Functional Source License 1.1)**, a source-available license close to BUSL. It is allowed as a documented exception (unmodified use for the own database; only competing commercial use of Liquibase is forbidden; each version becomes Apache 2.0 after two years) and was confirmed by the owner on 2026-11-27: Property Management is no product competing with Liquibase, so the FSL does not restrict it. Frontend: Roboto font (OFL-1.1), argparse (Python-2.0).

## Acceptance criteria
- [x] `LICENSE` and `THIRD-PARTY-NOTICES.md` are in the repository root.
- [x] Both builds fail for a dependency with a forbidden or unknown license.
- [x] Users find the third-party licenses in the application.

## User documentation
Help: short section "Licenses" `{#licenses}` in getting started (or glossary) with link to the page; "What's new" entry.

## Not included
Contributor license agreements (decision 305); copyright headers in every source file.

## Open questions
Q17, Q18 – see `phase-8.md`.
