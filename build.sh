#!/usr/bin/env bash
# Build Aphelion Profiles APK using only Android SDK build-tools + JDK (no Gradle).
set -euo pipefail

ROOT="$(cd "$(dirname "$0")" && pwd)"
SDK="${ANDROID_SDK:-/mnt/c/Users/21727/AppData/Local/Android/Sdk}"
BT="${ANDROID_BUILD_TOOLS:-$SDK/build-tools/36.0.0}"
PLATFORM="${ANDROID_PLATFORM:-$SDK/platforms/android-35/android.jar}"
NDK="${ANDROID_NDK:-$SDK/ndk/28.2.13676358}"
if [ -x "$NDK/toolchains/llvm/prebuilt/windows-x86_64/bin/aarch64-linux-android34-clang" ]; then
    NDK_BIN="$NDK/toolchains/llvm/prebuilt/windows-x86_64/bin"
else
    NDK_BIN="$NDK/toolchains/llvm/prebuilt/linux-x86_64/bin"
fi
NDK_CC="$NDK_BIN/aarch64-linux-android34-clang"
AAPT2="$BT/aapt2.exe"
ZIPALIGN="$BT/zipalign.exe"
D8_JAR="$BT/lib/d8.jar"
APKSIGNER_JAR="$BT/lib/apksigner.jar"

BUILD="$ROOT/build"
cd "$ROOT"
mkdir -p "$BUILD/dex" "$BUILD/classes" "$BUILD/gen" "$BUILD/native/arm64-v8a"
rm -rf "$BUILD/gen"/* "$BUILD/classes"/* "$BUILD/dex"/* "$BUILD/native/arm64-v8a"/* "$BUILD/base.apk" "$BUILD/unsigned.apk" "$BUILD/aligned.apk" "$BUILD/AphelionProfiles.apk" "$BUILD/res.zip"

echo "[1/7] native property helper"
"$NDK_CC" -shared -fPIC -O2 -Wall -Wextra -Werror \
    -o build/native/arm64-v8a/libkpwatch.so app/src/main/jni/kpwatch.c

echo "[2/7] aapt2 compile"
"$AAPT2" compile --dir app/src/main/res -o build/res.zip

echo "[3/7] aapt2 link"
"$AAPT2" link -o build/base.apk \
    -I "$(wslpath -w "$PLATFORM")" \
    --manifest app/src/main/AndroidManifest.xml \
    -R build/res.zip \
    --java build/gen \
    --min-sdk-version 34 --target-sdk-version 35 \
    --version-code 2 --version-name 1.1.0 \
    --auto-add-overlay

echo "[4/7] javac"
mapfile -t SOURCES < <(find app/src/main/java build/gen -name '*.java' | sort)
javac -encoding UTF-8 -source 11 -target 11 -Xlint:-options \
    -classpath "$PLATFORM" -d build/classes "${SOURCES[@]}"

echo "[5/7] d8"
mapfile -t CLASSES < <(find build/classes -name '*.class' | sort)
java -cp "$D8_JAR" com.android.tools.r8.D8 --release --min-api 34 \
    --lib "$PLATFORM" --output build/dex "${CLASSES[@]}"

echo "[6/7] package + zipalign"
cp build/base.apk build/unsigned.apk
python3 - "$ROOT/build/unsigned.apk" "$ROOT/build/dex/classes.dex" "$ROOT/build/native/arm64-v8a/libkpwatch.so" <<'PY'
import sys, zipfile
apk, dex, so = sys.argv[1], sys.argv[2], sys.argv[3]
with zipfile.ZipFile(apk, "a", zipfile.ZIP_DEFLATED) as z:
    z.write(dex, "classes.dex")
    z.write(so, "lib/arm64-v8a/libkpwatch.so")
PY
"$ZIPALIGN" -f -p 4 build/unsigned.apk build/aligned.apk

echo "[7/7] sign"
KS="$ROOT/signing/debug.keystore"
if [ ! -f "$KS" ]; then
    mkdir -p "$ROOT/signing"
    KEYTOOL="$(command -v keytool || true)"
    if [ -z "$KEYTOOL" ]; then
        KEYTOOL="$(dirname "$(readlink -f "$(command -v java)")")/keytool"
    fi
    "$KEYTOOL" -genkeypair -keystore "$KS" -alias aphelion \
        -keyalg RSA -keysize 2048 -validity 10000 \
        -storepass android -keypass android \
        -dname "CN=Aphelion Profiles, O=rt265, C=CN" >/dev/null 2>&1
fi
java -jar "$APKSIGNER_JAR" sign \
    --ks "$KS" --ks-pass pass:android --key-pass pass:android --ks-key-alias aphelion \
    --out build/AphelionProfiles.apk build/aligned.apk
cp build/AphelionProfiles.apk "$ROOT/AphelionProfiles.apk"

java -jar "$APKSIGNER_JAR" verify --verbose --print-certs build/AphelionProfiles.apk | head -12
ls -lh build/AphelionProfiles.apk
