# Investigation: Operation

**Status:** Decided (2026-11-27): self-hosting first, SaaS in a later phase; continuous backups as standard. See ADR-031.
**Roadmap item:** Investigations – "Operation: cloud (e.g. Hetzner, Scaleway, Render, Fly.io instead of Heroku), local, own server or NAS (ARM images, backups); standalone desktop app (Electron/Tauri) and what it would need".
**Result:** this document and ADR-031. No code.

## Decisions (2026-11-27)
- **Operation model:** the focus is **self-hosting** – each customer (a private landlord or a property management company) runs the application on their own server, a rented server or a NAS. **SaaS** operated by us for several organizations is interesting for a later phase; the architecture keeps it possible (multi-tenancy with row-level security, ADR-002).
- **Target groups:** private landlords and property management companies, both.
- **Backups:** continuous (point-in-time recovery), not only nightly dumps.
- **MCP interface:** later ([MCP interface](mcp-interface.md)).

## 1. What has to run

The Compose stack (ADR-009) is the unit of operation. Measured on 2026-11-27 with demo data, idle:

| Service | Image | Memory (idle) | Persistent data |
|---|---|---|---|
| Backend (Spring Boot, Java 25) | `opentenancy/backend`, 421 MB | ~600 MB | none |
| Frontend (nginx) | `opentenancy/frontend`, 85 MB | ~10 MB | none |
| PostgreSQL 18 | `postgres:18` | ~75 MB (grows with data) | database |
| Keycloak 26.8 | `quay.io/keycloak/keycloak` | ~880 MB | users, sessions (dev mode: embedded H2) |
| SeaweedFS (S3) | `chrislusf/seaweedfs` | ~180 MB | documents, pictures |
| Mailpit | local only | – | – (replaced by the customer's SMTP relay) |

**Sizing:** 4 GB RAM is the minimum for one installation, 8 GB is comfortable (JVM heaps, PostgreSQL cache, peaks while generating PDFs or bulk runs). Storage is dominated by documents and pictures: plan with 1–5 GB per 100 units and year.

**Already prepared:** row-level security (ADR-002), ShedLock for jobs (ADR-007), any S3-compatible storage by configuration (ADR-004), SMTP relay by environment variables (ADR-014), runtime configuration of the frontend (`/config.json`), health checks in both images, no external font/CDN requests.

**Missing for an installation at a customer** (the feature "Self-hosting package", section 5):
1. **Keycloak** runs in `start-dev` with an embedded database and a fixed `localhost` URL. An installation needs `start` with its own database in the same PostgreSQL, the customer's hostname, a realm without demo users, SMTP for password reset and brute-force protection.
2. **Images** are built on the developer machine (arm64) and not published. Customers need ready images for their architecture: multi-arch builds (`linux/amd64`, `linux/arm64`) in CI, published in a registry (GitHub Container Registry).
3. **TLS and the public entry:** a reverse proxy with automatic certificates (Caddy).
4. **Backups and restore** built in (section 4).
5. **Secrets:** generated at installation into an `.env` file instead of the `*_dev_only` passwords.
6. **Monitoring:** the application itself shows backup, email and job status to administrators and warns (section 4.5).
7. **Setup and updates:** one setup command, one update command, a documented rollback.

## 2. Where customers run it

| | Own Linux server / rented VM | NAS (e.g. Synology DS723+) | One computer | Desktop app |
|---|---|---|---|---|
| Typical customer | property management, landlord with an IT service provider | private landlord, small office | trial only | – |
| Portal for tenants/owners | yes (public hostname) | only if published to the internet | no | no |
| Backups | built in, target off the machine | built in, target off the NAS | built in | own solution |
| Our effort | package + docs | package + docs (amd64, Container Manager) | none | large (see 2.4) |

### 2.1 Own server or rented virtual server
Any Linux machine with Docker and Compose, 8 GB RAM. For customers without a server: a rented EU server, e.g. Hetzner (CX23 2 vCPU/4 GB ~€5.49, 8 GB machines about twice that, after the 2026 price increases) or Scaleway (DEV1 range similar). The help names requirements, not a provider.

### 2.2 NAS
A typical NAS (x86_64, 16 GB, e.g. a Synology DS723+) runs the stack in Container Manager as a Compose project. Needs the `linux/amd64` images. Access in the local network or via VPN (Tailscale, WireGuard); publishing it to the internet (DynDNS, reverse proxy with certificate, both built into DSM) is needed for the portal and is a security decision of the customer. The backup target must be outside the NAS (section 4).

### 2.3 Platform as a service, Kubernetes
Not for self-hosting customers. For our own later SaaS operation see section 6.

### 2.4 Desktop app (Electron or Tauri) – not now
A desktop app would bundle the Angular frontend in a window and start the backend locally:

| Part today | In a desktop app |
|---|---|
| Angular in nginx | Tauri (system web view) or Electron (bundles Chromium, ~150 MB more) |
| Spring Boot backend | Sidecar with its own Java runtime (jlink, ~80 MB) or GraalVM native image |
| PostgreSQL with RLS | Bundled PostgreSQL binaries per platform; SQLite/H2 are no option (RLS, jsonb, triggers, Liquibase changesets are PostgreSQL-specific) |
| Keycloak | Not bundled; a second authentication mode (local single-user login) |
| SeaweedFS | A second document storage implementation on the file system |
| SMTP | The user's own SMTP account (encrypted credentials, deferred in ADR-014) |
| Tenant/owner portal | Not possible (needs a server reachable from the internet) |
| Distribution | Code signing/notarization (macOS, Windows), update mechanism, builds for three platforms |

Several weeks for a first version plus permanent cost for platforms, signing and updates, and every feature would need two modes. The self-hosting package on a NAS or a small rented server serves private landlords without these costs.

## 3. Installation package

```
infra/self-hosting/
  compose.yml          backend, frontend, PostgreSQL (with pgBackRest), Keycloak, SeaweedFS, Caddy, backup jobs
  .env.example         hostname, SMTP, backup target and key, image version
  setup.sh             checks Docker/RAM/ports, asks for hostname and SMTP, generates secrets and .env,
                       creates the Keycloak realm and the first administrator, starts the stack
  update.sh            backup, pull new image version, up -d (Liquibase migrates on start), health check
  backup/              pgBackRest configuration, restore.sh, document sync
  README.md            operations handbook (in German and English)
```

- **Images** with fixed versions from the registry; `update.sh` switches the version in `.env`. Rollback = restore to the point before the update (migrations are not reversed).
- **First administrator and organization** are created by `setup.sh` (today they come from the demo data and the Keycloak dev realm).
- **Help chapter** "Installation and operation" for administrators: requirements, setup, updates, backups, restore, publishing the portal.

## 4. Continuous backups

### 4.1 Database: WAL archiving with point-in-time recovery
PostgreSQL writes every change to the write-ahead log (WAL) first. With archiving, every finished WAL segment is copied to a second location at once; together with regular full backups the database can be restored to **any point in time**, e.g. just before an accidental deletion.

- **Tool:** [pgBackRest](https://pgbackrest.org) – compression, encryption, parallel restore, repositories on S3, SFTP, Azure, GCS or a mounted file system; one command for backup, status and restore.
- **Image:** `postgres:18` plus pgBackRest, configured from `.env`:
  - `archive_mode = on`, `archive_command = 'pgbackrest --stanza=ot archive-push %p'`
  - `archive_timeout = 60s` – even with little activity a segment is archived at least every minute.
- **Schedule:** full backup weekly, differential backup daily, WAL continuously. Retention: 4 full backups (about one month of points in time); configurable.
- **Keycloak** has its own database in the same PostgreSQL and is covered by the same backup.
- **Recovery point objective:** about one minute. **Recovery time:** minutes up to an hour, depending on the amount of data.

### 4.2 Backup target
- Configurable in `.env`: S3 storage (e.g. Hetzner Object Storage ~€4.99/month incl. 1 TB, Backblaze B2, Scaleway), SFTP (e.g. Hetzner Storage Box BX11 €3.20/month for 1 TB), or a mounted share of another device.
- **Never on the same disk as the database.** On a NAS, the target is an external storage or the cloud; `setup.sh` refuses a target on the data volume.
- **Encryption:** the repository is encrypted (AES-256) with a key generated by `setup.sh`. The customer must keep the key apart from the server – without it, no restore. The setup shows it once and asks to confirm it was stored.

### 4.3 Documents and pictures
- Documents are written once and never overwritten (each upload gets a new random key, ADR-004), so a continuous copy is enough: every 5 minutes `rclone copy` from SeaweedFS to the backup target (alternatively SeaweedFS' own `weed filer.backup`).
- **Deletions reach the backup late:** a deleted file stays in the backup as long as WAL backups are kept (retention of section 4.1), so a database restored to an earlier point in time finds all files it references. After that, a clean-up job removes it – this is how deleted data disappears from backups (deletion concept, GDPR).

### 4.4 Restore
- `backup/restore.sh --time "2026-11-27 14:32"` (or `--latest`): stops backend and Keycloak, restores the database into a new volume, restores missing documents, starts the stack and runs the health checks. The old volume is kept until the administrator confirms.
- **Restore test:** a monthly automatic test restores the latest backup into a temporary stack and checks it (row counts, a sample of documents); the result appears in the backup status. Without a tested restore there is no backup.
- In our CI: one job runs setup, backup, data change and point-in-time restore against the Compose stack.

### 4.5 Monitoring in the application
- If archiving fails (target unreachable, key wrong), PostgreSQL keeps WAL segments locally until the disk is full. The backend therefore reads `pg_stat_archiver` and the pgBackRest status (via a small status file written by the backup container).
- Settings › **Backup** (administrators): last full backup, WAL archive up to, last restore test, free disk space.
- Problems create a task for administrators and an email (archive older than 15 minutes, no full backup for 8 days, failed restore test, disk over 85 %).

### 4.6 GoBD
Retention of documents (10 years) is enforced in the application (retention dates); backups are not the archive. Write protection (object lock) is a later step (ADR-004).

## 5. Feature "Self-hosting package"
Everything above as one roadmap item before the first customer installation:
- multi-arch images in CI, published in GHCR (needs GitHub Actions again);
- `infra/self-hosting/` with Compose file, Caddy, `.env.example`, `setup.sh`, `update.sh`;
- Keycloak production configuration, realm without demo users, first administrator from the setup;
- PostgreSQL image with pgBackRest, schedules, document copy, `restore.sh`, monthly restore test;
- backup status page and warnings in the application;
- operations handbook and help chapter "Installation and operation" (de/en);
- CI job: setup → backup → point-in-time restore.

Effort: about 2–3 weeks; the backup part about 3–5 days of it.

## 6. Later: SaaS operation
For a later phase, when we operate the application for several organizations:
- **Where:** one EU virtual server first (Hetzner or Scaleway, 8–16 GB) with the same Compose stack; later managed PostgreSQL and object storage of the provider (configuration only). **Not** PaaS: Heroku is in sustaining engineering since February 2026, Fly.io/Render cost several times as much for this stack (managed PostgreSQL alone from $38/month at Fly.io) and are US companies; Kubernetes only with many installations.
- **Reuses** the self-hosting package (images, Keycloak configuration, pgBackRest, monitoring).
- **Adds:** organization sign-up and billing, our own data processing agreement with customers, record of processing and TOMs, an uptime target, 24/7 alerting, a status page, support processes.

## Open questions
1. ~~**Where in the roadmap** does the self-hosting package go?~~ **Decided (2026-11-27):** its own phase, Phase 12 (after Phase 11); moved to Phase 14 on 2026-11-28, after the new Phases 12 and 13.
2. ~~**Distribution:** private images in GHCR need a login at the customer – public images, or access per customer?~~ **Resolved (2026-12-12):** public images (requirement 101).
3. ~~**Business model** (vision, open question 5) for self-hosting customers: free, license, open source?~~ **Resolved (2026-12-12):** open source under the AGPL-3.0-only, no license keys.

## Sources (checked 2026-11-27)
- Hetzner price increases 2026: [Northflank](https://northflank.com/blog/hetzner-cloud-server-price-increases), [WZ-IT](https://wz-it.com/en/blog/hetzner-price-increase-june-2026-cpx-ccx-alternatives/), [costgoat (Nov 2026)](https://costgoat.com/pricing/hetzner)
- Hetzner [Object Storage](https://www.hetzner.com/storage/object-storage/), [Storage Box BX11](https://www.hetzner.com/storage/storage-box/bx11)
- Scaleway [pricing update 2026](https://www.scaleway.com/en/blog/a-transparent-update-on-scaleway-pricing/), [managed databases](https://www.scaleway.com/en/pricing/managed-databases-pricing/)
- Fly.io [resource pricing](https://docs.fly.io/about/pricing); Railway/Render/Fly comparison: [bex.co](https://bex.co/blog/2026/10/14/railway-vs-render-vs-flyio-july-benchmark-cost-teardown)
- Heroku sustaining engineering: [The Register](https://www.theregister.com/2026/02/09/heroku_freeze/), [SiliconANGLE](https://siliconangle.com/2026/02/06/salesforce-stop-selling-enterprise-heroku-subscriptions-scale-back-upgrades/)
- [pgBackRest user guide](https://pgbackrest.org/user-guide.html); PostgreSQL [continuous archiving and PITR](https://www.postgresql.org/docs/current/continuous-archiving.html)
- Tauri sidecars: [Tauri docs](https://v2.tauri.app/develop/sidecar/), [Java sidecar for Tauri + Angular](https://itnext.io/java-sidecar-for-a-tauri-angular-app-781a5d7d6db), [Stirling-PDF desktop guide (jlink runtime)](https://git.laurivan.com/Mirrors/Stirling-PDF/src/branch/infra/tauri-actions/DesktopApplicationDevelopmentGuide.md)
