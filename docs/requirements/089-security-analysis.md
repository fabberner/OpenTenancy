# Feature: Security analysis

- **Phase:** 15 – Website, quality and usability, item 5
- **Status:** Done (2026-11-29)

## Goal
- **Review:** the code, the configuration and the self-hosting package are reviewed for security weaknesses before the test phase with real data.
- **Fix:** critical and high findings are fixed in the phase (decision 263).
- **Keep it so:** automatic scans keep the level (decision 264).

## Users and roles
Maintainer; results in `docs/security/`.

## Flow (main scenario)
1. **Manual review along OWASP Top 10 (2025) and ASVS level 2**, with these topics:
   - **Tenant isolation:**
     - every query runs with the tenant bound;
     - no `BYPASSRLS` role in the application;
     - jobs use `TenantContext.callWithTenant`;
     - attempts with ids of another organization fail (cross-tenant tests for every module).
   - **Authorization:**
     - every changing endpoint has a permission;
     - read endpoints check the permission for personal data (decision 71);
     - portal endpoints check the scope of the login (own lease, own ownership);
     - direct object references (IDOR) with ids of other tenants or owners.
   - **Authentication:** token validation (issuer, audience, expiry), logout, the invitation and access code flows (guessing, expiry, single use), Keycloak realm (brute-force protection, password policy, registration).
   - **Input and output:** SQL (jOOQ, no string concatenation), the restricted Thymeleaf mode (ADR-027), Markdown and HTML rendering in the frontend (XSS, sanitizing), CSV/Excel imports (formula injection in exports), PDF generation.
   - **Files:**
     - uploads: type check by content, size limits, image processing, EXIF data, SVG;
     - downloads: content disposition, no cross-tenant keys;
     - S3 keys.
   - **SSRF and external calls:** template images, email, any URL taken from input.
   - **Browser:** security headers and CSP in nginx and Caddy, CORS, cookies, clickjacking.
   - **Personal data:** logs and error responses without personal data, `toString()` redaction, the audit log, exports.
   - **Self-hosting:** `.env` permissions, secrets in images and logs, ports exposed, the Keycloak console only local, backup encryption, the docker socket.
2. **Tools (run locally now, in CI later):**
   - **Dependencies:** OWASP Dependency-Check (Gradle) and `npm audit` (frontend, website).
   - **Images:** Trivy for the four images (OS packages, misconfiguration).
   - **Secrets:** gitleaks over the history.
   - **Static analysis:** Semgrep with the Java/TypeScript rules; SonarLint is already required.
   - **Dynamic:** OWASP ZAP baseline scan against the local stack.
3. **Report** `docs/security/2026-12-security-analysis.md`:
   - each finding with severity (CVSS 4.0), location, scenario, fix or reason to accept;
   - medium and low findings become roadmap items.
4. **Fixes:** critical and high findings are fixed in this item, each with a regression test. If one is too big for this item, I stop and ask (deviation from the plan).

## Edge cases and error cases
- **False positives:** they are documented in a suppression file with a reason, never silently ignored.
- **No fix available** for a dependency: documented with a mitigation and a review date.

## Data
None (unless a fix needs it).

## Technical design (ADR-039)
- **CI job "Security · scans"** on pull requests and weekly:
  - Dependency-Check, `npm audit --audit-level=critical`, Trivy and gitleaks;
  - critical findings fail;
  - high findings show in the test report.
- **License checks** reject licenses that cannot be combined with AGPL-3.0, e.g. "proprietary" and SSPL; EPL/MPL only as separate modules (decision 258).

## Acceptance criteria
- [ ] The report covers every topic of step 1 with a result.
- [ ] No open critical or high finding; each fix has a test.
- [ ] Cross-tenant and IDOR tests exist for every module with endpoints.
- [ ] The scans run locally without critical findings; the CI job exists.

## User documentation
- None in the help, unless a fix changes something visible; label `no-docs` otherwise.
- `infra/self-hosting/README` gets the hardening notes.

## Not included
- An external penetration test.
- Certifications (ISO 27001, BSI).
- Bug bounty and a `SECURITY.md` with a reporting address: these come at the open source publication.

## Implementation notes (2026-11-29)
- **Report:** [`docs/security/2026-11-security-analysis.md`](../security/2026-11-security-analysis.md).
- **Findings:** no critical or high finding in the code. The images had critical and high findings in outdated base packages (fixed by upgrading when building).
- **Tools:** Trivy replaces OWASP Dependency-Check (no NVD key needed, one tool for jar, npm and images; ADR-039).
- **Fixed beyond the critical and high findings, because they were small:**
  - Content-Security-Policy and Permissions-Policy;
  - DATEV CSV injection;
  - the exact RLS policy test;
  - single-use refresh tokens;
  - no API documentation in installations.
- **Cross-tenant tests:** the generic database-level checks (exact policies, no widening policy, the application role without BYPASSRLS) cover every module; the existing endpoint tests and `PortalScopeCoverageTest` stay.
- **Licenses:** Liquibase 5 is under the FSL-1.1 and must be replaced before the AGPL publication (new roadmap item in Phase 17).
