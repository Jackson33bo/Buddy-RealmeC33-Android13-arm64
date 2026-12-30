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
if [[ ! -f $SRC/jniLibs/$ABI/libbuddykws.so ]]; then bash "$NATIVE_BUILD" kws; fi
if [[ ! -f $SRC/jniLibs/$ABI/libbuddyopencl.so ]]; then bash "$NATIVE_BUILD" clshim; fi
# Buddy Vision (OpenCV + Tesseract) and its language data
if [[ ! -f $SRC/jniLibs/$ABI/libbuddyvision.so || ! -f $SRC/assets/tessdata/spa.traineddata ]]; then
  ABI=$ABI bash native/vision/build.sh
fi

# NanoDet-Plus (object names) and ONNX Runtime (runs the Florence-2 picture model)
if [[ ! -f $SRC/jniLibs/$ABI/libbuddynanodet.so || ! -f $SRC/assets/nanodet.bin ]]; then
  ABI=$ABI bash native/nanodet/build.sh
fi
bash tools/onnxruntime.sh "$ABI"
bash tools/kws.sh "$ABI" # the wake word's model and libraries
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
if [ ! -f "$KEYSTORE" ]; then
  echo "Creating release keystore at $KEYSTORE (keep it safe; updates need the same key)"
  mkdir -p "$(dirname "$KEYSTORE")"
  chmod 700 "$(dirname "$KEYSTORE")"
  PASS=$(head -c 24 /dev/urandom | base64 | tr -dc 'A-Za-z0-9' | head -c 24)
  printf '%s' "$PASS" > "$(dirname "$KEYSTORE")/password"
  chmod 600 "$(dirname "$KEYSTORE")/password"
  keytool -genkeypair -keystore "$KEYSTORE" -alias buddy -keyalg RSA -keysize 4096 -validity 10000 \
    -storepass "$PASS" -keypass "$PASS" -dname "CN=Buddy, O=Personal" >/dev/null 2>&1
fi
apksigner sign --ks "$KEYSTORE" --ks-key-alias buddy \
  --ks-pass "file:$(dirname "$KEYSTORE")/password" \
  --out "$OUT/buddy-release.apk" "$OUT/aligned.apk"
apksigner verify "$OUT/buddy-release.apk"
# (public: compare it with the installed Buddy's, an update needs the same one)
apksigner verify --print-certs "$OUT/buddy-release.apk" | grep "SHA-256 digest" || true

ls -l "$OUT/buddy-release.apk"
echo "Built $OUT/buddy-release.apk (version $VERSION_NAME, code $VERSION_CODE)"
