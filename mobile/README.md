# OpenTenancy apps (Android, iPhone, iPad)

Requirement 120, ADR-043: a window for one or more OpenTenancy installations, built with Capacitor. The bundled start
page (`www/`, `src/`) lists the installations; their pages load in the app like in a browser.

## Development

```bash
npm ci
npm run lint && npm run format:check && npm test      # TypeScript start page
npm run build                                         # www/start.js (esbuild)
npm run android:debug                                 # sync, debug APK and the Java unit tests (Android SDK)
npm run sync && open ios/App/App.xcodeproj            # iOS (Xcode 26 or newer)
```

The Android SDK is found through `ANDROID_HOME` (for example `~/Library/Android/sdk`). The icons come from
`docs/brand/icon.svg`: `node scripts/brand-assets.mjs --mobile` in the repository root.

## Tests

- **Unit tests:** `npm test` (installation list, address check, navigation rules, texts), the Java tests of
  `NavigationRules` (`npm run android:debug`) and the Swift tests of `NavigationRules` (`npm run ios:test`).
- **Android emulator:** `npm run e2e`, see [TESTING.md](TESTING.md) for the set-up (emulator, debug APK, `adb reverse`
  to the Docker stack).
- **iOS simulator:** `npm run ios:test` (Xcode 26), see [TESTING.md](TESTING.md); CI builds the app and runs the Swift
  tests of the navigation rules.

## Signing the Android app

The release workflow signs the APK with the project's key. Create it once and keep a copy apart from the computer:

```bash
keytool -genkeypair -keystore opentenancy.jks -alias opentenancy -keyalg RSA -keysize 3072 -validity 10000
base64 -i opentenancy.jks | pbcopy    # GitHub secret ANDROID_KEYSTORE_BASE64
```

GitHub secrets: `ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD`.
The release builds the APK only with the repository variable `ANDROID_APP=true`; set it once the secrets are stored.
Locally, `android/keystore.properties` (not checked in) can name `storeFile`, `storePassword`, `keyAlias` and
`keyPassword`; `npm run android:release` then builds a signed APK. A lost key means a new app for every device, so
keep the key safe. The Play Store (with Play App Signing) comes with the publication.
