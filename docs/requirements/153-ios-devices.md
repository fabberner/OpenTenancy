# Feature: iOS app on iPhone and iPad

- **Phase:** 25, item 5
- **Status:** In progress – installed on an iPhone on 2026-12-04 (#272); an iPad is still open

## Goal
The Capacitor app (ADR-043) runs on the user's iPhone and iPad.

## Users and roles
The project owner (installs); later testers via TestFlight.

## Flow (main scenario)
1. **Free Apple ID (decision 403):** the user signs in to Xcode with an Apple ID and connects the device; `mobile/` gets a script `npm run ios:device` (sync, build with automatic signing for the personal team, install with `xcrun devicectl`).
2. The Swift parts are fixed until the build is clean; the app connects to the NAS (`/device-setup` certificate) and logs in.
3. `mobile/TESTING.md` gets the steps (developer mode, trust the developer, 7-day validity).
4. **Later:** Apple Developer Program, TestFlight in `release.yml` (secrets documented, not set up now).

## Edge cases and error cases
- The app stops after 7 days with a free Apple ID: reinstall with the script.

## Data
None.

## Acceptance criteria
- [x] The app starts on an iPhone, connects to the NAS (iPhone 14, iOS 27.2.1, 2026-12-04); iPad still open.
- [x] `npm run ios:device` documented.

## User documentation
- **Help:** "Phone and tablet" (iOS app status) if it changes; otherwise none (label `no-docs`).

## Not included
- App Store publication.

## Implementation plan
Waits for the user's Apple ID and device; runs alongside the phase.

## Implementation notes (2026-12-03)
- **Simulator:** `npm run ios:test` builds the app and passes on an iPhone 17 Pro simulator against the Docker stack: 8 Swift unit tests and both UI tests. Two fixes in the UI test: the tour offered at the first login of a fresh installation is dismissed, and logging out now expects the login (requirement 149) instead of the removed "logged out" page; the same in `e2e/android.spec.ts`.
- **Device:** `npm run ios:device` (`scripts/ios-device.sh`) builds with automatic signing for the team of the Apple ID signed in to Xcode and installs with `devicectl`; steps in `mobile/TESTING.md`. Run on 2026-12-04 on an iPhone 14 (iOS 27.2.1) with a free Apple ID; the team is read from the Apple Development certificate (organizational unit), because Xcode 26 no longer keeps it in its preferences.
