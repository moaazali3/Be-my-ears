#!/bin/bash
# Manual APK build (Gradle daemon cannot bind localhost in some VMs).
set -euo pipefail
cd "$(dirname "$0")/.."
export JAVA_HOME="${JAVA_HOME:-$HOME/workspace/tools/jdk17}"
export PATH="$JAVA_HOME/bin:$PATH"
SDK="${ANDROID_SDK:-$HOME/Android/sdk}"
BT="$SDK/build-tools/36.0.0"
AJ="$SDK/platforms/android-36/android.jar"
KOTLINC="${KOTLINC:-$HOME/workspace/tools/kotlinc/bin/kotlinc}"
STDLIB="$(dirname "$(dirname "$KOTLINC")")/lib/kotlin-stdlib.jar"
OUT=build-manual; rm -rf "$OUT"; mkdir -p "$OUT/res" "$OUT/classes"
"$BT/aapt2" compile --dir app/app/src/main/res -o "$OUT/res.zip"
"$BT/aapt2" link -o "$OUT/unsigned.apk" -I "$AJ" \
  --manifest app/app/src/main/AndroidManifest.xml \
  -A app/app/src/main/assets "$OUT/res.zip" \
  --min-sdk-version 26 --target-sdk-version 36 --version-code 3 --version-name 0.2.0
"$KOTLINC" -cp "$AJ" -d "$OUT/classes" app/app/src/main/java/eg/bemyears/MainActivity.kt
"$BT/d8" --lib "$AJ" --output "$OUT" $(find "$OUT/classes" -name '*.class') "$STDLIB"
cd "$OUT" && zip -q unsigned.apk classes.dex && cd ..
"$BT/zipalign" -f 4 "$OUT/unsigned.apk" "$OUT/aligned.apk"
KS="${KEYSTORE:-$HOME/.android/debug.keystore}"
if [ ! -f "$KS" ]; then
  mkdir -p "$(dirname "$KS")"
  keytool -genkeypair -keystore "$KS" -storepass android -keypass android \
    -alias androiddebugkey -keyalg RSA -keysize 2048 -validity 10000 \
    -dname "CN=Android Debug,O=Android,C=US"
fi
"$BT/apksigner" sign --ks "$KS" --ks-pass pass:android --key-pass pass:android \
  --out be-my-ears-debug.apk "$OUT/aligned.apk"
"$BT/apksigner" verify --verbose be-my-ears-debug.apk
ls -lh be-my-ears-debug.apk
