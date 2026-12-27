#!/bin/bash
# Proves the saved-row skip path on a device, without an account.
#
# Top Picks builds nothing when signed out, so there is no row to skip on a
# signed-out launch. This seeds the row the app would have saved (the signed-out
# identity is null, so the row is saved under null) and then launches Home and
# counts what the launch asks for. A launch that paints the saved row asks for
# no artist page at all, which is what the fix is for.
#
# It proves the mechanism, not a signed-in row: the picks in the file are
# synthetic, only the skip path is real.
set -uo pipefail
OUT=${OUT:-proof}; mkdir -p "$OUT"
PKG=app.spool.music.dev
ACT=$PKG/com.music.bitchord.MainActivity
SER=${SER:-emulator-5554}
ADB="adb -s $SER"
LOG=$OUT/top-picks-seeded.log
note() { echo "$*" | tee -a "$LOG"; }

NOW_MS=$(($(date +%s) * 1000))
SEED=/tmp/top_picks_seed.json
cat > "$SEED" <<JSON
{"listener":null,"day":"seeded","version":2,"at":$NOW_MS,"photos":{},
 "picks":[
  {"kind":"DAILY","title":"Seeded Daily","subtitle":"a mix of today","images":["https://yt3.googleusercontent.com/seed1=w480-h480-l90-rj"]},
  {"kind":"LATEST_RELEASE","title":"Seeded Album","subtitle":"Seeded Artist • 2026","artistName":"Seeded Artist","browseId":"MPREb_seeded","images":["https://yt3.googleusercontent.com/seed2=w480-h480-l90-rj"]},
  {"kind":"PERSONAL_STATION","title":"Seeded Station"},
  {"kind":"MOOD","title":"Seeded Mood"},
  {"kind":"MOOD","title":"Seeded Mood Two"},
  {"kind":"MOOD","title":"Seeded Mood Three"},
  {"kind":"ARTIST_AND_SIMILAR","title":"Seeded Similar","artistName":"Seeded Artist"},
  {"kind":"FEATURED_ARTIST","title":"Seeded Featured","artistName":"Seeded Artist"},
  {"kind":"MOOD","title":"Seeded Mood Four"}
 ]}
JSON

$ADB shell am force-stop $PKG >/dev/null 2>&1; sleep 2
$ADB shell "run-as $PKG sh -c 'mkdir -p files; cat > files/top_picks_v5.json'" < "$SEED" || {
  note "SEED-FAILED: could not write the row"; exit 1; }
size=$($ADB shell "run-as $PKG sh -c 'wc -c < files/top_picks_v5.json'" | tr -d '\r')
note "seeded a saved row: $size bytes"
$ADB logcat -c >/dev/null 2>&1 || true

$ADB shell "log -t PERFMARK 'BEGIN-top-picks-seeded'" >/dev/null 2>&1
$ADB shell am start -n $ACT >/dev/null 2>&1
sleep 20
$ADB exec-out screencap -p > "$OUT/top-picks-seeded.png" 2>/dev/null
$ADB shell uiautomator dump /sdcard/s.xml >/dev/null 2>&1
$ADB exec-out cat /sdcard/s.xml > "$OUT/top-picks-seeded.xml" 2>/dev/null
$ADB shell "log -t PERFMARK 'END-top-picks-seeded'" >/dev/null 2>&1

$ADB logcat -d > "$OUT/logcat-top-picks-seeded.txt" 2>/dev/null || true
python3 - "$OUT/logcat-top-picks-seeded.txt" "$OUT/top-picks-seeded.xml" <<'PY'
import re, sys
log = open(sys.argv[1], encoding='utf-8', errors='replace').read().splitlines()
inside = False
window = []
for line in log:
    if 'BEGIN-top-picks-seeded' in line:
        inside = True; continue
    if 'END-top-picks-seeded' in line:
        inside = False; continue
    if inside:
        window.append(line)
artist = [l for l in window if 'artistLanding:' in l]
build = [l for l in window if 'topPicks:' in l]
painted = 'Seeded Album' in open(sys.argv[2], encoding='utf-8', errors='replace').read()
print('TOP-PICKS-SEEDED artistLanding requests in the window:', len(artist))
print('TOP-PICKS-SEEDED build log lines:', build[:2] if build else 'none (the build was skipped)')
print('TOP-PICKS-SEEDED the seeded row is on screen:', painted)
PY
