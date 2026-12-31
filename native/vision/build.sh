#!/usr/bin/env bash
# Buddy Vision: builds libbuddyvision.so (OpenCV + Leptonica + Tesseract with its classic engine) into
# app/src/main/jniLibs/$ABI, and puts the language data (without the neural network) in app/src/main/assets/tessdata.
# Needs ANDROID_NDK_HOME, cmake, git, curl, unzip and combine_tessdata (apt install tesseract-ocr).
# ABI=arm64-v8a (default) or x86_64.
set -euo pipefail
cd "$(dirname "$0")"
HERE=$PWD
ROOT=$(cd ../.. && pwd)
ABI=${ABI:-arm64-v8a}
API=30
OPENCV=4.10.0
LEPTONICA=1.84.1
TESSERACT=5.3.4
TESSDATA=4.1.0
CPUFEATURES=v0.9.0
CACHE=${VISION_CACHE:-$HERE/../build/vision}
DEPS=$CACHE/deps-$ABI
OUT=$ROOT/app/src/main/jniLibs/$ABI
ASSETS=$ROOT/app/src/main/assets/tessdata
NDK=${ANDROID_NDK_HOME:?Set ANDROID_NDK_HOME}
mkdir -p "$CACHE" "$OUT" "$ASSETS"

common=(-DCMAKE_TOOLCHAIN_FILE="$NDK/build/cmake/android.toolchain.cmake" -DANDROID_ABI="$ABI"
  -DANDROID_PLATFORM=android-$API -DANDROID_STL=c++_shared -DCMAKE_BUILD_TYPE=Release
  -DCMAKE_POSITION_INDEPENDENT_CODE=ON -DCMAKE_INSTALL_PREFIX="$DEPS" -DCMAKE_PREFIX_PATH="$DEPS"
  -DCMAKE_FIND_ROOT_PATH="$DEPS" -DBUILD_SHARED_LIBS=OFF -DCMAKE_POLICY_VERSION_MINIMUM=3.5)

fetch() { [[ -d $CACHE/$1 ]] || git clone -q --depth 1 --branch "$3" "$2" "$CACHE/$1"; }

if [[ ! -d $CACHE/OpenCV-android-sdk ]]; then
  curl -fL --retry 3 -o "$CACHE/opencv.zip" \
    "https://github.com/opencv/opencv/releases/download/$OPENCV/opencv-$OPENCV-android-sdk.zip"
  unzip -q "$CACHE/opencv.zip" -d "$CACHE"
  rm "$CACHE/opencv.zip"
fi

if [[ ! -f $DEPS/lib/libtesseract.a ]]; then
  fetch leptonica https://github.com/DanBloomberg/leptonica.git "$LEPTONICA"
  fetch tesseract https://github.com/tesseract-ocr/tesseract.git "$TESSERACT"
  # Tesseract asks for it on Android (to pick its NEON code)
  fetch cpu_features https://github.com/google/cpu_features.git "$CPUFEATURES"
  cmake -S "$CACHE/cpu_features" -B "$CACHE/build-cpufeatures-$ABI" "${common[@]}" -DBUILD_TESTING=OFF
  cmake --build "$CACHE/build-cpufeatures-$ABI" --parallel "$(nproc)" --target install
  # raw pixels go in, so no image file formats
  cmake -S "$CACHE/leptonica" -B "$CACHE/build-leptonica-$ABI" "${common[@]}" -DSW_BUILD=OFF -DBUILD_PROG=OFF \
    -DENABLE_ZLIB=OFF -DENABLE_PNG=OFF -DENABLE_GIF=OFF -DENABLE_JPEG=OFF -DENABLE_TIFF=OFF -DENABLE_WEBP=OFF \
    -DENABLE_OPENJPEG=OFF
  cmake --build "$CACHE/build-leptonica-$ABI" --parallel "$(nproc)" --target install
  cmake -S "$CACHE/tesseract" -B "$CACHE/build-tesseract-$ABI" "${common[@]}" -DSW_BUILD=OFF \
    -DBUILD_TRAINING_TOOLS=OFF -DDISABLE_LEGACY_ENGINE=OFF -DGRAPHICS_DISABLED=ON -DOPENMP_BUILD=OFF \
    -DDISABLE_CURL=ON -DDISABLE_ARCHIVE=ON -DDISABLE_TIFF=ON -DINSTALL_CONFIGS=OFF \
    -DCMAKE_FIND_ROOT_PATH_MODE_PACKAGE=BOTH -DLEPT_TIFF_RESULT=1 -DLEPT_TIFF_RESULT__TRYRUN_OUTPUT=
  cmake --build "$CACHE/build-tesseract-$ABI" --parallel "$(nproc)" --target libtesseract
  cmake --install "$CACHE/build-tesseract-$ABI" || true # (the command line program isn't built)
  cp "$(find "$CACHE/build-tesseract-$ABI" -name libtesseract.a | head -1)" "$DEPS/lib/libtesseract.a"
  mkdir -p "$DEPS/include/tesseract"
  cp "$CACHE"/tesseract/include/tesseract/*.h "$DEPS/include/tesseract/"
  cp "$CACHE/build-tesseract-$ABI"/include/tesseract/version.h "$DEPS/include/tesseract/"
fi

# (configured afresh: a saved build folder remembers where the source was, and CMake refuses it once the project has moved)
rm -rf "$CACHE/build-buddyvision-$ABI/CMakeCache.txt" "$CACHE/build-buddyvision-$ABI/CMakeFiles"
cmake -S "$HERE" -B "$CACHE/build-buddyvision-$ABI" "${common[@]}" -DDEPS="$DEPS" \
  -DOpenCV_DIR="$CACHE/OpenCV-android-sdk/sdk/native/jni" -DCMAKE_FIND_ROOT_PATH_MODE_PACKAGE=BOTH -DSELFTEST="${SELFTEST:-OFF}"
cmake --build "$CACHE/build-buddyvision-$ABI" --parallel "$(nproc)"

BIN=$(echo "$NDK"/toolchains/llvm/prebuilt/*)
TRIPLE=aarch64-linux-android
[[ $ABI == x86_64 ]] && TRIPLE=x86_64-linux-android
cp "$CACHE/build-buddyvision-$ABI/libbuddyvision.so" "$OUT/"
cp "$BIN/sysroot/usr/lib/$TRIPLE/libc++_shared.so" "$OUT/"
"$BIN/bin/llvm-strip" --strip-unneeded "$OUT/libbuddyvision.so" "$OUT/libc++_shared.so"

# the language data, with the neural (LSTM) parts taken out: only the classic engine runs
for lang in spa eng; do
  [[ -f $ASSETS/$lang.traineddata ]] && continue
  tmp=$(mktemp -d)
  curl -fL --retry 3 -o "$tmp/full" "https://raw.githubusercontent.com/tesseract-ocr/tessdata/$TESSDATA/$lang.traineddata"
  combine_tessdata -u "$tmp/full" "$tmp/$lang." >/dev/null
  rm "$tmp"/"$lang".lstm* "$tmp/full"
  combine_tessdata "$tmp/$lang." >/dev/null
  cp "$tmp/$lang.traineddata" "$ASSETS/"
  rm -rf "$tmp"
done
ls -l "$OUT/libbuddyvision.so" "$ASSETS"
