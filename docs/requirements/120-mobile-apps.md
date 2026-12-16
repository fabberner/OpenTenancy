# Feature: Apps for iPhone, iPad and Android

- **Phase:** 20 – Mobile apps, item 4
- **Status:** Implemented (2026-12-01, decisions 344–352); iOS built and tested in the simulator (#222); files in the apps: fix below (decision 353); done

## Goal
- **Today:** no native apps; phones use the browser (and, with item 1, the installable web app).
- **Afterwards:**
  - Apps for iOS/iPadOS and Android, built with Capacitor. Like the desktop app (ADR-040), they are a window for one or more server installations.
  - The start page lists the installations: add one by address or QR code, open it.
  - Native extras the web app cannot offer:
    - the device's camera and photo library for uploads;
    - adding an installation by scanning a QR code;
    - opening links of the installation's emails in the app (later, with the domain).

## Users and roles
Staff, tenants and owners – the same roles as in the browser, decided by the server.

## Flow
1. **Start page** (bundled in the app, in the language of the device):
   - The installations with name and address.
   - "Add" by typing the address or scanning the QR code of the device-setup page (item 3) or of the settings.
   - The app checks the address (`/api/v1/system/about`) before saving it.
2. **Open:**
   - The app's web view loads the installation's own address, exactly like the browser: same login (Keycloak in the web view), same pages, same automatic logout.
   - Only the installation's own origin and its Keycloak are shown in the app; everything else opens in the system browser.
3. **Switch:** a menu (long press on the title, or the app's start page) leads back to the list.
4. **Camera:** file inputs for pictures offer the camera and the photo library (Capacitor's web view supports `capture`; the app declares the permissions with an explanation).
5. **Certificates:** only certificates the device trusts (publicly trusted, or the installation's own root from item 3). No "trust anyway" in the apps (Q-A2).

## Edge cases and error cases
- **Store review (Apple 4.2 "minimum functionality"):**
  - An app that only shows a website may be rejected.
  - The installation list, the QR scan and the camera integration are the app's own functions.
  - If Apple still refuses, the iOS app is distributed to organizations through TestFlight or the web app stays the way on iOS (Q-A1).
- **Before the publication:**
  - **No Apple developer account (decision 301):** the iOS app is built and tested in the simulator and on own devices with Xcode only.
  - **Android:** the release workflow builds a signed APK (own keystore, secret in GitHub) for GitHub Releases. The Play Store listing comes with the publication.
- **Data on the device:**
  - Only the list of installations (address and name) in the app's storage.
  - Cookies and the session of the web view as in a browser, cleared at logout.
  - No documents are cached.
- **Updates:** the app's shell rarely changes; the pages come from the server, so a server update updates the app's content at once (like the desktop app).

## Data
None on the server; the Keycloak client `pm-frontend` already allows the installation's own address (the web view uses the same origin).

## Acceptance criteria
- [ ] `mobile/` builds the Android app (debug and signed release APK) and the iOS app (simulator build) locally and in CI (macOS runner for iOS).
- [x] Add an installation by address and by QR code; wrong addresses are explained; the list is kept.
- [x] Open an installation, log in, take a photo for a ticket, log out; links to other sites open in the system browser (Android emulator test with Appium or Playwright's Android support, iOS checked by hand with a checklist in `mobile/TESTING.md`).
- [ ] An installation in mode `lan` with the root certificate trusted on the device works; without it the app shows an explanation with the link to the device-setup steps.
- [x] Unit tests for the installation list, address checks and navigation rules (shared with the desktop app where possible).

## User documentation
- **Help:** "On phone and tablet" › "The apps" (both languages), with screenshots of the start page.
- **Website:** download section (Android APK; iOS "coming with the store release").
- **What's new:** "Apps for iPhone, iPad and Android".

## Not included
- Unlocking with Face ID / fingerprint (Q-A3: it would need a stored refresh token on the device; later).
- Push notifications (need Firebase Cloud Messaging / APNs and a push gateway; a later feature).
- Offline data, widgets, the local installation of the desktop app on phones.
- Store publication (Play Store, App Store) – a step of the publication with the developer accounts.

## Open questions
Q-A1 to Q-A4, see `phase-20.md`.

## Implementation plan
- **New package `mobile/`:**
  - Capacitor (MIT) with TypeScript, a small bundled start page (installation list, QR scan via the Capacitor barcode plugin, Apache-2.0 – license-checked);
  - navigation rules ported from `desktop/src/navigation.ts` (shared module or a copy with the same tests);
  - Android network security configuration trusting user authorities (item 3);
  - app id `org.opentenancy.app`.
- **CI:**
  - `mobile.yml`: lint, unit tests, Android build, iOS simulator build on `macos` (only when `mobile/` changes, like the other areas);
  - release: signed APK attached to the release.
- **ADR-043:** mobile apps with Capacitor as a window for installations (options: Capacitor, PWA only, React Native/Flutter rewrite, Tauri mobile).
- **Tests:** unit tests (Vitest), Android emulator E2E for the start page and opening an installation, a manual iOS checklist.

## Implementation notes (2026-12-01)
- **Package `mobile/`:** Capacitor 8.6 (9.0 appeared the day before and was left out), a start page in TypeScript bundled by esbuild, Capacitor Preferences for the list. The address check uses `/api/v1/system/version` and `config.json` (as the desktop app) through native HTTP.
- **QR code:** the camera in the web view and jsQR (Apache-2.0). Capacitor's barcode plugin was not used: it pulls in Google ML Kit, which is not open source.
- **Navigation:** Android – `NavigationRules` (Java, with JUnit tests) in a `BridgeWebViewClient`; the back button on the first page of an installation returns to the list. iOS – the same rules in Swift (`NavigationRules.swift`, checked with `swiftc` against the same cases) in a local plugin answering `shouldOverrideLoad`; back-swipe gestures. The start page writes the allowed origins to the preferences, which the native code reads.
- **Certificates:** Android's network security configuration trusts system and user authorities; plain HTTP only in debug builds for `localhost` and `10.0.2.2` (emulator).
- **Signing:** `android/app/build.gradle` signs the release APK from environment variables or `keystore.properties`; the version code is derived from the calendar version. The release workflow attaches `opentenancy-<version>-android.apk` with the desktop packages and checksums.
- **CI:** jobs `Mobile · checks`, `Mobile · Android` and `Mobile · iOS` (simulator build on macOS) in `ci.yml`, with the area `mobile` of `changed-areas.sh`, instead of a separate `mobile.yml`.
- **Tests:** 22 unit tests, 3 Java tests, the emulator test `e2e/android.spec.ts` (Playwright's Android support): add with wrong and right addresses, log in through Keycloak, another site opens outside the app, log out, back to the list. Photos in the emulator and everything on iOS: the checklist in `mobile/TESTING.md`.
- **Open:**
  - The iOS project is not built yet. Building it needs Xcode, which is not installed here, or the CI job on macOS, which waits for Actions.
  - The APK needs the four signing secrets in GitHub before the first release.

## Fix: files in the apps (2026-12-01, decision 353)
- **Problem:** the web pages hand files out as `blob:` addresses – `saveFile` (exports, statements, letters, portal documents, chart pictures), the preview of PDFs and pictures (`openDocumentFile`, a new tab) and `window.open(blob)` (portal pictures, lease contract preview). The apps block `blob:` and Capacitor has no downloads, so nothing happens. On iOS, Capacitor's bridge also answers every page in the window, including the installations.
- **Behaviour:** in the apps, PDFs and pictures open in the system's preview (QuickLook on iOS, a viewer app on Android) with sharing; all other files open the share menu ("Save to Files", mail …). The browser keeps downloading as before.
- **Design:**
  - `core/files` (`saveFile`, new `openFile`) hands files in the app to a message channel `opentenancyFiles` (name, type, Base64 content) instead of a `blob:` link; the channel exists only in the apps, so it also tells the page it runs in one (no user-agent mark needed). All three ways use these two functions.
  - The channel accepts messages only from the origins of saved installations (iOS: `WKScriptMessageHandler` checking the frame's origin; Android: `WebViewCompat.addWebMessageListener` with the installations' origins, renewed when the list changes).
  - Files go to the app's cache (emptied at the start) and to the system (iOS: `QLPreviewController` or `UIActivityViewController`; Android: `FileProvider` with `ACTION_VIEW` or `ACTION_SEND` through a chooser). Limit 50 MB per file with a message.
  - iOS: Capacitor's bridge accepts messages only from the start page (`capacitor://localhost`), so an installation's page cannot call the app's plugins (the Preferences hold the allowed origins).
- **Tests:** Vitest for the app detection and the channel; Swift and Java tests for the message, the file names and the origin checks; Android emulator test (CSV export → share menu, PDF → viewer); iOS UI test (CSV export → share menu, PDF → QuickLook).
- **Status (2026-12-01):** implemented; verified in the Android emulator (share menu, Google's PDF viewer) and the iOS simulator (share menu, QuickLook).
