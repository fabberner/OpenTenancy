# Installation and operation

Installed on your own server or NAS, the application backs itself up continuously and shows administrators whether the data is safe. This chapter describes the backup status in the application and the desktop app. Installing, backing up and restoring on the machine are described in the handbook that comes with the installation package. The product website, published after the test phase, gives an overview of the features, the installation and the support.

## Who may do it {#permissions}

**Administrators** see **Settings** › **Operation** › **Backup** and receive the tasks and emails about backup problems. Other roles and the portals see nothing about backups.

Every user can use the **desktop app**; it shows the same pages and permissions as the browser.

<!-- decision 253, requirement 083 -->

## The backup status {#backup-status}

**Settings** › **Operation** › **Backup** shows at the top a traffic light:

- **Green:** "Your data is backed up."
- **Yellow:** the backup needs attention, for example because the data disk is getting full.
- **Red:** your data is not safely backed up.

Below are five cards:

- **Database backup:** the last full and the last differential backup with time and size, and how long ago the last change was backed up.
- **Restore test:** the last monthly test with its date, how many checks passed, and the date of the next test. The test runs on the first Sunday of the month at 4:00.
- **Documents:** the last copy of the documents and the number of files.
- **Storage:** free space on the data disk, the type of the backup target and how far back a restore can go.
- **Version:** the installed version of the application.

![Backup status](installation-and-operation-backup-status.png)

In the development environment the page only says that there is no backup.

## Problems and what to do {#backup-problems}

When a problem starts, every administrator gets a task "Backup problem: …" and an email. While problems last, a reminder email follows every 24 hours. When a problem is solved, its task is done and an email "Backup problem solved" follows.

| Problem                                  | When                                                                                | Level                      |
| ---------------------------------------- | ----------------------------------------------------------------------------------- | -------------------------- |
| No backup target configured              | The installation was set up without a backup target.                                | red, until a target is set |
| Changes are not being backed up          | The database cannot send its changes to the backup target for more than 15 minutes. | red                        |
| No full backup for more than 8 days      | The weekly full backup failed or did not run.                                       | red                        |
| The restore test failed                  | The monthly test could not restore and check the newest backup.                     | red                        |
| No restore test for more than five weeks | The monthly test did not run.                                                       | yellow                     |
| The data disk is almost full             | More than 85 % of the disk is used (red above 95 %).                                | yellow or red              |
| The backup service does not report       | Its status is missing, unreadable or older than 30 minutes.                         | red                        |
| Documents are not being copied           | The last copy of the documents is older than one hour.                              | yellow                     |

The page names what to do for each problem. Most problems need someone with access to the machine, for example your IT service provider: the backup target is unreachable, its access expired, or the backup service stopped. The handbook of the installation package describes the commands.

## The version {#version}

The installed version is shown on the card **Version** of the backup page and below the chapters of the help, for example "Version 2026.12.0-alpha.1". Versions are calendar versions: year, month and a running number.

## Version, license and source {#license}

**Your menu** › **About** shows the installed version, the license of the software, a link to its source code – for a release, exactly the source of that version – and the website opentenancy.org. **Third-party licenses** leads to the list of the components the software contains and their licenses; the same links are below the chapters of this help. The software is licensed under the GNU Affero General Public License 3.0 (AGPL-3.0). Whoever runs a changed version must offer its source to the users; installations built from a changed source set their own source address.

OpenTenancy is a hobby project: questions and bug reports (preferably as an issue on GitHub) are answered as time allows, without fixed response times, guaranteed maintenance or warranty.

<!-- decision 258, requirement 101, decision 581 -->

## Updates {#updates}

Whoever looks after the machine updates the installation with one command, for example `./update.sh 2027.1.0`. Before the update, the application stops for one to three minutes and a restore point is taken. If the new version does not start, the old version comes back by itself. If something is wrong later, `./update.sh --rollback` returns to the version and the data before the update; everything entered since then is lost. Read "What's new" of the new version before the update. When a version brings a new major version of the database (PostgreSQL), the update converts the database by itself and takes a few minutes longer; the database of the old version stays on the machine as a way back until the next update. The handbook of the installation package describes every step. Since December 2026 the package includes the text recognition for scans (container `ocr`); it can be switched off in `.env` (handbook, section "Text recognition").

## Email {#email}

![The email settings with the test email](installation-and-operation-email.png)

The installation sends all emails through one SMTP server, set by the operator in the file `.env` (`SMTP_*`). Administrators see the **Sender address** and the **SMTP server** under **Settings** › **Organization** › **Email**; if no server is set, the page warns that emails cannot be sent.

