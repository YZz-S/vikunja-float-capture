#!/usr/bin/env bash
# Build the tiny Vikunja float-capture APK with raw SDK tools (no Gradle/Android Studio).
# Usage: ANDROID_SDK=/path/to/sdk JAVA_HOME=/path/to/jdk17 ./scripts/build.sh
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
SDK="${ANDROID_SDK:?set ANDROID_SDK}"
BT="$SDK/build-tools/36.0.0"
ANDROID_JAR="${ANDROID_JAR:-$SDK/platforms/android-36/android.jar}"
JAVA_HOME="${JAVA_HOME:?set JAVA_HOME}"
JAVAC="$JAVA_HOME/bin/javac"
KEYTOOL="$JAVA_HOME/bin/keytool"
export PATH="$JAVA_HOME/bin:$PATH"

OUT="$ROOT/build"
rm -rf "$OUT"
mkdir -p "$OUT/gen" "$OUT/classes" "$OUT/dex"

echo "== aapt2 compile =="
"$BT/aapt2" compile --dir "$ROOT/app/src/main/res" -o "$OUT/res.zip"

echo "== aapt2 link =="
"$BT/aapt2" link -I "$ANDROID_JAR" \
  --manifest "$ROOT/app/src/main/AndroidManifest.xml" \
  -o "$OUT/base.apk" \
  "$OUT/res.zip" \
  --java "$OUT/gen" \
  --min-sdk-version 26 --target-sdk-version 36 \
  --version-code "${VERSION_CODE:-100}" --version-name "${VERSION_NAME:-1.0.0}" \
  --auto-add-overlay

echo "== javac =="
find "$ROOT/app/src/main/java" "$OUT/gen" -name '*.java' > "$OUT/sources.txt"
"$JAVAC" -source 8 -target 8 -encoding UTF-8 -classpath "$ANDROID_JAR" -d "$OUT/classes" @"$OUT/sources.txt" 2>&1 | grep -v "bootstrap class path" || true

echo "== d8 =="
"$JAVA_HOME/bin/jar" cf "$OUT/classes.jar" -C "$OUT/classes" .
"$BT/d8" --lib "$ANDROID_JAR" --min-api 26 --output "$OUT/dex" "$OUT/classes.jar"
( cd "$OUT/dex" && zip -q -X "$OUT/base.apk" classes.dex )

echo "== zipalign =="
"$BT/zipalign" -f 4 "$OUT/base.apk" "$OUT/aligned.apk"

echo "== sign =="
KS="$ROOT/debug.keystore"
if [ ! -f "$KS" ]; then
  "$KEYTOOL" -genkeypair -keystore "$KS" -storepass android -alias debug \
    -keypass android -dname "CN=Vikunja Float Capture" -keyalg RSA -keysize 2048 -validity 10000
fi
"$BT/apksigner" sign --ks "$KS" --ks-pass pass:android --ks-key-alias debug --key-pass pass:android \
  --out "$OUT/vikunja-float.apk" "$OUT/aligned.apk"
"$BT/apksigner" verify --print-certs "$OUT/vikunja-float.apk" | head -3
ls -la "$OUT/vikunja-float.apk"
