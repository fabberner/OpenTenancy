# Feature: Desktop, apps, security and operation – what was planned and not built

- **Phase:** 42 – Planned, not built
- **Status:** Approved (2026-12-15); done
- **Gaps:** L13, L14 (requirement 100), L35 (requirement 179, ADR-053), L36 (ADR-039, ADR-040), L37 (ADR-039), L63 (requirement 149, decision 396), L64 (phase 14 Q13), L65 (requirement 188), L66 (requirement 083)

## Goal
- **Today:** nine promises of earlier requirements are not kept. The desktop app accepts a data folder on a mapped network drive or a mounted share; when its database does not start it names only the log folder and offers no way back to a backup. The apps for iPhone, iPad and Android do not open a site inspection without network after they were closed, although the help says so. The mobile packages are not scanned for vulnerabilities and get no Dependabot updates; the backend image is built without the security updates of its base image, and medium findings of the image scan are not listed. The restore test runs on the 1st of the month instead of the first Sunday. The documentation of the `gosu` exception contradicts the code. The backup status page shows nothing in the development stack. The "Enter does not log in" report of phase 25 was closed without a result.
- **Afterwards:** every one of these promises is either kept or – where it cannot be kept as written – replaced by the closest sensible version, recorded as a decision.

## Users and roles
- **Desktop app (L13, L14):** the people who use the local installation on their computer (requirement 100); restoring is open to them as today (no role check in the app's own windows).
- **Apps (L35):** staff with `TASK_WRITE` and `MASTER_DATA_WRITE` who carry out site inspections (decision 499).
- **Operation (L36, L37, L64, L65, L66):** maintainers and operators; administrators see the backup status page (`INSTALLATION_ADMIN` as today).
- **Login (L63):** everybody who logs in.

## Gaps

### L13 – Data folder on a network drive is refused
- **Original plan:** "**Data folder on a network drive:** refused (PostgreSQL needs a local file system)." (requirement 100, line 59).
- **Today:** `desktop/src/local/local.ts:86` `checkDataFolder` only refuses paths that start with `\\` or `//` (UNC). A mapped Windows drive (`Z:\OpenTenancy`), an SMB, AFP or NFS share mounted under `/Volumes` on macOS, and `cifs`/`nfs` mounts on Linux pass. The check is used once, in `registerLocalSetup` (`desktop/src/main.ts:285`), which also handles opening an existing folder. The test `desktop/test/local.spec.ts:84-87` covers only UNC paths.
- **Change:**
  - `checkDataFolder(dir, probe = systemProbe())` becomes asynchronous and moves into a new file `desktop/src/local/folders.ts`; it returns `'ok' | 'network'` as today.
  - It looks at the nearest folder of `dir` that exists (the chosen folder is often created later) and resolves it with `realpathSync.native`.
  - **All systems:** a UNC path, also as the result of `realpath` (`\\?\UNC\…`, which Windows returns for some mapped drives), is a network drive.
  - **Windows:** for a drive letter the probe asks the drive type with PowerShell (`[System.IO.DriveInfo]::new('Z').DriveType`, which is `GetDriveType`); `Network` is refused. `Removable` and `Fixed` are allowed (a USB disk is local).
  - **macOS:** the probe reads the output of `/sbin/mount` (`//anna@nas/share on /Volumes/share (smbfs, nodev, …)`) and takes the mount with the longest mount point that contains the folder. Network types: `smbfs`, `afpfs`, `nfs`, `webdav`, `ftp`.
  - **Linux:** the same with `/proc/self/mounts` (fields separated by spaces, `\040` for a space in a path). Network types: `nfs`, `nfs4`, `cifs`, `smb3`, `smbfs`, `ncpfs`, `afs`, `ceph`, `glusterfs`, `fuse.sshfs`, `fuse.rclone`, `fuse.glusterfs`, `davfs`.
  - The parsing is pure functions (`mountOf(path, mounts)`, `isNetworkType(type)`, `parseMacMounts`, `parseLinuxMounts`), so it is tested with sample outputs; only `systemProbe()` runs commands.
  - **Edge cases:** if the probe fails or takes longer than 5 seconds, the folder counts as local and the app writes a warning to its log; a failing probe must never lock a user out of a local disk. Cloud folders (iCloud Drive, OneDrive, Dropbox) are local file systems and are not detected; the help already says "one computer at a time".
  - The message stays `networkFolder` ("A network drive does not work. Please choose a folder on this computer.").

### L14 – Database does not start: restore and log file
- **Original plan:** "**Database does not start** (e.g. a damaged folder): an error page with "Restore from backup" and the path of the log file." (requirement 100, line 56).
- **Today:** `openLocal` (`desktop/src/main.ts:899-950`) shows a message box with `startFailedMessage` and `local.logsDir`, i.e. the folder, then the start page. The backup window works only for the running installation: `openSettingsWindow` (`main.ts:706`) returns without `current?.local`, and `ot:backup-state`, `ot:backup-configure`, `ot:backup-restore` and `whileStopped` (`main.ts:762-858`) all use `current`.
- **Change:**
  - `LocalInstallation.start` (`desktop/src/local/local.ts:144`) throws a new `DatabaseStartError(logFile)` when `postgres.init` or `postgres.start` fails (`logFile` = `logs/postgres.log`), and a `BackendStartError(logFile)` when the backend does not start (`logs/backend.log`); `UpdateFailedError` and `DatabaseVersionError` stay as they are.
  - `startFailure` names the **file**, not the folder: "OpenTenancy could not start. The details are in {log}."; for `DatabaseStartError` the text says that the database did not start.
  - For `DatabaseStartError` the dialog has three buttons: **Restore from backup …**, **Show log file** (`shell.showItemInFolder`) and **Close** (back to the start page, as today). For `BackendStartError` and other errors: **Show log file** and **Close**. After an update failure or a database of another version nothing changes (a backup would not help there).
  - **Restore from backup …** opens the existing backup window (`static/backup.html`) for the installation that did not start. The main process keeps it as `settingsTarget` (the installation id); the handlers use `fresh(settingsTarget ?? current?.id)`, and `whileStopped` works without a running installation (stopping is a no-op). After a successful restore the app starts the installation again; if it still fails, the same dialog appears.
  - If no backup was set up on this computer (for example after moving to a new one), the window shows the usual form: the user chooses the folder with the backups and the backup password, and the list appears – the same way the help describes for another computer.
  - The damaged `database` and `documents` go to `before-restore` as with every restore (`LocalInstallation.restore`).
- **Data:** none.

### L35 – Site inspection opens offline in the apps
- **Original plan:** "The service worker of the installed web app caches the application shell; the Capacitor apps bundle it." (ADR-053, `docs/decisions.md:379`); "The app shell is cached by the service worker (installed web app) or bundled (iOS/Android app), so the page also opens offline once it was loaded." (requirement 179, line 18). The help promises it for the apps for iPhone, iPad and Android (`site-inspection.md:41`, `phone-and-tablet.md:73`).
- **Today:**
  - The apps bundle only their start page (`mobile/www`, `mobile/capacitor.config.ts`); an installation is opened with `window.location.href = url + '/'` (`mobile/src/start.ts:90`), so its pages come from the server.
  - Without connection `frontend/src/main.ts:15-29` starts the walk-through page only if the address is `/site-inspections/<id>` of a walk-through kept on this device (`site-inspections/offline-app.ts`, `startOffline`); every other address shows "No connection" (`core/pwa/offline-page.ts`), which has no link to the walk-throughs.
  - **Android:** the WebView supports service workers for any `https` origin and the frontend registers one there (`core/pwa/service-worker.ts` excludes only Electron). But after the app was closed, it opens the installation at `/`, so even with the cached shell the user gets "No connection" and cannot reach the walk-through. The installed web app has the same gap when it starts at `/`.
  - **iPhone and iPad:** `WKWebView` runs service workers only for App-Bound Domains, a fixed list of at most ten domains in `Info.plist`. The installations are the user's own addresses, so the list cannot name them; without a service worker the page does not load offline at all.
- **Change (smallest way that makes the promise true):**
  1. **"No connection" lists the walk-throughs of this device** (all platforms, also the installed web app): `startOffline` gets a second case – for any address other than a kept walk-through, if `OfflineStore.all()` has walk-throughs of this device (`deviceId()`), the offline app starts with a list "Site inspections on this device" (property name, template, start date, number of photos waiting) instead of `showOfflinePage`; a row opens `/site-inspections/<id>` inside the offline app (router, no reload). Without such walk-throughs the page "No connection" stays as it is. This alone makes the promise true on Android and in the installed web app.
  2. **A self-contained offline page for the iOS app:** the frontend build writes one more file, `site-inspection-offline.html`, that contains the offline app of step 1 with its scripts, styles, the icons it uses and the translations `offline.*` and `siteInspection.*` of both languages inlined (a second Angular application entry `src/offline-main.ts` that bootstraps `offline-app.ts`, plus `scripts/inline-offline.mjs` after the build). It has no lazy chunks and loads nothing from the network. nginx serves it with `Cache-Control: no-cache` like `index.html`; the service worker ignores it (file with an extension, `ngsw-config.json`).
  3. **iOS app (`mobile/ios/App/App/OfflineCopy.swift`, new):**
     - after every page of a saved installation finished loading, the app fetches `<origin>/site-inspection-offline.html` with `URLSession` (with `If-None-Match`) and keeps it per origin in Application Support; it is program code, no personal data;
     - when the main frame of an allowed origin fails with "not connected", "cannot connect to host", "timed out" or "network connection lost", and a copy exists, the app loads it with `WKWebView.loadSimulatedRequest(_:response:responseData:)` (iOS 15, the app's minimum) under the address that failed. The page then runs with the installation's origin, so it reads that origin's IndexedDB and `localStorage` (walk-through, photos, device id). **Try again** loads the real address;
     - the navigation delegate of Capacitor is wrapped (`MainViewController.capacitorDidLoad`), every other call is passed on unchanged.
  4. **Android app:** nothing native; the service worker serves the shell (step 1 is enough). An emulator test proves it (see Tests).
- **Spike first:** step 3 rests on one assumption: that a page loaded with `loadSimulatedRequest` under `https://<installation>` sees the same IndexedDB as the real page. The first implementation step checks it on the simulator with the local stack. If it does not hold, the item follows the fallback of Q223.1 and reports it as a deviation.
- **Edge cases:** an installation updated while the device was offline: the copy and the data written by the old version stay together until the next online load, as with the service worker. No copy yet (the app never loaded the installation after this version): the app shows its own "No connection" (the start page message `unreachable`). The copy is deleted when the installation is removed from the list.

### L36 – Mobile packages in the dependency scan and in Dependabot
- **Original plan:** ADR-039: "Trivy scans … the npm lock files"; ADR-040/ADR-043: the apps are their own npm package like the desktop app, which is scanned and has a Dependabot entry.
- **Today:** `.github/workflows/security.yml:103-116` scans `frontend`, `website` and `desktop`; `.github/dependabot.yml` has entries for `/frontend`, `/website`, `/desktop`, not `/mobile`.
- **Change:**
  - `security.yml`: `mobile/package-lock.json` joins the loop of "Frontend and website packages" (renamed "Frontend, website and app packages"); without `--include-dev-deps`, because what the apps ship are the `dependencies` (`@capacitor/*`, `jsqr`), while `@capacitor/cli` and the build tools are dev dependencies. The path filter at line 67 already matches every `package-lock.json`.
  - `dependabot.yml`: an `npm` entry for `/mobile`, weekly on Monday like the others, group `mobile-minor-and-patch`, `open-pull-requests-limit: 5`, and the same `typescript` major ignore as the desktop app (typescript-eslint). Capacitor majors come as single pull requests (they need `npx cap migrate` of the native projects).
  - ADR-039 gets an amendment naming the mobile lock file.

### L37 – Backend image with base package updates; medium findings listed
- **Original plan:** "Base images are upgraded when building (`apk upgrade`, `apt-get upgrade`)." and "Critical findings fail, high and medium findings are listed." (ADR-039, `docs/decisions.md:261`).
- **Today:** `backend/Dockerfile` has no `apt-get upgrade` (frontend, postgres and OCR images have one). The image scan in `.github/workflows/ci.yml:574-578` lists only `HIGH,CRITICAL`.
- **Change:**
  - `backend/Dockerfile`, final stage, before `USER app`: `RUN apt-get update && apt-get upgrade -y && rm -rf /var/lib/apt/lists/*`. The `extract` stage stays unchanged (it is not shipped).
  - `ci.yml`, step "Scan the images": the listing call uses `--severity MEDIUM,HIGH,CRITICAL`; the failing call stays `CRITICAL --exit-code 1`. `scripts/ci-local.sh` runs `ci.yml` through `act`, so it follows.

### L64 – Restore test on the first Sunday of the month
- **Original plan:** "restore test on the first Sunday of the month at 04:00" (phase 14, Q13, `docs/requirements/phase-14.md:99`).
- **Today:** `infra/self-hosting/compose.yml:42` and `infra/images/postgres/bin/ot-backup-env.sh:198` default to `0 4 1 * *` (the 1st). `BackupStatusController.java:119` shows the 1st of the next month as next test; `infra/self-hosting/README.md:93`, `README.de.md:96` and `.env.example:78` say "on the 1st".
- **Change:**
  - Default schedule `0 4 * * 0#1` – supercronic uses `cronexpr`, which understands `#` (n-th weekday of the month). The CI step that builds the postgres image (`ci.yml`, "Build the database and installer images") checks the rendered crontab with `supercronic -test`. If `#` is refused there, the default becomes `0 4 * * 0` with a day check in the crontab line (`[ "$(date +%d)" -le 07 ] && ot-backup restore-test`) – a technical fallback, same behaviour.
  - `BackupStatusController`: the next test is the first Sunday of this month if it is still ahead, otherwise that of the next month (`TemporalAdjusters.firstInMonth(SUNDAY)`); the schema description says "the first Sunday of a month".
  - **Threshold:** first Sundays are 28 or 35 days apart, so the problem "no restore test for more than 35 days" (`app.backup.restore-test-age`, `BackupSettings.java:34`) would turn yellow every few months while the test runs. It becomes `P36D`; the help says "for more than five weeks".
  - `.env.example`, both READMEs, the help table and the E2E helper comment (`frontend/e2e/support/backup-status.ts`) say "first Sunday".
  - A self-hosted installation that set `BACKUP_SCHEDULE_RESTORE_TEST` itself keeps its value.

### L65 – gosu: code and documentation agree
- **Original plan:** "`gosu` with its reason in `.trivyignore`" (requirement 188, line 27).
- **Today:** `ci.yml:572-578` skips `/usr/local/bin/gosu` with `--skip-files` and gives the reason in a comment; `.trivyignore` has no entry; `docs/security/2026-12-security-analysis.md:138` still says it is missing.
- **Change (align the documents with the code):** `--skip-files` is narrower and more robust than `.trivyignore`: entries there are advisory IDs, which change with every Go release and would also hide the same advisories in other Go binaries of the images (supercronic in the postgres image). So the code stays, and
  - `.trivyignore` gets a comment block that points to the skip in `ci.yml` with the reason (so whoever looks for accepted findings finds it);
  - `docs/security/2026-12-security-analysis.md` D5 says "skipped in the image scan (`--skip-files`, `ci.yml`), reason F3";
  - requirement 188 gets a line under "Deviations": "gosu is skipped by path, not listed by advisory".

### L66 – Sample backup status in the development stack
- **Original plan:** "in development mode a sample status file in `infra/`, so the page can be seen in the dev stack" (requirement 083, line 85).
- **Today:** `infra/docker-compose.yml:172-177` points `APP_BACKUP_STATUS_FILE` to `/run/ot-e2e/backup-status.json`, which only exists after an E2E run wrote it (`frontend/e2e/support/backup-status.ts`). With `./gradlew bootRun` the variable is empty and the page says "not monitored".
- **Change:**
  - `infra/backup-status/sample.json`: a healthy status in the current format 1 (full and differential backup, WAL archive, restore test with its checks, documents, disk), with fixed times.
  - `infra/backup-status/write-sample.mjs` (Node, no dependencies): shifts every time of the sample so that `updatedAt` is three minutes ago and writes it to `frontend/e2e/runtime/backup-status.json` (or a path given as argument) – the file the Docker stack already reads. Fixed times alone would show red problems after half an hour (`status-age`), so the sample is written fresh when needed.
  - `docs/developer/README.md`: a short section "Backup status page in the development stack": run the script; for `bootRun` start with `APP_BACKUP_STATUS_FILE=../frontend/e2e/runtime/backup-status.json`. The default of development installations stays "no backup".
  - `BackupStatusReaderTest` reads `infra/backup-status/sample.json`, so the sample cannot drift from the format.

### L63 – Enter in the local stack
- **Original plan:** "Enter in the password field fails only before deployment (local stack), on the NAS it works: find the cause in the local stack and fix it there." (decision 396); requirement 149, line 51: "Enter: reproduce, fix, E2E."
- **Today:** requirement 149 notes it as not reproducible in Chromium and Firefox (`docs/requirements/149-login-day-night.md`, implementation notes); every E2E login presses Enter (`frontend/e2e/support/login.ts:25-26`); the roadmap item is ticked. Both stacks use the same theme folder (`infra/docker-compose.yml:45-46` mounts `infra/self-hosting/keycloak-themes`).
- **Change – a reproduction attempt with a recorded result:**
  1. **Matrix**, each with Enter in the password field:
     - browsers: Chromium, Firefox, WebKit (Playwright Linux image, as for `e2e:browsers`) and Safari and Chrome by hand on the Mac;
     - with and without a password filled in by the browser's password manager or iCloud Keychain (the autofill drop-down can take the Enter);
     - addresses: `npm start` (frontend :4200, Keycloak :8180), the Docker stack (:8000), and the self-hosting test installation (`infra/self-hosting/test/install-test.sh` with `MODE=lan`, HTTPS through Caddy; browser checks with `frontend/playwright-self-hosting.config.ts`) as the NAS-like case;
     - pages: the staff login, the portal login, the second factor (OTP code), "Update password" (first login of an invited user), and the login page of the desktop app (Spring Authorization Server, `profile desktop`).
  2. **E2E:** `frontend/e2e/login-enter.spec.ts` (tag `@core`, so it runs in Firefox and WebKit too) presses Enter on the login, the OTP page and "Update password" and expects the next page; `desktop/e2e/local.spec.ts` logs in with Enter instead of the click at line 65.
  3. **If a case fails:** fix it in the theme (`infra/self-hosting/keycloak-themes/opentenancy/login`) or the desktop login page, with the E2E of step 2 as proof.
  4. **If none fails:** requirement 149 gets the matrix and its result under "Implementation notes", decision 396 an amendment ("not reproducible; covered by E2E in all browsers"), and the item is closed with that evidence.

## Implementation plan
One branch `feature/operation-gaps`, one pull request; the steps in this order:
1. **L36, L37, L65 (CI and documents):** `security.yml`, `dependabot.yml`, `backend/Dockerfile`, `ci.yml` (severity), `.trivyignore` comment, `docs/security/2026-12-security-analysis.md`, requirement 188 deviation, ADR-039 amendment.
2. **L64:** `compose.yml`, `ot-backup-env.sh`, `.env.example`, `README.md`, `README.de.md`, `ci.yml` (`supercronic -test`), `BackupStatusController`, `BackupSettings` (`P36D`), `BackupProblem` comment, help `installation-and-operation.md` (de/en), `frontend/e2e/support/backup-status.ts` comment.
3. **L66:** `infra/backup-status/sample.json`, `write-sample.mjs`, `BackupStatusReaderTest`, `docs/developer/README.md`.
4. **L13:** `desktop/src/local/folders.ts` (probe and parsers), `main.ts` (await), `desktop/test/folders.spec.ts`; remove `checkDataFolder` from `local.ts`.
5. **L14:** `DatabaseStartError`, `BackendStartError` in `local.ts`; `main.ts` (`startFailure`, dialog buttons, `settingsTarget`, `whileStopped`, `openSettingsWindow(page, installationId)`); texts in `desktop/src/i18n.ts` (de/en: `startFailedMessage` with file, `databaseStartFailedMessage`, `restoreFromBackup`, `showLogFile`, `close`); help `desktop-local.md` (de/en).
6. **L35:** spike on the iOS simulator (step 3 assumption); `offline-app.ts` (list of kept walk-throughs), `offline-page.ts` unchanged; `src/offline-main.ts`, `angular.json` (second application `offline`), `scripts/inline-offline.mjs`, `package.json` build script, nginx `Cache-Control` for the file (`frontend/nginx/default.conf.template`); i18n keys `siteInspection.offline.listTitle`, `siteInspection.offline.waitingPhotos` (de/en); `mobile/ios/App/App/OfflineCopy.swift`, `MainViewController.swift`; removal of the copy when an installation is removed (`InstallationNavigationPlugin`); help `site-inspection.md#offline` and `phone-and-tablet.md#offline` / `#good-to-know` (de/en); ADR-053 amendment.
7. **L63:** the reproduction matrix; `frontend/e2e/login-enter.spec.ts`; desktop E2E change; fix or recorded result in requirement 149 and decision 396.

## Tests
- **L13:** `desktop/test/folders.spec.ts`: UNC and `\\?\UNC\` paths; Windows drive types `Network`/`Fixed`/`Removable` with a fake probe; macOS `mount` output with `/`, `/System/Volumes/Data`, `/Volumes/share (smbfs …)` and a USB disk (`msdos`, `exfat`) – a folder inside the share is `network`, one on the USB disk `ok`; Linux `/proc/self/mounts` with `nfs4`, `cifs`, `fuse.sshfs`, an escaped space and `ext4`; the longest mount point wins; a probe that throws or times out gives `ok`; a folder that does not exist yet uses its nearest existing parent. Manual check on the Mac with the NAS share under `/Volumes`.
- **L14:** `desktop/test/local.spec.ts`: a cluster folder with a damaged `global/pg_control` makes `start` throw `DatabaseStartError` with the path of `postgres.log`. `desktop/e2e/local.spec.ts`: new test "a database that does not start offers the restore (requirement 100)" – set up, back up, quit, damage the cluster, start; the stubbed dialog (`answerDialogs`) shows the file path and chooses **Restore from backup …**; restore in the backup window; the app starts with the data of the backup and `before-restore` holds the damaged folder.
- **L35:** Vitest `offline-app.spec.ts`: with kept walk-throughs of this device the list is shown, those of another device are not, without any the function returns `false`. Vitest for `inline-offline.mjs` (no `src=` to a local file, no `import(` left). Playwright `site-inspections.spec.ts`: start a walk-through online, go offline, open `/` → the list → open the walk-through, record a result, go online → synchronised. Swift `OfflineCopyTests` (which errors and origins load the copy, copy per origin, ETag kept, copy removed with the installation). Android emulator `mobile/e2e/android.spec.ts`: load a walk-through, stop the connection to the stack (`adb reverse --remove-all`), restart the app, open the installation → list → walk-through. iOS simulator: the same by hand during the spike, then as an XCUITest if the simulator can cut the connection (otherwise manual, recorded in `mobile/TESTING.md`).
- **L36, L37, L65:** `actionlint`; `scripts/ci-local.sh --job security` and the image job run locally; the backend image builds.
- **L64:** a new `NextRestoreTestTest` (the date as a small static function `BackupStatusController.nextRestoreTest(LocalDate)`, unit test with dates given by hand): on Saturday 2027-01-02 the next test is Sunday 2027-01-03; on 2027-01-03 it is 2027-02-07. `BackupProblemsTest`: a restore test 35 days and 23 hours old is no problem, 36 days and one minute old is `RESTORE_TEST_AGE`. `supercronic -test` in CI on the rendered crontab.
- **L66:** `BackupStatusReaderTest` parses the sample; the script is run once by hand against the Docker stack (the page shows green).
- **L63:** `login-enter.spec.ts` in Chromium, Firefox and WebKit; the desktop E2E.

## Acceptance criteria
- [ ] Given a data folder on a mapped Windows network drive, an SMB share under `/Volumes` on macOS or an NFS/CIFS mount on Linux, when the user sets up the desktop app there, then it is refused with "A network drive does not work"; a USB disk is accepted.
- [ ] Given a local installation whose database does not start, when the app starts, then the message names `…/logs/postgres.log`, offers **Restore from backup …**, and after a restore the app starts with the data of the backup.
- [ ] Given a walk-through loaded on an Android phone, when the app is closed, the network is off and the installation is opened, then the list "Site inspections on this device" opens the walk-through and results and photos are recorded.
- [ ] Given the same on an iPhone or iPad, then the same happens (or, if the spike fails, the fallback decided in Q223.1 is in help and ADR).
- [ ] `mobile/package-lock.json` is scanned in `security.yml` and has a Dependabot entry.
- [ ] The backend image is built with `apt-get upgrade`; the image scan lists medium findings and fails only on critical ones.
- [ ] A new self-hosted installation runs the restore test on the first Sunday of the month at 04:00; the status page shows that date as next test; a regular first-Sunday rhythm never shows "no restore test".
- [ ] `.trivyignore`, the security analysis and requirement 188 describe how `gosu` is excluded, the same way the code does it.
- [ ] After `node infra/backup-status/write-sample.mjs` the backup status page of the Docker stack shows a green sample status.
- [ ] Enter submits the login, the OTP page and "Update password" in Chromium, Firefox and WebKit (E2E), and the desktop login; a failing case found by the matrix is fixed, otherwise the result is recorded.

## User documentation
- **`desktop-local.md` (de/en):** `#first-start` step 4: "Network drives and shared folders do not work; the app refuses them." New section "If the app does not start" `{#start-failed}` after `#restore`: the message with the log file, **Show log file**, **Restore from backup …** and what happens with the damaged data (`before-restore`). No screenshot (native dialog).
- **`site-inspection.md#offline` (de/en):** after the app was closed, open the installation without network: the list "Site inspections on this device" leads to the walk-through; in the iPhone and iPad app this works once the installation was opened with this version of the app.
- **`phone-and-tablet.md` (de/en):** `#offline` names the list; `#good-to-know` "What stays on the device": also a copy of the site inspection page in the apps for iPhone and iPad (program code, no data).
- **`installation-and-operation.md` (de/en):** the problem table says "for more than five weeks"; the restore test runs on the first Sunday of the month.
- **Screenshots:** `site-inspection-offline.png` stays; a new phone screenshot of the list (`site-inspection-offline-list`, `mobile: true`) in `frontend/help-screenshots/site-inspection.spec.ts`.
- **"What's new":** one entry "Site inspections without network – also after the app was closed" (users notice the list and the iOS app working offline). L13 and L14 are fixes of promised behaviour; together they are noticeable for desktop users, so the same entry date gets "Desktop app: help when the database does not start". The other items are not visible to users (`no-docs` would not apply because of the help changes).
- **Website:** `website/src/features.ts` – the mobile feature text "site inspection offline" stays true, no change; the PR gets `no-website` with that reason.

## Not included
- Dependabot for the native Android and iOS projects (Gradle files of Capacitor, Swift packages): Capacitor manages them with its CLI.
- An offline mode for other pages (ADR-053 stays).
- Detecting cloud sync folders for the desktop data folder.
- Changing the restore test schedule of installations that set their own schedule.

## Open questions
- **Q223.1 – iOS app offline (L35):** the iOS web view runs no service workers for the user's own addresses, so the promise needs the native offline copy of step 3 (larger: a second frontend build output, a Swift component, a spike first). Options: **(A)** build the native offline copy as planned, with the spike first; if the spike fails, fall back to (B) and report it. **(B)** Do not build it: the help and ADR-053 say that in the iPhone and iPad app a walk-through continues offline only while the app stays open, and that for offline work after closing on iPhone and iPad the web app from Safari's home screen is used (which has the service worker). Android and the web app get step 1 in both cases. **Recommendation: (A) with the fallback to (B)**, because the help and the owner's goal promise it for the apps.
- **Q223.2 – Restore offered for which start failures (L14):** **(A)** only when the database does not start (as requirement 100 says); **(B)** also when the backend does not start. A backend failure after a good database is usually a program error, and a restore would throw away recent entries without fixing it. **Recommendation: (A)**; the log file is named in both cases.
- **Q223.3 – Enter report (L63):** do you still see Enter failing in the local stack, and if so in which browser, on which page, and with a password filled in by the browser? **Recommendation:** if no new details, run the matrix as planned and close the item with the recorded result if nothing fails.
- **Q223.4 – Restore test warning threshold (L64):** with first Sundays 28 or 35 days apart, the warning "no restore test" moves from more than 35 days to more than five weeks plus one day (`P36D`), so a regular rhythm never warns. **Recommendation:** `P36D`, shown in the help as "more than five weeks".

## Decisions (2026-12-15)
All open questions answered as recommended: Q223.1 → decision 643, Q223.2 → decision 644, Q223.3 → decision 645, Q223.4 → decision 646.

## Implementation notes
- **L35 – spike passed:** on the iPhone 17 simulator (iOS 26) a page loaded with `loadSimulatedRequest` under the address of a server that had just failed with "cannot connect to host" read the IndexedDB and `localStorage` written by the real page of that origin. So option (A) of decision 643 was built; the fallback (B) was not needed. Afterwards the whole path ran once on the simulator with a temporary UI test against a local copy of the frontend build (copy fetched, server stopped, list shown, walk-through opened, result stored as waiting).
- **L35 – deviations from the plan:**
  - The offline page is a build configuration `offline` of the same Angular project (`angular.json`, `ng build --configuration production,offline`), not a second application; `src/offline.html` and `src/offline-main.ts` are its entry. `startOffline()` no longer takes the address: a kept walk-through address opens it, every other address shows the list.
  - The translation keys are `siteInspections.offline.*` (the existing section), not `siteInspection.offline.*`. The page inlines the sections `offline`, `siteInspections`, `common`, `help` and `tickets` of both languages.
  - The page inlines the whole Material Symbols font (no subset tool in the build), so `site-inspection-offline.html` is about 6.3 MB; the iOS app fetches it with `If-None-Match` only when it changed. Roboto is inlined in its latin subsets 400 and 500.
  - The iOS app also loads the copy after "cannot find host" (DNS fails without network on some devices), besides the four errors of the plan.
  - The copies of removed installations are deleted when the app's settings change (`UserDefaults.didChangeNotification`) and at start, instead of a call in `InstallationNavigationPlugin`; the result is the same.
  - The page has its own CSP (`<meta>`, script hashes, `connect-src 'self'`, no network besides the origin); the nginx `location` for it sends `Cache-Control: no-cache` and the usual security headers.
  - The Playwright test and the help screenshot emulate the start without network by aborting `config.json`, `/api/**` and Keycloak (the development server has no service worker); `context.setOffline` would also stop the dev server.
- **L35 – not run locally:** the Android emulator test (`mobile/e2e/android.spec.ts`, third test) needs the Docker stack built from this branch; the local stack runs the images of `main`, which must not be restarted for this item. The manual device check is listed in `mobile/TESTING.md`. A pre-existing failure of `NavigationRulesTests.testInstallationsAndTheirLoginStayInTheApp` (upper-case address, unchanged by this item) was seen in `AppTests`.
- **L13:** the probe was run on this Mac against local folders only (`ok`); no network share was mounted, so the manual check with the NAS share under `/Volumes` is still open. A probe that fails or takes longer than 5 seconds lets the folder pass with a warning in the log.
- **L14:** **Back up now** is hidden in the backup window while it belongs to an installation that is not running (opened from the start failure), and refused by the main process for it.
- **L37:** the backend image builds with `apt-get upgrade` (local `docker build`); a local Trivy scan with the new severities listed medium findings of Ubuntu and found no critical one.
- **L66:** `write-sample.mjs` was not run against the Docker stack (it runs the images of `main`); `BackupStatusReaderTest` reads the sample, and the help screenshot of the backup page was taken again with the dev backend.
- **L63:** no failing case; the matrix and its result are in requirement 149 ("Implementation notes"), decision 396 has an amendment in `phase-25.md`. WebKit ran locally because the test uses only the keyboard.
