#!/usr/bin/env bash
# Builds and signs the mic APK without Gradle.
#
# Needs: a JDK (11 or newer) and an Android SDK with build-tools 34 and
# platform android-34. Point ANDROID_HOME at the SDK, e.g.
#   ANDROID_HOME=~/Android/Sdk ./build.sh
#
# Output: build/bt-mic.apk  (signed, installable)
set -euo pipefail

SDK="${ANDROID_HOME:-/tmp/sdk}"
BUILD_TOOLS="${BUILD_TOOLS:-$SDK/android-14}"      # build-tools 34
PLATFORM_JAR="${PLATFORM_JAR:-$SDK/android-34/android.jar}"

OUT=build
APK_NAME=bt-mic.apk
KEYSTORE="${KEYSTORE:-keystore/bt-mic.jks}"
KS_PASS="${KS_PASS:?set KS_PASS to your keystore password}"
KS_ALIAS="${KS_ALIAS:-btmic}"

rm -rf "$OUT"
mkdir -p "$OUT/compiled" "$OUT/gen" "$OUT/classes" "$OUT/dex"

echo "== aapt2 compile"
"$BUILD_TOOLS/aapt2" compile --dir res -o "$OUT/compiled/res.zip"

echo "== aapt2 link"
"$BUILD_TOOLS/aapt2" link \
  -o "$OUT/base.apk" \
  -I "$PLATFORM_JAR" \
  --manifest AndroidManifest.xml \
  --java "$OUT/gen" \
  --min-sdk-version 24 \
  --target-sdk-version 34 \
  --version-code 1 \
  --version-name 1.0 \
  "$OUT/compiled/res.zip"

echo "== javac"
javac -source 8 -target 8 -nowarn -encoding UTF-8 \
  -bootclasspath "$PLATFORM_JAR" -classpath "$PLATFORM_JAR" \
  -d "$OUT/classes" \
  $(find src "$OUT/gen" -name '*.java')

echo "== d8"
"$BUILD_TOOLS/d8" --lib "$PLATFORM_JAR" --min-api 24 \
  --output "$OUT/dex" $(find "$OUT/classes" -name '*.class')

echo "== package"
cp "$OUT/base.apk" "$OUT/unsigned.apk"
(cd "$OUT" && zip -q -j unsigned.apk dex/classes.dex)

echo "== zipalign"
"$BUILD_TOOLS/zipalign" -f 4 "$OUT/unsigned.apk" "$OUT/aligned.apk"

echo "== sign"
if [ ! -f "$KEYSTORE" ]; then
  mkdir -p "$(dirname "$KEYSTORE")"
  keytool -genkeypair -v -keystore "$KEYSTORE" -alias "$KS_ALIAS" \
    -keyalg RSA -keysize 2048 -validity 10000 \
    -storepass "$KS_PASS" -keypass "$KS_PASS" \
    -dname "CN=Amr Elsban, O=BT Mic, C=EG" >/dev/null
fi
"$BUILD_TOOLS/apksigner" sign \
  --ks "$KEYSTORE" --ks-pass "pass:$KS_PASS" --key-pass "pass:$KS_PASS" \
  --ks-key-alias "$KS_ALIAS" \
  --out "$OUT/$APK_NAME" "$OUT/aligned.apk"

"$BUILD_TOOLS/apksigner" verify --print-certs "$OUT/$APK_NAME" | head -5
echo "== done: $OUT/$APK_NAME"
