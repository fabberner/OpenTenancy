# OpenTenancy on your own server

This handbook is for the person who installs and runs the application, for example the administrator of a property
management company or their IT service provider. Basic Linux or NAS knowledge is enough. The installation takes about
15 minutes. German: [README.de.md](README.de.md).

Contents: [Requirements](#requirements) · [Getting the package](#getting-the-package) ·
[Installation](#installation-step-by-step) · [First login](#first-login) · [Backups](#backups) · [Restore](#restore) ·
[Updates](#updates) · [Monitoring](#monitoring) · [TLS modes](#tls-modes) · [Security](#security) ·
[Modified versions](#modified-versions) · [Synology NAS](#synology-nas) · [Troubleshooting](#troubleshooting) ·
[Uninstalling](#uninstalling) ·
[Files](#files-of-the-installation). The checklist for testing an installation is [TESTING.md](TESTING.md).

## Requirements

- **Machine:** Linux server, virtual machine or NAS with Docker. The CPU is x86_64 (Intel/AMD) or arm64.
- **Memory:** at least 4 GB, 8 GB recommended. `setup.sh` refuses to install with less than 4 GB.
- **Disk:** at least 10 GB free. Documents and backups need more over time.
- **Sizing:** up to about 500 units and 10 users, 2 CPU cores and 8 GB of memory are enough. Plan 1 GB of disk per
  1,000 documents and twice the database size for the monthly restore test.
- **Software:** Docker Engine with Docker Compose v2.20 or newer (`docker compose version`).
- **Address:** a host name, for example `verwaltung.example.com`, with a DNS record pointing to the machine.
- **Email:** an SMTP account of your email provider. It sends invitations, letters and password resets.
- **Ports**, depending on the TLS mode:
  - mode `caddy`: ports 80 and 443 reachable from the internet. The certificate comes from Let's Encrypt.
  - mode `external`: one free port behind your own reverse proxy, for example the one of the NAS.

## Getting the package

```bash
mkdir opentenancy && cd opentenancy
docker run --rm -v "$PWD:/out" ghcr.io/fabberner/opentenancy-installer:<version>
```

This writes `compose.yml`, `setup.sh`, `.env.example`, `caddy/`, `keycloak/` and this handbook into the folder.
Keep the folder: it is your installation.

## Installation step by step

1. Run `./setup.sh` in the folder. You need root or membership of the group `docker`.
2. The script checks the machine: Docker and Compose, CPU, memory, disk space and ports.
3. It asks for:
   - the host name and the TLS mode (`caddy`, `external` or `lan`, see [TLS modes](#tls-modes));
   - the email provider (a preset for Mailgun, Brevo, Mailjet, Amazon SES or Postmark, or `other`) and the SMTP
     server: host, port (587 with STARTTLS or 465 with TLS), user, password and sender address (see
     [Sending emails](#sending-emails));
   - the name of your organization and the email address of its first administrator;
   - the language of the organization (`de` or `en`) and the time zone;
   - the backup target and its access (see [Backups](#backups)).
4. It generates all passwords and keys and writes them to `.env` (readable only by you).
   **Keep a copy of `.env` in a safe place**: without it, a restored backup cannot be opened.
5. It starts the application. The first start downloads the images and takes a few minutes.
6. At the end it shows the address and the **invitation link** of the first administrator, only this once.
   The link was also sent by email.
7. After the first full backup it shows the **backup key** once and asks you to confirm it.

Without questions, for example for an automated installation: write the answers into a file with the variables of
`.env.example` and run `./setup.sh --answers <file>`.

Running `./setup.sh` again later only checks and starts the installation. It never changes the secrets.
`./setup.sh --reset` deletes `.env` before the first start, if you want to begin again.

## First login

1. The first administrator opens the invitation link.
2. They click "Register", enter their name, email address and a password of at least 12 characters.
3. They confirm their email address with the link in the email Keycloak sends.
4. They accept the invitation and see the empty application with the introduction tour.

Then they invite their colleagues under Settings → Users. People who register without an invitation see the
"no access" page.

**The invitation expired** (after 7 days): run `./setup.sh invite <email>`. This only works while the organization
has no administrator yet.

## Backups

The installation backs itself up continuously to a target **outside the machine**. You choose the target during
setup:

- **`s3`:** any S3-compatible storage, for example Hetzner Object Storage, IONOS, Wasabi or AWS. The bucket must
  exist.
- **`sftp`:** a server you reach with an SSH key without a passphrase, for example a Hetzner Storage Box.
- **`share`:** a mounted network share of **another device**, for example a second NAS. Setup refuses a share on the
  disk of the data.
- **`none`:** no backups. Only for tests: the application shows administrators a red warning until a target is set.

**What is saved:**

- **Database:** all data of the application and the Keycloak logins, with every change (WAL), at least once a minute.
  A full backup runs every Sunday at 02:00, a differential backup on the other days.
- **Documents:** copied every 5 minutes. A deleted document moves to a folder `deleted/<time>` on the target.
- **Restore test:** on the first Sunday of every month at 04:00, the newest backup is restored into a temporary database and checked
  (tables, documents, Keycloak). The result is in the status.

**How long:** 4 full backups are kept (`BACKUP_RETENTION_FULL`), so you can go back about four to five weeks. Deleted
data leaves the backups after at most five weeks.

**The backup key:** database backups and the document copy are encrypted with `BACKUP_KEY`. Setup shows the key once
and asks you to confirm it. **Keep it apart from the machine**, for example in a password manager or printed in a safe,
together with a copy of `.env`. Without the key, nobody can restore a backup after losing the machine, not even us.

**Checking the status:**

```bash
docker compose exec backup cat /backup-status/status.json
docker compose logs backup
```

The application shows the status under Settings (from the next version on).

**If the target is unreachable,** the database keeps the changes on the machine and sends them later. The status shows
how old the last archived change is. Free disk space then shrinks; fix the target soon.

## Restore

**After an accident** (data deleted or changed by mistake), restore to a point in time before it:

```bash
backup/restore.sh --time "2026-12-03 14:32"   # time in OT_TIMEZONE, e.g. Europe/Berlin
backup/restore.sh --latest                    # up to the last saved change
backup/restore.sh --time "2026-12-03 14:32" --dry-run   # only shows what would happen
```

1. The script checks the time. It must not be before the oldest backup (it names the oldest possible time) or in the
   future.
2. It asks for confirmation, then stops the application, Keycloak, the backup jobs and the database.
3. It restores the database into a **new volume**. The old volume is kept.
4. It copies the documents of that time back, including documents deleted later.
5. It starts everything and takes a new full backup.

Changes after the chosen time are lost from the application. They remain in the old volume until you remove it:
check the data first, then run `backup/restore.sh --cleanup`.

**After losing the machine:**

1. Prepare a new machine as in [Requirements](#requirements) and get the package of the same version.
2. Copy your saved `.env` into the folder. It contains the backup key and the access to the target.
3. Run `backup/restore.sh --latest --new-machine`.
4. Point the DNS record of the host name to the new machine.

The installation comes back with all data up to the last change that reached the target.

## Updates

New versions are announced in "What's new" of the application and of the release. Read it first: it names changes
and special steps, if a version ever needs one.

```bash
./update.sh 2027.1.0             # update to this version
./update.sh 2027.1.0 --dry-run   # only the checks
./update.sh --rollback           # back to the version and data before the last update
```

What `update.sh` does:

1. **Checks:** the version exists and is newer than the installed one (only forward; skipping versions is fine),
   the installation is healthy, and 5 GB of disk are free. It downloads the new installer and images before anything
   changes, so a missing network stops it without harm. From there on the `update.sh` of the new version continues,
   so the update already follows the rules of the version it installs.
2. **Restore point:** it stops the application and takes a differential backup with a named restore point.
3. **New files:** it replaces `compose.yml`, the scripts and the realm, keeps `.env` and adds new settings with
   their defaults (it lists them). The old files are kept in `.update-backup/`.
4. **Start:** it starts the new version; the database is migrated on start. The application is unavailable for one
   to three minutes.
5. **Check:** if the new version is not healthy within 10 minutes, it restores the restore point and starts the old
   version again by itself, and names the failed database change.

`update-history.log` lists every update with versions, times and the restore point.

**Rollback later:** `./update.sh --rollback` restores the database and documents to the restore point of the last
update and starts the old version. Everything entered since the update is lost; the script names the time and asks
first. A rollback is always a restore: an old version never runs on a database that a newer one has migrated.

**Without a backup target** there is no restore point and no way back: `update.sh` refuses unless you add
`--without-backup`.

**New PostgreSQL version:** when a version brings a new major version of PostgreSQL (for example 18 → 19), the
database container converts the database on its first start with `pg_upgrade` (a copy; it needs as much free disk as
the database takes). The backup repository follows the new version and takes a full backup. The database of the old
version stays in the volume as a way back and is removed by the next successful update. The conversion needs a cleanly
stopped database; if it was not, the container says so and starts nothing – start the previous version once, stop it
with `docker compose stop db` and update again. A restore to a time before the conversion works only with the previous
version (`./update.sh --rollback`).

**Interrupted update** (for example the SSH connection was lost): run the same `./update.sh <version>` again to finish
it, or `./update.sh --rollback` to undo it.

**On a NAS without a shell for scripts:** first create a restore point with `backup/restore-point.sh` in the DSM task
scheduler (run once), then change `OT_VERSION` in `.env`, and in Container Manager stop and build the project again.
Go back with `backup/restore.sh --time "<time of the restore point>"` and the old version.

**Mode `external` with the reverse proxy on another machine:** in the versions after 2026.12.0-alpha.13, the HTTP port
is open on `127.0.0.1` only, unless `.env` names the proxy. Before the update, add its IP address as `OT_PROXY_ADDRESS`,
and set `OT_HTTP_BIND='0.0.0.0'` and `OT_TRUSTED_PROXIES='<address>/32'` (see [TLS modes](#tls-modes)). A proxy on the
same machine forwards to `http://127.0.0.1:<port>`.

The application does not check for updates itself; new versions are listed under
[Releases](https://github.com/fabberner/OpenTenancy/releases).

## Sending emails

OpenTenancy sends emails (invitations, letters, statements, notifications) through any SMTP server; there is no
provider-specific code (decision 386). Use the mailbox of your domain for a few emails a day, or a sending service
for more. `./setup.sh` asks for the **provider** and fills in host and port; you add user, password and sender.

| Provider | `SMTP_HOST` | `SMTP_PORT` | `SMTP_USERNAME` / `SMTP_PASSWORD` | Data in the EU |
| --- | --- | --- | --- | --- |
| Mailgun (`mailgun`, `mailgun-eu`) | `smtp.mailgun.org`, EU: `smtp.eu.mailgun.org` | 587 | SMTP credential of the domain (Sending › Domain settings › SMTP credentials) | with the EU region |
| Brevo (`brevo`) | `smtp-relay.brevo.com` | 587 | SMTP login and SMTP key (SMTP & API › SMTP) | yes (France) |
| Mailjet (`mailjet`) | `in-v3.mailjet.com` | 587 | API key and secret key | yes (France) |
| Amazon SES (`ses-eu`) | `email-smtp.eu-central-1.amazonaws.com` | 587 | SMTP credentials created in the SES console (not the AWS access keys) | Frankfurt region |
| Postmark (`postmark`) | `smtp.postmarkapp.com` | 587 | the server API token as user and password | no (USA) |
| Own mailbox (`other`) | the SMTP server of your email provider | 587 or 465 | address and password of the mailbox | depends on the provider |

Port 587 uses STARTTLS (`SMTP_STARTTLS=true`), port 465 TLS from the start (`SMTP_SSL=true`); the installer sets
both from the port. `SMTP_FROM` must be an address the provider allows you to send from.

**Before you start:**

- **Data processing agreement (GDPR):** emails contain names and addresses of tenants. Conclude the provider's data
  processing agreement (Art. 28 GDPR); providers outside the EU additionally need standard contractual clauses.
- **Sender domain:** publish the records the provider shows for your domain – **SPF** (who may send for the domain),
  **DKIM** (signature) and **DMARC** (what receivers do with failures). Without them emails often end up as spam.
- **Amazon SES** starts in a sandbox that only sends to verified addresses; request production access first.

**Check it:** as administrator, open **Settings › Organization › Email** and click **Send test email**. The page
names the problem if it fails – user name or password refused, server not reachable, TLS failed – and the backend
log says the same (`docker compose logs backend | grep -i "test email"`).

## Mailboxes with Microsoft 365 and Google

Users connect mailboxes in the inbox. Most providers work with an app password. For Microsoft 365 / Outlook.com and Google Workspace / Gmail, users can instead sign in with **Sign in with Microsoft 365** or **Sign in with Google** – once you have registered an app at the provider. Without registration these buttons are hidden.

The redirect URI is the same for both: `https://<your host>/api/v1/mailboxes/oauth/callback` (the address in `APP_PUBLIC_URL`).

**Microsoft Entra ID** (portal.azure.com › Microsoft Entra ID › App registrations › New registration):
1. Supported account types: accounts in any organizational directory and personal Microsoft accounts (or only your organization; then set `MAIL_OAUTH_MICROSOFT_TENANT` to your tenant ID).
2. Redirect URI: platform **Web**, the address above.
3. API permissions › Add › APIs my organization uses › **Office 365 Exchange Online**, delegated: `IMAP.AccessAsUser.All`, `SMTP.Send`; plus Microsoft Graph `openid`, `email`, `offline_access`.
4. Certificates & secrets › New client secret. Put the application (client) ID and the secret value into `.env` as `MAIL_OAUTH_MICROSOFT_CLIENT_ID` and `MAIL_OAUTH_MICROSOFT_CLIENT_SECRET`.
5. In Exchange, IMAP and authenticated SMTP must be allowed for the mailboxes.

**Google Cloud** (console.cloud.google.com):
1. Create a project, enable nothing else; under **Google Auth Platform** configure the consent screen (internal for Google Workspace, otherwise external) with the scopes `openid`, `email` and `https://mail.google.com/`.
2. Clients › Create client › **Web application**, authorized redirect URI: the address above.
3. Put client ID and client secret into `.env` as `MAIL_OAUTH_GOOGLE_CLIENT_ID` and `MAIL_OAUTH_GOOGLE_CLIENT_SECRET`.
4. An external app that is not verified by Google only works for the test users entered on the consent screen (at most 100), and their sign-in expires after 7 days. For a management with Google Workspace choose **internal**; otherwise apply for verification.

Then run `docker compose up -d` (or `./update.sh`) so the backend reads the new values. The refresh tokens are stored encrypted with `APP_SECRET_KEY`. When a user revokes the access or the token expires, the inbox asks to sign in again.

## Automatic export into a folder

The application can write the full export of all data (ZIP with CSV files, documents and the data for an import) into a folder of the machine every day, week or month, for example into a mounted cloud storage. Administrators switch it on in the application (Settings › Organization › Export and import data); the folder is set here:

```sh
mkdir -p /mnt/cloud/opentenancy && chmod 770 /mnt/cloud/opentenancy
./setup.sh export-folder /mnt/cloud/opentenancy     # "off" removes the folder again
```

- **Cloud storage and network drives:** mount them on the machine first (for example with rclone, davfs2 or CIFS) and use a **subfolder** of the mount. If the drive is missing, the subfolder is missing too, and administrators get a message instead of files on the wrong disk. After the drive was disconnected, run `docker compose restart backend`, so the application sees it again.
- **Permissions:** the application does not run as root. It writes as a member of the group the folder belongs to, so this group needs the right to write (`chmod g+w`). Drives without Unix permissions get group and rights from their mount options, for example `gid=1000,dir_mode=0770,file_mode=0660` (CIFS) or `--allow-other --gid 1000 --dir-perms 0770` (rclone). When the group changes, run the command again.
- **Privacy:** the exports contain personal data. Set a password in the application when the folder leaves your machine (AES-256; open the files with 7-Zip or Keka).
- **Not a backup:** logins, the audit log and settings such as mailboxes are not part of an export. Keep the [backups](#backups).

## Text recognition (OCR)

The container `ocr` recognizes the text of scans and photos of letters, so the search finds them by what is written in them (OCRmyPDF and Tesseract, German and English). It is switched on by default: `.env` has `COMPOSE_PROFILES='ocr'` and `APP_OCR_URL='http://ocr:8090'`; `update.sh` adds both to an older `.env`.

- **Resources:** about 400 MB image; measured on a Synology with AMD Ryzen R1600 (2 cores): a photo of a letter 2.3 s, a one-page scan 6.5 s, a ten-page scan 28 s, about 340 MB of memory at the peak (limit 1 GB). One document at a time, so the application stays responsive.
- **Switching it off,** for example on a small machine: set both values to `''` and run `docker compose up -d --remove-orphans`. PDFs with text stay searchable; scans and photos are only found by their name. Documents waiting for recognition keep what their text layer had.
- **Privacy:** files go only from the backend to the container on the internal network; the container keeps nothing and logs no content.

## Monitoring

Administrators see the backup status in the application under Settings › Backup: a traffic light, the last
backups, the restore test, the free disk space and the version. When a problem starts, every administrator gets a
task and an email, a reminder every 24 hours, and an email when it is solved. Keep at least two administrators.

On the machine:

```bash
docker compose ps                                  # all services "healthy"
docker compose exec backup cat /backup-status/status.json
docker compose logs --since 1h backend backup      # logs contain no personal data
```

### Logs

Every line of the backend log names the request (`[4f2c9a1b77de0a11 o=3 u=12 p=- updateLease]`: request id,
organization, user, portal account, operation) or the background job; records are named by type and id, never by
name, address, email or IBAN. When a user reports an error with a reference, search for it:

```bash
docker compose logs backend | grep 4f2c9a1b77de0a11
```

`ERROR` lines are faults of the application (with stack trace), `WARN` lines refused requests, concurrent changes,
failed emails and storage errors, `INFO` lines business events (statement sent, bulk run, bank statement imported,
invitation, roles, portal access) and the start with version. For a log collector (Loki, Elasticsearch …) set
`LOG_FORMAT=json` in `.env` and restart: the lines become JSON in the Elastic Common Schema with the same fields.

## TLS modes

- **`caddy`** (default): the built-in Caddy answers on ports 80 and 443 and gets a certificate from Let's Encrypt.
  The DNS record of the host name must point to the machine, and both ports must be reachable from the internet.
  HTTPS is enforced (HSTS).
- **`external`**: another reverse proxy terminates TLS and forwards to the HTTP port you chose, for example 8080.
  Forward all paths of `https://<host>` and pass the headers `X-Forwarded-For` and `X-Forwarded-Proto`; the proxy
  must add the client address to `X-Forwarded-For` (most proxies do). Only the reverse proxy may name the client
  address, as rate limits and confirmation proofs use it:
  - **proxy on the same machine** (for example the one of a NAS): forward to `http://127.0.0.1:<port>`. The port is
    open on `127.0.0.1` only, so no other machine can reach it and pretend to be the proxy.
  - **proxy on another machine:** setup asks for its IP address (`OT_PROXY_ADDRESS`). The port is then open on all
    interfaces, and only requests of that address may name the client; forward to `http://<machine>:<port>` and
    block the port for everyone else in your firewall.

  OpenTenancy reads `X-Forwarded-For` from the right, so an address a client sends itself is ignored. In the modes
  `caddy` and `lan` no proxy is trusted: the header of a client never counts.
- **`lan`:** the installation is reachable only in your local network, for example at
  `https://192.168.1.20:8443`. Setup asks for the address of the machine in the network (IP or name) and a free
  port. Caddy issues the certificate from its own authority, so the browser warns on the first visit. To avoid the
  warning, export Caddy's root certificate once and trust it on your computers:

  ```bash
  docker compose cp caddy:/data/caddy/pki/authorities/local/root.crt caddy-root.crt
  ```

  On macOS open the file and choose "Always trust" in Keychain Access; on Windows double-click it and install it in
  "Trusted Root Certification Authorities".

  **Phones and tablets** are set up with the page `https://<address>:<port>/device-setup` (no login). It shows the
  fingerprint of the root certificate, a QR code of the page, a profile for iPhone and iPad and the certificate for
  Android, each with the steps (if the page stays blank in Safari on an iPhone, download the profile on a Mac and
  send it with AirDrop). `setup.sh` prints the address and the fingerprint at the end; compare both.
  Administrators also find the page under Settings › Operation › Backup. Only then can OpenTenancy be added to the
  home screen. Tenants and owners cannot reach the portal from outside in this mode; for a portal reachable from
  outside, use mode `caddy` or `external` with a domain of your own.
  Change to `caddy` or `external` later by running setup on a copy or by adjusting `OT_TLS_MODE`, `OT_HOST` and
  `COMPOSE_FILE` in `.env`; the realm keeps the old address, so update its redirect URIs in the Keycloak console.

The Keycloak console (`https://<host>/auth/admin`, user `admin`, password `KEYCLOAK_ADMIN_PASSWORD` in `.env`) is
reachable only from private networks. Requests from the internet get 403. This needs the real address of the visitor:

- **Docker Desktop and rootless Docker** hide it, every visitor then seems to come from a private network. Use Docker
  Engine on Linux for an installation on the internet; setup warns otherwise.
- **IPv6:** the modes `caddy` and `lan` publish their ports on IPv4 only, because Docker hides the address of IPv6
  visitors as well. A DNS record for the host name should be of type A, without AAAA. To offer IPv6, add a file
  `ipv6.yml` with `networks: {internal: {enable_ipv6: true}}` and the ports of `ports-caddy.yml` with `[::]:` in front
  instead of `0.0.0.0:`, name it in `COMPOSE_FILE` in `.env`, and check that `/auth/admin` gives 403 over IPv6 from
  outside.

## Security

- **Updates:** install new versions soon; they contain security fixes of the application, Java, PostgreSQL and
  Keycloak.
- **Passwords:** the login requires 12 characters. Ask your colleagues to use a password manager.
- **Keycloak console:** reachable only from private networks, with brute-force protection (setup and update switch it
  on). Do not forward `/auth/admin` in your own reverse proxy.
- **Publishing the portal:** tenants and owners reach the portal under the same host name. Publish only port 443
  (mode `caddy`) or your reverse proxy; the database, Keycloak and the document storage have no ports.
  Inside, the services are on separate networks: only the application and Keycloak reach the database, only the
  application and the backup reach the documents, and the text recognition reaches nothing.
- **`.env`:** contains all secrets. Keep it readable only by you (mode 600) and back it up separately with the backup
  key.
- **The machine:** keep the operating system and Docker up to date, and allow SSH only with keys.
- **Built in (security analysis of November 2026):**
  - the browser gets a strict Content-Security-Policy (scripts only from the installation, no framing by other sites);
  - refresh tokens can be used once only;
  - the API documentation is switched off;
  - the images run without root where possible and are scanned for known vulnerabilities before each release.
- **Built in (security analysis of December 2026):**
  - the application connects to the database as `ot_app`, subject to row-level security, and migrates as `ot_owner`,
    which is no superuser; the superuser password (`POSTGRES_PASSWORD`) stays in the database and backup containers
    (the first update to this version creates `ot_owner` and `OT_OWNER_PASSWORD` by itself);
  - files are never opened as pages of the application, only pictures and PDFs are shown inline;
  - rate limits and confirmation proofs use the address of the client, also behind your own reverse proxy.
  - addresses of Paperless-ngx, mailboxes and metering companies may not point into the network of the installation
    (database, storage, Keycloak); a Paperless-ngx container you add to the installation is allowed with
    `APP_OUTBOUND_ALLOWED_HOSTS` in `.env`.
- **Your own reverse proxy:** keep the security headers of the application (do not overwrite `Content-Security-Policy`
  or `X-Frame-Options`), and forward only `/` and `/auth/` without `/auth/admin`.

## Modified versions

OpenTenancy is licensed under the GNU Affero General Public License 3.0 (AGPL-3.0). If you run the images as published,
there is nothing to do: **Your menu** › **About** links the source code of the running version.

If you change the code and let others use your version over the network (staff, tenants, owners), section 13 of the
license requires you to offer them the source code of **your** version. Publish it, for example in a repository of your
own, and name its address in `.env`:

```sh
SOURCE_URL='https://git.example.com/our-company/opentenancy'
```

Then run `docker compose up -d`; **About** links your repository from then on.

## Synology NAS

- Install **Container Manager** in the Package Center. Enable SSH under Control Panel → Terminal & SNMP.
- Log in via SSH and work in a folder on a volume, for example `/volume1/docker/opentenancy`.
  Run the commands with `sudo`, or give your user the Docker access once (then without `sudo`):
  `sudo /usr/syno/sbin/synogroup --add docker <user>` and `sudo chown root:docker /var/run/docker.sock`, plus a
  triggered task at boot (Control Panel → Task Scheduler, user `root`) with
  `sleep 60; chown root:docker /var/run/docker.sock`, because DSM resets the owner of the socket.
- DSM uses ports 80 and 443 itself. Choose the mode `external` with a free port, for example 8090 (DSM often uses 8080 itself).
- Create the reverse proxy under Control Panel → Login Portal → Advanced → Reverse Proxy:
  - source: HTTPS, your host name, port 443;
  - destination: HTTP, `127.0.0.1`, port 8090.
  - Under "Custom header", add the "WebSocket" entries and `X-Forwarded-For` / `X-Forwarded-Proto`.
- Get the certificate for the host name under Control Panel → Security → Certificate (Let's Encrypt).
- Tested on DSM 7.4.1 with Container Manager (Docker 24, Compose 2.20). Compose 2.20 warns after a restore that the
  database volume "was not created by Docker Compose"; that is expected and harmless.

## Troubleshooting

**A service does not start:** `docker compose ps` shows which one; `docker compose logs <service>` shows why.
The backend refuses to start while a secret in `.env` still has a placeholder such as `change-me`.

**Email does not arrive.** Installation goes on without email: the invitation link is shown in the terminal. To
check the SMTP settings:

```bash
docker compose logs backend | grep -i mail
```

Correct `SMTP_*` in `.env` (see [Sending emails](#sending-emails)), run `docker compose up -d` and send a test email
under **Settings › Organization › Email**. Until email works, the administrator can confirm an
email address in the Keycloak console: Users → the user → "Email verified".

**The invitation expired:** `./setup.sh invite <email>`, while the organization has no administrator.

**Let's Encrypt fails** (mode `caddy`): the DNS record must point to the machine and ports 80 and 443 must be
reachable from the internet; `docker compose logs caddy` names the reason.

**The disk is full:** WAL archiving keeps changes locally while the backup target is unreachable. Fix the target
first; then the database frees the space itself.

## Uninstalling

```bash
docker compose down            # stops everything, the data stays in the volumes
docker compose down -v         # also deletes the database, documents and certificates on this machine
```

The backups on the target are not deleted: they expire with the retention or you delete the folder
`opentenancy/` on the target yourself. Without the backup key nobody can read them.

## One organization per installation

An installation serves one organization: setup creates exactly one. Separate companies each get their own
installation, so their data, backups and updates stay independent.

## Files of the installation

| File | Content |
|---|---|
| `.env` | Your settings and all secrets (mode 600). Back it up separately. |
| `compose.yml` | The services. Replaced by updates; do not edit it. |
| `ports-caddy.yml`, `ports-external.yml`, `ports-lan.yml` | The published ports of the TLS mode. |
| `caddy/` | Routing: `/auth` to Keycloak, everything else to the application. |
| `keycloak/realm.json` | The login realm. It is imported once, on the first start. |
| `storage/s3.json` | The keys of the document storage (generated). |
| `backup/restore.sh` | Restore to a point in time, also on a new machine. |
| `update.sh` | Update to a new version and rollback. |
| `backup/restore-point.sh` | A restore point by hand, e.g. before an update in Container Manager. |
| `update-history.log`, `.update-backup/` | The updates with their restore points, and the files of earlier versions. |
| `backup-share.yml` | Mounts the share of the backup target `share`. |
| `export-folder.yml` | Mounts the folder of the automatic export. |
| `backup/ssh/id` | The SSH key of the backup target `sftp` (copied by setup). |

Docker volumes hold the data: `db-data` (database), `storage-data` (documents) and `caddy-data` (certificates).
