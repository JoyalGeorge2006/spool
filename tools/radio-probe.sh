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
# Two phases, because the two ways into the tab are different:
#
#   A  a cold start, nine seconds of it, then the tap. The prefetch has had its
#      chance: this is the tab as it behaves once the page is already in hand.
#   B  the tap two seconds after a cold start, before the prefetch can have
#      finished: this is the stored copy being painted from disk.
#
# Run it with the dev debug APK in apk/.
set -uo pipefail
PKG=app.spool.music.dev
OUT=frames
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

echo "installing $APK (clean)"
adb uninstall "$PKG" >/dev/null 2>&1 || true
adb install -r -g "$APK" || { echo "install failed"; exit 1; }

echo "=== what an account would have left behind ==="
# A page the size a real account's is, with real cover URLs taken from the
# repository's own captured Home page, so the covers actually load.
python3 - <<'PY'
import json, re, time

raw = open('web/fixtures/innertube/browse-home.json', encoding='utf-8').read()
urls = []
for u in re.findall(r'https://lh3\.googleusercontent\.com/[^"\\]+', raw):
    if u not in urls:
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
adb shell am start -W -n "$PKG/com.music.bitchord.MainActivity" > "$OUT/first-start.txt" 2>&1
sleep 12
for tap in 1 2 3; do
  adb shell input tap 160 590 || true
  sleep 5
done
adb shell input keyevent 4 >/dev/null 2>&1 || true
sleep 3
adb exec-out screencap -p > "$OUT/after-onboarding.png" || true

# Where the Radio tab is, read off the live window rather than guessed: the
# bar's five labels are the only text on it.
radio_tap() {
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
  adb pull /sdcard/ui.xml "$OUT/ui.xml" >/dev/null 2>&1
  python3 - "$OUT/ui.xml" <<'PY'
import re, sys
try:
    xml = open(sys.argv[1], encoding='utf-8', errors='replace').read()
except OSError:
    sys.exit(0)
for node in re.findall(r'<node[^>]*>', xml):
    if 'text="Radio"' not in node and 'content-desc="Radio"' not in node:
        continue
    m = re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', node)
    if m:
        x1, y1, x2, y2 = map(int, m.groups())
        print(f"{(x1 + x2) // 2} {(y1 + y2) // 2}")
        break
PY
}

# The bar's middle tab, for a dump that did not come back with the labels.
fallback_tap() {
  local size w h
  size=$(adb shell wm size 2>/dev/null | tr -d '\r' | awk -F'[: ]+' '{print $NF}')
  w=${size%x*}
  h=${size#*x}
  case "$w$h" in
    ''|*[!0-9]*) w=320; h=640 ;;
  esac
  echo "$((w / 2)) $((h * 96 / 100))"
}

visit() {
  local phase="$1" wait_s="$2"
  echo "=== phase $phase: cold start, tap the Radio tab after ${wait_s}s ==="
  adb shell am force-stop "$PKG"
  adb logcat -c || true
  adb shell am start -W -n "$PKG/com.music.bitchord.MainActivity" > "$OUT/$phase-start.txt" 2>&1
  cat "$OUT/$phase-start.txt"
  sleep "$wait_s"
  local pos
  pos=$(radio_tap)
  if [ -z "${pos:-}" ]; then
    pos=$(fallback_tap)
    echo "no Radio label in the dump; tapping the bar's middle tab at $pos"
  else
    echo "Radio label at $pos"
  fi
  # shellcheck disable=SC2086
  adb shell input tap $pos || true
  adb exec-out screencap -p > "$OUT/$phase-tapped.png" || true
  # The page's own marks are written nine seconds after the tap.
  sleep 14
  marks > "$OUT/$phase-marks.txt" 2>&1
  adb exec-out screencap -p > "$OUT/$phase-radio.png" || true
  adb logcat -d 2>/dev/null | grep -iE "SpoolLoad|radio|mixedForYou" > "$OUT/$phase-logcat.txt" || true
}

visit A 9
visit B 2

echo "=== summary ==="
for phase in A B; do
  echo "--- phase $phase"
  grep -E "^(load\.)?(radio|first\.frame|home\.firstdraw)" "$OUT/$phase-marks.txt" 2>/dev/null || echo "no radio marks in $OUT/$phase-marks.txt"
  head -20 "$OUT/$phase-marks.txt" 2>/dev/null
done
