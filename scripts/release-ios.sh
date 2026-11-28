#!/usr/bin/env bash
# Builds the release XCFramework zip for a tag and points Package.swift at it.
# Usage: scripts/release-ios.sh v0.2.0   (then commit Package.swift, tag, and upload build/release/DebugConsole.xcframework.zip)
set -euo pipefail

TAG="${1:?usage: $0 <tag, e.g. v0.2.0>}"
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
ZIP="$ROOT/build/release/DebugConsole.xcframework.zip"
REPO_URL="https://github.com/PRIMA-RT/mobile-debug-console"

cd "$ROOT"
./gradlew :debugconsole:assembleDebugConsoleReleaseXCFramework

mkdir -p "$(dirname "$ZIP")"
rm -f "$ZIP"
(cd debugconsole/build/XCFrameworks/release && ditto -c -k --sequesterRsrc --keepParent DebugConsole.xcframework "$ZIP")

CHECKSUM="$(swift package compute-checksum "$ZIP")"
sed -i '' -E \
  -e "s#url: \".*\"#url: \"$REPO_URL/releases/download/$TAG/DebugConsole.xcframework.zip\"#" \
  -e "s#checksum: \".*\"#checksum: \"$CHECKSUM\"#" \
  Package.swift

echo "Zip:      $ZIP"
echo "Checksum: $CHECKSUM"
