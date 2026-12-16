# Security analysis – November 2026

- **Requirement:** 089 (Phase 15), decisions 263 and 264, ADR-039.
- **Date:** 2026-11-29.
- **Scope:** backend, frontend, website, Keycloak realms, Docker images and the self-hosting package at `main` after PR #167.
- **Result:** no critical or high finding in the code. The **images** had critical and high findings in outdated base packages; they are fixed. Three medium findings and the low ones are fixed or accepted with a reason; two items remain for later (section 5).

## 1. Method

| Area | How |
|---|---|
| Code review | Manual review along OWASP Top 10 (2025) and ASVS level 2, topics of requirement 089 |
| Dependencies | Trivy 0.76.2 on the backend jar (Gradle has no lock file) and the npm lock files of frontend and website |
| Images | Trivy on the backend, frontend, postgres and installer images |
| Configuration | Trivy (Dockerfiles, Compose) and Semgrep 1.187.0 (`p/default`, `p/owasp-top-ten`, `p/secrets`; 1208 files) |
| Secrets | gitleaks 8.30.1 over the whole Git history |
| Dynamic | OWASP ZAP 2.17.0 baseline scan against the Docker stack (`http://localhost:8000`) |
| Licenses | Backend license report and allow list against AGPL-3.0 (decision 258) |

Severity follows CVSS 4.0 qualitatively (critical / high / medium / low / info).

## 2. Findings

| # | Severity | Finding | Status |
|---|---|---|---|
| F1 | **Critical/High** | Frontend image (nginx-unprivileged Alpine): brotli (critical), curl, libexpat, libxml2, libxslt, musl, zlib (high), fixes available | **Fixed:** `apk upgrade` when building; 0 high/critical |
| F2 | **High** | Postgres image (Debian 13): Kerberos libraries, zstd, zlib, fixes available | **Fixed:** `apt-get upgrade` when building; 0 high/critical |
| F3 | High (not reachable) | `gosu` in the official postgres image built with an old Go standard library (one critical, several high advisories) | **Accepted:** gosu only switches from root to `postgres` at start, with no network or TLS; skipped in the image scan with this reason |
| F4 | Medium | No Content-Security-Policy and no Permissions-Policy | **Fixed:** strict CSP (`script-src 'self'`, connections only to the own origin and the OIDC authority, `frame-ancestors 'none'`, `object-src 'none'`), Permissions-Policy (camera for meter photos only); Angular's inline critical-CSS loader switched off; E2E test for CSP violations |
| F5 | Medium | DATEV export without CSV-injection protection; booking texts can come from imported bank statements | **Fixed:** formula-like texts get a leading apostrophe, as in the other exports; unit test |
| F6 | Medium | OGNL 3.3.4 (through Thymeleaf): sandbox bypass via reflection (CVE-2026-113730) | **Accepted:** not reachable – templates are checked before rendering, and expressions may only read declared fields of map variables (`TemplateChecker.resolve`); the data are strings, flags, lists and maps only (`SafeTemplateEngine.requireSafe`). Thymeleaf 3.1 needs OGNL 3.3. Review 2027-03-01 (`.trivyignore`) |
| F7 | Medium (test gap) | The row-level security test only checked that a policy *contains* `current_tenant_id()`; `… OR true` or a further permissive policy would have passed | **Fixed:** exact policy expressions, no further policy for the application role (the four lookup policies of the SECURITY DEFINER functions belong to the owner role), the application role can neither bypass RLS nor act as superuser |
| F8 | Low | Refresh tokens could be reused | **Fixed:** `revokeRefreshToken` with no reuse in both realms; `update.sh` sets it for existing installations |
| F9 | Low | API documentation (`/v3/api-docs`, Swagger UI) without login on the backend port | **Fixed for installations:** switched off in the self-hosting package. It was not reachable from outside before either (Caddy and nginx forward only `/auth` and `/api`) |
| F10 | Low | Wrong access-code attempts are counted per login in memory; self-registration allows many logins | **Accepted:** 8 characters from 31 (≈ 8.5 × 10¹¹ codes), single use, 90 days; brute force over many accounts stays infeasible. Revisit with SaaS (several instances) |
| F11 | Info | Dockerfiles of installer and postgres run as root | **Accepted:** the installer must give the copied files to the owner of the folder; the postgres entrypoint drops to `postgres`. Frontend (`USER 101`, now explicit) and backend (`app`) run unprivileged |
| F12 | Info | gitleaks: a deliberately wrong backup key in a test, the documented development password in a removed README | **Accepted** in `.gitleaks.toml` |
| F13 | Info | ZAP: `style-src 'unsafe-inline'`, no COEP, cacheable bundles, "dangerous JS functions" in a library bundle | **Accepted:** Angular needs inline styles; COEP would need CORP headers for blobs without a benefit here; hashed bundles are meant to be cached |

