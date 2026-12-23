# Phase 18 – Identity and publication (phase run)

- **Status:** Approved (2026-11-30, all questions as recommended; decisions 304–310, 311–325 and 326 in `domain-model.md`).
- **Result (2026-12-01):**

  | Item | Status | Pull requests |
  |---|---|---|
  | 1 Major updates | PostgreSQL 19 done; TypeScript 7 postponed (Angular, typescript-eslint) | #193 |
  | 2 OpenTenancy | done; repository transfer, image location and tap are steps of the switch | #197 |
  | 3 Icon and colors | draft B "key in the O" (decision 326); icons, favicons, website, login pages | #203 |
  | 4 Website and demo data | done | #200 |
  | 5 GitHub ready | done; settings applied by script at the switch | #198 |
  | 6 SonarQube | local baseline 0 bugs / 0 vulnerabilities; SonarQube Cloud at the switch | #199 |
  | Routine updates | Dependabot minor/patch | #201 |
- **Procedure:** phase run, see `docs/roadmap.md` ("Procedure per phase").
- **Scope:** decisions 304–310 (2026-11-30): new product name **OpenTenancy**, icon and colors, website, the GitHub repository ready for the public, SonarQube, the pending major updates. Phase 19 (design and usability) and Phase 20 (mobile apps) follow; the publication itself still waits for "Veröffentlichen".

## Items and order
| # | Requirement | Depends on | New ADRs |
|---|---|---|---|
| 1 | `102-major-updates.md` – PostgreSQL 19 and TypeScript 7 evaluated and, where possible, done before the first release | – | – |
| 2 | `103-rename-opentenancy.md` – "Property Manager" becomes **OpenTenancy** everywhere users and contributors see it; internal names stay | domains and GitHub organization (you) | ADR-042 (names) |
| 3 | `104-brand-icon.md` – icon and colors: three drafts, your choice, then app icons, favicons, website, login pages | 2 | – |
| 4 | `105-website-showcase.md` – screenshots open large, always light, dark mode as a feature, demo data that show the features well | 3 | – |
| 5 | `106-github-ready.md` – CLA instead of DCO, workflows only where needed, settings for outside contributors, issues, discussions, Pages with the own domain | 2 | – (ADR-026 amended) |
| 6 | `107-sonarqube.md` – SonarQube Cloud in the pipeline, prepared privately with one local scan; switched on at the publication | 5 | – |

- **Order:** the major updates first, so the first release already has the final database version; then the name, because icon, website and repository depend on it.
- **Each item** has its own branch and pull request, checked locally as long as GitHub Actions is blocked.
- **Phase 17 leftovers** stay where they are: the first release (Phase 17 item 2) when Actions works and you ask for it; the switch on "Veröffentlichen" (`docs/publication.md`, extended by this phase).

## Stop points
Beyond the usual ones (CI red and not fixable, an open domain question, a substantial deviation):
- **Domains and GitHub organization (item 2):** you register `opentenancy.org` and `opentenancy.de` and create the GitHub organization `opentenancy`. Until then item 2 renames everything in the code and leaves the transfer of the repository and the image location as a step on the switch checklist.
- **Icon (item 3):** I show three drafts as a page; you choose one (or ask for changes). Without a choice the item waits; items 4–6 continue.
- **CLA text (item 5):** I write it from a known template; I recommend a lawyer reads it before the publication (it is not legal advice). *Closed 2026-12-23: the maintainer goes without the review (decision 322).*
- **SonarQube Cloud (item 6):** needs a login with your GitHub account at the switch; before, only the local scan.

## Cross-cutting
- **Help, "What's new", website:** items 2, 3 and 4 change what users see: help (de/en) with new screenshots, "What's new" ("OpenTenancy"), website (decision 259). Items 1, 5 and 6 have no visible change (`no-docs`, `no-website`).
- **Existing installations:** only the NAS (and development machines). Item 2 ships the image rename in `update.sh` so the NAS changes over with the next update; item 1 ships the database upgrade the same way.
- **Phase 19 already decided** (2026-11-30, recorded in the roadmap): automatic logout after 30 minutes of inactivity (configurable, also in the portal) and profile pictures for staff and portal users, visible to others.

