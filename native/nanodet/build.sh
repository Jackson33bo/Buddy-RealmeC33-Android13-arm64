#!/usr/bin/env bash
# NanoDet-Plus on NCNN: builds libbuddynanodet.so into app/src/main/jniLibs/$ABI and puts the model in
# app/src/main/assets. Downloads are pinned releases; the model is checked by SHA-256.
set -euo pipefail
cd "$(dirname "$0")"
HERE=$PWD
ROOT=$(cd ../.. && pwd)
ABI=${ABI:-arm64-v8a}
NCNN=20250428
CACHE=${NANODET_CACHE:-$ROOT/build-nanodet}
OUT=$ROOT/app/src/main/jniLibs/$ABI
ASSETS=$ROOT/app/src/main/assets
NDK=${ANDROID_NDK_HOME:?Set ANDROID_NDK_HOME}
mkdir -p "$CACHE" "$OUT" "$ASSETS"

if [[ ! -d $CACHE/ncnn-$NCNN-android ]]; then
  curl -fL --retry 3 -o "$CACHE/ncnn.zip" "https://github.com/Tencent/ncnn/releases/download/$NCNN/ncnn-$NCNN-android.zip"
  unzip -q "$CACHE/ncnn.zip" -d "$CACHE"
  rm "$CACHE/ncnn.zip"
fi
if [[ ! -f $CACHE/model.zip ]]; then
  curl -fL --retry 3 -o "$CACHE/model.zip" \
    https://github.com/RangiLyu/nanodet/releases/download/v1.0.0-alpha-1/nanodet-plus-m_416_ncnn.zip
fi
echo "16696bb22b77f04d2e098ec1c2ac079d10e7ea94e2c1e0228934345a1bc429e1  $CACHE/model.zip" | sha256sum -c -
unzip -o -q "$CACHE/model.zip" -d "$CACHE/model"
cp "$CACHE/model/nanodet-plus-m_416.param" "$ASSETS/nanodet.param"
cp "$CACHE/model/nanodet-plus-m_416.bin" "$ASSETS/nanodet.bin"

cmake -S "$HERE" -B "$CACHE/build-$ABI" -DCMAKE_TOOLCHAIN_FILE="$NDK/build/cmake/android.toolchain.cmake" \
  -DANDROID_ABI="$ABI" -DANDROID_PLATFORM=android-30 -DANDROID_STL=c++_static -DCMAKE_BUILD_TYPE=Release \
  -Dncnn_DIR="$CACHE/ncnn-$NCNN-android/$ABI/lib/cmake/ncnn"
cmake --build "$CACHE/build-$ABI" --parallel "$(nproc)"
cp "$CACHE/build-$ABI/libbuddynanodet.so" "$OUT/"
"$(echo "$NDK"/toolchains/llvm/prebuilt/*)/bin/llvm-strip" --strip-unneeded "$OUT/libbuddynanodet.so"
# ncnn is built with OpenMP: ship its runtime if the library asks for it
BIN=$(echo "$NDK"/toolchains/llvm/prebuilt/*)
if "$BIN/bin/llvm-readelf" -d "$OUT/libbuddynanodet.so" | grep -q libomp.so; then
  arch=aarch64; [[ $ABI == x86_64 ]] && arch=x86_64
  cp "$(find "$BIN/lib" "$BIN/lib64" -path "*linux/$arch/libomp.so" 2>/dev/null | head -1)" "$OUT/"
fi
ls -l "$OUT/libbuddynanodet.so" "$ASSETS"/nanodet.*
