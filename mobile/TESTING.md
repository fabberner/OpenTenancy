# Testing the apps

## Android emulator (automated)

Needs the Android SDK with an emulator image, and the Docker stack (`docker compose -f infra/docker-compose.yml
--profile app up -d`).

```bash
sdkmanager "platform-tools" "platforms;android-36" "build-tools;36.0.0" "emulator" \
  "system-images;android-36;google_apis;arm64-v8a"
avdmanager create avd -n opentenancy-test -k "system-images;android-36;google_apis;arm64-v8a" -d pixel_7
emulator -avd opentenancy-test -no-window -no-audio &
npm run android:debug
adb install -r android/app/build/outputs/apk/debug/app-debug.apk
adb reverse tcp:8000 tcp:8000 && adb reverse tcp:8180 tcp:8180   # the stack and its Keycloak as localhost
npm run e2e
```

The test adds the installation `http://localhost:8000` (plain HTTP is allowed in debug builds only), logs in, checks
that another site opens outside the app, logs out and returns to the list with the back button; a second test opens a
CSV export (share menu) and a PDF (viewer); a third one (requirement 223) loads a site inspection of the first
property, removes the `adb reverse` forwarding, restarts the app and opens the installation: "No connection" lists
the walk-through, which opens and records a result without network (the forwarding is restored afterwards).

## iOS simulator (automated)

Needs Xcode 26 with an iOS simulator (`xcodebuild -downloadPlatform iOS`) and the Docker stack, which the simulator
reaches as `localhost`.

```bash
npm run ios:test                          # iPhone 17; another one: IOS_SIMULATOR="iPad Air 13-inch (M3)" npm run ios:test
```

It runs the Swift tests of `NavigationRules` (`AppTests`) and the UI test `AppUITests`: it adds the installation
`http://localhost:8000` (another address with `OPENTENANCY_INSTALLATION`), logs in, checks that another site opens
outside the app, logs out and finds the installation in the list after a restart; a second test opens a CSV export
(share menu) and a PDF (QuickLook). Without the stack the UI test is
skipped. The swipe back to the list is checked by hand (below): XCUITest's synthesized touches do not start WebKit's
back gesture.

The iPad (requirement 153, decision 653) was checked in the iPad Air 13-inch (M4) simulator on 2026-12-16: the Swift
tests pass, and the UI test adds the installation and opens its login in the app. The login itself fails there against
the local `http://localhost:8180`: on the iPad the web view sends a desktop user agent, for which Keycloak sets its login
cookies `Secure`, and WebKit drops them over http ("Restart login cookie not found"). Installations with https (NAS,
self-hosting) are not affected; check the login on an iPad against one of them.

`OfflineCopyTests` (in `AppTests`) check the offline copy of the site inspection page (requirement 223): which errors
load the copy, one copy per installation with its `ETag`, copies of removed installations deleted, and a `WKWebView`
that loads the copy under the address that failed. The whole path – open an installation, start a walk-through, stop
the server, open the installation again, continue the walk-through – was checked once on the iPhone 17 simulator
(2026-12-16) with a temporary UI test against a local copy of the frontend build; by hand on a device:

- [ ] Open the installation once with this version of the app, start a site inspection, switch on flight mode, close
      the app, open it and the installation: "Site inspections on this device" lists it; record a result and a photo;
      switch off flight mode, tap **Try again**: the walk-through is synchronised.

## Checklist on a real device (Android and iOS)

Before a release, on one iPhone or iPad and one Android phone, against an installation in mode `lan` (NAS) and one
with a public certificate:

- [ ] Without the root certificate on the device, adding the `lan` installation shows the hint to `/device-setup`.
- [ ] After setting up the device on `/device-setup` (requirement 119), the installation can be added.
- [ ] "Scan QR code" reads the code of the page `/device-setup` and fills in the address.
- [ ] Log in as staff: overview, a task done, a ticket opened (requirement 118).
- [ ] Log in to the portal as a tenant: report damage with a photo taken with the camera.
- [ ] A link to another site (for example the source code in "About") opens in the system browser.
- [ ] Phone numbers and email addresses of a contact open the phone and mail apps, an address opens the map app.
- [ ] A statement (PDF) opens in the preview, an export (CSV, Excel) in the share menu; "Save to Files" works.
- [ ] Back to the list: the back button (Android) or a swipe from the left edge (iPhone, iPad).
- [ ] After the automatic logout the login appears again; after logging in, a message names the reason.
- [ ] Remove an installation from the list.

## iPhone and iPad by cable (requirement 153)

1. Xcode › Settings › Accounts: sign in with an Apple ID (a free one is enough); then select it, choose
   **Manage Certificates…** › **+** › **Apple Development**. The script takes the team from this certificate.
2. Connect the iPhone or iPad by cable, unlock it and trust the Mac; switch on Settings › Privacy & Security ›
   Developer Mode (the device restarts).
3. `npm run ios:device` – builds, signs with the Apple ID's team and installs the app.
4. On the device: Settings › General › VPN & Device Management › trust the developer once.

With a free Apple ID the app runs for 7 days; then run `npm run ios:device` again. TestFlight and longer-running builds
need the Apple Developer Program (later, decision 403); App Store distribution comes with the publication.
