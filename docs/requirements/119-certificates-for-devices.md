# Feature: Certificates for phones and tablets

- **Phase:** 20 – Mobile apps, item 3
- **Status:** Implemented (2026-12-01, decisions 344–352); done

## Goal
- **Today:**
  - In TLS mode `caddy` and `external` the installation has a publicly trusted certificate.
  - In mode `lan` (your NAS) Caddy issues the certificate from its own authority. Computers trust it after the root certificate was imported by hand (README) or – in the desktop app – after confirming its fingerprint.
  - Phones and tablets have no such way yet. Browsers warn, installing as an app (item 1) is refused, and native apps (item 4) cannot connect.
- **Afterwards:**
  - In mode `lan` a page of the installation explains in three steps how to trust it on iPhone, iPad and Android, with the root certificate to download and a QR code.
  - The setup recommends mode `caddy` (or `external`) when phones of tenants and owners shall use the portal from outside.

## Users and roles
- **Administrator (of the installation):** follows the steps on the devices of the staff.
- **Tenants and owners:** never need it – in mode `lan` the portal is only reachable in the local network (unchanged), and the setup says so.

## Flow
1. **Mode `lan` – the page `https://<address>/device-setup`:**
   - Reachable without login, also when the browser still warns.
   - Shows the fingerprint (SHA-256) of the root certificate, so it can be compared with the one in `.env` or on the NAS.
   - A button downloads the root certificate (`opentenancy-root.crt` for Android, `opentenancy.mobileconfig` for iOS: a configuration profile with only this certificate).
   - The steps per system with screenshots:
     - **iOS/iPadOS:** install the profile, then Settings › General › About › Certificate Trust Settings › enable.
     - **Android:** Settings › Security › Encryption & credentials › Install a certificate › CA certificate.
   - A QR code of the page's address, to open it on the phone from the computer.
2. **Caddy** serves the root certificate and the profile from its data folder (read-only). Nothing secret is published: the root certificate is public; its private key stays in Caddy.
3. **Setup and update:**
   - `setup.sh` in mode `lan` prints the address of the page and the fingerprint.
   - The README section "TLS modes" links it.
   - Administrators find a link to it in **Settings › Operation** (mode `lan` only).
4. **Native apps (item 4)** use the trusted root as well. The Android app trusts user-installed authorities (network security configuration); iOS does so once the profile is trusted.

## Edge cases and error cases
- **Root certificate changes:** after a new Caddy volume, devices must trust the new one; the page shows its fingerprint and date.
- **Android 7+ apps** ignore user authorities unless the app opts in; Chrome trusts them for websites. The OpenTenancy Android app opts in (item 4).
- **Security note on the page:** trusting a root certificate lets its owner issue certificates for any site. It is the installation's own authority, kept on your NAS; remove the profile or certificate when the device leaves the organization.
- **Modes `caddy` and `external`:** the page answers 404 (nothing to do).

## Data
None in the database; the profile is generated from the root certificate at start of Caddy (shell step in the image entrypoint).

## Acceptance criteria
- [x] In mode `lan` `/device-setup` shows fingerprint, downloads (CRT, mobileconfig) and steps; in other modes 404 (self-hosting install test for both modes).
- [x] The mobileconfig contains only the root certificate and installs on iOS (checked by hand once; structure checked by a test with `plutil`/XML schema).
- [x] `setup.sh` prints the address and fingerprint in mode `lan`.

## User documentation
- **Help:** "On phone and tablet" (item 1) › section "Installation in the local network (certificate)"; "Installation and operation" › TLS modes (both languages).
- **README of the self-hosting package:** mode `lan` – devices.
- **What's new:** together with item 1.

## Not included
- Automatic certificates for local names (Let's Encrypt with DNS challenge needs a custom Caddy build per DNS provider) – the setup recommends mode `caddy`/`external` or the NAS's own Let's Encrypt certificate (`external`, as documented for Synology today).

## Open questions
Q-C1, Q-C2, see `phase-20.md`.

## Implementation plan
- **Self-hosting:**
  - `caddy/mode-lan.caddy` serves `/device-setup` (static page in the frontend image, or a small static folder in the Caddy config), `/device-setup/opentenancy-root.crt` and `/device-setup/opentenancy.mobileconfig` (`file_server` on a generated folder).
  - An init step writes the profile from `pki/authorities/local/root.crt`.
  - `setup.sh` prints address and fingerprint.
- **Tests:** `infra/self-hosting/test` install test for `lan` (page, downloads, fingerprint) and `caddy` (404); a profile structure test.

## Implementation notes (2026-12-01)
- **No own image:** the page (`caddy/device-setup/index.html`) and the profile (`opentenancy.mobileconfig`) are templates of Caddy's `templates` directive. They read the public `root.crt` at every request and compute the fingerprint with Sprig (`b64dec`, `sha256sum`), so a new authority shows up at once and no init step is needed. Only the three static files and the two downloads are served; `/device-setup/index.html` and anything else below the path answer 404.
- **Language:** German or English by the browser's `Accept-Language`; the page has its own CSP (`'self'` only).
- **QR code:** drawn in the browser by `qrcode-generator` 2.0.4 (MIT, one vendored file, listed in the third-party notices together with Caddy).
- **Settings:** the card "Phones and tablets" on Settings › Operation › Backup appears only when `HEAD /device-setup/opentenancy-root.crt` answers with a certificate (mode `lan`); the service worker of item 1 lets `/device-setup` go to the server.
- **setup.sh** prints the address and the fingerprint (computed in the Caddy container, no `openssl` needed on the machine).
- **Deviations:** the page has no screenshots of the phone settings (they differ per version and maker; the steps name the menu items), and it shows no date of the root certificate (the template cannot read it); the fingerprint identifies it.
- **Tests:** `test/install-test.sh` with `MODE=lan` checks page, fingerprint (against `openssl`), the setup output and the profile structure (`plistlib`: one `com.apple.security.root` payload holding the certificate); the other modes check the 404.

## Addendum (2026-12-04)
On an iPhone with iOS 27.2.1 the page stayed blank in Safari before the root certificate was trusted (no warning page);
in the iOS 26.5 simulator Safari shows the usual warning and, once trusted, the page. The cause is not known. The page,
the help ("Phones and tablets in the local network") and the self-hosting README name the fallback: download the
profile on a Mac and send it with AirDrop. Once the certificate was trusted, the page showed on the iPhone.
