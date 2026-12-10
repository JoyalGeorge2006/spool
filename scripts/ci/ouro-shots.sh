#!/usr/bin/env bash
# Renders the installed Ouro build and captures the screenshots the design lane
# needs. Run inside an emulator on the CI runner; takes the APK path as $1.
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

# centre of the view with this text
tap_text() {
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1 || true
  adb pull /sdcard/ui.xml /tmp/ui.xml >/dev/null 2>&1 || true
  python3 - /tmp/ui.xml "$1" <<'PY'
import re, sys
try:
    s = open(sys.argv[1]).read()
except Exception:
    sys.exit(0)
m = re.search(r'text="%s"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"' % re.escape(sys.argv[2]), s)
if m:
    x1, y1, x2, y2 = map(int, m.groups())
    print(f"{(x1 + x2) // 2} {(y1 + y2) // 2}")
PY
}

shot() {
  adb exec-out screencap -p > "$OUT/$1.png"
  echo "shot $1: $(stat -c%s "$OUT/$1.png") bytes"
}

dims() {
  python3 - "$1" <<'PY'
import struct, sys
try:
    d = open(sys.argv[1], 'rb').read(33)
    w, h = struct.unpack('>II', d[16:24])
except Exception:
    w, h = 0, 0
print(f"{w}x{h}")
PY
}

dismiss_hints() {
  for _ in 1 2 3; do
    local ok
    ok=$(tap_text OK || true)
    [ -z "${ok:-}" ] && break
    echo "dismissing dialog at $ok"
    adb shell input tap $ok
    sleep 3
  done
}

dismiss_hints

# ---- portrait ----
shot 1-portrait-camera

# quick settings in portrait: this is where the tile labels were truncating
TAP=$(tap_id top_tune || true)
echo "portrait tune tap: ${TAP:-not found}"
if [ -n "${TAP:-}" ]; then adb shell input tap $TAP; sleep 4; fi
shot 2-portrait-quick-settings
adb shell input keyevent BACK
sleep 3

# selfie in portrait: tap the flip control, then confirm the app says "Switch to back camera"
flip_selfie() {
  local t
  t=$(tap_desc "Switch to front camera" || true)
  [ -z "${t:-}" ] && t=$(tap_id switch_camera || true)
  if [ -z "${t:-}" ]; then echo "flip: no control found"; return 1; fi
  echo "flip tap: $t"
  adb shell input tap $t
  sleep 5
  local back
  back=$(tap_desc "Switch to back camera" || true)
  if [ -n "${back:-}" ]; then echo "flip: front camera is live"; return 0; fi
  echo "flip: still on the back camera"
  return 1
}
if ! flip_selfie; then
  adb shell input keyevent BACK
  sleep 2
  flip_selfie || true
fi
shot 3-portrait-selfie
BACK_TAP=$(tap_desc "Switch to back camera" || true)
if [ -n "${BACK_TAP:-}" ]; then adb shell input tap $BACK_TAP; sleep 4; fi

# ---- landscape: adb emu rotate is the only thing that moves this AVD's display ----
adb shell settings put system accelerometer_rotation 0 || true
adb shell settings put system user_rotation 1 || true
adb shell wm user-rotation lock 1 >/dev/null 2>&1 || true
sleep 4
adb emu rotate 2>&1 | sed 's/^/emu: /' || true
sleep 6
adb shell am force-stop "$PKG" || true
sleep 2
adb shell am start -W -n "$ACT" >/dev/null 2>&1 || true
sleep 12
dismiss_hints
echo "display rotation: $(adb shell dumpsys display 2>/dev/null | grep -o -m1 'mCurrentOrientation=[0-9]*')"
# the temporary diagnostic patch 8 leaves in OuroLandscape.layout: the cached orientation, the
# window configuration and size, and the computed stack width. Read it back through the run log.
echo "--- OuroLandscape log ---"
adb logcat -d -s OuroLandscape | tail -20 || true
echo "--- end OuroLandscape log ---"
shot 4-landscape-camera
echo "landscape shot is $(dims "$OUT/4-landscape-camera.png") (want width > height)"

TAP=$(tap_id top_tune || true)
echo "landscape tune tap: ${TAP:-not found}"
if [ -n "${TAP:-}" ]; then adb shell input tap $TAP; sleep 4; fi
shot 5-landscape-quick-settings
adb shell input keyevent BACK
sleep 3

# crash evidence, so a dead app is obvious in the log rather than in a blank shot
echo "--- process ---"
adb shell pidof "$PKG" || echo "NOT RUNNING"
echo "--- crashes ---"
adb logcat -d -b crash | tail -40 || true
