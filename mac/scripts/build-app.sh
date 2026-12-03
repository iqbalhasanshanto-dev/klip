#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
BUILD_DIR="$ROOT_DIR/.build/dist"
APP_BUNDLE="$BUILD_DIR/Klip.app"
CONTENTS_DIR="$APP_BUNDLE/Contents"
MACOS_DIR="$CONTENTS_DIR/MacOS"
RESOURCES_DIR="$CONTENTS_DIR/Resources"

echo "[Klip] Building release binary..."
cd "$ROOT_DIR"
swift build -c release

BIN_DIR="$(swift build -c release --show-bin-path)"
BIN_PATH="$BIN_DIR/Klip"

if [[ ! -f "$BIN_PATH" ]]; then
  echo "[Klip] Error: release binary not found at $BIN_PATH" >&2
  exit 1
fi

echo "[Klip] Assembling $APP_BUNDLE..."
rm -rf "$APP_BUNDLE"
mkdir -p "$MACOS_DIR" "$RESOURCES_DIR"

cp "$BIN_PATH" "$MACOS_DIR/Klip"
chmod +x "$MACOS_DIR/Klip"
cp "$ROOT_DIR/Sources/Klip/Info.plist" "$CONTENTS_DIR/Info.plist"

VERSION="${1:-${KLIP_VERSION:-}}"
if [[ -n "$VERSION" ]]; then
  /usr/libexec/PlistBuddy -c "Set :CFBundleShortVersionString $VERSION" "$CONTENTS_DIR/Info.plist"
fi
if [[ -n "${KLIP_BUILD:-}" ]]; then
  /usr/libexec/PlistBuddy -c "Set :CFBundleVersion $KLIP_BUILD" "$CONTENTS_DIR/Info.plist"
fi
if [[ -f "$ROOT_DIR/Resources/AppIcon.icns" ]]; then
  cp "$ROOT_DIR/Resources/AppIcon.icns" "$RESOURCES_DIR/AppIcon.icns"
fi
if [[ -f "$ROOT_DIR/Sources/Klip/KlipMark.png" ]]; then
  cp "$ROOT_DIR/Sources/Klip/KlipMark.png" "$RESOURCES_DIR/KlipMark.png"
fi
if [[ -d "$BIN_DIR/Klip_Klip.bundle" ]]; then
  rm -rf "$RESOURCES_DIR/Klip_Klip.bundle"
  cp -R "$BIN_DIR/Klip_Klip.bundle" "$RESOURCES_DIR/Klip_Klip.bundle"
fi

# Ad-hoc sign so macOS Gatekeeper / local network permissions behave cleanly
if command -v codesign >/dev/null 2>&1; then
  codesign --force --deep --sign - "$APP_BUNDLE"
fi

echo "[Klip] Packaged successfully: $APP_BUNDLE"
