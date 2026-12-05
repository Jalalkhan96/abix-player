#!/bin/bash
# ABIX Player — manual APK build (no Gradle): aapt2 -> javac -> d8 -> zipalign -> apksigner
set -e
cd "$(dirname "$0")"

export JAVA_HOME="${JAVA_HOME:-$HOME/workspace/tools/jdk17}"
export PATH="$JAVA_HOME/bin:$PATH"
SDK="${ANDROID_SDK:-$HOME/android-sdk}"
BT="$SDK/build-tools/35.0.0"
ANDROID_JAR="$SDK/platforms/android-35/android.jar"
KS="$HOME/workspace/abix-player/audioplayer.keystore"
KSPASS="$(cat "$HOME/workspace/abix-player/keystore-password.txt")"
OUT="$HOME/workspace/your_files/ABIX-Player-4.2.apk"

rm -rf build
mkdir -p build/gen build/classes build/dex

echo "[1/6] aapt2 compile + link"
"$BT/aapt2" compile --dir res -o build/res.zip
"$BT/aapt2" link -o build/unsigned.apk -I "$ANDROID_JAR" \
  --manifest AndroidManifest.xml build/res.zip \
  -A assets --java build/gen \
  --min-sdk-version 26 --target-sdk-version 35 \
  --version-code 6 --version-name 4.2

echo "[2/6] javac"
find src build/gen -name '*.java' > build/sources.txt
javac -encoding UTF-8 -cp "$ANDROID_JAR" -d build/classes @build/sources.txt

echo "[3/6] d8"
"$BT/d8" --min-api 26 --output build/dex $(find build/classes -name '*.class')

echo "[4/6] add dex"
(cd build/dex && zip -q -X ../unsigned.apk classes.dex)

echo "[5/6] zipalign"
"$BT/zipalign" -f 4 build/unsigned.apk build/aligned.apk

echo "[6/6] sign -> $OUT"
"$BT/apksigner" sign --ks "$KS" --ks-pass "pass:$KSPASS" --key-pass "pass:$KSPASS" \
  --out "$OUT" build/aligned.apk

"$BT/apksigner" verify --print-certs "$OUT" | head -3
ls -la "$OUT"
echo "BUILD OK"