1. Click **Send test email**. The test email goes at once to the email address of your own user, past the outbox.
2. The page shows the result: sent, or why not – user name or password refused, server not reachable, encrypted connection failed.
3. Correct `SMTP_*` in `.env`, restart the installation and send another test email.

An organization can send its emails through one of its shared mailboxes instead; its administrators choose that in the same section (see [Organization settings](organization-settings.md#email)). Emails about the backup always use the server in `.env`. <!-- requirement 218 -->

Which sending service to use – Mailgun, Brevo, Mailjet, Amazon SES, Postmark or your own mailbox –, their server names and what to set up for the sender domain (SPF, DKIM, DMARC) is described in the guide of the installation package ("Sending emails" in its README).

<!-- requirement 146, decision 386 -->

## Logs and error references {#logs}

When something goes wrong unexpectedly, the message names a reference, for example "The changes could not be saved. Reference: 4f2c9a1b77de0a11". Pass the reference to whoever runs your installation: it leads to the exact entry in the log of the server.

- The log names organizations, users and records by number only – never names, addresses, email addresses or IBANs.
- Whoever runs the installation finds the log with `docker compose logs backend` and can switch it to JSON for a log collector; the handbook of the installation package describes both.

<!-- requirement 128, decisions 368, 369, ADR-045 -->

## Nightly jobs and technical problems {#operating-problems}

The application does a lot by itself at night: it charges rents and house money, proposes dunning notices, creates tasks, reminds of deadlines and creates monthly reports and consumption information. If the application was off at that time or the computer asleep, it makes up for this at the next start – for several nights, too. Nothing is charged or sent twice.

If a job fails, the application tries again after ten minutes, after an hour and then every four hours. A single faulty record does not stop the others. From the second failure on, administrators see the box **Technical problems** on the **Overview** and get one notification. The box says what does not work and since when; it disappears by itself as soon as the job works again.

The box also appears if the mail server accepts no emails because it cannot be reached or refuses the login. Then check the login data for sending emails. What failed in the meantime is in the [outbox](letters.md#undelivered). <!-- requirement 209, decision 591 -->

Other problems the box names:

- **Stored passwords cannot be read:** the secret key (`APP_SECRET_KEY`) is missing or no longer the same, for example after a move or a restore without the old file `.env`. Put the old key back. If you no longer have it, enter the passwords of the mailboxes, the metering companies and the automatic export and the API token of Paperless-ngx again. <!-- requirement 211, decision 596 -->
- **Paperless-ngx or the text recognition has not answered for an hour:** check whether the service is running. What is waiting is made up for afterwards. <!-- requirement 211, decision 597 -->
- **The automatic export fails, or files of documents are missing:** see [Export and import data](organization-settings.md#data). <!-- requirement 210 -->

![The box "Technical problems" on the overview](installation-and-operation-problems.png)

**What you can do:**

1. Click **Open** if the box names a record, and check its details.
2. If the problem stays, give the text and the time to the person who looks after your installation. The log names the cause.

<!-- requirement 208, decisions 588, 589 -->

## Phones and tablets in the local network {#devices}

An installation that runs only in your local network (mode "lan" of the installation package) has a certificate of its own authority. Phones and tablets do not know it: the browser warns, and OpenTenancy cannot be added to the home screen. Set up the root certificate once on every device:

1. **Settings** › **Operation** › **Backup** shows the card **Phones and tablets** in this mode. Click **Set up devices**, or open the address of the installation followed by `/device-setup`, for example `https://192.168.1.20:8443/device-setup`.
2. Scan the QR code on that page with the phone, so the page opens there.
3. Compare the **fingerprint** with the one printed when the installation was set up. Only if it matches, follow the steps for **iPhone and iPad** (install the profile, then switch on the certificate under Certificate Trust Settings) or for **Android** (install the CA certificate).

If the page stays blank in Safari on an iPhone, open it on a Mac instead, click **Download profile** and send the file to the iPhone with **AirDrop**. The iPhone then shows **Profile Downloaded** in the settings; continue there with **Install** and switch on the certificate as described.

The page needs no login and contains nothing but the public root certificate. Its private key stays on your server. Remove the profile or certificate when a device leaves your organization. Tenants and owners cannot reach the portal from outside in this mode; for that, the installation needs a domain of its own, and then nothing has to be set up on the devices.

<!-- requirement 119, decisions 348, 349 -->

## The desktop app {#desktop}

Instead of the browser, you can work in the desktop app **OpenTenancy** for Windows, macOS and Linux. It opens your installation – for example on your NAS or a rented server – in its own window with a menu and without browser tabs. It shows the same pages with the same login and permissions as the browser and stores no business data on the computer. Tenants and owners keep using the portal in the browser. To work without any server, on this computer alone, see [Desktop app on this computer](desktop-local.md).

![The start page of the desktop app with two installations](installation-and-operation-desktop.png)

1. **Install:** whoever looks after your installation gives you the package for your system – `.exe` for Windows, `.dmg` for macOS, `.deb` or `.AppImage` for Linux.
   - **Windows:** the test versions are not signed yet. If Windows shows "Windows protected your PC", click **More info** and **Run anyway**.
   - **macOS:** drag the app into **Applications**. On the first start, macOS refuses the unsigned app: open **System Settings** › **Privacy & Security** and click **Open Anyway** next to the message about "OpenTenancy". With [Homebrew](https://brew.sh) you can also install the app in the Terminal with `brew install --cask fabberner/tap/opentenancy` and get new versions with `brew upgrade --cask opentenancy`. <!-- decision 580 -->
   - **Linux:** install the `.deb` package (Debian, Ubuntu) or make the `.AppImage` executable and start it.
2. **Add the installation:** on the first start, enter the address of your installation under **Address**, for example `https://192.168.1.20:8443`, and if you like a **Name**, then click **Add**. The app checks the address and opens the installation.
3. **Trust the certificate:** a NAS in the local network often uses a certificate of its own that your computer does not know. The app then shows its **fingerprint** once. Compare it with the fingerprint shown by whoever set up the installation, then click **Trust**. The app remembers the certificate for this address.
4. **Log in** as in the browser.

**Working with the app:**

- At every start the app shows its start page, so you choose the installation – a server or the one on this computer. The installation used last comes first and is marked **Last used**; **Enter** opens it. Log in again there. Tick **Open the last installation directly at start** to skip the start page.
- **Several installations,** for example your own houses and those of a client: add them all; **OpenTenancy** › **Choose installation …** in the menu (Ctrl+Shift+O, on the Mac Cmd+Shift+O) returns to the list. **Remove** deletes only the entry in the app, never data of the installation.
- **Downloads** such as PDFs and exports ask where to save them. Links to other websites and email addresses open in your browser or email program.
- The menu **Navigate** has **Back**, **Forward** and **Reload**, the menu **View** the zoom; **OpenTenancy** › **About OpenTenancy** shows the version of the app and of the installation.
- **Updates during the test phase:** the app does not update itself yet. Whoever looks after your installation gives you the new package; install it over the old one, and your list of installations stays.

<!-- decisions 272, 288, 289, 290, requirement 099 -->

## Good to know {#good-to-know}

- **Retention and deletion:** 4 full backups are kept, so a restore can go back about four to five weeks. Deleted data leaves the backups after at most five weeks.
- **The backup key:** backups are encrypted. Without the key, which setup showed once, nobody can restore them after the machine is lost. Keep it apart from the machine.
- **Export and backup:** the backup restores the whole installation and runs by itself. The [export](organization-settings.md#data) takes the data of one organization with you – readable in Excel and importable into another installation; it can also be written [automatically into a folder](organization-settings.md#automatic-export). <!-- requirements 155, 206 -->
- **Servers in the installation's network:** addresses of Paperless-ngx, mailboxes and metering companies must not point into the network of the installation (database, storage, login). If Paperless-ngx runs as a container of the installation, the operator names its host in `APP_OUTBOUND_ALLOWED_HOSTS` in `.env`. <!-- requirement 188, decision 548 -->
- **No update check:** the application does not look for new versions by itself while the images are private; new versions are announced in "What's new".
- Nothing can be started from the application: backups run by themselves, and a restore is done on the machine.
- The page and the emails name the type of the backup target, never its address, credentials or paths.
- An installation without changes sends nothing to the backup target, and that is not a problem: only a failed attempt counts.
- Without an active administrator nobody gets the emails, but the problem stays and is shown to the next administrator. Keep at least two administrators.
- After a restore to an earlier time, problems that no longer exist are marked as solved within 5 minutes.

<!-- decisions 252, 253, 254, requirements 083, 084 -->

## Legal background {#legal}

Under the GDPR (Art. 32), whoever processes personal data must be able to restore its availability quickly after an incident and must test the measures regularly. The continuous backup with a monthly restore test and the warnings in the application help you meet this. Backups are processing of personal data too: they belong in your record of processing activities, and deleted data leaves them after at most five weeks. Backups are not an archive under the GoBD: documents with retention periods stay in the application (see [Retention](documents.md#retention)). This is not legal advice.

## Related chapters {#related}

- [Users and roles](users-and-roles.md)
- [Tasks](tasks.md)
- [Desktop app on this computer](desktop-local.md)
