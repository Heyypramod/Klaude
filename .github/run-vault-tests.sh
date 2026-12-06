#!/usr/bin/env bash
set -euo pipefail

adb install -r app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
output=$(adb shell am instrument -w -r com.klaude.test/com.klaude.security.VaultTestRunner | tr -d '\r')
printf '%s\n' "$output"
grep -qx 'INSTRUMENTATION_CODE: -1' <<< "$output"
test "$(grep -c '^PASS ' <<< "$output")" -eq 5

mkdir -p captures
for mode in light dark; do
  for size in square wide large; do
    adb exec-out run-as com.klaude cat "files/$size-$mode.png" > "captures/$size-$mode.png"
  done
done
adb shell cmd uimode night no
adb shell am start -W -n com.klaude/.MainActivity
sleep 1
adb exec-out screencap -p > captures/onboarding.png
convert -size 1080x1350 xc:'#F8F3ED' \
  '(' captures/wide-light.png -resize 940x ')' -gravity center -geometry +0-255 -composite \
  '(' captures/wide-dark.png -resize 940x ')' -gravity center -geometry +0+255 -composite captures/social-portrait.png