## 3. Topics without findings

- **Tenant isolation:**
  - every tenant table has `ENABLE`/`FORCE ROW LEVEL SECURITY` and the exact policy;
  - the application connects as `ot_app` (`NOSUPERUSER NOBYPASSRLS`) in development, tests and installations, and jobs bind the tenant;
  - tenant isolation lives in the database, so it covers every module and every endpoint; the policy tests are module-independent.
- **Authorization:**
  - every changing staff endpoint has `@PreAuthorize`, except the own settings (tour, language) and accepting an invitation, which belong to the login itself;
  - `/api/v1/portal/**` requires the role PORTAL, and `PortalScopeCoverageTest` makes every portal endpoint part of the isolation tests;
  - staff can never use the portal API, and other paths are denied (`denyAll`).
- **Authentication:**
  - tokens are validated against the issuer and the Keycloak keys;
  - invitation tokens are random, stored as hash, single use, 7 days;
  - Keycloak: brute-force protection, password length 12 (not username or email), email verification, PKCE (S256), no implicit flow or direct access grants, exact redirect URIs.
- **Injection:** SQL only through jOOQ (no string concatenation found); templates in the restricted Thymeleaf mode (ADR-027); the frontend has no `bypassSecurityTrust…`, and the help Markdown is sanitized.
- **Files:**
  - type by content (PDF, JPEG, PNG, WebP; no SVG), 20 MB per file and 60 megapixels per picture;
  - pictures are re-encoded without EXIF data;
  - storage keys are random, and documents are reached only through tenant-checked rows.
- **Exports:** CSV/Excel of reports and contacts neutralize formulas (now also DATEV, F5).
- **SSRF:** templates and the PDF renderer load no external resources (ADR-005); CSS `url()` is restricted.
- **Errors and logs:** problem details without rejected values; unhandled errors without message; no personal data in `toString()` of the records; nginx logs no query strings.
- **Self-hosting:**
  - only Caddy publishes ports, and the Keycloak console is blocked for public addresses;
  - `.env` has mode 600;
  - no Docker socket or privileged containers;
  - backups are encrypted (AES-256).

## 4. Licenses and AGPL-3.0 (decision 258)

- Multi-licensed libraries (Logback, Jakarta APIs, Angus, Javassist, OpenHTMLtoPDF) all offer an AGPL-compatible choice (EPL-2.0 with secondary license, Apache-2.0, LGPL).
- EPL-1.0, CDDL-1.0 and MPL-1.1 are no longer in the allow list (no dependency needs them), so an incompatible library fails the build.
- **Liquibase 5 is under the Functional Source License 1.1** (source-available, with a non-compete clause). It cannot be part of an AGPL-3.0 distribution. **Done (2026-11-30, requirement 097):** Liquibase is pinned to 4.33.0 (Apache-2.0), and the exception in the license allow list is removed.

## 5. Open items (roadmap)

| Item | When |
|---|---|
| ~~Replace Liquibase 5 (FSL-1.1) before the AGPL publication~~ | done 2026-11-30 (requirement 097) |
| Review the accepted OGNL advisory (F6) when Thymeleaf supports OGNL 3.4 | 2027-03-01 |
| Persistent counter of wrong access-code attempts (F10) | with SaaS operation |
| `SECURITY.md` with a reporting address | Phase 17, publication |

## 6. Automatic scans (ADR-039)

- **`security.yml`:**
  - "Security · secrets": gitleaks over the history;
  - "Security · dependencies": Trivy on the backend jar and both npm lock files.
  - Runs on pull requests, on `main` and weekly. Critical findings fail; high and medium findings are listed.
- **`ci.yml` › "Docker · images":** Trivy on the four images; critical findings fail.
- **Accepted findings:** `.trivyignore` and `.gitleaks.toml`, each with its reason.
