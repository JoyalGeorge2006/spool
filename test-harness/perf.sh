#!/bin/bash
# Spool request counter: walks the app one screen at a time and counts the
# YouTube Music requests each screen actually makes, read out of logcat.
#
# Every request the app makes goes through YtMusicRepository.call(label), which
# logs "<label> ok" or "<label> failed: ..." under the BitChord tag on a debug
# build. That makes logcat the request ledger: nothing to instrument, nothing
# to guess.
#
# Each screen is bracketed by two PERFMARK log lines, so a request that lands
# while the next screen is settling is still attributed to the screen that
# asked for it. The screen's own dump and screenshot are kept so the count can
# be checked against what was actually on screen.
set -uo pipefail
OUT=${OUT:-proof}; mkdir -p "$OUT"
PKG=${PKG:-app.spool.music.dev}
ACT=$PKG/com.music.bitchord.MainActivity
SER=${SER:-emulator-5554}
ADB="adb -s $SER"

note() { echo "$*" | tee -a "$OUT/perf.log"; }
# Markers are one token on purpose: `adb shell log -t TAG "BEGIN x"` is re-split
# by the device shell, and the second word was being read back as the screen name.
mark() { $ADB shell "log -t PERFMARK 'BEGIN-$1'" >/dev/null 2>&1; }
endmark() { $ADB shell "log -t PERFMARK 'END-$1'" >/dev/null 2>&1; }
shot() { $ADB exec-out screencap -p > "$OUT/$1.png" 2>/dev/null; }
pull_dump() {
  $ADB shell uiautomator dump /sdcard/w.xml >/dev/null 2>&1
  $ADB exec-out cat /sdcard/w.xml > "$OUT/$1.xml" 2>/dev/null
}
firsttext() { grep -o 'text="[^"]*"' "$OUT/$1.xml" 2>/dev/null | sed 's/text="//;s/"$//' | grep -v '^$' | head -6 | tr '\n' '|'; }

