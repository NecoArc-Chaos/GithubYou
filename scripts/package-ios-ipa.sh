#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
OUT_FILE="${1:-$ROOT_DIR/iosApp/build/ipa/github-mobile-maxxing-release.ipa}"

case "$OUT_FILE" in
  /*) ;;
  *) OUT_FILE="$PWD/$OUT_FILE" ;;
esac

OUT_DIR="$(dirname "$OUT_FILE")"
WORK_DIR="${RUNNER_TEMP:-$ROOT_DIR/iosApp/build/tmp}/ios-ipa-build"
DERIVED_DATA_DIR="$WORK_DIR/DerivedData"
STAGE_DIR="$WORK_DIR/stage"
APP_BUNDLE="$DERIVED_DATA_DIR/Build/Products/Release-iphoneos/iosApp.app"

COMMIT_COUNT="$(git -C "$ROOT_DIR" rev-list --count HEAD 2>/dev/null || echo 1)"
BUILD_NUMBER="${IOS_BUILD_NUMBER:-$((COMMIT_COUNT + 100))}"
MARKETING_VERSION="${IOS_MARKETING_VERSION:-}"

if [ -z "$MARKETING_VERSION" ]; then
  if [ -n "${ANDROID_VERSION_NAME:-}" ]; then
    MARKETING_VERSION="$(printf '%s' "$ANDROID_VERSION_NAME" | sed -En 's/^([0-9]+\.[0-9]+\.[0-9]+).*/\1/p')"
  fi
  MARKETING_VERSION="${MARKETING_VERSION:-1.0.0}"
fi

rm -rf "$WORK_DIR"
mkdir -p "$OUT_DIR" "$STAGE_DIR/Payload"

echo "Building unsigned iOS Release app (MARKETING_VERSION=$MARKETING_VERSION, CURRENT_PROJECT_VERSION=$BUILD_NUMBER)..."

xcodebuild \
  -project "$ROOT_DIR/iosApp/iosApp.xcodeproj" \
  -scheme iosApp \
  -configuration Release \
  -sdk iphoneos \
  -destination 'generic/platform=iOS' \
  -derivedDataPath "$DERIVED_DATA_DIR" \
  CODE_SIGNING_ALLOWED=NO \
  CODE_SIGNING_REQUIRED=NO \
  CODE_SIGN_IDENTITY="" \
  CODE_SIGN_ENTITLEMENTS="" \
  DEVELOPMENT_TEAM="" \
  MARKETING_VERSION="$MARKETING_VERSION" \
  CURRENT_PROJECT_VERSION="$BUILD_NUMBER" \
  build

if [ ! -d "$APP_BUNDLE" ]; then
  echo "Expected iOS app bundle not found at $APP_BUNDLE" >&2
  exit 1
fi

if [ ! -x "$APP_BUNDLE/iosApp" ]; then
  echo "Expected executable not found at $APP_BUNDLE/iosApp" >&2
  exit 1
fi

if [ ! -f "$APP_BUNDLE/Info.plist" ]; then
  echo "Expected Info.plist not found at $APP_BUNDLE/Info.plist" >&2
  exit 1
fi

if ! lipo -archs "$APP_BUNDLE/iosApp" | tr ' ' '\n' | grep -qx 'arm64'; then
  echo "Expected arm64 architecture in $APP_BUNDLE/iosApp (found: $(lipo -archs "$APP_BUNDLE/iosApp"))" >&2
  exit 1
fi

if ! find "$APP_BUNDLE" -path "*/app_icon.png" | grep -q .; then
  echo "Expected bundled Compose resource app_icon.png inside $APP_BUNDLE" >&2
  exit 1
fi

cp -R "$APP_BUNDLE" "$STAGE_DIR/Payload/iosApp.app"
rm -rf \
  "$STAGE_DIR/Payload/iosApp.app/_CodeSignature" \
  "$STAGE_DIR/Payload/iosApp.app/embedded.mobileprovision"

rm -f "$OUT_FILE"
(
  cd "$STAGE_DIR"
  zip -qry "$OUT_FILE" Payload
)

unzip -l "$OUT_FILE" | grep -q "Payload/iosApp.app/iosApp"
unzip -l "$OUT_FILE" | grep -q "Payload/iosApp.app/.*/app_icon.png"
echo "Generated unsigned iOS IPA: $OUT_FILE"
