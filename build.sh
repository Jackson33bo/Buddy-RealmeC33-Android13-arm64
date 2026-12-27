#!/usr/bin/env bash
# Builds a signed release APK on-device with aapt2 + javac + d8 + apksigner.
# Output: build/buddy-release.apk
set -euo pipefail
cd "$(dirname "$0")"

SDK_JAR=${SDK_JAR:-$HOME/android-sdk/android-36/android.jar}
KEYSTORE=${KEYSTORE:-$HOME/.buddy-keys/release.jks}
PACKAGE=app.buddy.assistant
INFO=app/src/main/java/app/buddy/assistant/BuildInfo.java
VERSION_NAME=$(sed -n 's/.*VERSION = "\(.*\)";/\1/p' "$INFO")
VERSION_CODE=$(sed -n 's/.*VERSION_CODE = \([0-9]*\);/\1/p' "$INFO")
SRC=app/src/main
FLAVOR=${FLAVOR:-github} # github or fdroid (see app/build.gradle.kts)
OUT=build

rm -rf "$OUT"
mkdir -p "$OUT/gen" "$OUT/classes" "$OUT/dex"

# proot and the other native libraries are built from source, not kept in git (a checkout that has them but not the
# newer speech helper builds just that)
ABI=${ABI:-arm64-v8a}  # arm64-v8a for phones, x86_64 for PrimeOS 2.1
NATIVE_BUILD=native/build.sh
if [[ "$ABI" == x86_64 ]]; then NATIVE_BUILD=native/build-x86_64.sh; fi
if [[ ! -f $SRC/jniLibs/$ABI/libproot.so ]]; then bash "$NATIVE_BUILD"
elif [[ ! -f $SRC/jniLibs/$ABI/libbuddystt.so ]]; then bash "$NATIVE_BUILD" stt; fi
if [[ ! -f $SRC/jniLibs/$ABI/libbuddyopencl.so ]]; then bash "$NATIVE_BUILD" clshim; fi
if [[ ! -f $SRC/jniLibs/$ABI/libbuddykws.so ]]; then bash "$NATIVE_BUILD" kws; fi
# Buddy Vision (OpenCV + Tesseract) and its language data
if [[ ! -f $SRC/jniLibs/$ABI/libbuddyvision.so || ! -f $SRC/assets/tessdata/spa.traineddata ]]; then
  ABI=$ABI bash native/vision/build.sh
fi

# NanoDet-Plus (object names) and ONNX Runtime (runs the Florence-2 picture model)
if [[ ! -f $SRC/jniLibs/$ABI/libbuddynanodet.so || ! -f $SRC/assets/nanodet.bin ]]; then
  ABI=$ABI bash native/nanodet/build.sh
fi
bash tools/onnxruntime.sh "$ABI"
bash tools/kws.sh "$ABI" # local one-word wake detector and its pinned model
ORT_JAR=build-ort/classes.jar

echo "1/6 Compiling resources"
aapt2 compile --dir "$SRC/res" -o "$OUT/res.zip"

echo "2/6 Linking resources and manifest"
# The manifest has no package attribute (Gradle uses `namespace`), so add it for aapt2.
sed "s|<manifest |<manifest package=\"$PACKAGE\" |" "$SRC/AndroidManifest.xml" > "$OUT/AndroidManifest.xml"
aapt2 link -I "$SDK_JAR" --manifest "$OUT/AndroidManifest.xml" \
  --min-sdk-version 30 --target-sdk-version 36 \
  --version-code "$VERSION_CODE" --version-name "$VERSION_NAME" \
  -A "$SRC/assets" --java "$OUT/gen" -o "$OUT/base.apk" "$OUT/res.zip"

echo "3/6 Compiling Java"
javac --release 8 -classpath "$SDK_JAR:$ORT_JAR" -Xlint:-options -encoding UTF-8 \
  -d "$OUT/classes" $(find "$SRC/java" "app/src/$FLAVOR/java" third_party/jlatexmath/java "$OUT/gen" -name '*.java')

echo "4/6 Dexing"
d8 --release --min-api 30 --lib "$SDK_JAR" --output "$OUT/dex" $(find "$OUT/classes" -name '*.class') "$ORT_JAR"

echo "5/6 Packaging and aligning"
cp "$OUT/base.apk" "$OUT/unaligned.apk"
python3 - "$OUT/unaligned.apk" "$OUT/dex/classes.dex" "$SRC/jniLibs" <<'EOF'
import os, sys, zipfile
with zipfile.ZipFile(sys.argv[1], "a", zipfile.ZIP_DEFLATED) as z:
    dex = os.path.dirname(sys.argv[2])
    for name in sorted(os.listdir(dex)):  # classes.dex, classes2.dex, ...
        if name.endswith(".dex"):
            z.write(os.path.join(dex, name), name)
    # native libraries (proot for the built-in Linux): lib/<abi>/lib*.so
    jni = sys.argv[3]
    if os.path.isdir(jni):
        for abi in sorted(os.listdir(jni)):
            for name in sorted(os.listdir(os.path.join(jni, abi))):
                z.write(os.path.join(jni, abi, name), "lib/%s/%s" % (abi, name))
