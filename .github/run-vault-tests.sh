#!/usr/bin/env bash
set -euo pipefail

adb install -r app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
mkdir -p captures
output=$(adb shell am instrument -w -r com.klaude.test/com.klaude.security.VaultTestRunner | tr -d '\r')
printf '%s\n' "$output" | tee captures/instrumentation-report.txt

# Widget captures rendered by the runner (3 sizes x light/dark x states, poses, hearts).
for f in $(adb shell run-as com.klaude ls files/captures | tr -d '\r'); do
  adb exec-out run-as com.klaude cat "files/captures/$f" > "captures/$f"
done

grep -qx 'INSTRUMENTATION_CODE: -1' <<< "$output"
test "$(grep -c '^PASS ' <<< "$output")" -eq 10
if grep -q '^FAIL ' <<< "$output"; then exit 1; fi

# ---- App screenshots and a screen recording ------------------------------------------------------
# Synthetic, test-only usage so the screens have something to show.
adb shell am instrument -w -e seed true com.klaude.test/com.klaude.security.VaultTestRunner | tr -d '\r' | tee -a captures/instrumentation-report.txt | grep -q SEEDED

# The emulator runner disables animations; turn them back on so Mochi moves in the recording.
for s in window_animation_scale transition_animation_scale animator_duration_scale; do adb shell settings put global "$s" 1; done
density=$(adb shell wm density | tr -d '\r' | awk '{print $NF}' | tail -1)
size=$(adb shell wm size | tr -d '\r' | awk '{print $NF}' | tail -1)
width=${size%x*}
px() { echo $(( $1 * density / 160 )); }

# Taps the centre of the first view whose text or description matches $1. Best effort.
tap_text() {
  adb shell uiautomator dump /sdcard/ui.xml > /dev/null 2>&1 || return 1
  adb exec-out cat /sdcard/ui.xml > /tmp/ui.xml
  local xy
  xy=$(python3 - "$1" <<'PY'
import re, sys, xml.etree.ElementTree as ET
want = sys.argv[1].lower()
for n in ET.parse('/tmp/ui.xml').iter('node'):
    if want in (n.get('text', '') + ' ' + n.get('content-desc', '')).lower():
        a, b, c, d = map(int, re.findall(r'\d+', n.get('bounds')))
        print((a + c) // 2, (b + d) // 2)
        break
PY
)
  [ -n "$xy" ] || return 1
  adb shell input tap $xy
}

adb shell cmd uimode night no
adb shell am force-stop com.klaude
adb shell screenrecord --time-limit 60 --bit-rate 6000000 /sdcard/klaude-demo.mp4 &
recorder=$!
sleep 1
adb shell am start -W -n com.klaude/.MainActivity --es screen OVERVIEW
sleep 3
adb exec-out screencap -p > captures/app-overview-light.png
mochi_x=$(( width / 2 )); mochi_y=$(px 250)
adb shell input tap "$mochi_x" "$mochi_y"; sleep 2
adb exec-out screencap -p > captures/app-overview-tap.png
adb shell input swipe $(( mochi_x - $(px 60) )) "$mochi_y" $(( mochi_x + $(px 60) )) "$mochi_y" 500; sleep 3
tap_text "Hug" && sleep 3 && adb exec-out screencap -p > captures/app-overview-hug.png || true
tap_text "Coffee" && sleep 4 || true
tap_text "Focus" && sleep 4 && adb exec-out screencap -p > captures/app-overview-focus.png || true
adb shell am start -W -n com.klaude/.MainActivity --es screen PREVIEW; sleep 3
adb exec-out screencap -p > captures/app-preview-light.png
tap_text "Large" && sleep 2 && adb exec-out screencap -p > captures/app-preview-large.png || true
adb shell am start -W -n com.klaude/.MainActivity --es screen SETTINGS; sleep 2
adb exec-out screencap -p > captures/app-settings.png
adb shell input swipe "$mochi_x" $(px 600) "$mochi_x" $(px 150) 400; sleep 1
adb exec-out screencap -p > captures/app-settings-2.png
adb shell input swipe "$mochi_x" $(px 600) "$mochi_x" $(px 150) 400; sleep 1
adb exec-out screencap -p > captures/app-settings-3.png
adb shell cmd uimode night yes; sleep 2
adb shell am start -W -n com.klaude/.MainActivity --es screen OVERVIEW; sleep 4
adb exec-out screencap -p > captures/app-overview-dark.png
adb shell am start -W -n com.klaude/.MainActivity --es screen PREVIEW; sleep 3
adb exec-out screencap -p > captures/app-preview-dark.png
adb shell cmd uimode night no; sleep 1
# Try to place the real widget on the home screen through Android's pin dialog (launcher dependent).
adb shell am start -W -n com.klaude/.MainActivity --es screen PIN; sleep 2
if tap_text "Add to home screen"; then
  sleep 2
  adb exec-out screencap -p > captures/pin-dialog.png
  tap_text "Add automatically" || tap_text "Add" || true
  sleep 3
  adb shell input keyevent KEYCODE_HOME; sleep 4
  adb exec-out screencap -p > captures/home-screen-widget.png
fi
wait "$recorder" || true
adb pull /sdcard/klaude-demo.mp4 captures/klaude-demo.mp4 || true

adb shell am force-stop com.klaude
adb shell am start -W -n com.klaude/.MainActivity
sleep 1
adb exec-out screencap -p > captures/onboarding.png

convert -size 1080x1350 xc:'#F8F3ED' \
  '(' captures/wide-light.png -resize 940x ')' -gravity center -geometry +0-255 -composite \
  '(' captures/wide-dark.png -resize 940x ')' -gravity center -geometry +0+255 -composite captures/social-portrait.png
for theme in light dark; do
  montage captures/*-"$theme"-fresh.png captures/*-"$theme"-stale.png captures/*-"$theme"-near-limit.png \
    captures/*-"$theme"-rain.png captures/*-"$theme"-nodata.png -tile 3x -geometry +12+12 -background '#8a8a8a' "captures/sheet-$theme.png"
done
montage captures/pose-*.png -tile 2x -geometry +12+12 -background '#8a8a8a' captures/sheet-poses.png
