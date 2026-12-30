#!/bin/bash
set -eu
: "${TOOLS:?}" "${ANDROID_JAR:?}" "${KEYSTORE:?}" "${YAF_PASS:?}"
mkdir -p out
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
javac --release 8 -encoding UTF-8 -cp "$ANDROID_JAR" -d "$work/classes" $(find src -name '*.java')
jar cf "$work/app.jar" -C "$work/classes" .
"$TOOLS/d8" --min-api 29 --lib "$ANDROID_JAR" --output "$work" "$work/app.jar"
"$TOOLS/aapt2" link -I "$ANDROID_JAR" --manifest AndroidManifest.xml -o "$work/base.apk"
(cd "$work"; zip -q base.apk classes.dex)
"$TOOLS/zipalign" -f 4 "$work/base.apk" "$work/aligned.apk"
"$TOOLS/apksigner" sign --ks "$KEYSTORE" --ks-pass env:YAF_PASS --out out/Studio.apk "$work/aligned.apk"
"$TOOLS/apksigner" verify --verbose out/Studio.apk
