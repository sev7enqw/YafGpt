#!/bin/bash
set -eu
: "${TOOLS:?}" "${KEYSTORE:?}" "${YAF_PASS:?}" "${ANDROID_NDK_HOME:?}"
mkdir -p out
"${GRADLE:-./gradlew}" assembleRelease
"$TOOLS/apksigner" sign --ks "$KEYSTORE" --ks-pass env:YAF_PASS --out out/Studio.apk build/outputs/apk/release/YafGptStudio-release-unsigned.apk
"$TOOLS/apksigner" verify --verbose out/Studio.apk
