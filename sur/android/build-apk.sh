#!/usr/bin/env bash
set -uo pipefail
exec > >(tee /tmp/sur-android.log) 2>&1
set -e
on_exit(){ c=$?; sleep 1; if [ $c -ne 0 ]; then python3 -c "import pathlib; t=pathlib.Path('/tmp/sur-android.log').read_text(errors='ignore'); i=t.find('* What went wrong:'); seg=t[i:i+1800] if i>=0 else t[-1800:]; print('::error::'+seg.replace('%','%25').replace(chr(13),'').replace(chr(10),'%0A'))"; fi; }
trap on_exit EXIT
cd "$(dirname "$0")/../.."
[ -n "${JAVA_HOME_17_X64:-}" ] && export JAVA_HOME="$JAVA_HOME_17_X64" && export PATH="$JAVA_HOME/bin:$PATH"
java -version
mkdir -p sur/dist/bundle && tar -xzf sur/dist/sur-bundle.tar.gz -C sur/dist/bundle
mkdir -p sur/android/app/src/main/assets/www && cp -R sur/dist/bundle/interface/. sur/android/app/src/main/assets/www/
export ANDROID_HOME="${ANDROID_HOME:-$HOME/Android/Sdk}" ANDROID_SDK_ROOT="${ANDROID_SDK_ROOT:-$ANDROID_HOME}"
if [ ! -d "$ANDROID_HOME/platforms/android-35" ]; then
  yes | "$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager" --licenses >/dev/null || true
  "$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager" "platform-tools" "platforms;android-35" "build-tools;35.0.0"
fi
if [ ! -x /tmp/gradle-8.9/bin/gradle ]; then
  curl -fsSL -o /tmp/gradle.zip https://services.gradle.org/distributions/gradle-8.9-bin.zip
  unzip -q /tmp/gradle.zip -d /tmp
fi
export PATH="/tmp/gradle-8.9/bin:$PATH"
gradle --version | head -8
ls "$ANDROID_HOME/platforms" || true
printf "sdk.dir=%s\n" "$ANDROID_HOME" > sur/android/local.properties
RID=$(python3 -c "import json;print(json.load(open('sur/dist/bundle/bundled-release.json'))['releaseId'])")
BLD=$(python3 -c "import json;print(json.load(open('sur/dist/bundle/bundled-release.json'))['buildNumber'])")
gradle -p sur/android assembleRelease --no-daemon -PsurVersionCode="$(git rev-list --count HEAD)" -PbundledReleaseId="$RID" -PbundledBuild="$BLD" > /tmp/gradle.log 2>&1 || { cat /tmp/gradle.log; python3 -c "import pathlib; t=pathlib.Path('/tmp/gradle.log').read_text(errors='ignore'); i=t.find('* What went wrong:'); seg=t[i:i+1800] if i>=0 else t[-1800:]; print('::error::'+seg.replace('%','%25').replace(chr(13),'').replace(chr(10),'%0A'))"; exit 1; }
cat /tmp/gradle.log
ls -l sur/android/app/build/outputs/apk/release/
# --- Artifact verification: green CI must mean the app is IN the APK. ---
APK=$(ls sur/android/app/build/outputs/apk/release/*.apk | head -1)
test -n "$APK"
python3 sur/tools/verify-artifact.py zip "$APK" --require '^AndroidManifest\.xml$' --require '^classes[0-9]*\.dex$' --require '^assets/www/index\.html$' --forbid '^assets/www/sw\.js$'
# Identity: the APK must upgrade the existing install, so read it out of the
# built APK with aapt when the SDK provides one; only fall back to asserting
# the gradle config that produced it.
AAPT=$(ls "$ANDROID_HOME"/build-tools/*/aapt 2>/dev/null | sort | tail -1 || true)
if [ -n "$AAPT" ] && [ -x "$AAPT" ]; then
  BADGING=$("$AAPT" dump badging "$APK")
  sed -n '1,6p' <<<"$BADGING"
  grep -q "^package: name='com.somniel.chatgptbackup.durable'" <<<"$BADGING" \
    || { echo "VERIFY FAILED: APK package is not com.somniel.chatgptbackup.durable"; exit 1; }
else
  echo "aapt not found under $ANDROID_HOME/build-tools; asserting gradle config instead"
  grep -q "applicationId 'com.somniel.chatgptbackup.durable'" sur/android/app/build.gradle \
    || { echo "VERIFY FAILED: applicationId is not com.somniel.chatgptbackup.durable"; exit 1; }
fi
ls -l "$APK"
echo "VERIFY OK: $APK identity com.somniel.chatgptbackup.durable"

