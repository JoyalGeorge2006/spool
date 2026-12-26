#!/usr/bin/env bash
# What the Downloads page and a downloaded track cost on a device: the tap, the
# folder read behind it, and the first sound.
#
# The page is measured with a folder the size a real listener's is, because that
# is the only case where the costs this lane fixed are visible at all: 300
# tracks, a tenth of them music videos filed under two ids. The folder and the
# record that names it are seeded before the first launch, through `run-as`, so
# the app finds them the way it finds its own.
#
# Two phases:
#
#   A  a cold start, then Library -> Downloads. The page is opened twice: the
#      second open is inside the listing's trust window, which is the reuse.
#   B  the first row is tapped, and the probe waits for sound.
#
# The marks are the app's own (OfflineMarks -> TrackLog, tag SpoolLoad):
#
#   downloads.firstdraw    tap to the page's rows being ready
#   downloads.list.scan    the folder read itself, and how many files it read
#   downloads.list.rows    how many rows came out
#   downloads.list.stats   how many file reads that took
#   downloads.list.cached  a second open answered from the listing already held
#   downloads.reload       a re-list after the record changed
#   play.items             tap to the queue being built and handed to the player
#   play.queue             how many rows that queue holds
#   play.sound             tap to the first sound
#
# Run it with the dev debug APK in apk/.
set -uo pipefail
PKG_DEFAULT=com.dev.bitchord
OUT=frames
mkdir -p "$OUT"

APK=$(ls apk/*x86_64*.apk 2>/dev/null | head -1)
[ -n "${APK:-}" ] || APK=$(ls apk/*universal*.apk 2>/dev/null | head -1)
[ -n "${APK:-}" ] || APK=$(ls apk/*.apk 2>/dev/null | head -1)
if [ -z "${APK:-}" ]; then
  echo "no APK to install in apk/"
  exit 1
fi

# The package the APK actually installs as, rather than a guess: the dev flavor
# has its own id and it has moved before.
PKG=$( (aapt dump badging "$APK" 2>/dev/null || $ANDROID_HOME/build-tools/*/aapt dump badging "$APK" 2>/dev/null) \
  | sed -n "s/^package: name='\([^']*\)'.*/\1/p" | head -1)
PKG=${PKG:-$PKG_DEFAULT}
echo "package: $PKG"

TRACKS=${TRACKS:-300}

# Marks land in logcat on a debug build (TrackLog.echo) and, where the app also
# writes its diagnostics file, there. Read both: either alone is enough.
marks() {
  adb logcat -d -s SpoolLoad:I 2>/dev/null | tr -d '\r' | sed -n 's/.*SpoolLoad[^:]*: //p'
  adb shell cat "/sdcard/Android/data/$PKG/files/diag/startup.txt" 2>/dev/null | tr -d '\r'
}

echo "installing $APK (clean)"
adb uninstall "$PKG" >/dev/null 2>&1 || true
adb install -r -g "$APK" || { echo "install failed"; exit 1; }

echo "=== seeding $TRACKS downloads and the record that names them ==="
python3 - "$PKG" "$TRACKS" <<'PY' > /tmp/seed.sh
import json, sys

pkg, count = sys.argv[1], int(sys.argv[2])
folder = f"/data/user/0/{pkg}/files/downloads"
saved, metadata, writes = {}, {}, []
for i in range(count):
    vid = "vid%08d" % i
    name = "Artist %d - Title %d.m4a" % (i % 40, i)
    uri = f"file://{folder}/{name}"
    saved[vid] = uri
    metadata[vid] = {
        "videoId": vid,
        "title": "Title %d" % i,
        "artist": "Artist %d" % (i % 40),
        "thumbnailUrl": "https://lh3.googleusercontent.com/abc123=w544-h544-l90-rj",
        "durationText": "3:45",
        "albumName": "An Album Name",
        "uri": uri,
        "downloadFormat": "AAC - 256 kbps",
        "dateAddedSeconds": 1700000000 + i,
    }
    # A tenth of the folder is a music video filed under two ids.
    if i % 10 == 0:
        alias = vid + "-video"
        saved[alias] = uri
        metadata[alias] = dict(metadata[vid], videoId=alias)
    writes.append(name)

with open("/tmp/seed_names.txt", "w", encoding="utf-8") as handle:
    handle.write("\n".join(writes))

prefs = (
    "<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n<map>\n"
    '    <string name="downloaded_tracks">%s</string>\n'
    '    <string name="downloaded_tracks_metadata">%s</string>\n'
    "</map>\n"
) % (
    json.dumps(saved).replace("&", "&amp;").replace("<", "&lt;"),
    json.dumps(metadata).replace("&", "&amp;").replace("<", "&lt;"),
)
open("/tmp/bitchord_settings.xml", "w", encoding="utf-8").write(prefs)
print(f"echo seeded record: {len(metadata)} ids, {len(prefs)} bytes")
PY

