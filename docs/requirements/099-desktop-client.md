# Feature: Desktop app as client of an installation

- **Phase:** 17 – Distribution, item 3
- **Status:** Done (2026-11-30)

## Goal
- **Today:** the application runs in the browser.
- **Afterwards (decision 272):**
  - an installable desktop app for Windows, macOS and Linux opens an installation (for example the NAS or a rented server) in its own window, with a menu, without browser tabs;
  - the window position and the last address are remembered;
  - the app is the first step towards the fully local app of item 4 and shares its frame with it.

## Users and roles
- Staff of an installation. The app shows the same pages, with the same login and permissions, as the browser.
- Tenants and owners keep using the portal in the browser; the app is not meant for them.

## Flow
1. **First start:** the app asks for the address of the installation (e.g. `https://192.168.1.20:8443` or `https://verwaltung.example.de`).
   - It checks the address by calling `/api/v1/installation` and shows the name of the organization.
   - Several addresses can be stored; one is chosen at start (Q-D3).
2. **Login:** the page of the installation opens in the window, and the Keycloak login appears as in the browser. The session lives in the app.
3. **Work:** all pages as in the browser.
   - **Downloads** (PDFs, exports) open the system dialog "Save as".
   - **Links** to other addresses (help links, emails) open in the system browser.
   - Print uses the system dialog.
4. **Menu:** reload, back, forward, zoom, switch installation, about (version of the app and of the installation), quit.
5. **Updates of the app:**
   - Alpha builds are unsigned and are updated by hand, from the GitHub release (private) or from a file you pass on.
   - Automatic updates come with the publication (item 5).

## Rules
- **Only the chosen installation is shown in the window.** Navigation to another origin opens the system browser; the Keycloak address of the installation counts as part of it.
- **Self-signed certificates** (the NAS in `lan` mode uses the local CA of Caddy):
  - the app shows the fingerprint of the certificate at the first connection and asks whether to trust it;
  - the trusted certificate is stored for this address, and a changed certificate is refused with a warning (Q-D1).
- **Security of the window:**
  - Electron with `contextIsolation`, `sandbox` and no Node integration in the page;
  - no preload API except what the menu needs;
  - the CSP of the installation applies unchanged.
- **Data on the computer:** only the addresses, the trusted certificates, window state and the session cookies of the installation (Electron's own profile). No business data are stored by the app.

## Edge cases and error cases
- **Installation not reachable:** a page with the address, "Try again" and "Choose another installation".
- **Version of the installation older than the app expects:** the app does not care; it only shows the installation.
- **Logout:** ends the Keycloak session as in the browser; the app shows the login again.

## Data
None in the application. The app stores its settings in the user's application data folder (`%APPDATA%`, `~/Library/Application Support`, `~/.config`).

## Implementation plan
- **ADR-040:** desktop app with Electron – frame, security settings, packaging, update path.
- **New folder `desktop/`:**
  - Electron (current LTS), TypeScript;
  - `electron-builder` for the packages: Windows NSIS installer (x64), macOS DMG (arm64 and x64; universal if the size allows), Linux AppImage and `.deb` (x64, arm64);
  - npm workspace of its own with lint, format and unit tests (Vitest), as the frontend.
- **Parts:**
  - main process: window and menu, the store of installations (`electron-store`, a JSON file), certificate trust (`certificate-error` handler with stored fingerprints), navigation guard (`will-navigate`, `setWindowOpenHandler`), downloads (`will-download`);
  - a small start page (local HTML, i18n de/en) to choose and add installations.
- **Release workflow:** a job "Desktop · build" on the three platforms (GitHub runners `windows-latest`, `macos-latest`, `ubuntu-latest`) attaches the packages to the GitHub release; unsigned during the alpha (decision 272).
- **License check:** the npm license check covers `desktop/` too; notices in the app ("About").
- **Tests:**
  - unit tests of the main process (installation store, certificate decision, navigation rule);
  - an E2E test with Playwright's Electron support against the Docker stack: start, add `https://localhost:8000`, log in, open properties, a download, an external link going to the system browser (stubbed);
  - built and started locally on macOS. Windows and Linux are checked by the CI job of the release workflow; locally a Linux AppImage runs in a container.

## Acceptance criteria
- [ ] On macOS, Windows and Linux the app installs, asks for the address, and shows the installation after the Keycloak login.
- [ ] Links to other sites open in the system browser; PDFs and exports are saved with the system dialog.
- [ ] A self-signed certificate is accepted only after confirming its fingerprint; a changed certificate is refused.
- [ ] Two installations can be stored and switched.
- [ ] The release workflow builds the packages for the three systems and attaches them to the release.

## User documentation
- New help chapter section "Desktop app" in "Installation and operation" `{#desktop}` (de/en): installation per system, first start, trust of the certificate, switching installations, updates during the alpha.
- Screenshot of the start page.
- "What's new"; website: download section with the desktop packages (placeholder until the publication, decision 259).

## Not included
- The local app (item 4) and the portal in the app.
- Signing and automatic updates (item 5).
- Offline work with an installation.
- Notifications of the operating system.

## Open questions
Q-D1 to Q-D3, see `phase-17.md`.

## Implementation notes (2026-11-30)
- **Folder `desktop/`** (ADR-040): Electron 45, TypeScript, electron-builder 26; `npm run lint`, `format:check`, `test` (Vitest), `e2e` (Playwright's Electron support against `E2E_BASE_URL`, default the Docker stack), `help:screenshots`, `dist`, `licenses:check`.
- **Check of an address (deviation):** the app calls the public `/api/v1/system/version` and `/config.json` instead of `/api/v1/installation`, which needs a login. It shows the version of the installation, not the name of the organization; `config.json` gives the login address that belongs to the installation.
- **Not reachable (deviation):** a dialog with "Try again" and "Choose another installation" instead of an error page; after a refused (changed) certificate, the app returns to the start page without that dialog.
- **Settings:** one JSON file `settings.json` (mode 600, written atomically) instead of `electron-store`; `PM_DESKTOP_DATA` moves it (tests).
- **Certificates:** `session.setCertificateVerifyProc`, so that the check of an address and the pages use the same rule. Electron gives fingerprints as `sha256/<base64>`; the dialog shows them in hex groups as browsers and `openssl x509 -fingerprint -sha256` do.
- **Login session:** as in a browser, the Keycloak session cookie ends with the app; the next start opens the last installation with its login page.
- **Downloads** ask with the system dialog "Save as", starting in the downloads folder (`PM_DESKTOP_DOWNLOADS` saves without asking, for the E2E test).
- **Menu:** all labels in German or English (Electron's own role labels are English only); on macOS the first menu carries the bundle name "Property Manager".
- **Window title:** the page title followed by the name of the installation.
- **App version:** the release workflow sets the calendar version without leading zeros (`2027.01.0` → `2027.1.0`), because the packages need semver; the file names keep the release version.
- **Security scan:** Trivy scans `desktop/package-lock.json` with dev dependencies, because Electron is a devDependency that is shipped. Three medium findings in build tools (glob, minimatch under electron-builder) are listed, not shipped.
- **Checked locally:** unit tests (29), E2E (4: add, log in, properties, a download, next start; list and remove; external link; trusted and changed self-signed certificate), the macOS DMG (arm64) built and started, a Linux AppImage (arm64) started in the Playwright Linux image. Windows is checked by the release workflow.
- **CI:** job "Desktop · checks" (lint, format, unit tests, build, licenses) and the desktop E2E in "E2E · browsers" (`xvfb-run`).