EOF
# Local Qwen4 developer builds only. Leave jniLibs and normal packages untouched.
if [[ -n ${BUDDY_ENGINE_DIR:-} ]]; then
  engine_args=("$OUT/unaligned.apk" "$BUDDY_ENGINE_DIR" "${BUDDY_ENGINE_SRC:?Set BUDDY_ENGINE_SRC to the engine checkout}")
  if [[ -n ${BUDDY_DSP_DIR:-} ]]; then engine_args+=(--dsp "$BUDDY_DSP_DIR"); fi
  python3 tools/pack_buddy_engine.py "${engine_args[@]}"
elif [[ -n ${BUDDY_DSP_DIR:-} ]]; then
  echo "BUDDY_DSP_DIR requires BUDDY_ENGINE_DIR" >&2
  exit 1
fi
python3 tools/zipalign.py "$OUT/unaligned.apk" "$OUT/aligned.apk"

echo "6/6 Signing"
# CI test APKs use a fresh, disposable identity and are never update-compatible with release installs.
# Release builds still require the original private key and enforce the pinned certificate fingerprint.
if [ "${BUDDY_CI_TEST_SIGNING:-0}" = "1" ]; then
  KEYSTORE="$OUT/ci-test-signing.jks"
  KEY_ALIAS=buddy-ci-test
  PASSFILE="$OUT/ci-test-signing.password"
  CI_TEST_PASS=$(python3 -c 'import secrets; print(secrets.token_urlsafe(32))')
  printf '%s' "$CI_TEST_PASS" > "$PASSFILE"
  chmod 600 "$PASSFILE"
  keytool -genkeypair -noprompt -keystore "$KEYSTORE" -storepass "$CI_TEST_PASS" \
    -keypass "$CI_TEST_PASS" -alias "$KEY_ALIAS" -keyalg RSA -keysize 2048 \
    -validity 3650 -dname "CN=Buddy CI Test Only"
  chmod 600 "$KEYSTORE"
  printf '%s\n' "CI TEST SIGNATURE ONLY: cannot update release-signed Buddy. Uninstall any existing Buddy before installing this test APK." > "$OUT/SIGNING-MODE.txt"
else
  KEY_ALIAS=${BUDDY_KEY_ALIAS:-buddy}
  if [ ! -f "$KEYSTORE" ] && [ -n "${BUDDY_KEYSTORE_BASE64:-}" ]; then
    mkdir -p "$(dirname "$KEYSTORE")"
    chmod 700 "$(dirname "$KEYSTORE")"
    printf '%s' "$BUDDY_KEYSTORE_BASE64" | base64 --decode > "$KEYSTORE"
    printf '%s' "${BUDDY_KEYSTORE_PASSWORD:?BUDDY_KEYSTORE_PASSWORD is required}" > "$(dirname "$KEYSTORE")/password"
    chmod 600 "$KEYSTORE" "$(dirname "$KEYSTORE")/password"
  fi
  if [ ! -f "$KEYSTORE" ]; then
    echo "ERROR: release keystore missing. Set KEYSTORE to the original .jks/.keystore or provide BUDDY_KEYSTORE_BASE64 and BUDDY_KEYSTORE_PASSWORD." >&2
    echo "Refusing to generate a different release key: it would make this APK incompatible with installed Buddy." >&2
    exit 1
  fi
  PASSFILE="$(dirname "$KEYSTORE")/password"
  if [ ! -f "$PASSFILE" ]; then
    if [ -n "${BUDDY_KEYSTORE_PASSWORD:-}" ]; then
      printf '%s' "$BUDDY_KEYSTORE_PASSWORD" > "$PASSFILE"
      chmod 600 "$PASSFILE"
    else
      echo "ERROR: keystore password file missing and BUDDY_KEYSTORE_PASSWORD is unset." >&2
      exit 1
    fi
  fi
  printf '%s\n' "RELEASE SIGNATURE: certificate fingerprint is pinned for update compatibility." > "$OUT/SIGNING-MODE.txt"
fi
apksigner sign --ks "$KEYSTORE" --ks-key-alias "$KEY_ALIAS" \
  --ks-pass "file:$PASSFILE" \
  --out "$OUT/buddy-release.apk" "$OUT/aligned.apk"
apksigner verify "$OUT/buddy-release.apk"
if [ "${BUDDY_CI_TEST_SIGNING:-0}" != "1" ]; then
  EXPECTED_CERT_SHA256=${BUDDY_EXPECTED_CERT_SHA256:-58c232cb226fa107e7529ef2f830826be2e5416316e5bf653cb91eebcb1b9cd2}
  ACTUAL_CERT_SHA256=$(apksigner verify --print-certs "$OUT/buddy-release.apk" | sed -n 's/.*certificate SHA-256 digest: //p' | head -n 1 | tr -d ':' | tr '[:upper:]' '[:lower:]')
  if [ "$ACTUAL_CERT_SHA256" != "$EXPECTED_CERT_SHA256" ]; then
    echo "ERROR: APK signing certificate does not match the installed Buddy certificate." >&2
    echo "Expected: $EXPECTED_CERT_SHA256" >&2
    echo "Actual:   ${ACTUAL_CERT_SHA256:-unavailable}" >&2
    rm -f "$OUT/buddy-release.apk"
    exit 1
  fi
fi

ls -l "$OUT/buddy-release.apk"
echo "Built $OUT/buddy-release.apk (version $VERSION_NAME, code $VERSION_CODE)"
