# Phase 17 – Distribution (phase run)

- **Status:** Approved (2026-11-30, all questions as recommended; decisions 285–303 in `domain-model.md`).
- **Result (2026-11-30):**

  | Item | Status | Pull requests |
  |---|---|---|
  | 1 Liquibase 4.33 | done | #180 |
  | 2 First release and NAS | waits for GitHub Actions and the maintainer's request | – |
  | 3 Desktop app as client | done | #181 |
  | 4 Desktop app fully local | done (in three parts) | #184, #185, #186 |
  | 5 Open source publication | prepared; the switch waits for "Veröffentlichen" | #187 merged, #188 open (draft) |
- **Procedure:** phase run, see `docs/roadmap.md` ("Procedure per phase").
- **Scope:** the five items of Phase 17 (decisions 258, 272).

## Items and order
| # | Requirement | Depends on | New ADRs |
|---|---|---|---|
| 1 | `097-replace-liquibase.md` – Liquibase 5 (FSL) replaced by Liquibase 4.33 (Apache 2.0), existing databases unchanged | – | – (ADR-021 amended) |
| 2 | `098-first-release.md` – first private alpha `2026.12.0-alpha.1` and the NAS updated | **GitHub Actions**; 1 | – |
| 3 | `099-desktop-client.md` – Electron app as client of an installation (Windows, macOS, Linux), unsigned in the alpha | – | ADR-040 (desktop app) |
| 4 | `100-desktop-local.md` – the app fully local: bundled PostgreSQL and Java, own OpenID provider, documents on disk, local backups, no portal | 3 | ADR-041 (local operation) |
| 5 | `101-open-source-publication.md` – everything for AGPL-3.0 prepared; **the switch to public only on your "Veröffentlichen"** | 1, 3 (signing) | – |

- **Order:** the roadmap's order is changed in one point: the Liquibase replacement comes first, so that the first release already ships with the final migration tool.
- **Release:** item 2 is done as soon as GitHub Actions works again (expected early December); until then the phase goes on with 3–5.
- **Each item** has its own branch and pull request.

## Stop points
Beyond the usual ones (CI red and not fixable, an open domain question, a substantial deviation):
- **Release (item 2):** it is made when you ask for it (`docs/release.md`); then the NAS is updated.
- **Publication (item 5):** everything is prepared and merged privately. The repository, the packages and the website become public only after your explicit "Veröffentlichen".
- **Accounts:** an Apple Developer account, the SignPath application, and later a domain or host for the website need you. Where they are missing, the item is finished without them and the step stays on the checklist.

## Cross-cutting
- **GitHub Actions:** as in Phases 15 and 16, every item is checked locally before merging.
  - The desktop builds for Windows and Linux run in the release workflow on GitHub runners. Locally I build and test macOS and a Linux AppImage in a container; Windows is checked only by CI.
- **Help, "What's new", website:** items 3, 4 and 5 change what users see and update help (de/en), "What's new" and the website (decision 259). Items 1 and 2 have no visible change (`no-docs`, apart from the version heading of the release).
- **Size of the desktop packages:** client about 100 MB (Electron); local app about 250 MB (plus PostgreSQL and Java).

## Open domain questions
All questions were answered as recommended on 2026-11-30 (decisions 285–303).

| # | Item | Question | Recommendation |
|---|---|---|---|
| Q-L1 | Liquibase | Liquibase 4.33 (keep the XML changesets) or Flyway (convert all 107 changesets to SQL)? | Liquibase 4.33 now; Flyway only if 4.x stops working with Spring Boot |
| Q-R1 | Release | How does the NAS get the private images? | A personal access token (fine-grained, `read:packages`, 1 year) stored only on the NAS, renewed by reminder task |
| Q-R2 | Release | The NAS has no backup target yet: update without backup, or first configure one (e.g. a USB disk or a share on another device)? | First a backup target on another device or USB disk; until then `--without-backup` with a manual `pg_dump` before the update |
| Q-D1 | Desktop client | Self-signed certificate of the NAS: trust after showing the fingerprint once, or require installing the CA in the operating system? | Fingerprint once in the app (pinned per address); installing the CA stays possible |
| Q-D2 | Desktop client | Name of the app and of the packages? | "Property Manager" (de: „Hausverwaltung"), bundle id `org.opentenancy.desktop` – or your product name, if you want one before the publication |
| Q-D3 | Desktop client | Several installations in one app (e.g. own houses and a client's)? | Yes, a list to choose from at start |
| Q-LO1 | Local app | Only one user, or several local users with roles on the same computer? | Several local users with roles (the same role model); one is the default |
| Q-LO2 | Local app | "Stay logged in on this computer"? | Offered, off by default; the session ends after 12 hours of inactivity otherwise |
| Q-LO3 | Local app | Sending emails from the local app via the user's SMTP account (password stored encrypted)? | Yes, optional; without it letters and statements are PDFs for post |
| Q-LO4 | Local app | Backups: folder of the user's choice, on every quit and at most daily, 30 kept, encrypted with a backup password? | Yes; warning after 7 days without backup |
| Q-LO5 | Local app | Encrypt the database files of the app itself? | No; recommend the disk encryption of the operating system (BitLocker, FileVault, LUKS) in the help and at the first start |
| Q-LO6 | Local app | Moving from the local app to a server installation later? | Not in this phase; later as "Export for a server" (database dump and documents in the format of the server restore) |
| Q-O1 | Publication | The publication itself: prepared in this phase, made public only on your "Veröffentlichen" – right? | Yes |
| Q-O2 | Publication | License header in every source file? | No; `LICENSE`, `NOTICE` and the repository are enough (common for AGPL projects); SPDX identifiers in `package.json` and the Gradle build |
| Q-O3 | Publication | Security reporting address: `opentenancy@outlook.de` or a separate one? | The existing address, with GitHub's private vulnerability reporting switched on in addition |
| Q-O4 | Publication | Code of conduct? | Contributor Covenant 2.1 with the contact address |
| Q-O5 | Publication | Apple Developer account (99 USD per year) for signed and notarized macOS builds? | Yes, at the publication; until then unsigned builds (decision 272) |
| Q-O6 | Publication | Where does the website go online? | GitHub Pages of the public repository (free, no own server); a domain of your own can point to it later |
| Q-O7 | Publication | Version of the first public release: still alpha, or `YYYY.MM.0`? | Still alpha (`-alpha.N`) until you declare the test phase finished; the publication does not end the alpha by itself |
