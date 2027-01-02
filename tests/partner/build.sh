#!/bin/bash
set -eu
cd "$(dirname "$0")"
tools="${TOOLS:-$ANDROID_HOME/build-tools/35.0.0}"
jar="$ANDROID_HOME/platforms/android-35/android.jar"
d=$(mktemp -d)
trap 'rm -rf "$d"' EXIT
javac --release 8 -cp "$jar" -d "$d" Partner.java
"$tools/d8" --min-api 29 --lib "$jar" --output "$d" "$d"/local/yaf/fixture/*.class
"$tools/aapt2" link -I "$jar" --manifest AndroidManifest.xml -o "$d/unsigned.apk"
(cd "$d" && zip -q unsigned.apk classes.dex)
keytool -genkeypair -alias partner -keyalg RSA -keystore "$d/debug.jks" -storepass android -keypass android -dname CN=Lab -validity 10
"$tools/apksigner" sign --ks "$d/debug.jks" --ks-pass pass:android --out ../../out/partner.apk "$d/unsigned.apk"
