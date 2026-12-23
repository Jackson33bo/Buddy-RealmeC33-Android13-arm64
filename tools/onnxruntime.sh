#!/usr/bin/env bash
# ONNX Runtime for Android (Microsoft, MIT) from Maven Central, pinned: classes into build-ort/classes.jar, the two
# native libraries for the ABI into app/src/main/jniLibs/$ABI. build.sh runs it; Gradle takes the same AAR itself.
set -euo pipefail
cd "$(dirname "$0")/.."
ABI=${1:-arm64-v8a}
V=1.23.2
url=https://repo1.maven.org/maven2/com/microsoft/onnxruntime/onnxruntime-android/$V/onnxruntime-android-$V.aar
mkdir -p build-ort "app/src/main/jniLibs/$ABI"
if [[ ! -f build-ort/ort-$V.aar ]]; then
  echo "Downloading $url"
  curl -fsSL --retry 3 -o build-ort/ort.part "$url"
  sum=$(curl -fsSL --retry 3 "$url.sha1") || { echo "ERROR: no checksum at $url.sha1" >&2; exit 1; }
  echo "${sum%% *}  build-ort/ort.part" | sha1sum -c -
  mv build-ort/ort.part build-ort/ort-$V.aar
fi
unzip -o -q build-ort/ort-$V.aar classes.jar -d build-ort
unzip -o -q -j build-ort/ort-$V.aar "jni/$ABI/*.so" -d "app/src/main/jniLibs/$ABI"
ls -l app/src/main/jniLibs/$ABI/libonnxruntime*.so
