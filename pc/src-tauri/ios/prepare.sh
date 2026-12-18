#!/usr/bin/env bash
# Generates the Xcode project of the iPhone app (src-tauri/gen/apple, not versioned) and its icons, on a Mac with
# Xcode. Run it from pc/, then `pnpm tauri ios build --no-sign` (unsigned IPA) or `pnpm tauri ios dev`.
set -euo pipefail
cd "$(dirname "$0")/../.."
command -v xcodegen >/dev/null || brew install xcodegen
rm -rf src-tauri/gen/apple
pnpm tauri ios init --ci
# The lock screen player needs MediaPlayer (tauri.ios.conf.json, bundle.iOS.frameworks): fail here, not at link time.
grep -rq "MediaPlayer" src-tauri/gen/apple/project.yml || { echo "MediaPlayer missing from project.yml"; cat src-tauri/gen/apple/project.yml; exit 1; }
# The iPhone icon is the app's own (two rings on violet night), opaque as iOS wants it. Generated in a scratch folder
# so the desktop icons stay as they are, then copied into the Xcode asset catalog (same file names).
tmp=$(mktemp -d)
pnpm tauri icon src-tauri/icons/ios-source.png -o "$tmp/icons"
cp "$tmp"/icons/ios/*.png src-tauri/gen/apple/Assets.xcassets/AppIcon.appiconset/
rm -rf "$tmp"
