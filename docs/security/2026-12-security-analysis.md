# Security analysis – December 2026

- **Follows:** [2026-11-security-analysis.md](2026-11-security-analysis.md) (requirement 089, state after PR #167).
- **Date:** 2026-12-08.
- **Scope:** `main` after PR #323 (2026.12.0-alpha.7). The focus is the attack surface added since the last analysis:
  - public pages without login: listings and applications (180), confirmations (185), contractor orders (177), calendar feed;
  - mailboxes with IMAP/SMTP and OAuth (158, 161), Paperless-ngx (163), OCR;
  - the full export and import (155);
  - the desktop and mobile apps;
  - the self-hosting package (Caddy modes).

  The core topics of the last analysis were checked again by sample.
- **Result:**
  - **two high findings**, both about client addresses behind the reverse proxy and both **confirmed by a test**;
  - three medium findings;
  - several low ones;
  - no finding in tenant isolation, authorization or the template engine.
- **Status (2026-12-08):** all findings are fixed or decided in phase 38 (requirement 188, decisions 542–551, PRs #324–#331); see the column "Status" and section 4.

## 1. Method

| Area | How |
|---|---|
| Code review | Manual review along the OWASP Top 10 (2025) and ASVS level 2, focused on the new public and integration paths |
| Dynamic | Requests against the local Docker stack (`http://localhost:8000`) with tokens of `admin.a`, `admin.b`, `reader.a` and `tenant.a`; read-only, except the rate-limit test with an unknown listing token |
| Reverse proxy | A throw-away `caddy:2.10.2-alpine` with the `servers`/`client_ip` settings of `infra/self-hosting/caddy/Caddyfile` |
| Images | Trivy 0.76.2 on the running backend, frontend, Keycloak and postgres images (HIGH/CRITICAL, fix available) |
| Dependencies | `npm audit` of the frontend (with and without dev dependencies) |
| Secrets | gitleaks 8.30.1 over the whole history with `.gitleaks.toml` |
| Database | Roles and RLS flags read from `pg_roles` and `pg_class` of the local database |

Not done this time: the OWASP ZAP baseline, Semgrep, and a check of the live NAS configuration.

## 2. Findings

| # | Severity | OWASP 2025 | Finding | Verified | Status |
|---|---|---|---|---|---|
| D1 | **High** | A06 Insecure Design / A04 | Rate limits and confirmation proofs use the proxy's address instead of the client's | **Test** | **Fixed** #325 (decision 542, ADR-059) |
| D2 | **High** (mode `external`) | A01 Broken Access Control | The Keycloak console block can be bypassed with a forged `X-Forwarded-For` | **Test** | **Fixed** #325 (decision 543) |
| D3 | Medium | A03 Injection (XSS) / A08 | Stored XSS on the app origin through imported documents of any MIME type, served inline without sandbox | Code | **Fixed** #328 (decisions 545, 546, ADR-060) |
| D4 | Medium | A05 Security Misconfiguration | The backend container holds the credentials of the PostgreSQL superuser | Code + DB | **Fixed** #329 (decision 547, ADR-061; the owner role keeps `BYPASSRLS`) |
| D5 | Medium | A06 Vulnerable Components | Images with fixable HIGH/CRITICAL CVEs; the automatic scans have not run since 2026-11-20 | Trivy | **Fixed** #326 (decision 544); Keycloak's own Guava stays until Keycloak updates it |
| D6 | Low | A10 SSRF | The Paperless address and the mailbox servers may point into the internal network | Code | **Fixed** #330 (decision 548; metering companies too) |
| D7 | Low | A07 Auth Failures | The state of the mailbox OAuth sign-in is not bound to the browser (mailbox binding) | Code | **Mitigated** #331: notice to the mailbox, audit log (decision 549); binding with SaaS |
| D8 | Low | A09 Logging | The nginx access log contains secret link tokens (path) | Code | **Fixed** #331 (decision 550) |
| D9 | Low | A08 | gitleaks reports two false positives in `scripts/sonar-local.sh`, so CI turns red | gitleaks | **Fixed** #326 |
| D10 | Low | A06 | npm dev dependencies: `cross-spawn` (critical, Windows only) and `tar` (high) | npm audit | **Fixed** #326 |
| D11 | Info | A07 | No two-factor requirement for staff; master realm without brute-force protection | Config | **Fixed** #325 (master realm), #331 (optional two-factor sign-in, decision 551) |

### D1 – Client address behind the proxy (high)

**What:**
- The backend does not read `X-Forwarded-For`. `server.forward-headers-strategy` is not set, and without a cloud platform Spring Boot does not install Tomcat's `RemoteIpValve`.
- So `request.getRemoteAddr()` is always the address of the nginx container. That affects:
  - every per-address limiter: `PublicListingService` (`apply:` 5/hour, `read:` 600/10 min), `ConfirmationService` (`confirm-write:` 60/hour, `confirm:` 600/10 min) and `ContractorOrderService` (`order-write:` 60/hour, `order:` 600/10 min);
  - the proof data of confirmations (`ConfirmationProof.ipPrefix`, decision 532).

**Test:** Seven applications with an unknown token, each with a different `X-Forwarded-For`, answered `202 202 202 202 202 429 429`. The limit is shared by all clients.

**Impact:**
- **Availability:** anyone can block, for every organization of the installation and without login:
  - all applications, with 5 requests per hour;
  - all confirmations and contractor answers, with 60 requests per hour;
  - all public pages, with 600 requests per 10 minutes.
- **Integrity of the proof:** every confirmation records the network of the Docker bridge (`172.18.0.0/24`) instead of the confirming person's, so the evidence is worthless.

**Fix:**
1. Set `server.forward-headers-strategy: native`. `RemoteIpValve` trusts only private addresses as proxies and takes the rightmost untrusted address.
2. Make sure nginx and Caddy each append their client correctly; nginx already uses `$proxy_add_x_forwarded_for`.
3. Add an integration test with `X-Forwarded-For`.
4. Also limit applications per listing and email, not only per address.

### D2 – Keycloak console reachable from outside in mode `external` (high)

**What:**
- `Caddyfile` trusts all private networks as proxies (`trusted_proxies static private_ranges`) and reads the client from `X-Forwarded-For`.
- Without `trusted_proxies_strict`, Caddy takes the **leftmost** address.
- Common reverse proxies in front (nginx with `$proxy_add_x_forwarded_for`, Synology, Traefik) **append** the real address. A client that sends `X-Forwarded-For: 10.0.0.1` itself is therefore seen as `10.0.0.1`.

**Test:** With the same `servers` block:
- `X-Forwarded-For: 203.0.113.9` → `403 Forbidden`;
- `X-Forwarded-For: 10.0.0.1, 203.0.113.9` → console reached, `client_ip=10.0.0.1`.

**Impact:**
- `/auth/admin` and the master realm are reachable from the internet. The only protection left is the password of `admin`.
- The master realm has no brute-force protection by default (D11).
- Modes `caddy` and `lan` are not affected: there the clients are not trusted proxies.

**Fix:**
1. Add `trusted_proxies_strict` in the `servers` block, or trust only the address of the proxy in front (`OT_TRUSTED_PROXY` from `.env`).
2. Turn on brute-force protection for the master realm in `update.sh`.
3. Add an install test that sends a forged header in mode `external`.

### D3 – Stored XSS through imported documents (medium)

**What:**
- `TransferImporter.storeFile` takes the document row from the export as it is, including `mime_type`, and stores the file with that type. Uploads, in contrast, check the type by content (`FileType.detect`).
- Some endpoints serve the stored type **inline** and **without** `Content-Security-Policy: sandbox`:
  - `GET /api/v1/public/listings/{token}/pictures/{id}`: no login, no `Content-Disposition`, no `nosniff`, unless a thumbnail exists;
  - `GET /api/v1/public/orders/{token}/photos/{id}`;
  - `ListingController`.
- nginx's general CSP allows `script-src 'self'`. An imported HTML "picture" can therefore load a second imported "picture" of type `text/javascript` from the same origin.
- On the app origin, such a script can get a token of the logged-in victim through a silent OIDC sign-in (`prompt=none`, public client with PKCE).

**Conditions:**
- An administrator imports a manipulated export. That is realistic when a portfolio is handed over from a previous property manager.
- Or, in installations with several organizations, the administrator of another organization does it.

**Fix:**
1. On import, determine the type with `FileType.sniff` and refuse other types or store them as `application/octet-stream`.
2. Serve every file through one helper with:
   - an allow list `image/jpeg|png|webp` for inline pictures;
   - `attachment` for everything else;
   - `X-Content-Type-Options: nosniff` and `Content-Security-Policy: default-src 'none'; sandbox`.
3. Add a coverage test like `RowLevelSecurityCoverageTest` for all endpoints that return files.

### D4 – Superuser credentials in the backend (medium)

**What:**
- In `infra/self-hosting/compose.yml` the backend gets `DB_MIGRATION_USERNAME: ot` with `POSTGRES_PASSWORD`, and `ot` is the superuser (`rolsuper`, `rolbypassrls`).
- The application itself connects correctly as `ot_app`.

**Impact:** Code execution in the backend, or a leak of its environment, gives full database access: RLS is bypassed, and `COPY … TO PROGRAM` runs commands in the database container.

**Fix:**
1. Have Liquibase run as a schema owner without superuser rights (e.g. `ot_owner`, `NOSUPERUSER NOBYPASSRLS`, owner of the tables). RLS stays in force because of `FORCE ROW LEVEL SECURITY`; changesets that need superuser rights (extensions) go into the init script of the database.
2. Alternatively, run the migrations as a one-shot container before the backend.

### D5 – Images and components (medium)

Trivy, HIGH/CRITICAL with a fix available:

| Image | Findings | Fix |
|---|---|---|
| Backend | `jackson-core` / `jackson-databind` 2.22.2: CVE-2026-89407, -89425, -91776, -91777 (high) | 2.22.3 |
| Frontend (Alpine 3.24.2) | `busybox` (CVE-2026-140044), `libssl3`/`libcrypto3` (CVE-2026-107494, -124709) | rebuild (`apk upgrade`) |
| Keycloak 26.8.2 | OpenJDK 21: CVE-2026-114938 **critical**, plus 4 high; `sqlite-libs` (3), `guava` (1) | the current Keycloak patch release |
| Postgres 19 | `openssl`/`libssl3t64` (2), `zstd` (1); `gosu` | rebuild (`apt-get upgrade`); `gosu` is skipped in the image scan (`--skip-files`, `ci.yml`), reason F3 (requirement 223) |

**Cause:** "Security · dependencies" and "Docker · images" have not run since GitHub Actions was blocked (2026-11-20).

**Fix:**
1. Bump the versions and rebuild the images.
2. Add Trivy (images and jar) and gitleaks to `scripts/ci-local.sh`, so the local checks cover the security scans as long as Actions is blocked.

### D6 – SSRF through addresses set by the organization (low)

**What:**
- The Paperless address (`ORGANIZATION_ADMIN`) and the IMAP/SMTP hosts of mailboxes are used without checking the target.
- That includes `db:5432`, `storage:8333`, `keycloak:8080` and the OCR service.
- Redirects are not followed (`Redirect.NEVER`).

**Impact:** Small with one organization per installation, because its administrator is the operator. It becomes relevant with several organizations (SaaS).

**Fix:**
1. Refuse loopback, link-local and the addresses of the Compose services.
2. Allow private networks only by a setting of the operator, since Paperless usually runs in the LAN.

**Follow-up (open-source audit, 2026-12-12):**
- The check is on by default; only the profiles `dev` and `desktop`, the local Docker stack and the integration tests switch it off.
- A host that passes is pinned: `OutboundResolverProvider` leaves out refused addresses in every later lookup of that host, so a DNS answer that changes between the check and the connection (DNS rebinding) cannot reach the installation. The backend image starts the application with `java -jar` on the extracted jar, so the JVM finds the provider; with the check on, the start fails without it.
- Every staff user may test the servers of their own mailbox, and the answer tells whether a server answered; the tests are limited to ten per user in ten minutes.

### D7 – Mailbox OAuth without browser binding (low)

**What:**
- `MailOAuth` binds the `state` to the user who started the sign-in, not to the browser.
- An employee can send another person the provider link that belongs to their own sign-in. After that person's consent, their mailbox is connected to the attacker's organization or user.

**Conditions:**
- The attacker is staff of the same installation.
- The victim agrees to the consent screen.

**Fix:**
1. On start, set a short-lived, HttpOnly, SameSite=Lax cookie with a hash of the state and compare it in the callback.
2. Alternatively, have the user confirm the address after the callback.

### D8 – Secret tokens in the nginx log (low)

**What:** `log_format privacy` logs `$uri`. That includes the tokens of:
- `/api/v1/public/{confirmations,orders,listings,applications}/…`;
- `/api/v1/calendar/feed/*.ics`;
- the frontend routes `/confirm/…` and the like.

**Impact:** Anyone who reads the logs can open confirmations, applications (with income details) and calendars.

**Fix:** Write these paths into the log with `map $uri $log_uri` and a regex that redacts the tokens; check it in CI like the query strings.

### D9 – gitleaks false positives (low)

**What:** `curl -u admin:admin` (the SonarQube default password, changed right away) and `-u "$token:"` in `scripts/sonar-local.sh` (commit `2a19e3b6`) are reported. "Security · secrets" will therefore fail on its next run.

**Fix:** Add both to the allowlist in `.gitleaks.toml`, with the reason.

### D10 – npm dev dependencies (low)

- `cross-spawn` (critical: command injection only on Windows with batch files) and `tar` (high: symlink containment) come in through build tools only.
- The production build has 0 findings.
- **Fix:** `npm audit fix` or overrides in `package.json`.
- Follow-up (2026-12-08): overrides for `glob` 13 → ^14.0.6 and `minimatch` 9–11 → ^11.0.10 (GHSA-c6wh-w8c3-cv3g, -qxr8-q827-836c, -3924-r96c-gp9w, -g3hv-75wg-m249, -c859-jr93-m5j4). `glob` 7.2.3 in electron-builder (`@electron/asar`, `rimraf` 2) stays: there is no fixed 7.x, glob 14 breaks its callback API, and it only runs while packaging the desktop app.
- Follow-up (2026-12-11): Dependabot alert #95 (GHSA-c6wh-w8c3-cv3g on `glob` 7.2.3 in `desktop/`) dismissed as "vulnerable code not used": the affected code (absolute `ignore` patterns composed with `slashRoot` in `src/ignore.ts`) only exists from glob 9; glob 7 matches `ignore` patterns differently. It goes away once electron-builder moves to `@electron/asar` 4 (uses glob 14).

### D11 – Two-factor and master realm (info)

- Keycloak supports OTP, but the realm does not require it.
- Staff (ADMIN, MANAGER, ACCOUNTANT) can see all tenant data and bank details of their organization.
- **Recommendation:**
  - require OTP for staff, as a setting of the installation, or at least offer it in the help;
  - turn on brute-force protection for the master realm (see D2).

## 3. Checked without findings

- **Tenant isolation:**
  - 195 of 195 tenant tables have `ENABLE` and `FORCE ROW LEVEL SECURITY`; the 6 without are the known exceptions (`audit_*`, Liquibase, `shedlock`, `installation_alert`);
  - `ot_app` and `app_rw` have neither `SUPERUSER` nor `BYPASSRLS`;
  - dynamic test: `admin.b` gets 404 for document 1 of organization A, and `admin.a` gets 200.
- **SECURITY DEFINER:**
  - all 15 functions set `search_path` and have `REVOKE ALL … FROM PUBLIC`;
  - the token functions take only hashes.
- **Authorization (dynamic):**
  - without a token → 401;
  - the portal login on the staff API → 403;
  - staff on the portal API → 403;
  - `tenant.a` sees only its own document (2) and ticket (1); other IDs → 404;
  - `ContractorOrderController`, `ConfirmationController` and `PublicListingController` reach only the record of their token.
- **Secret links:**
  - 32 random bytes (`SecureRandom`);
  - stored as SHA-256, and encrypted with AES-256-GCM (`SecretBox`, random nonce) only so they can be sent again;
  - format checked before the lookup;
  - unknown tokens → 404, or always 202 for the application form;
  - `Referrer-Policy` keeps the paths away from other origins.
- **Templates:**
  - `TemplateChecker` allows only plain variable paths;
  - every path segment is resolved against the declared variables;
  - no active elements, event attributes, external URLs or CSS imports;
  - OGNL (F6) remains unreachable.
- **Uploads:**
  - type by content (`FileType.detect`/`sniff`), including the public application uploads and portal photos;
  - downloads of documents and portal documents use `attachment`, `nosniff` and `CSP: sandbox`.
  - Exception: D3.
- **Frontend:**
  - no `innerHTML` or `bypassSecurityHtml`;
  - the two `bypassSecurityTrustResourceUrl` calls take blob URLs of type `application/pdf` the code created itself;
  - help Markdown is sanitized;
  - tokens are in `sessionStorage` (angular-auth-oidc-client);
  - strict CSP without `unsafe-inline` for scripts.
- **Keycloak (installation realm):**
  - PKCE S256, no direct access grants;
  - `verifyEmail`, password length 12, brute-force protection (10 attempts);
  - access token 5 minutes, refresh tokens single use.
- **Desktop app (Electron):**
  - `contextIsolation`, `sandbox` and `nodeIntegration: false` for all windows;
  - IPC only from the start page (`file:`);
  - navigation allowed only to the installation; `openExternal` only for `http(s)` and `mailto`;
  - certificate pinning per host after confirming the fingerprint (decision 288).
- **Mobile app:**
  - HTTPS only (`cleartextTrafficPermitted="false"`), no mixed content;
  - trust anchors are the system and certificates the user installed.
- **Mail:** STARTTLS is *required* when it is chosen; mailbox passwords and refresh tokens are stored encrypted (`SecretBox`).
- **Outgoing HTTP:** Paperless without redirects; timeouts set.

## 4. Order of the fixes (proposal)

| Order | Items | Effort |
|---|---|---|
| 1 | D1 (proxy headers in the backend) and D2 (Caddy `trusted_proxies_strict`, master realm brute force), each with a test | small |
| 2 | D5 (Jackson, rebuild the images, Keycloak patch) and D9, D10; add Trivy and gitleaks to `scripts/ci-local.sh` | small |
| 3 | D3 (type check on import, one file-response helper, coverage test) | medium |
| 4 | D4 (migration role without superuser; `update.sh` migrates existing installations) | medium |
| 5 | D8, D7, D6, D11 | small each |

## 5. Still open from the last analysis

- Review of the OGNL advisory F6: 2027-03-01.
- Persistent counter of wrong access-code attempts (F10): with SaaS operation.
- `SECURITY.md` with a reporting address: before the publication.
