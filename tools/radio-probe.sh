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
#   A  the bar is up, Home has finished composing, then the tap: the tab as it
#      behaves once the page is already in hand.
#   B  the same, straight after a cold start, without the extra pause.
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
  python3 /tmp/ui_texts.py "$UI"
}

# A starved emulator raises "… isn't responding" over the app. Wait it out.
dismiss_anr() {
  if ui_texts 2>/dev/null | grep -q "isn't responding"; then
    echo "dismissing an ANR dialog"
    local pos
    pos=$(python3 /tmp/ui_find.py "$UI" "Wait" || true)
    if [ -n "${pos:-}" ]; then
      # shellcheck disable=SC2086
      adb shell input tap $pos
    fi
    sleep 3
  fi
}

# Waits until one of the given texts is on screen. 3 s per try.
wait_for_text() {
  local timeout=$1
  shift
  local i want texts
  for i in $(seq 1 $((timeout / 3))); do
    dismiss_anr
    texts=$(ui_texts 2>/dev/null || true)
    for want in "$@"; do
      if printf '%s\n' "$texts" | grep -qxF "$want"; then
        return 0
      fi
    done
    sleep 3
  done
  return 1
}

# The bar's third of five clickable nodes at the foot of the window. The bar is
# drawn, so its labels are often absent from a dump, but the touch targets
# themselves are nodes.
tap_tab() {
  local idx="$1" pos
  dump_ui || return 1
  pos=$(python3 /tmp/ui_tab.py "$UI" "$idx" || true)
  [ -n "${pos:-}" ] || return 1
  echo "tapping the bar's tab $idx at $pos"
  # shellcheck disable=SC2086
  adb shell input tap $pos
}

cat > /tmp/ui_texts.py <<'PYTEXTS'
import re, sys
xml = open(sys.argv[1], encoding='utf-8', errors='replace').read()
for t in re.findall(r'text="([^"]*)"', xml):
    if t.strip():
        print(t)
PYTEXTS

cat > /tmp/ui_find.py <<'PYFIND'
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
PYFIND

cat > /tmp/ui_tab.py <<'PYTAB'
import re, sys
xml = open(sys.argv[1], encoding='utf-8', errors='replace').read()
idx = int(sys.argv[2])
h = 0
m = re.search(r'bounds="\[0,0\]\[(\d+),(\d+)\]"', xml)
if m:
    h = int(m.group(2))
rows = []
for node in re.findall(r'<node[^>]*>', xml):
    if 'clickable="true"' not in node:
        continue
    b = re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', node)
    if not b:
        continue
    x1, y1, x2, y2 = map(int, b.groups())
    if h and y1 < h * 0.8:
        continue
    rows.append((x1, y1, x2, y2))
rows.sort()
if len(rows) >= idx:
    x1, y1, x2, y2 = rows[idx - 1]
    print(f"{(x1 + x2) // 2} {(y1 + y2) // 2}")
PYTAB

echo "installing $APK (clean)"
adb uninstall "$PKG" >/dev/null 2>&1 || true
adb install -r -g "$APK" || { echo "install failed"; exit 1; }

echo "=== what an account would have left behind ==="
cat > /tmp/seed_mixes.py <<'PYSEED'
import glob, json, re, time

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
PYSEED
python3 /tmp/seed_mixes.py

cat > /tmp/bitchord_auth_plain.xml <<'XMLAUTH'
<?xml version='1.0' encoding='utf-8' standalone='yes' ?>
<map>
    <string name="cookie">SAPISID=probe0000000000; __Secure-3PAPISID=probe0000000000</string>
</map>
XMLAUTH

adb shell run-as "$PKG" mkdir -p shared_prefs files
adb shell "run-as $PKG sh -c 'cat > shared_prefs/bitchord_auth_plain.xml'" < /tmp/bitchord_auth_plain.xml
adb shell "run-as $PKG sh -c 'cat > files/mixes_v1.json'" < /tmp/mixes_v1.json
echo "seeded: $(adb shell run-as "$PKG" ls -l files/mixes_v1.json 2>&1 | tr -d '\r')"

echo "=== onboarding, driven once ==="
adb shell am start -n "$PKG/com.music.bitchord.MainActivity" >/dev/null 2>&1
if wait_for_text 240 "Next" "Skip" "Home"; then
  for step in 1 2 3 4; do
    if ui_texts 2>/dev/null | grep -qxF "Home"; then break; fi
    pos=$(python3 /tmp/ui_find.py "$UI" "Next" 2>/dev/null || true)
    [ -n "${pos:-}" ] || pos=$(python3 /tmp/ui_find.py "$UI" "Skip" 2>/dev/null || true)
    if [ -n "${pos:-}" ]; then
      # shellcheck disable=SC2086
      adb shell input tap $pos
    fi
    sleep 6
  done
  sleep 6
fi
adb exec-out screencap -p > "$OUT/after-onboarding.png" || true
echo "after onboarding: $(ui_texts 2>/dev/null | head -8 | tr '\n' '|')"

visit() {
  local phase="$1" extra="$2"
  echo "=== phase $phase: cold start, then the Radio tab ==="
  adb shell am force-stop "$PKG"
  adb logcat -c || true
  adb shell am start -n "$PKG/com.music.bitchord.MainActivity" > "$OUT/$phase-start.txt" 2>&1
  if ! wait_for_text 240 "Home" "Radio"; then
    echo "the bar never came up"
    adb exec-out screencap -p > "$OUT/$phase-nobar.png" || true
    return
  fi
  echo "bar up"
  # Home composes for the best part of a minute on this emulator; a tap into a
  # blocked main thread is dropped, so let the page finish first.
  sleep 25
  sleep "$extra"
  local attempt waited
  for attempt in 1 2 3; do
    tap_tab 3 || true
    adb exec-out screencap -p > "$OUT/$phase-tapped-$attempt.png" || true
    waited=0
    while [ "$waited" -lt 30 ]; do
      if marks | grep -q "load.radio.frame1"; then
        break
      fi
      sleep 3
      waited=$((waited + 3))
    done
    if marks | grep -q "load.radio.frame1"; then
      echo "the Radio page opened on tap $attempt"
      break
    fi
    echo "tap $attempt did not open the page; tapping again"
  done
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

visit A 8
visit B 0

echo "=== summary ==="
for phase in A B; do
  echo "--- phase $phase"
  grep -E "^load\." "$OUT/$phase-marks.txt" 2>/dev/null || echo "no load marks in $OUT/$phase-marks.txt"
done
