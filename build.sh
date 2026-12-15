#!/usr/bin/env bash
set -euo pipefail

PROJECT_DIR="$(cd "$(dirname "$0")" && pwd)"
SDK_DIR="${ANDROID_HOME:-$HOME/Android/Sdk}"
BUILD_TOOLS="$SDK_DIR/build-tools/36.1.0"
ANDROID_JAR="$SDK_DIR/platforms/android-36/android.jar"

BUILD_DIR="$PROJECT_DIR/build"
GEN_DIR="$BUILD_DIR/gen"
OBJ_DIR="$BUILD_DIR/obj"
DEX_DIR="$BUILD_DIR/dex"
RES_ZIP="$BUILD_DIR/res.zip"
UNSIGNED_APK="$BUILD_DIR/app-unsigned.apk"
ALIGNED_APK="$BUILD_DIR/app-aligned.apk"
FINAL_APK="$PROJECT_DIR/TVLimit.apk"
KEYSTORE="${KEYSTORE_PATH:-$PROJECT_DIR/tvlimit.keystore}"
KS_PASS="${KEYSTORE_PASS:-changeit}"
KS_ALIAS="${KEYSTORE_ALIAS:-tvlimit}"

rm -rf "$BUILD_DIR"
mkdir -p "$GEN_DIR" "$OBJ_DIR" "$DEX_DIR"

echo "[1/6] Compiling resources with aapt2..."
"$BUILD_TOOLS/aapt2" compile --dir "$PROJECT_DIR/res" -o "$RES_ZIP"

echo "[2/6] Linking resources & manifest..."
"$BUILD_TOOLS/aapt2" link \
  -I "$ANDROID_JAR" \
  --manifest "$PROJECT_DIR/AndroidManifest.xml" \
  --java "$GEN_DIR" \
  -o "$UNSIGNED_APK" \
  "$RES_ZIP"

echo "[3/6] Compiling Java sources..."
javac -source 1.8 -target 1.8 -encoding UTF-8 \
  -classpath "$ANDROID_JAR" \
  -d "$OBJ_DIR" \
  $(find "$GEN_DIR" "$PROJECT_DIR/src" -name "*.java")

echo "[4/6] Converting bytecode to DEX with d8..."
"$BUILD_TOOLS/d8" --min-api 26 --lib "$ANDROID_JAR" \
  --output "$DEX_DIR" \
  $(find "$OBJ_DIR" -name "*.class")

echo "[5/6] Packaging & aligning APK..."
jar uf "$UNSIGNED_APK" -C "$DEX_DIR" classes.dex
"$BUILD_TOOLS/zipalign" -f 4 "$UNSIGNED_APK" "$ALIGNED_APK"

if [ ! -f "$KEYSTORE" ]; then
  echo "Generating signing keystore..."
  keytool -genkeypair -v \
    -keystore "$KEYSTORE" \
    -storepass "$KS_PASS" \
    -keypass "$KS_PASS" \
    -alias "$KS_ALIAS" \
    -keyalg RSA -keysize 2048 -validity 10000 \
    -dname "CN=TVLimit, OU=Home, O=TVLimit, L=City, S=State, C=US"
fi

echo "[6/6] Signing APK..."
"$BUILD_TOOLS/apksigner" sign \
  --ks "$KEYSTORE" \
  --ks-pass "pass:$KS_PASS" \
  --key-pass "pass:$KS_PASS" \
  --ks-key-alias "$KS_ALIAS" \
  --v1-signing-enabled true \
  --v2-signing-enabled true \
  --out "$FINAL_APK" \
  "$ALIGNED_APK"

"$BUILD_TOOLS/apksigner" verify --verbose "$FINAL_APK"
ls -lh "$FINAL_APK"
echo "DONE: $FINAL_APK"
