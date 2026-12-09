#!/usr/bin/env bash
# Promo screenshots on a phone-sized emulator (pixel_6 profile: 1080x2400, 420 dpi), seeded with
# test-only sample numbers. Runs after the tests, on its own emulator. Never fails the job.
set -u
mkdir -p captures
a() {
  local i
  for i in 1 2 3; do
    timeout 90 adb "$@" && return 0
    adb reconnect offline > /dev/null 2>&1; timeout 120 adb wait-for-device; sleep 3
  done
  return 1
}
shot() { a wait-for-device; a exec-out screencap -p > "captures/$1.png" && echo "captured $1" || echo "capture failed: $1"; }
tap_text() {
  # uiautomator waits for an idle screen, which Clawd's animation rarely gives: retry a few times.
  local i ok=
  for i in 1 2 3 4 5; do
    a shell uiautomator dump /sdcard/ui.xml > /dev/null 2>&1 && a exec-out cat /sdcard/ui.xml > /tmp/ui.xml && grep -q "$1" /tmp/ui.xml && { ok=1; break; }
    sleep 2
  done
  [ -n "$ok" ] || return 1
  local xy
  xy=$(python3 - "$1" <<'PY'
import re, sys, xml.etree.ElementTree as ET
want = sys.argv[1].lower()
try:
    nodes = ET.parse('/tmp/ui.xml').iter('node')
except Exception:
    sys.exit(0)
for n in nodes:
    if want in (n.get('text', '') + ' ' + n.get('content-desc', '')).lower():
        a, b, c, d = map(int, re.findall(r'\d+', n.get('bounds')))
        print((a + c) // 2, (b + d) // 2)
        break
PY
)
  [ -n "$xy" ] || return 1
  a shell input tap $xy
}
open_screen() { a shell am start -W -n com.klaude/.MainActivity --es screen "$1" > /dev/null; sleep "${2:-3}"; }

echo "display: $(a shell wm size | tr -d '\r' | tail -1), $(a shell wm density | tr -d '\r' | tail -1)"
a install -r app/build/outputs/apk/debug/app-debug.apk
a install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
for s in window_animation_scale transition_animation_scale animator_duration_scale; do a shell settings put global "$s" 1; done
# Quiet, clean status bar for marketing shots (Android's own demo mode).
a shell settings put global sysui_demo_allowed 1
demo() { a shell am broadcast -a com.android.systemui.demo -e command "$@" > /dev/null; }
demo enter
demo clock -e hhmm 0941
demo battery -e level 88 -e plugged false
demo network -e wifi show -e level 4
demo network -e mobile show -e datatype none -e level 4
demo notifications -e visible false

seed() { a shell am force-stop com.klaude; a shell am instrument -w -e seed true com.klaude.test/com.klaude.security.VaultTestRunner | tr -d '\r' | grep -E "SEED"; }

capture_set() {  # $1 = device prefix
  local p=$1
  seed
  a shell cmd uimode night no; sleep 2
  open_screen OVERVIEW 8; shot "$p-overview-light"
  tap_text "Mariachi" && sleep 1 && shot "$p-overview-move"
  open_screen PREVIEW 5; shot "$p-preview-wide-light"
  tap_text "Large" && sleep 3 && shot "$p-preview-large-light"
  open_screen SETTINGS 4; shot "$p-settings-light"
  a shell cmd uimode night yes; sleep 3
  open_screen OVERVIEW 8; shot "$p-overview-dark"
  open_screen PREVIEW 5; tap_text "Large" && sleep 3 && shot "$p-preview-large-dark"
  a shell cmd uimode night no; sleep 2
}

capture_set pixel
# The real widget on the launcher, through Android's pin dialog.
open_screen PREVIEW 4; tap_text "Wide"; sleep 2
open_screen PIN 3
if tap_text "Add to home screen"; then
  sleep 2; tap_text "Add automatically" || tap_text "Add"
  sleep 3; a shell input keyevent KEYCODE_HOME; sleep 6; shot pixel-home
else
  echo "pin dialog: button not found"
fi

# A 19.5:9 phone of the Galaxy S class (1080x2340, 450 dpi), by display override on the same emulator.
a shell wm size 1080x2340; a shell wm density 450; sleep 4
echo "display: $(a shell wm size | tr -d '\r' | tail -1), $(a shell wm density | tr -d '\r' | tail -1)"
capture_set galaxy
a shell wm size reset; a shell wm density reset
demo exit

for f in captures/pixel-*.png captures/galaxy-*.png; do
  [ -s "$f" ] || continue
  n=$(basename "$f" .png)
  convert "$f" -quality 92 "/tmp/$n-hq.jpg" || continue
  echo "==BEGIN $n-hq.jpg=="; base64 -w 120 "/tmp/$n-hq.jpg"; echo "==END $n-hq.jpg=="
done
exit 0