# --- Signing: a release APK with no signature is rejected on fresh install
# (Android requires a valid signature; there is no install-anyway path).
# Sign with the app's EXISTING permanent keystore, never a temporary/debug
# key. Two provisioned routes are supported, whichever this repo has:
#   1. ANDROID_KEYSTORE_BASE64 (+ _PASSWORD/_KEY_ALIAS/_KEY_PASSWORD) secrets
#   2. encrypted keystore committed at .github/signing/*-release.p12.enc.b64,
#      decrypted with the store-password secret (same scheme as the app's
#      existing android-release workflow).
# If neither is present the job FAILS: publishing an unsigned APK that
# cannot install is worse than a red build.
TOOLS=$(ls -d "$ANDROID_HOME"/build-tools/* 2>/dev/null | sort | tail -1)
[ -n "$TOOLS" ] && [ -x "$TOOLS/apksigner" ] || { echo "::error::apksigner not found under $ANDROID_HOME/build-tools"; exit 1; }
KS="$RUNNER_TEMP/sur-release.jks"
if [ -n "${ANDROID_KEYSTORE_BASE64:-}" ]; then
  printf '%s' "$ANDROID_KEYSTORE_BASE64" | base64 --decode > "$KS"
  echo "keystore source: ANDROID_KEYSTORE_BASE64 secret"
elif ls .github/signing/*-release.p12.enc.b64 >/dev/null 2>&1 && [ -n "${ANDROID_KEYSTORE_PASSWORD:-}" ]; then
  ENC=$(ls .github/signing/*-release.p12.enc.b64 | head -1)
  base64 --decode "$ENC" > "$RUNNER_TEMP/keystore.enc"
  openssl enc -d -aes-256-cbc -pbkdf2 -iter 600000 -pass env:ANDROID_KEYSTORE_PASSWORD \
    -in "$RUNNER_TEMP/keystore.enc" -out "$KS"
  echo "keystore source: $ENC (decrypted in CI)"
else
  echo "::error::No signing keystore available (no ANDROID_KEYSTORE_BASE64 secret and no decryptable .github/signing/*-release.p12.enc.b64). Refusing to publish an unsigned APK: Android rejects unsigned APKs on fresh install."
  exit 1
fi
[ -n "${ANDROID_KEY_ALIAS:-}" ] || { echo "::error::ANDROID_KEY_ALIAS secret is required"; exit 1; }
[ -n "${ANDROID_KEYSTORE_PASSWORD:-}" ] || { echo "::error::ANDROID_KEYSTORE_PASSWORD secret is required"; exit 1; }
UNSIGNED="$APK"
ALIGNED="$RUNNER_TEMP/aligned.apk"
SIGNED="sur/android/app/build/outputs/apk/release/ChatGPTBackup-android.apk"
"$TOOLS/zipalign" -f -p 4 "$UNSIGNED" "$ALIGNED"
"$TOOLS/apksigner" sign --ks "$KS" --ks-key-alias "$ANDROID_KEY_ALIAS" \
  --ks-pass env:ANDROID_KEYSTORE_PASSWORD \
  ${ANDROID_KEY_PASSWORD:+--key-pass env:ANDROID_KEY_PASSWORD} \
  --v1-signing-enabled true --v2-signing-enabled true --v3-signing-enabled true \
  --out "$SIGNED" "$ALIGNED"
rm -f "$KS" "$RUNNER_TEMP/keystore.enc" "$ALIGNED"
# --- Signature/structure diagnosis gate (fresh-install criteria) ---
# apksigner verify --verbose prints scheme v1/v2/v3 results; require v2+v3.
"$TOOLS/apksigner" verify --verbose --print-certs "$SIGNED" | tee /tmp/apksigner-verify.txt
grep -q "Verified using v2 scheme.*: true" /tmp/apksigner-verify.txt || { echo "::error::APK v2 signature missing/false"; exit 1; }
grep -q "Verified using v3 scheme.*: true" /tmp/apksigner-verify.txt || { echo "::error::APK v3 signature missing/false"; exit 1; }
grep -E "Signer #1 certificate (DN|SHA-256 digest)" /tmp/apksigner-verify.txt || true
# Permanent-cert identity gate: digest must equal the provisioned var
# (same var android-release.yml asserts). Missing var = provisioning gap.
[ -n "${ANDROID_CERT_SHA256:-}" ] || { echo "::error::ANDROID_CERT_SHA256 var not provisioned (see sur-matrix.yml mapping); refusing to publish unverified-cert APK"; exit 1; }
DIGEST=$(grep -oE "certificate SHA-256 digest: [0-9a-fA-F:]+" /tmp/apksigner-verify.txt | sed 's/.*: //' | tr -d ':' | tr 'A-F' 'a-f' | sort -u)
WANT=$(printf '%s' "$ANDROID_CERT_SHA256" | tr -d ': ' | tr 'A-F' 'a-f')
[ "$DIGEST" = "$WANT" ] || { echo "::error::APK cert SHA-256 does not match permanent cert var"; exit 1; }
echo "cert SHA-256 matches permanent keystore var"
# Structure: manifest + dex + bundled web app inside the SIGNED apk.
python3 sur/tools/verify-artifact.py zip "$SIGNED" \
  --require '^AndroidManifest\.xml$' \
  --require '^classes[0-9]*\.dex$' \
  --require '^assets/www/index\.html$' \
  --forbid '^assets/www/sw\.js$'
# minSdk/ABI: pure-Java WebView container, no native libs => no ABI filter.
# Assert minSdk from the APK itself and that no lib/<abi>/ entries restrict it.
if [ -n "${AAPT:-}" ] && [ -x "${AAPT:-}" ]; then
  BADGING=$("$AAPT" dump badging "$SIGNED")
  sed -n '1,8p' <<<"$BADGING"
  grep -q "^package: name='com.somniel.chatgptbackup.durable'" <<<"$BADGING" || { echo "::error::signed APK package is not com.somniel.chatgptbackup.durable"; exit 1; }
  grep -E "^sdkVersion:" <<<"$BADGING" || true
  grep -E "^native-code:" <<<"$BADGING" && echo "note: native-code present (ABI-restricted)" || echo "native-code: none (ABI-universal)"
fi
# Ship ONLY the signed APK as the artifact (drop the unsigned original).
[ "$UNSIGNED" != "$SIGNED" ] && rm -f "$UNSIGNED"
APK="$SIGNED"
ls -l "$APK"
"$TOOLS/zipalign" -c -p 4 "$SIGNED"
echo "VERIFY OK: signed APK $APK (v2+v3 verified, cert above)"
