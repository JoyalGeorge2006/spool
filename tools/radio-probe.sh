#!/usr/bin/env bash
# What the Radio tab costs on a device: the tap, the first station tile, the
# first cover — and whether the page came from the stored copy or the network.
#
# The Radio page is account-only, so the probe stands in for an account: a
# signed-in marker in the app's own preferences (a cookie carrying an API sid,
# which is all AuthStore checks) and a stored Radio page in the app's files
# directory, both written before the first launch. The browse that follows is
# refused by YouTube — which is the case worth measuring, because a page
# already on screen must survive a request that does not land.
#
# Everything here waits for the app rather than sleeping a fixed time: the
# emulator this runs on is software-rendered and takes the best part of a
# minute to put a debug build's first screen up, and a probe that assumes
# otherwise measures the emulator, not the app.
#
#   A  the bar is up, then a pause long enough for the prefetch to have landed,
#      then the tap: the tab as it behaves once the page is already in hand.
#   B  the tap as soon as the bar is up: the stored copy being painted.
#
# Run it with the dev debug APK in apk/.
set -uo pipefail
PKG=app.spool.music.dev
OUT=frames
UI=/tmp/ui.xml
mkdir -p "$OUT"

APK=$(ls apk/*x86_64*.apk 2>/dev/null | head -1)
[ -n "${APK:-}" ] || APK=$(ls apk/*universal*.apk 2>/dev/null | head -1)
[ -n "${APK:-}" ] || APK=$(ls apk/*.apk 2>/dev/null | head -1)
if [ -z "${APK:-}" ]; then
  echo "no APK to install in apk/"
  exit 1
fi

# The app writes its load marks to its own external files directory, which the
# shell user can read: no root, and the same path on any device.
marks() {
  adb shell cat "/sdcard/Android/data/$PKG/files/diag/startup.txt" 2>/dev/null | tr -d '\r'
}

dump_ui() {
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
  adb pull /sdcard/ui.xml "$UI" >/dev/null 2>&1
  [ -s "$UI" ]
}

ui_texts() {
  dump_ui || return 1
  python3 - "$UI" <<'PY'
import re, sys
xml = open(sys.argv[1], encoding='utf-8', errors='replace').read()
for t in re.findall(r'text="([^"]*)"', xml):
    if t.strip():
        print(t)
PY
}

# The centre of the node whose text is exactly $1, if the window has one.
tap_text() {
  dump_ui || return 1
  local pos
  pos=$(python3 - "$UI" "$1" <<'PY'
import re, sys
xml = open(sys.argv[1], encoding='utf-8', errors='replace').read()
want = sys.argv[2]
for node in re.findall(r'<node[^>]*>', xml):
    m = re.search(r'text="([^"]*)"', node)
    if not m or m.group(1) != want:
        continue
    b = re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', node)
    if b:
        x1, y1, x2, y2 = map(int, b.groups())
        print(f"{(x1 + x2) // 2} {(y1 + y2) // 2}")
        break
PY
)
  [ -n "${pos:-}" ] || return 1
  # shellcheck disable=SC2086
  adb shell input tap $pos
}

# A starved emulator raises "… isn't responding" over the app. Wait it out.
dismiss_anr() {
  if ui_texts 2>/dev/null | grep -q "isn't responding"; then
    echo "dismissing an ANR dialog"
    tap_text "Wait" || true
    sleep 3
  fi
}

# Waits until one of the given texts is on screen. 3 s per try.
wait_for_text() {
  local timeout=$1
  shift
  local i
  for i in $(seq 1 $((timeout / 3))); do
    dismiss_anr
    local texts
    texts=$(ui_texts 2>/dev/null || true)
    local want
    for want in "$@"; do
      if printf '%s\n' "$texts" | grep -qxF "$want"; then
        return 0
      fi
    done
    sleep 3
  done
  return 1
}

# The bar's middle tab: five across, at the foot of the window.
fallback_tap() {
  local size w h
  size=$(adb shell wm size 2>/dev/null | tr -d '\r' | awk -F'[: ]+' '{print $NF}')
  w=${size%x*}
  h=${size#*x}
  case "$w$h" in
    ''|*[!0-9]*) w=320; h=640 ;;
  esac
  echo "$((w / 2)) $((h * 95 / 100))"
}

echo "installing $APK (clean)"
adb uninstall "$PKG" >/dev/null 2>&1 || true
adb install -r -g "$APK" || { echo "install failed"; exit 1; }

echo "=== what an account would have left behind ==="
# A page the size a real account's is, with real cover URLs taken from the
# repository's own captured Home page, so the covers actually load.
python3 - <<'PY'
import json, re, time

import glob
urls = []
for path in sorted(glob.glob('web/fixtures/innertube/*.json')):
    raw = open(path, encoding='utf-8').read()
    for u in re.findall(r'https://(?:lh3|yt3)[^"\\ ]+', raw):
        if u not in urls and ('googleusercontent.com' in u or 'ytimg.com' in u):
            urls.append(u)
mixes = []
for i, u in enumerate(urls[:60]):
    mixes.append({
        "item": {
            "title": f"Mix number {i + 1}",
            "subtitle": "from your top artists",
            "thumbnailUrl": u,
            "videoId": None,
            "browseId": f"VLPL{i:04d}",
            "isVideo": False,
        },
        "englishTitle": f"Mix number {i + 1}",
    })
with open('/tmp/mixes_v1.json', 'w', encoding='utf-8') as f:
    json.dump({"listener": None, "at": int(time.time() * 1000), "mixes": mixes}, f)
print(f"seed page: {len(mixes)} mixes, {len(open('/tmp/mixes_v1.json').read())} bytes")
PY

cat > /tmp/bitchord_auth_plain.xml <<'XML'
<?xml version='1.0' encoding='utf-8' standalone='yes' ?>
<map>
    <string name="cookie">SAPISID=probe0000000000; __Secure-3PAPISID=probe0000000000</string>
</map>
XML

adb shell run-as "$PKG" mkdir -p shared_prefs files
adb shell "run-as $PKG sh -c 'cat > shared_prefs/bitchord_auth_plain.xml'" < /tmp/bitchord_auth_plain.xml
adb shell "run-as $PKG sh -c 'cat > files/mixes_v1.json'" < /tmp/mixes_v1.json
echo "seeded: $(adb shell run-as "$PKG" ls -l files/mixes_v1.json 2>&1 | tr -d '\r')"

echo "=== onboarding, driven once ==="
adb shell am start -n "$PKG/com.music.bitchord.MainActivity" >/dev/null 2>&1
if wait_for_text 240 "Next" "Skip" "Home"; then
  for step in 1 2 3 4; do
    if ui_texts 2>/dev/null | grep -qxF "Home"; then break; fi
    tap_text "Next" || tap_text "Skip" || true
    sleep 6
  done
  # The last screen offers only Skip once the account step is reached.
  tap_text "Skip" || true
  sleep 6
fi
adb exec-out screencap -p > "$OUT/after-onboarding.png" || true
echo "after onboarding: $(ui_texts 2>/dev/null | head -8 | tr '\n' '|')"

visit() {
  local phase="$1" settle="$2"
  echo "=== phase $phase: cold start, then the Radio tab ($settle) ==="
  adb shell am force-stop "$PKG"
  adb logcat -c || true
  adb shell am start -n "$PKG/com.music.bitchord.MainActivity" > "$OUT/$phase-start.txt" 2>&1
  if ! wait_for_text 240 "Home" "Radio"; then
    echo "the bar never came up"
    adb exec-out screencap -p > "$OUT/$phase-nobar.png" || true
    return
  fi
  echo "bar up"
  if [ "$settle" = "prefetch" ]; then
    # Long enough for the prefetch to have finished on this emulator.
    sleep 12
  fi
  if ! tap_text "Radio"; then
    # The bar is drawn, not composed of text nodes, so the label is often not
    # in the dump at all: tap the middle tab of five, just above the bottom.
    local pos
    pos=$(fallback_tap)
    echo "no Radio label in the dump; tapping the middle tab at $pos"
    # shellcheck disable=SC2086
    adb shell input tap $pos || true
  fi
  echo "tapped Radio"
  adb exec-out screencap -p > "$OUT/$phase-tapped.png" || true
  local i
  for i in $(seq 1 12); do
    if marks | grep -q "load.radio.tile1"; then break; fi
    sleep 3
  done
  # The page's marks are written to the file nine seconds after the tap.
  sleep 12
  marks > "$OUT/$phase-marks.txt" 2>&1
  adb exec-out screencap -p > "$OUT/$phase-radio.png" || true
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
  adb pull /sdcard/ui.xml "$OUT/$phase-ui.xml" >/dev/null 2>&1
  adb logcat -d 2>/dev/null | grep -iE "SpoolLoad|radio|mixedForYou" > "$OUT/$phase-logcat.txt" || true
  echo "phase $phase: $(grep -cE 'load.radio' "$OUT/$phase-marks.txt" 2>/dev/null) radio marks"
}

visit A prefetch
visit B straight

echo "=== summary ==="
for phase in A B; do
  echo "--- phase $phase"
  grep -E "^load\." "$OUT/$phase-marks.txt" 2>/dev/null || echo "no load marks in $OUT/$phase-marks.txt"
done
