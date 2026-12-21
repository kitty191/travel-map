#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "$0")/.." && pwd)"
export JAVA_HOME="$ROOT_DIR/.toolchain/jdk-17/Contents/Home"
export ANDROID_HOME="$ROOT_DIR/.toolchain/android-sdk"
export ANDROID_SDK_ROOT="$ANDROID_HOME"
export ANDROID_USER_HOME="$ROOT_DIR/.toolchain/android-user-home"
export GRADLE_USER_HOME="$ROOT_DIR/.toolchain/gradle-home"
export PATH="$JAVA_HOME/bin:$ANDROID_HOME/platform-tools:$ROOT_DIR/.toolchain/gradle-8.10.2/bin:$PATH"

mkdir -p "$ANDROID_USER_HOME" "$GRADLE_USER_HOME"

cd "$ROOT_DIR"
if [ -x "$ROOT_DIR/gradlew" ]; then
  "$ROOT_DIR/gradlew" --no-daemon assembleDebug "$@"
else
  gradle --no-daemon assembleDebug "$@"
fi

APK_PATH="$ROOT_DIR/app/build/outputs/apk/debug/app-debug.apk"
if [ -f "$APK_PATH" ]; then
  echo ""
  echo "APK built successfully: $APK_PATH"
fi
