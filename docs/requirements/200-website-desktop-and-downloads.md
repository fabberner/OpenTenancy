# Feature: Desktop installation and all downloads on the website

- **Status:** Approved (2026-12-12); done

## Goal
- **Today:** the installation page describes only the installation on a NAS or server; the download page shows one disabled button until a release is published and lists the ways to get OpenTenancy only as planned channels.
- **Afterwards:** the installation page offers both ways – the desktop app on one computer and the installation on a NAS or server – and the download page lists every variant with its file once a release is published.

## Decisions
| No. | Decision |
|---|---|
| 575 | The installation page starts with two cards, "On one computer" (desktop app) and "On a NAS or server", linking to the sections `#desktop` and `#server`. The desktop section names the steps per system (Windows SmartScreen, macOS Gatekeeper, Linux `.deb`/AppImage, quoting the labels of the help chapter "The desktop app"), the setup on this computer (as in the help chapter "Desktop app on this computer"), the requirements and the limits without a server. |
| 576 | The download page always lists every variant in four groups: desktop app (Windows, macOS Apple processor and Intel, Linux `.deb` and AppImage), apps (Android APK, iPhone and iPad), installation package for NAS and server, more files (checksums, source code). Before a release each entry says "After the test phase" (iPhone and iPad: "With the App Store release") without a link; with a release (requirement 101) the files are linked with their size, the installation package shows its `docker run` command with the version, and the first desktop file is the one primary button. The groups of the desktop app and the installation package link to the installation guide. |
| 577 | "On the phone" becomes "On your smartphone" (German „Auf dem Smartphone"), "phones and tablets" "smartphones and tablets". |

## Implementation
- `website/src/lib/downloads.mjs` builds the list from the release of `pickRelease`, which also recognises the Android APK (`-android.apk`); tests in `scripts/downloads.test.mjs` and `scripts/release.test.mjs`.
- The site check (one primary button per main page, anchors resolve) covers both pages.
