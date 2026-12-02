#!/usr/bin/env bash
set -euo pipefail

PROJECT_DIR="$(cd "$(dirname "$0")" && pwd)"
SDK_DIR="${ANDROID_HOME:-$HOME/Library/Android/sdk}"
BUILD_TOOLS="$SDK_DIR/build-tools/36.0.0"
PLATFORM_JAR="$SDK_DIR/platforms/android-36/android.jar"

BUILD_DIR="$PROJECT_DIR/build"
GEN_DIR="$BUILD_DIR/gen"
OBJ_DIR="$BUILD_DIR/obj"
DEX_DIR="$BUILD_DIR/dex"
RES_ZIP="$BUILD_DIR/compiled_res.zip"
UNSIGNED_APK="$BUILD_DIR/app-unsigned.apk"
ALIGNED_APK="$BUILD_DIR/app-aligned.apk"
FINAL_APK="$BUILD_DIR/shmaas-widget.apk"
KEYSTORE="$PROJECT_DIR/debug.keystore"

rm -rf "$BUILD_DIR"
mkdir -p "$GEN_DIR" "$OBJ_DIR" "$DEX_DIR"

# 1. Generate debug keystore if missing
if [ ! -f "$KEYSTORE" ]; then
  keytool -genkeypair -v \
    -keystore "$KEYSTORE" \
    -storepass android \
    -keypass android \
    -alias androiddebugkey \
    -keyalg RSA \
    -keysize 2048 \
    -validity 10000 \
    -dname "CN=ShmaasWidget,O=Local,C=CN" >/dev/null 2>&1
fi

# 2. Compile resources with aapt2
"$BUILD_TOOLS/aapt2" compile --dir "$PROJECT_DIR/res" -o "$RES_ZIP"

# 3. Link resources and generate R.java
"$BUILD_TOOLS/aapt2" link \
  -o "$UNSIGNED_APK" \
  -I "$PLATFORM_JAR" \
  --manifest "$PROJECT_DIR/AndroidManifest.xml" \
  --java "$GEN_DIR" \
  --auto-add-overlay \
  "$RES_ZIP"

# 4. Compile Java sources
find "$PROJECT_DIR/src" "$GEN_DIR" -name "*.java" > "$BUILD_DIR/sources.txt"
javac --release 11 \
  -cp "$PLATFORM_JAR" \
  -d "$OBJ_DIR" \
  @"$BUILD_DIR/sources.txt"

# 5. Convert classes to DEX
"$BUILD_TOOLS/d8" \
  --min-api 29 \
  --lib "$PLATFORM_JAR" \
  --output "$DEX_DIR" \
  $(find "$OBJ_DIR" -name "*.class")

# 6. Add classes.dex into APK
(cd "$DEX_DIR" && zip -q -u "$UNSIGNED_APK" classes.dex)

# 7. Align and sign APK
"$BUILD_TOOLS/zipalign" -f 4 "$UNSIGNED_APK" "$ALIGNED_APK"
"$BUILD_TOOLS/apksigner" sign \
  --ks "$KEYSTORE" \
  --ks-pass pass:android \
  --key-pass pass:android \
  --ks-key-alias androiddebugkey \
  --out "$FINAL_APK" \
  "$ALIGNED_APK"

"$BUILD_TOOLS/apksigner" verify "$FINAL_APK"
ls -lh "$FINAL_APK"
