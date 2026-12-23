#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "$0")/.." && pwd)"
export ANDROID_HOME="$ROOT_DIR/.toolchain/android-sdk"
export ANDROID_USER_HOME="$ROOT_DIR/.toolchain/android-user-home"
ADB="$ANDROID_HOME/platform-tools/adb"
RELEASE_APK="$ROOT_DIR/app/build/outputs/apk/release/app-release.apk"
DEBUG_APK="$ROOT_DIR/app/build/outputs/apk/debug/app-debug.apk"
USE_RELEASE=false
if [ "${1:-}" = "--release" ]; then
  USE_RELEASE=true
fi

if [ "$USE_RELEASE" = true ]; then
  APK_PATH="$RELEASE_APK"
  if [ ! -f "$APK_PATH" ]; then
    echo "Error: Release APK not found at $APK_PATH" >&2
    echo "Build it first with: ./scripts/build_apk.sh assembleRelease -x lintVitalRelease -x lintVitalAnalyzeRelease -x lintVitalReportRelease --offline" >&2
    exit 1
  fi
else
  APK_PATH="$DEBUG_APK"
  if [ ! -f "$APK_PATH" ]; then
    echo "Debug APK not found yet, building first..."
    "$ROOT_DIR/scripts/build_apk.sh" assembleDebug --offline
  fi
fi

echo "Connected Android devices:"
DEVICES_OUT="$("$ADB" devices -l 2>&1 || true)"
if ! echo "$DEVICES_OUT" | grep -qE "device |unauthorized"; then
  "$ADB" kill-server >/dev/null 2>&1 || true
  "$ADB" start-server >/dev/null 2>&1 || true
  DEVICES_OUT="$("$ADB" devices -l 2>&1 || true)"
fi
echo "$DEVICES_OUT"
echo "Installing $APK_PATH ..."
"$ADB" install -r "$APK_PATH"
echo "Installed! Launching TripMap..."
"$ADB" shell monkey -p com.tripmap.app -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1 || true
