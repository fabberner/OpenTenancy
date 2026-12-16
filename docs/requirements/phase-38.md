# Phase 38 – Security (phase run)

- **Status:** Approved 2026-12-08 (decisions 542–551).
- **Procedure:** phase run, see `docs/roadmap.md` ("Procedure per phase"); merged when the local checks are green (GitHub Actions is blocked).
- **Scope:** The fixes of the security analysis of December 2026 (`docs/security/2026-12-security-analysis.md`, added with the last item), findings D1–D11.

## Items and order
| # | Item | Findings | New ADRs |
|---|---|---|---|
| 1 | Client address behind the reverse proxies | D1, D2 | ADR-059 |
| 2 | Updates of images and dependencies, security scans in the local checks | D5, D9, D10 | – |
| 3 | Safe file responses; file types checked on import | D3 | ADR-060 |
| 4 | Migrations without superuser | D4 | ADR-061 |
| 5 | Check of outgoing addresses (Paperless, mailboxes) | D6 | – |
| 6 | Tokens out of the access log, notice on connected mailboxes, two-factor sign-in | D8, D7, D11 | – |

All items belong to requirement 188 (`188-security-fixes.md`).

## Stop points
- None expected. Item 4 changes the database roles of existing installations (`update.sh`); it is tested with `update-test.sh` and `backup-test.sh` before it is merged.

## Decisions taken on 2026-12-08
| # | Item | Decision |
|---|---|---|
| 542 | 1 | The backend takes the client address from `X-Forwarded-For` (Tomcat `RemoteIpValve`, private networks are trusted proxies, the rightmost untrusted address counts). Rate limits and confirmation proofs use it. |
| 543 | 1 | Caddy reads the client strictly from the right (`trusted_proxies_strict`) and passes only the address it determined to Keycloak and the frontend; the master realm gets brute-force protection. |
| 544 | 2 | Fixable high and critical findings of the images are fixed by updates; Trivy and gitleaks run in `scripts/ci-local.sh` as long as GitHub Actions is blocked. |
| 545 | 3 | On import (requirement 155) the type of every file is determined by its content; files of other types are imported as download only (`application/octet-stream`), and the result names how many. |
| 546 | 3 | Every file the API returns carries `X-Content-Type-Options: nosniff` and `Content-Security-Policy: default-src 'none'; sandbox`; only pictures (JPEG, PNG, WebP) and PDFs are shown inline, everything else is a download. |
| 547 | 4 | Migrations run as their own owner role `pm_owner` without superuser rights; the superuser stays in the database and backup containers. Existing installations are switched by `update.sh`. Changed on 2026-12-08 during implementation (asked and agreed): `pm_owner` keeps `BYPASSRLS`, because with row-level security the audit triggers, the setup of organizations, default cost types, demo data and every data migration would need policies or switches of their own. |
| 548 | 5 | Addresses of Paperless-ngx and mail servers must not point to loopback, link-local, multicast or the installation's own container network; private LAN addresses stay allowed. The desktop app allows loopback. |
| 549 | 6 | When a mailbox is signed in through Microsoft 365 or Google, the mailbox gets an email naming organization and user; the sign-in is recorded in the audit log. Binding the sign-in to the browser follows with SaaS operation. |
| 550 | 6 | The nginx access log writes secret link tokens as `***`. |
| 551 | 6 | Two-factor sign-in is optional for every login: the user menu links to the page of the login account where it is set up; the help explains it. No mandatory setting for now. |

## Open questions
All answered on 2026-12-08.