# Centre of the first node whose text or content-desc contains $1 (case-insensitive).
tap_text() {
  pull_dump tapctx
  local xy
  xy=$(python3 - "$OUT/tapctx.xml" "$1" <<'PYEOF'
import re, sys
x = open(sys.argv[1], encoding='utf-8', errors='replace').read()
want = sys.argv[2].lower()
best = None
for m in re.finditer(r'<node[^>]*>', x):
    t = m.group(0)
    b = re.search(r'bounds="\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]"', t)
    if not b:
        continue
    lab = re.search(r'text="([^"]*)"', t)
    lab = lab.group(1) if lab else ''
    desc = re.search(r'content-desc="([^"]*)"', t)
    desc = desc.group(1) if desc else ''
    hay = (lab + ' ' + desc).lower()
    if want in hay:
        x1, y1, x2, y2 = map(int, b.groups())
        if x2 > x1 and y2 > y1:
            best = ((x1 + x2) // 2, (y1 + y2) // 2, lab or desc)
            break
if best:
    print(best[0], best[1])
PYEOF
)
  [ -n "$xy" ] || return 1
  $ADB shell input tap $xy >/dev/null 2>&1
  return 0
}

# Nth node that looks like a result row (a clickable node at least 150px tall,
# below the search field), tapped by centre.
tap_row() {
  pull_dump tapctx
  local xy
  xy=$(python3 - "$OUT/tapctx.xml" "$1" <<'PYEOF'
import re, sys
x = open(sys.argv[1], encoding='utf-8', errors='replace').read()
want = int(sys.argv[2])
rows = []
for m in re.finditer(r'<node[^>]*>', x):
    t = m.group(0)
    if 'clickable="true"' not in t:
        continue
    b = re.search(r'bounds="\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]"', t)
    if not b:
        continue
    x1, y1, x2, y2 = map(int, b.groups())
    if x2 <= x1 or y2 <= y1:
        continue
    if (y2 - y1) < 100 or y1 < 420:
        continue
    lab = re.search(r'text="([^"]*)"', t)
    if not lab or not lab.group(1).strip():
        continue
    rows.append(((x1 + x2) // 2, (y1 + y2) // 2))
rows.sort(key=lambda p: p[1])
if len(rows) >= want:
    print(rows[want - 1][0], rows[want - 1][1])
PYEOF
)
  [ -n "$xy" ] || return 1
  $ADB shell input tap $xy >/dev/null 2>&1
  return 0
}

# $1 screen name, $2 settle seconds. Closes the bracket and records what is on screen.
finish() {
  sleep "${2:-8}"
  clear_update_dialog || true
  endmark "$1"
  pull_dump "$1"
  shot "$1"
  note "== screen $1: $(firsttext "$1")"
  note "== focus $1: $($ADB shell dumpsys window 2>/dev/null | grep -m1 mCurrentFocus | tr -d '\r')"
}

# The app's own update notice ("bitchord 1.12 is available to download") sat
# over the whole UI in one run and every tap went to it instead of the page
# underneath. Cleared before anything is measured.
clear_update_dialog() {
  local hit
  for label in "Later" "Remind Me Later" "Not now" "Close"; do
    if tap_text "$label"; then note "cleared the update notice ($label)"; sleep 2; return 0; fi
  done
  return 1
}

skip_onboarding() {
  $ADB shell am force-stop $PKG >/dev/null 2>&1
  printf '%s' '<?xml version="1.0" encoding="utf-8" standalone="yes" ?><map><boolean name="onboarding_complete" value="true" /></map>' \
    | $ADB shell "run-as $PKG sh -c 'mkdir -p shared_prefs; cat > shared_prefs/bitchord_settings.xml'" >/dev/null 2>&1
}
# Same as boot_app, but screenshots what the app looks like while its covers are
# still in flight, before the settle window.
boot_app_early() {
  $ADB shell am force-stop $PKG >/dev/null 2>&1; sleep 2
  $ADB shell am start -n $ACT >/dev/null 2>&1
  sleep 2
  shot "$1"
  note "== early $1: $(date +%H:%M:%S) (2s after launch)"
  sleep 10
  clear_update_dialog || true
}
boot_app() {
  $ADB shell am force-stop $PKG >/dev/null 2>&1; sleep 2
  $ADB shell am start -n $ACT >/dev/null 2>&1
  sleep 12
  clear_update_dialog || true
}

skip_onboarding
$ADB logcat -c >/dev/null 2>&1 || true

# 0. Optional throttling, so a slow connection can be reproduced exactly.
THROTTLE=${PERF_THROTTLE:-0}
if [ "$THROTTLE" = "1" ]; then
  if $ADB emu network speed gsm >/dev/null 2>&1 && $ADB emu network delay gprs >/dev/null 2>&1; then
    note "== throttled: network speed gsm, delay gprs"
  else
    note "== THROTTLE FAILED: adb emu refused; this run is unthrottled"
  fi
else
  note "== unthrottled control run"
fi

# 1. Home, cold start.
mark "home"
boot_app_early home-early
finish home 30

# 2. Explore.
mark "explore"
tap_text "Explore" && note "tapped Explore"
finish explore 35

# 2b. Explore after a cold start: whatever the grid resolved last time should
# come back off disk, not off the network.
boot_app
sleep 30
mark "explore-cold"
tap_text "Explore" && note "tapped Explore after a cold start"
finish explore-cold 35

# 3. Search, typing.
mark "search-type"
tap_text "Search" && note "tapped Search"
sleep 4
tap_text "Search millions of songs" >/dev/null 2>&1 || tap_text "Search songs" >/dev/null 2>&1 || true
sleep 2
$ADB shell input text "lofi" >/dev/null 2>&1
finish search-type 12

# 4. Search, submitted.
mark "search-results"
$ADB shell input keyevent 66 >/dev/null 2>&1
finish search-results 18

# 5. Album (or whatever the first result is).
mark "result-1"
tap_row 1 && note "tapped result 1"
finish result-1 18

# 6. Second result page, reached from the results list.
mark "result-2"
$ADB shell input keyevent 4 >/dev/null 2>&1; sleep 3
tap_row 2 && note "tapped result 2"
finish result-2 18

# 7. A song inside that page: player.
mark "player"
tap_row 1 && note "tapped a track"
finish player 20

# 8. Queue, from the player.
mark "queue"
tap_text "Queue" && note "tapped Queue"
finish queue 12

# 9. Library (signed out: the sign-in wall).
mark "library"
$ADB shell input keyevent 4 >/dev/null 2>&1; sleep 1
$ADB shell input keyevent 4 >/dev/null 2>&1; sleep 1
$ADB shell input keyevent 4 >/dev/null 2>&1; sleep 2
tap_text "Library" && note "tapped Library"
finish library 15

# 10. Settings, then the Downloads row.
mark "settings"
tap_text "Settings" >/dev/null 2>&1 || tap_text "Profile" >/dev/null 2>&1 || true
finish settings 12

$ADB logcat -d -v brief > "$OUT/logcat.txt" 2>/dev/null || true
python3 - "$OUT" <<'PYEOF'
import re, sys, collections, json
out = sys.argv[1]
lines = open(out + '/logcat.txt', encoding='utf-8', errors='replace').read().splitlines()
screen = None
per = collections.OrderedDict()
order = []
for ln in lines:
    if 'PERFMARK' in ln:
        m = re.search(r'BEGIN-(?:BEGIN )?(\S+)', ln)
        if m:
            screen = m.group(1)
            if screen not in per:
                per[screen] = collections.Counter()
                order.append(screen)
        continue
    if screen is None:
        continue
    # D/BitChord( 1234): home ok   /   home:recent failed: ...
    m = re.search(r'[DIWE]/BitChord\s*\(\s*\d+\):\s*(.+)$', ln)
    if not m:
        continue
    body = m.group(1).strip()
    mm = re.match(r'(.+?)\s+(ok|failed:.*)$', body)
    if not mm:
        continue
    label = mm.group(1).strip()
    per[screen][label] += 1

summary = []
print('%-16s %6s  %s' % ('SCREEN', 'REQS', 'BREAKDOWN'))
for name in order:
    c = per[name]
    total = sum(c.values())
    parts = ', '.join('%s x%d' % (k, v) for k, v in sorted(c.items(), key=lambda kv: (-kv[1], kv[0])))
    print('%-16s %6d  %s' % (name, total, parts))
    summary.append({'screen': name, 'requests': total, 'by_label': dict(c)})
json.dump(summary, open(out + '/counts.json', 'w'), indent=1)
PYEOF
note "COUNTS-DONE"
