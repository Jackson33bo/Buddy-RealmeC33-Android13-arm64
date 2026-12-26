#!/usr/bin/env bash
# The wake word's files, pinned: sherpa-onnx's Android libraries and its small English keyword model, into
# app/src/main/assets/kws (the app unpacks them to run native/kws.c). build.sh runs it, for one ABI at a time.
set -euo pipefail
cd "$(dirname "$0")/.."
ABI=${1:-arm64-v8a}
V=2.0.1 # WakeWord.SHERPA, and third_party/sherpa-onnx's header
M=sherpa-onnx-kws-zipformer-gigaspeech-3.3M-2024-01-01
base=https://github.com/k2-fsa/sherpa-onnx/releases/download
mkdir -p build-kws
get() { # url, file, sha256
  [[ -f build-kws/$2 ]] || { curl -fsSL --retry 5 --retry-all-errors -o build-kws/$2.part "$1"; mv build-kws/$2.part build-kws/$2; }
  echo "$3  build-kws/$2" | sha256sum -c - || { rm -f build-kws/$2; exit 1; }
}
get $base/v$V/sherpa-onnx-v$V-android.tar.bz2 libs.tar.bz2 39003753ec293425ed56723ea9b972b98841a490af3311670c3060548d654330
get $base/kws-models/$M.tar.bz2 model.tar.bz2 f170013b4716e41b62b9bfd809687c207cef798ef9bc6534d524e17af9b6561a
rm -rf build-kws/x app/src/main/assets/kws
mkdir -p build-kws/x app/src/main/assets/kws
tar -xjf build-kws/libs.tar.bz2 -C build-kws/x
tar -xjf build-kws/model.tar.bz2 -C build-kws/x
out=app/src/main/assets/kws
lib=$(dirname "$(find build-kws/x -path "*/$ABI/libsherpa-onnx-c-api.so")")
cp "$lib/libsherpa-onnx-c-api.so" "$lib/libonnxruntime.so" $out/
for p in encoder decoder joiner; do cp build-kws/x/$M/$p-*.int8.onnx $out/$p.int8.onnx; done
cp build-kws/x/$M/tokens.txt $out/
# "Hey Buddy" in the model's word pieces. ":score #threshold" sets one line's own: the first three are boosted, and
# the last two are how it comes out with a Spanish accent ("a body"), held to a higher bar or they wake on their own
printf '%s\n' '▁HE Y ▁BU D D Y :3.0 #0.05 @HEY_BUDDY' '▁HE Y ▁BO D Y :3.0 #0.05 @HEY_BODY' \
  '▁HE Y ▁BA D D Y :3.0 #0.05 @HEY_BADDY' '▁A ▁BO D Y :0.5 #0.4 @EI_BADI' '▁A ▁BO D Y :0.3 #0.3 @EI_BODI' > $out/keywords.txt
ls -l $out
