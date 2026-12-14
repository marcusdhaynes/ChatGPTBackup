#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
sdk="${ANDROID_SDK_ROOT:-${ANDROID_HOME:?Set an Android SDK path}}"
bt="$sdk/build-tools/35.0.0"
api="$sdk/platforms/android-35/android.jar"
out="${1:-$PWD/android-preview-output}"
mkdir -p "$out"/{assets/archive,classes,dex}
for file in index.html styles.css app.js parser.worker.js zip.js icon.svg manifest.webmanifest; do
  cp -- "$file" "$out/assets/archive/$file"
done
# Immutable packaged assets do not need the browser updater/service worker.
sed -i '/^if(.serviceWorker.in navigator.*sw\.js/d' "$out/assets/archive/app.js"
! grep -F "navigator.serviceWorker.register" "$out/assets/archive/app.js"
javac -encoding UTF-8 -source 8 -target 8 -classpath "$api" -d "$out/classes" android-preview/MainActivity.java
"$bt/d8" --min-api 24 --lib "$api" --output "$out/dex" $(find "$out/classes" -name '*.class')
"$bt/aapt2" link -I "$api" --manifest android-preview/AndroidManifest.xml -A "$out/assets" -o "$out/unsigned.apk"
(cd "$out/dex"; zip -q -j "$out/unsigned.apk" classes.dex)
"$bt/zipalign" -f 4 "$out/unsigned.apk" "$out/aligned.apk"
if [[ ! -f "$out/preview.jks" ]]; then
  keytool -genkeypair -keystore "$out/preview.jks" -storepass android -keypass android -alias androidpreview -dname "CN=Local Android Preview" -keyalg RSA -keysize 2048 -validity 1000 >/dev/null 2>&1
fi
"$bt/apksigner" sign --ks "$out/preview.jks" --ks-pass pass:android --key-pass pass:android --ks-key-alias androidpreview --out "$out/ChatGPTBackup-Android-Preview.apk" "$out/aligned.apk"
"$bt/apksigner" verify --verbose "$out/ChatGPTBackup-Android-Preview.apk"
"$bt/aapt2" dump badging "$out/ChatGPTBackup-Android-Preview.apk" | grep -E '^package:.*com\.somniel\.chatgptbackup\.preview'
! "$bt/aapt2" dump permissions "$out/ChatGPTBackup-Android-Preview.apk" | grep -q INTERNET
(cd "$out"; sha256sum ChatGPTBackup-Android-Preview.apk > SHA256SUMS)
