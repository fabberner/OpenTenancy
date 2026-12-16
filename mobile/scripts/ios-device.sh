#!/bin/sh
# Installs the iOS app on a connected iPhone or iPad (requirement 153), signed with the Apple ID signed in to Xcode
# (Xcode › Settings › Accounts; a free Apple ID works, the app then runs for 7 days and is installed again) and its
# Apple Development certificate (Manage Certificates… › + › Apple Development):
#   npm run ios:device                       # the only connected device
#   IOS_DEVICE=<udid> npm run ios:device     # one of several (xcrun devicectl list devices)
#   IOS_TEAM=<team id>                       # the team, if there are certificates of several
#   IOS_BUNDLE_ID=<id>                       # another bundle id, if org.opentenancy.app is taken for a free Apple ID
set -eu
cd "$(dirname "$0")/.."

device=${IOS_DEVICE:-$(xcrun devicectl list devices 2>/dev/null \
    | awk '/(iPhone|iPad)/ && /(available|connected)/ { for (i = 1; i <= NF; i++) if ($i ~ /^[0-9A-F]{8}-/) { print $i; exit } }')}
[ -n "$device" ] || { echo "No iPhone or iPad connected (cable, trusted, developer mode on)." >&2; exit 1; }
# The team is the organizational unit of the Apple Development certificate that Xcode created for the Apple ID;
# Xcode no longer keeps the team in its preferences.
team=${IOS_TEAM:-$(security find-certificate -a -c "Apple Development" -p 2>/dev/null \
    | openssl x509 -noout -subject -nameopt multiline 2>/dev/null \
    | sed -n 's/^ *organizationalUnitName *= *\([A-Z0-9]\{10\}\)$/\1/p' | head -1)}
[ -n "$team" ] || { echo "No Apple Development certificate: Xcode › Settings › Accounts › your Apple ID ›" \
    "Manage Certificates… › + › Apple Development, then try again (or set IOS_TEAM)." >&2; exit 1; }

npm run sync
build=$(mktemp -d)
xcodebuild -project ios/App/App.xcodeproj -scheme App -configuration Debug -destination "id=$device" \
    -derivedDataPath "$build" -allowProvisioningUpdates DEVELOPMENT_TEAM="$team" \
    ${IOS_BUNDLE_ID:+PRODUCT_BUNDLE_IDENTIFIER="$IOS_BUNDLE_ID"} build
xcrun devicectl device install app --device "$device" "$build/Build/Products/Debug-iphoneos/App.app"
echo "Installed. On the device: Settings › General › VPN & Device Management › trust the developer once."
