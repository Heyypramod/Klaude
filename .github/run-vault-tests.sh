#!/usr/bin/env bash
set -euo pipefail

mkdir -p captures
# adb on a busy software-rendered emulator sometimes drops to "offline". Reconnect and retry before giving up.
a() {
  local i
  for i in 1 2 3; do
    timeout 90 adb "$@" && return 0
    echo "adb $1 failed (attempt $i); reconnecting" >&2
    adb reconnect offline > /dev/null 2>&1; timeout 120 adb wait-for-device; sleep 3
  done
  return 1
}
# Before: the pre-redesign checkpoint's own widget captures, from its own test runner.
if [ -f before/app/build/outputs/apk/debug/app-debug.apk ]; then
  a install -r before/app/build/outputs/apk/debug/app-debug.apk
  a install -r before/app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
  adb shell am instrument -w -r com.klaude.test/com.klaude.security.VaultTestRunner | tr -d '\r' > captures/before-instrumentation.txt || true
  for mode in light dark; do for size in square wide large; do
    a exec-out run-as com.klaude cat "files/$size-$mode.png" > "captures/before-$size-$mode.png" || true
  done; done
  timeout 60 adb shell am start -W -n com.klaude/.MainActivity --ez overview true || true
  sleep 2
  adb exec-out screencap -p > captures/before-app-overview.png || true
  adb uninstall com.klaude.test || true
  adb uninstall com.klaude || true
fi

a install -r app/build/outputs/apk/debug/app-debug.apk
a install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
timeout 120 adb wait-for-device
output=$(adb shell am instrument -w -r com.klaude.test/com.klaude.security.VaultTestRunner | tr -d '\r')
printf '%s\n' "$output" | tee captures/instrumentation-report.txt
if printf '%s' "$output" | grep -q "Process crashed"; then
  # Keep the stack trace: the runner's report is lost when its process dies.
  echo "== crash buffer =="; adb logcat -d -b crash | tail -n 120 || true
  echo "== AndroidRuntime =="; adb logcat -d -s AndroidRuntime:E | tail -n 120 || true
  exit 1
fi

# Widget captures rendered by the runner (3 sizes x light/dark x states, poses, hearts).
for f in $(a shell run-as com.klaude ls files/captures | tr -d '\r'); do
  a exec-out run-as com.klaude cat "files/captures/$f" > "captures/$f"
done

grep -qx 'INSTRUMENTATION_CODE: -1' <<< "$output"
test "$(grep -c '^PASS ' <<< "$output")" -eq 10
if grep -q '^FAIL ' <<< "$output"; then exit 1; fi

# ---- App screenshots and a screen recording ------------------------------------------------------
# Everything below is evidence gathering. A failure here is logged, never fatal: the tests above decide
# the job. Each adb call has a timeout so a dropped connection cannot hang the run.
set +e +o pipefail
shot() { a wait-for-device; a exec-out screencap -p > "captures/$1.png" && echo "captured $1" || echo "capture failed: $1"; }
a logcat -c

# Synthetic, test-only usage so the screens have something to show.
a shell am instrument -w -e seed true com.klaude.test/com.klaude.security.VaultTestRunner | tr -d '\r' | tee -a captures/instrumentation-report.txt

# The emulator runner disables animations; turn them back on so Clawd moves.
for s in window_animation_scale transition_animation_scale animator_duration_scale; do a shell settings put global "$s" 1; done
density=$(a shell wm density | tr -d '\r' | awk '{print $NF}' | tail -1); density=${density:-160}
size=$(a shell wm size | tr -d '\r' | awk '{print $NF}' | tail -1)
width=${size%x*}; width=${width:-320}
px() { echo $(( $1 * density / 160 )); }
mochi_x=$(( width / 2 )); mochi_y=$(px 250)

