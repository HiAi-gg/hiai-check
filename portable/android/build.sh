#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
sdk=${ANDROID_HOME:-"$HOME/Android/Sdk"}
bt="$sdk/build-tools/36.0.0"
lib="$sdk/platforms/android-36/android.jar"
out=$(mktemp -d)
trap 'rm -rf -- "$out"' EXIT
mkdir -p "$out"/{classes,assets}
cp dist/index.html "$out/assets/"
"$bt/aapt2" compile --dir android/res -o "$out/res.zip"
"$bt/aapt2" link -I "$lib" --manifest android/AndroidManifest.xml -A "$out/assets" -o "$out/base.apk" "$out/res.zip"
javac --release 11 -classpath "$lib" -d "$out/classes" android/MainActivity.java
"$bt/d8" --min-api 29 --lib "$lib" --output "$out" "$out"/classes/gg/hiai/check/*.class
(cd "$out" && "$bt/aapt" add base.apk classes.dex)
"$bt/zipalign" -f -P 16 4 "$out/base.apk" "$out/aligned.apk"
keydir=${CHECK_SIGNING_DIR:?Set CHECK_SIGNING_DIR to a protected directory containing release.p12 and password}
apk=dist/HiAi-Check-0.2.1.apk
"$bt/apksigner" sign --ks "$keydir/release.p12" --ks-key-alias check --ks-pass "file:$keydir/password" --out "$apk" "$out/aligned.apk"
"$bt/apksigner" verify --verbose --print-certs "$apk"
"$bt/zipalign" -c -P 16 4 "$apk"
"$bt/aapt" dump permissions "$apk"
