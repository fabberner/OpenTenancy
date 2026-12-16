# Phase 20 – Mobile apps (phase run)

- **Status:** Done (2026-12-01, decisions 344–352): items 1–4 merged (#217, #218, #219, #220); iOS build open until Xcode or Actions
- **Procedure:** phase run, see `docs/roadmap.md` ("Procedure per phase").
- **Scope:**
  - The roadmap item "iPhone, iPad and Android as clients of a server installation (Capacitor around the Angular app, or a PWA first); needs a real certificate on the server" (agreed 2026-11-30).
  - It is split into four items: the web app first, because it helps every device at once and the native apps build on the same pages; then the phone layout of the staff area, the certificates for the NAS, and the apps.

## Items and order
| # | Requirement | Depends on | New ADRs |
|---|---|---|---|
| 1 | `117-installable-web-app.md` – PWA: install to the home screen, cached program files (never data), update bar, offline page | – | – |
| 2 | `118-mobile-layout.md` – staff area on the phone: list cards, full-screen dialogs, tel/mail/map links, camera, 44 px targets | 1 | – |
| 3 | `119-certificates-for-devices.md` – mode `lan`: page with root certificate, iOS profile, QR code and steps | – | – |
| 4 | `120-mobile-apps.md` – Capacitor apps for iOS/iPadOS and Android as a window for installations | 1, 3 | ADR-043 |

- **Order:** 1, 3, 2, 4. The certificate page (3) is needed to test the web app and the apps against the NAS; the phone layout (2) is the largest item and benefits from 1.
- **Each item** has its own branch and pull request, checked locally as long as GitHub Actions is blocked.
- **Help:** one new chapter "On phone and tablet" grows with the items; phone screenshots via `mobile: true`.

## Stop points
Beyond the usual ones (CI red and not fixable, an open domain question, a substantial deviation):
- **Devices (item 4):**
  - I test Android in the emulator and iOS in the simulator.
  - A check on your own iPhone/iPad and Android phone against the NAS is a step for you, with a checklist in `mobile/TESTING.md`.
  - The phase report says what was tested where.
- **Accounts:** none needed in this phase. The Android release keystore is created locally; its secret goes into GitHub when Actions works. The Apple and Google developer accounts come with the publication.

## Cross-cutting
- **Accessibility:** axe checks on phone viewports for the main pages, in light and dark.
- **GDPR:** nothing but program files on the device; no API responses in caches, no documents; the apps keep only the list of installations.
- **Licenses:** `@angular/service-worker` (MIT), Capacitor (MIT) and its plugins are license-checked; the notices are regenerated.
- **Website:** the feature list and a download section for the Android app (decision 259).

## Open domain questions
All questions were answered as recommended on 2026-12-01 (decisions 344–352).
| # | Item | Question | Recommendation |
|---|---|---|---|
| Q-W1 | Web app | What may the installed web app keep on the device? | Only the program files (scripts, styles, icons, fonts, flags). No API data, no documents, no offline mode – data stay on the server. |
| Q-W2 | Web app | iPhone and iPad have no install prompt. Show a hint? | A one-time, dismissible note in the user menu on iOS Safari ("Share › Add to Home Screen"), plus the help chapter. |
| Q-L1 | Phone layout | Which staff work should be comfortable on the phone? | Overview, tasks, tickets (with photos), requests, looking up properties, units, leases and contacts (call, email, map), meter readings. Desk work (statements, DATEV, reports, templates) keeps its tables. |
| Q-C1 | Certificates | How do phones trust an installation in mode `lan` (NAS in the local network)? | A page `/device-setup` with the root certificate, an iOS profile, a QR code and the steps. For tenants and owners from outside, the setup recommends mode `caddy` or `external` (Let's Encrypt). |
| Q-C2 | Certificates | The iOS profile is unsigned, so iOS calls it "Not verified". Acceptable? | Yes. The page explains it and shows the fingerprint to compare; signing would need a certificate of a public authority for the organization. |
| Q-A1 | Apps | Build native apps now, or only the web app? | Build both. The apps are tested in emulator and simulator; Android as a signed APK in GitHub Releases. App Store and Play Store come at the publication. If Apple rejects the iOS app as "just a website", iOS users keep the web app. |
| Q-A2 | Apps | May the apps trust a self-signed certificate after confirming its fingerprint, like the desktop app does? | No. The apps trust what the device trusts (item 3). Web views do not support this safely, and it is a review risk. |
| Q-A3 | Apps | Unlock with Face ID or fingerprint after the automatic logout? | Not now. It would need a refresh token stored on the device; the normal login stays. It can be revisited after the publication. |
| Q-A4 | Apps | App id and name? | `org.opentenancy.app`, display name "OpenTenancy", the icon of requirement 104 (adaptive icon on Android). |
