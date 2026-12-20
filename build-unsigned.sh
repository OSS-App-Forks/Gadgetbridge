#!/usr/bin/env bash
# Builds an unsigned release APK for this app (no secrets or PII).
# Pick the exact SDK/JDK strings and NDK suffix from fdroid-ops/builders/profiles.json.
SDK_VERSION="37.0"
JDK_VERSION="21"

export GRADLE_TASK=":app:assembleMainlineRelease"
export APK_GLOB="app/build/outputs/apk/mainline/release/*.apk"
export PACKAGE_ID="nodomain.freeyourgadget.gadgetbridge.stg"

set -euo pipefail

if command -v fdroid-build-unsigned >/dev/null 2>&1; then
  exec fdroid-build-unsigned -PdisableLocalSigning=true "$@"
fi
# Standalone fallback when running bare-metal without the android-builder image:
exec ./gradlew "${GRADLE_TASK}" -PdisableLocalSigning=true --no-daemon "$@"