## Open domain questions
All questions were answered as recommended on 2026-11-30 (decisions 311–325).

| # | Item | Question | Recommendation |
|---|---|---|---|
| Q-M1 | Majors | PostgreSQL 19 now (before the first release) or stay on 18? | 19 now, if Testcontainers, the bundled desktop binaries (zonky) and the self-hosting backup work with it; the NAS upgrades with dump and restore in `update.sh`. Otherwise stay on 18 and ignore 19 in Dependabot until they do. |
| Q-M2 | Majors | TypeScript 7? | Frontend stays on 6 until Angular supports 7 (Dependabot ignores the major); desktop and website move to 7 if `typescript-eslint` supports it. |
| Q-N1 | Name | Rename internal names too (Java packages `org.opentenancy`, database `propertymanagement`, Keycloak realm, environment variables)? | No. Only what users and contributors see: product name, window and page titles, help, website, emails, repository, images, desktop app name and id, Homebrew. Internal names stay (no migration risk for installations). |
| Q-N2 | Name | Name in the German interface? | "OpenTenancy" in both languages; a subtitle where space allows: „Hausverwaltung für Vermieter" / "Property management for landlords". |
| Q-N3 | Name | Where does the repository go? | `github.com/opentenancy/opentenancy` (transferred; GitHub redirects the old address), images `ghcr.io/opentenancy/opentenancy-*`, Homebrew tap `opentenancy/homebrew-tap` with the cask `opentenancy`. |
| Q-N4 | Name | Desktop app id and data folder? | Bundle id `org.opentenancy.desktop`; the data folder becomes "OpenTenancy"; an existing "Property Manager" folder is moved on the first start. |
| Q-N5 | Name | Contact address (security, code of conduct, support)? | `opentenancy@outlook.de` stays until the domain has a mailbox; then `security@` and `hello@opentenancy.org` as forwardings to it. |
| Q-B1 | Icon | Colors? | Chosen with the icon: each of the three drafts brings a primary color; the Material theme uses it from Phase 19 on (item 3 changes only icons and the login pages). |
| Q-W1 | Website | Pictures of houses in the demo data? | Yes, a few photos under CC0 (no person, no readable house number, source list in `NOTICE`); no photos of real houses of yours. |
| Q-W2 | Website | Better demo data: extend the existing demo data or a separate showcase set? | Extend the existing demo data (profile `dev`), so help, website and E2E show the same; existing E2E expectations are adapted where needed. |
| Q-W3 | Website | Domain? | `opentenancy.org` as the address of the website (GitHub Pages, custom domain with HTTPS); `opentenancy.de` forwards to it (German pages under `/de/`). |
| Q-G1 | GitHub | Which CLA, how signed? | A CLA based on the Apache Individual CLA with the explicit right to license contributions under other terms (commercial licenses, decision 305); signed once per person by a comment on the first pull request (CLA Assistant Lite as a workflow, signatures in a branch of the repository, no outside service). Companies on request. |
| Q-G2 | GitHub | Who grants commercial licenses? | You as a natural person (as in `NOTICE`), until there is a company. |
| Q-G3 | GitHub | When does CI run? | On pull requests and on `main` after a merge; jobs only for changed areas (backend, frontend, desktop, website, docs); a new push cancels the older run; the full run weekly on `main`. Desktop packages only in the release. |
| Q-G4 | GitHub | Workflows of outside contributors? | Run only after your approval ("Require approval for all outside collaborators"); they never get secrets. |
| Q-G5 | GitHub | Issues and discussions? | Issues for bugs and feature requests (forms exist), Discussions for questions and ideas; labels for area, type and "good first issue". |
| Q-S1 | Sonar | How strict? | Quality gate "Sonar way" on new code as a required check; the first local scan fixes all bugs, vulnerabilities and security hotspots, code smells only when the code is touched. |
