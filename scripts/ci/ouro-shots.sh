#!/usr/bin/env bash
# Renders the installed Ouro build and captures the four screenshots the design
# lane needs. Run inside an emulator on the CI runner; takes the APK path as $1.
# Kept in a file because the emulator action runs each script line as its own
# shell command, so loops and heredocs cannot live inline.
set -euo pipefail

APK="${1:?path to the debug APK}"
PKG=com.oreocamera.ouro
ACT=$PKG/net.sourceforge.opencamera.MainActivity
OUT="${RUNNER_TEMP:-/tmp}/shots"
mkdir -p "$OUT"

adb wait-for-device
for _ in $(seq 1 120); do
  [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = "1" ] && break
  sleep 2
done

adb install -r "$APK"
for p in android.permission.CAMERA android.permission.RECORD_AUDIO \
         android.permission.ACCESS_FINE_LOCATION android.permission.ACCESS_COARSE_LOCATION \
         android.permission.READ_MEDIA_IMAGES android.permission.WRITE_EXTERNAL_STORAGE; do
  adb shell pm grant "$PKG" "$p" >/dev/null 2>&1 || true
done

# leave the app in a known state, then start it
adb shell am force-stop "$PKG" || true
adb shell am start -W -n "$ACT" || adb shell monkey -p "$PKG" -c android.intent.category.LAUNCHER 1
sleep 12

# centre of the view with this resource id, from the live view tree
tap_id() {
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1 || true
  adb pull /sdcard/ui.xml /tmp/ui.xml >/dev/null 2>&1 || true
  python3 - /tmp/ui.xml "$1" <<'PY'
import re, sys
try:
    s = open(sys.argv[1]).read()
except Exception:
    sys.exit(0)
m = re.search(r'resource-id="[^"]*%s"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"' % sys.argv[2], s)
if m:
    x1, y1, x2, y2 = map(int, m.groups())
    print(f"{(x1 + x2) // 2} {(y1 + y2) // 2}")
PY
}

# centre of the view with this content description
tap_desc() {
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1 || true
  adb pull /sdcard/ui.xml /tmp/ui.xml >/dev/null 2>&1 || true
  python3 - /tmp/ui.xml "$1" <<'PY'
import re, sys
try:
    s = open(sys.argv[1]).read()
except Exception:
    sys.exit(0)
m = re.search(r'content-desc="%s"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"' % re.escape(sys.argv[2]), s)
if m:
    x1, y1, x2, y2 = map(int, m.groups())
    print(f"{(x1 + x2) // 2} {(y1 + y2) // 2}")
PY
}

shot() {
  adb exec-out screencap -p > "$OUT/$1.png"
  echo "shot $1: $(stat -c%s "$OUT/$1.png") bytes"
}

# the first-run hint is modal and covers the camera; tap its button until it is gone
tap_text() {
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1 || true
  adb pull /sdcard/ui.xml /tmp/ui.xml >/dev/null 2>&1 || true
  python3 - /tmp/ui.xml "$1" <<'PY2'
import re, sys
try:
    s = open(sys.argv[1]).read()
except Exception:
    sys.exit(0)
m = re.search(r'text="%s"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"' % re.escape(sys.argv[2]), s)
if m:
    x1, y1, x2, y2 = map(int, m.groups())
    print(f"{(x1 + x2) // 2} {(y1 + y2) // 2}")
PY2
}
for _ in 1 2 3; do
  OK=$(tap_text OK || true)
  [ -z "${OK:-}" ] && break
  echo "dismissing dialog at $OK"
  adb shell input tap $OK
  sleep 3
done

shot 1-portrait-camera

# landscape: three ways to rotate, probed in order, because settings + wm alone left the
# display at mCurrentOrientation=0 in two consecutive runs
probe() {
  adb exec-out screencap -p > /tmp/probe.png 2>/dev/null || true
  python3 - /tmp/probe.png "$1" <<'PY3'
import struct, sys
try:
    d = open(sys.argv[1], 'rb').read(33)
    w, h = struct.unpack('>II', d[16:24])
except Exception:
    w, h = 0, 0
print(f"{sys.argv[2]}: {w}x{h}" + (" LANDSCAPE" if w > h else " portrait"))
PY3
}
adb shell settings put system accelerometer_rotation 0 || true
adb shell settings put system user_rotation 1 || true
adb shell wm user-rotation lock 1 2>&1 | sed 's/^/wm: /' || true
sleep 5
probe "after settings+wm"
adb emu rotate 2>&1 | sed 's/^/emu: /' || true
sleep 6
probe "after emu rotate"
# restart the app so every row lays out in landscape from scratch, not just re-measured
adb shell am force-stop "$PKG" || true
sleep 2
adb shell am start -W -n "$ACT" >/dev/null 2>&1 || true
sleep 12
for _ in 1 2 3; do
  OK=$(tap_text OK || true)
  [ -z "${OK:-}" ] && break
  echo "dismissing dialog at $OK (landscape)"
  adb shell input tap $OK
  sleep 3
done
echo "display rotation: $(adb shell dumpsys display 2>/dev/null | grep -o -m1 'mCurrentOrientation=[0-9]*')"
probe "before shot 2"
shot 2-landscape-camera
echo "shot 2 is $(dims "$OUT/2-landscape-camera.png") (want width > height)"
shot_check_orientation() { :; }

# quick settings panel: the tune button in the top row
TAP=$(tap_id top_tune || true)
echo "tune tap: ${TAP:-not found}"
if [ -n "${TAP:-}" ]; then adb shell input tap $TAP; sleep 4; fi
shot 3-landscape-quick-settings
adb shell input keyevent BACK
sleep 3

# selfie: the flip button
TAP2=$(tap_desc "Switch to front camera" || true)
[ -z "${TAP2:-}" ] && TAP2=$(tap_id switch_camera || true)
echo "flip tap: ${TAP2:-not found} (no front camera on this AVD is the other explanation)"
if [ -n "${TAP2:-}" ]; then adb shell input tap $TAP2; sleep 5; fi
echo "camera in use: $(adb logcat -d 2>/dev/null | grep -iE 'Camera[0-9]?.*(open|id)|openCamera' | tail -3 | tr '\n' ' ')"
shot 4-landscape-selfie

# crash evidence, so a dead app is obvious in the log rather than in a blank shot
echo "--- process ---"
adb shell pidof "$PKG" || echo "NOT RUNNING"
echo "--- crashes ---"
adb logcat -d -b crash | tail -40 || true
