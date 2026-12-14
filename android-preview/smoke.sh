#!/usr/bin/env bash
set -euo pipefail
pkg=com.somniel.chatgptbackup.preview
adb install "$RUNNER_TEMP/archive-preview/ChatGPTBackup-Android-Preview.apk"
adb shell svc data disable
adb shell svc wifi disable
adb shell am start -W -n "$pkg/.MainActivity" | grep 'Status: ok'
for i in {1..12}; do
  adb shell uiautomator dump /sdcard/archive-preview.xml >/dev/null
  adb pull /sdcard/archive-preview.xml /tmp/archive-preview.xml >/dev/null
  if grep -Eqi 'Choose files|Choose a file|Drop a ChatGPT|Import archive|Open archive|Choose ZIP|Select files|Import' /tmp/archive-preview.xml; then
    adb shell pidof "$pkg"
    exit 0
  fi
  sleep 2
done
echo 'Bundled archive UI did not render in offline WebView' >&2
exit 1
