#!/usr/bin/env bash
set -euo pipefail

adb install -r app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
output=$(adb shell am instrument -w -r com.klaude.test/com.klaude.security.VaultTestRunner | tr -d '\r')
printf '%s\n' "$output"
grep -qx 'INSTRUMENTATION_CODE: -1' <<< "$output"
test "$(grep -c '^PASS ' <<< "$output")" -eq 4