adb shell run-as "$PKG" mkdir -p files/downloads shared_prefs
# The files themselves: the page reads them for existence and a timestamp, not
# for audio, so a few bytes each is the honest size for this measurement. One
# shell for the lot — a round trip per file would take longer than the page.
python3 - <<'SEED'
names = open("/tmp/seed_names.txt", encoding="utf-8").read().split("\n")
lines = ["cd files/downloads || exit 1"]
for name in names:
    if name:
        lines.append("printf x > '%s'" % name)
open("/tmp/seed_files.sh", "w", encoding="utf-8").write("\n".join(lines) + "\n")
SEED
adb shell "run-as $PKG sh -s" < /tmp/seed_files.sh
adb shell "run-as $PKG sh -c 'cat > shared_prefs/bitchord_settings.xml'" < /tmp/bitchord_settings.xml
echo "seeded: $(adb shell run-as "$PKG" ls files/downloads 2>/dev/null | wc -l) files"
echo "record: $(adb shell run-as "$PKG" ls -l shared_prefs/bitchord_settings.xml 2>&1 | tr -d '\r')"

echo "=== cold start ==="
adb logcat -c >/dev/null 2>&1 || true
adb shell am start -W -n "$PKG/com.music.bitchord.MainActivity" > "$OUT/first-start.txt" 2>&1
sleep 12
# Onboarding, if this install shows it: three taps past name, languages and
# artists, then back out of the picker it leaves open.
for _ in 1 2 3; do
  adb shell input tap 160 590 || true
  sleep 4
done
adb shell input keyevent 4 >/dev/null 2>&1 || true
sleep 3
adb exec-out screencap -p > "$OUT/after-onboarding.png" || true

# A tap at the centre of the node whose text matches, read off the live window
# rather than guessed.
tap_text() {
  local wanted="$1" fallback_x="$2" fallback_y="$3"
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
  adb pull /sdcard/ui.xml "$OUT/ui.xml" >/dev/null 2>&1
  local point
  point=$(python3 - "$OUT/ui.xml" "$wanted" <<'PY'
import re, sys
try:
    xml = open(sys.argv[1], encoding='utf-8', errors='replace').read()
except OSError:
    sys.exit(0)
wanted = sys.argv[2]
for node in re.findall(r'<node[^>]*>', xml):
    text = re.search(r'text="([^"]*)"', node)
    desc = re.search(r'content-desc="([^"]*)"', node)
    label = (text.group(1) if text else "") + " " + (desc.group(1) if desc else "")
    if wanted.lower() not in label.lower():
        continue
    m = re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', node)
    if m:
        x1, y1, x2, y2 = map(int, m.groups())
        print(f"{(x1 + x2) // 2} {(y1 + y2) // 2}")
        break
PY
)
  if [ -n "$point" ]; then
    echo "tap '$wanted' at $point"
    adb shell input tap $point
  else
    echo "no node for '$wanted'; tapping $fallback_x,$fallback_y"
    adb shell input tap "$fallback_x" "$fallback_y"
  fi
}

echo "=== A: Library -> Downloads, twice ==="
tap_text "Library" 540 2100
sleep 4
adb exec-out screencap -p > "$OUT/library.png" || true
tap_text "Downloads" 540 700
sleep 6
adb exec-out screencap -p > "$OUT/downloads.png" || true
marks > "$OUT/marks-open-1.txt"
echo "--- first open"; cat "$OUT/marks-open-1.txt"

adb shell input keyevent 4 >/dev/null 2>&1 || true
sleep 2
tap_text "Downloads" 540 700
sleep 5
adb exec-out screencap -p > "$OUT/downloads-again.png" || true
marks > "$OUT/marks-open-2.txt"
echo "--- second open (inside the trust window)"; cat "$OUT/marks-open-2.txt"

echo "=== B: tap the first row and wait for sound ==="
adb logcat -c >/dev/null 2>&1 || true
# The first row under the header: a third of the way down, left of centre, clear
# of the cover and the menu.
adb shell input tap 480 1050
sleep 10
adb exec-out screencap -p > "$OUT/playing.png" || true
marks > "$OUT/marks-play.txt"
echo "--- play"; cat "$OUT/marks-play.txt"

echo "=== what the probe has to have seen ==="
fails=0
for label in downloads.list.stats downloads.firstdraw play.items play.sound; do
  if grep -q "$label=" "$OUT/marks-open-1.txt" "$OUT/marks-open-2.txt" "$OUT/marks-play.txt"; then
    echo "ok   $label"
  else
    echo "MISS $label"
    fails=$((fails + 1))
  fi
done
# A probe that measured nothing is a red job, not a quiet one.
if [ "$fails" -ne 0 ]; then
  echo "the probe did not see $fails of its marks; see $OUT"
  exit 1
fi
echo "all marks seen"