# Taps the centre of the first view whose text or description contains $1. Best effort.
tap_text() {
  a shell uiautomator dump /sdcard/ui.xml > /dev/null 2>&1 || return 1
  a exec-out cat /sdcard/ui.xml > /tmp/ui.xml || return 1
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

# Host-side evidence in case the emulator dies: memory every 2 s and a continuous logcat on the host.
( while true; do
    echo "$(date +%T) used/total MB: $(free -m | awk 'NR==2{print $3"/"$2}') emulator RSS MB: $(ps -o rss= -p "$(pgrep -d, -f qemu-system)" 2>/dev/null | awk '{s+=$1} END {print int(s/1024)}')"
    sleep 2
  done ) > captures/host-mem.txt 2>&1 &
memmon=$!
timeout 900 adb logcat -v time > captures/logcat-stream.txt 2>&1 &

# 1. Screens that need no tap on Clawd.
a shell cmd uimode night no
a shell am force-stop com.klaude
a shell am start -W -n com.klaude/.MainActivity > /dev/null; sleep 2; shot onboarding
open_screen PREVIEW; shot app-preview-light
tap_text "Large" && sleep 2 && shot app-preview-large
tap_text "Square" && sleep 2 && shot app-preview-square
open_screen SETTINGS 2; shot app-settings
for n in 2 3 4; do a shell input swipe "$mochi_x" "$(px 420)" "$mochi_x" "$(px 140)" 600; sleep 1; shot "app-settings-$n"; done
a shell cmd uimode night yes; sleep 2
open_screen PREVIEW; shot app-preview-dark
open_screen OVERVIEW 4; shot app-overview-dark
a shell cmd uimode night no; sleep 2

# 2. The real widget on the home screen through Android's pin dialog (launcher dependent).
open_screen PIN 2; shot app-pin
if tap_text "Add to home screen"; then
  sleep 2; shot pin-dialog
  tap_text "Add automatically" || tap_text "Add"
  sleep 3; a shell input keyevent KEYCODE_HOME; sleep 4; shot home-screen-widget
else
  echo "pin dialog: button not found"
fi

# 3. Interaction with Clawd in the app. The seed left a rising session, so Clawd is roaming.
open_screen OVERVIEW 4; shot app-overview-light
sleep 9; shot app-overview-roam-2
sleep 9; shot app-overview-roam-3
a shell input tap "$mochi_x" "$mochi_y"; sleep 2; shot app-overview-tap
tap_text "Hug" && sleep 3 && shot app-overview-hug
tap_text "Play" && sleep 3 && shot app-overview-play
tap_text "Mariachi" && sleep 1 && shot app-overview-move-mariachi
sleep 3; tap_text "Love" && sleep 1 && shot app-overview-move-love
a logcat -d > captures/logcat-screenshots.txt

# 4. A screen recording. The recorder runs in the foreground; taps come from a background subshell.
a wait-for-device
a shell am force-stop com.klaude
(
  sleep 2; open_screen OVERVIEW 4
  a shell input tap "$mochi_x" "$mochi_y"; sleep 3
  a shell input swipe $(( mochi_x - $(px 60) )) "$mochi_y" $(( mochi_x + $(px 60) )) "$mochi_y" 500; sleep 3
  tap_text "Hug"; sleep 4
  tap_text "Pet"; sleep 4
  tap_text "Play"; sleep 4
  tap_text "Mariachi"; sleep 4
  open_screen PREVIEW 4
  tap_text "Large"; sleep 3
) > captures/recording-taps.txt 2>&1 &
taps=$!
timeout 60 adb shell screenrecord --time-limit 40 --bit-rate 4000000 /sdcard/klaude-demo.mp4
echo "screenrecord exit: $?"
wait "$taps"
sleep 2
a wait-for-device
a pull /sdcard/klaude-demo.mp4 captures/klaude-demo.mp4
a logcat -d > captures/logcat.txt
# A contact sheet of the recording, one frame every 3 seconds, for review without the video file.
if [ -s captures/klaude-demo.mp4 ] && command -v ffmpeg > /dev/null; then
  mkdir -p /tmp/frames && ffmpeg -loglevel error -i captures/klaude-demo.mp4 -vf "fps=1/3,scale=240:-1" /tmp/frames/f%02d.png
  montage /tmp/frames/f*.png -tile 7x -geometry +4+4 -background '#888' captures/recording-sheet.png
fi
# 5. Promo screenshots at phone resolution (1080x2400, 420 dpi), freshly seeded with sample numbers.
a shell wm size 1080x2400; a shell wm density 420; sleep 3
density=420; width=1080
a shell am force-stop com.klaude
a shell am instrument -w -e seed true com.klaude.test/com.klaude.security.VaultTestRunner | tr -d '\r' | grep -E "SEED"
a shell cmd uimode night no; sleep 2
open_screen OVERVIEW 8; shot promo-overview-light
open_screen PREVIEW 5; shot promo-preview-wide-light
tap_text "Large" && sleep 3 && shot promo-preview-large-light
open_screen SETTINGS 4; shot promo-settings-light
a shell cmd uimode night yes; sleep 3
open_screen OVERVIEW 8; shot promo-overview-dark
open_screen PREVIEW 5; tap_text "Large" && sleep 3 && shot promo-preview-large-dark
a shell cmd uimode night no; sleep 2
a shell input keyevent KEYCODE_HOME; sleep 4; shot promo-home
a shell wm size reset; a shell wm density reset

kill "$memmon"
echo "---- host memory (last 15 samples) ----"; tail -15 captures/host-mem.txt
echo "---- kernel messages ----"; sudo dmesg 2>/dev/null | tail -40 | tee captures/dmesg.txt
echo "---- last app log lines ----"; grep -iE "klaude|mochi|AndroidRuntime|FATAL" captures/logcat-stream.txt | tail -40

# Contact sheets for review.
convert -size 1080x1350 xc:'#F8F3ED' \
  '(' captures/wide-light.png -resize 940x ')' -gravity center -geometry +0-255 -composite \
  '(' captures/wide-dark.png -resize 940x ')' -gravity center -geometry +0+255 -composite captures/social-portrait.png
for theme in light dark; do
  montage captures/*-"$theme"-fresh.png captures/*-"$theme"-roaming.png captures/*-"$theme"-stale.png captures/*-"$theme"-near-limit.png \
    captures/*-"$theme"-rain.png captures/*-"$theme"-nodata.png -tile 3x -geometry +12+12 -background '#8a8a8a' "captures/sheet-$theme.png"
done
montage captures/pose-*.png -tile 4x -geometry +8+8 -background '#8a8a8a' captures/sheet-poses.png
montage captures/before-*.png -tile 3x -geometry +12+12 -background '#8a8a8a' captures/sheet-before.png

# Compressed review copies in the job log (base64 JPEG between markers), for reviewers without artifact access.
for f in picker-wide-light picker-wide-dark picker-square-light picker-large-dark app-overview-move-mariachi app-overview-move-love recording-sheet app-overview-roam-2 app-overview-roam-3 app-overview-play app-settings-4 sheet-light sheet-dark sheet-poses sheet-before social-portrait onboarding app-overview-light app-overview-tap \
         app-overview-hug app-overview-dark app-preview-light app-preview-large app-preview-dark app-settings app-settings-2 \
         app-settings-3 app-pin pin-dialog home-screen-widget wide-system-light wide-system-dark hearts-1.75 hearts-0.5; do
  [ -s "captures/$f.png" ] || continue
  convert "captures/$f.png" -resize '1200x1200>' -quality 72 "/tmp/$f.jpg" || continue
  echo "==BEGIN $f.jpg=="; base64 -w 120 "/tmp/$f.jpg"; echo "==END $f.jpg=="
done
# Full-resolution promo copies (high-quality JPEG) of the phone screens and the rendered widgets.
for f in promo-overview-light promo-preview-wide-light promo-preview-large-light promo-settings-light promo-overview-dark \
         promo-preview-large-dark promo-home large-light-roaming large-dark-roaming wide-light-roaming wide-dark-roaming \
         square-light-roaming square-dark-roaming; do
  [ -s "captures/$f.png" ] || continue
  convert "captures/$f.png" -quality 92 "/tmp/$f-hq.jpg" || continue
  echo "==BEGIN $f-hq.jpg=="; base64 -w 120 "/tmp/$f-hq.jpg"; echo "==END $f-hq.jpg=="
done
exit 0
