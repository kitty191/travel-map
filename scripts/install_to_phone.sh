#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "$0")/.." && pwd)"
export ANDROID_HOME="$ROOT_DIR/.toolchain/android-sdk"
export ANDROID_USER_HOME="$ROOT_DIR/.toolchain/android-user-home"
ADB="$ANDROID_HOME/platform-tools/adb"
APK_PATH="$ROOT_DIR/app/build/outputs/apk/debug/app-debug.apk"

if [ ! -f "$APK_PATH" ]; then
  echo "APK not found yet, building first..."
  "$ROOT_DIR/scripts/build_apk.sh"
fi

echo "Connected Android devices:"
"$ADB" devices
echo "Installing $APK_PATH ..."
"$ADB" install -r "$APK_PATH"
echo "Installed! Launching TripMap..."
"$ADB" shell monkey -p com.tripmap.app -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1 || true
