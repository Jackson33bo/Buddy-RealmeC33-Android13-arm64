#!/usr/bin/env bash
# The test app that paints its own screen. Usage: SDK_JAR=<android.jar> tests/drawn/build.sh <out.apk> (aapt2, d8 and apksigner in PATH)
set -euo pipefail
OUT=$(realpath -m "$1")
cd "$(dirname "$0")"
T=$(mktemp -d)
javac -source 11 -target 11 -cp "$SDK_JAR" -d "$T/classes" Drawn.java 2>/dev/null
d8 --min-api 30 --lib "$SDK_JAR" --output "$T" $(find "$T/classes" -name '*.class')
aapt2 link -I "$SDK_JAR" --manifest AndroidManifest.xml -o "$T/app.apk"
(cd "$T" && zip -q app.apk classes.dex)
keytool -genkeypair -keystore "$T/k" -storepass testing -keypass testing -alias t -keyalg RSA -dname CN=test -validity 30 2>/dev/null
zipalign -f 4 "$T/app.apk" "$T/aligned.apk"
apksigner sign --ks "$T/k" --ks-pass pass:testing --out "$OUT" "$T/aligned.apk"
rm -rf "$T"
