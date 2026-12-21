#!/usr/bin/env bash
set -uo pipefail
exec > >(tee /tmp/sur-android.log) 2>&1
set -ex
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
echo "UNSIGNED CI container; existing-keystore signing is a separate approved browser-workflow step"
