log() { echo "[ouro-shots] $*"; }

bad() { echo "[ouro-shots] !! $*"; }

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

clear_anr() {
  local hit
  hit=$(tap_text "Wait" || true)
  if [ -n "$hit" ]; then
    log "clearing an ANR dialog (Wait) at $hit"
    adb shell input tap $hit
    sleep 3
  fi
}

anr_dialog() {
  adb shell dumpsys window 2>/dev/null | grep -qi "isn't responding\|Application Not Responding"
}

restart_app_if_anr() {
  if anr_dialog; then
    bad "the app has an ANR dialog: restarting it before continuing"
    adb shell input keyevent BACK >/dev/null 2>&1 || true
    start_app
    return 0
  fi
  return 1
}

in_app() {
  adb shell dumpsys window 2>/dev/null | grep -E 'mCurrentFocus|mFocusedApp' | grep -q "$PKG"
}

shot() {
  local f="$OUT/$1.png"
  clear_anr
  if ! in_app; then
    bad "shot $1: the app is not in front ($(adb shell dumpsys window 2>/dev/null | grep -m1 mCurrentFocus | tr -s ' '))"
  fi
  if adb exec-out screencap -p > "$f" 2>/dev/null && [ -s "$f" ]; then
    log "shot $1: $(dims "$f") $(stat -c%s "$f") bytes"
  else
    bad "screencap failed for $1"
    rm -f "$f"
  fi
}

ui_dump() {
  # uiautomator is flaky on a device that is drawing a camera preview: it fails with "null root node returned by
  # UiTestAutomationBridge" and writes nothing. Retry inside the helper so every caller gets the same patience, and keep its own
  # output so a failure says why.
  local attempt out
  for attempt in 1 2 3; do
    out=$(adb shell uiautomator dump /sdcard/ui.xml 2>&1) || true
    case "$out" in
      *dumped*|*"UI hierchary dumped"*)
        if adb pull /sdcard/ui.xml /tmp/ui.xml >/dev/null 2>&1 && [ -s /tmp/ui.xml ]; then
          return 0
        fi
        log "uiautomator dump: wrote nothing usable (attempt $attempt)";;
      *) log "uiautomator dump said: ${out:-nothing} (attempt $attempt)";;
    esac
    sleep 2
  done
  return 1
}

tap_any() {
  ui_dump || return 1
  local xy
  xy=$(python3 - /tmp/ui.xml "$1" "$2" <<'PY'
import re, sys, xml.etree.ElementTree as ET
path, kind, val = sys.argv[1], sys.argv[2], sys.argv[3]
try:
    root = ET.parse(path).getroot()
except Exception:
    sys.exit(0)
parent = {c: p for p in root.iter() for c in p}
def centre(n):
    m = re.match(r'\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]', n.get('bounds') or '')
    if not m:
        return None
    x1, y1, x2, y2 = map(int, m.groups())
    if x2 <= x1 or y2 <= y1:
        return None
    return ((x1 + x2) // 2, (y1 + y2) // 2)
def hit(n):
    if kind == 'text':
        return (n.get('text') or '') == val
    if kind == 'desc':
        return (n.get('content-desc') or '') == val
    return (n.get('resource-id') or '').endswith(val)
for n in root.iter('node'):
    if not hit(n):
        continue
    target, cur = n, n
    for _ in range(6):
        p = parent.get(cur)
        if p is None:
            break
        if p.get('clickable') == 'true':
            target = p
            break
        cur = p
    c = centre(target) or centre(n)
    if c:
        print(c[0], c[1])
        break
PY
)
  [ -n "$xy" ] && echo "$xy"
}

tap_id()   { tap_any id   "$1"; }

tap_desc() { tap_any desc "$1"; }

tap_text() { tap_any text "$1"; }

dismiss_hints() {
  local hit
  for _ in 1 2 3 4; do
    hit=""
    for label in OK Ok Got\ it GOT\ IT Continue CONTINUE Allow Dismiss Dismiss\ hints \
                 Skip SKIP Not\ now While\ using\ the\ app "While using the app"; do
      hit=$(tap_text "$label" || true)
      [ -n "$hit" ] && { log "dismissing dialog ($label) at $hit"; break; }
    done
    [ -z "$hit" ] && return 0
    adb shell input tap $hit
    sleep 3
  done
}

orientation() {
  adb exec-out screencap -p > /tmp/probe.png 2>/dev/null || { echo unknown; return; }
  python3 - /tmp/probe.png <<'PY'
import struct, sys
try:
    d = open(sys.argv[1], 'rb').read(33)
    w, h = struct.unpack('>II', d[16:24])
except Exception:
    w = h = 0
print('landscape' if w > h else 'portrait' if h > w else 'unknown')
PY
}

ensure_orientation() {
  local want="$1" i cur
  for i in 1 2 3 4; do
    cur=$(orientation)
    if [ "$cur" = "$want" ]; then
      log "orientation is $want"
      return 0
    fi
    log "rotating (is $cur, want $want): adb emu rotate"
    adb logcat -c >/dev/null 2>&1 || true   # so the diagnostic lines belong to this rotation
    adb emu rotate 2>&1 | sed 's/^/[emu] /'
    sleep 5
  done
  cur=$(orientation)
  [ "$cur" = "$want" ] && { log "orientation is $want"; return 0; }
  bad "could not reach $want orientation (stuck at $cur)"
  return 1
}

start_app() {
  adb shell am force-stop "$PKG" >/dev/null 2>&1
  sleep 2
  adb shell am start -W -n "$ACT" 2>&1 | sed 's/^/[start] /'
  sleep 12
  dismiss_hints
  sleep 2
}

# ============================================================================
# ouro-bench: measure the object tracker on a real emulator, patched build
# against the 0.2.6 baseline. Numbers go to the run log; screenshots to the
# artifact. Nothing here judges the result, it only reports what the device did.
#   $1 = patched APK (PATCH13)   $2 = baseline APK (0.2.6)
# ============================================================================
set -uo pipefail
APK_P13="${1:?patched APK}"
APK_BASE="${2:?baseline APK}"
PKG=com.oreocamera.ouro
ACT=$PKG/net.sourceforge.opencamera.MainActivity
OUT="${RUNNER_TEMP:-/tmp}/shots"
mkdir -p "$OUT"
FAIL=()

log() { echo "[ouro-bench] $*"; }
bad() { echo "[ouro-bench] !! $*"; }

grant_perms() {
  for p in android.permission.CAMERA android.permission.RECORD_AUDIO \
           android.permission.ACCESS_FINE_LOCATION android.permission.ACCESS_COARSE_LOCATION \
           android.permission.READ_MEDIA_IMAGES android.permission.POST_NOTIFICATIONS \
           android.permission.WRITE_EXTERNAL_STORAGE; do
    adb shell pm grant "$PKG" "$p" >/dev/null 2>&1 || true
  done
}

pid_of() { adb shell pidof "$PKG" 2>/dev/null | tr -d '\r'; }

gfx_summary() {
  adb shell dumpsys gfxinfo "$PKG" 2>/dev/null | tr -d '\r' | grep -E \
    'Total frames rendered|Janky frames|50th percentile|90th percentile|95th percentile|99th percentile|Number Missed Vsync|Number Slow UI thread|Number Slow bitmap uploads|Number Slow issue draw commands|Number Frame deadline missed'
}

# the tracker's own OuroDiag lines: conf, the worker pass time and the main-thread grab time
diag_tracker() {
  adb logcat -d -s OuroDiag:* 2>/dev/null | tr -d '\r' | grep -E 'tracker conf|focus state'
}

diag_stats() {
  # the file is an argument, not stdin: a heredoc already owns stdin, so piping into this function fed the script itself to python
  python3 - "$1" <<'PY'
import re, sys, statistics
conf, pas, grab, skip, nulls, states = [], [], [], [], 0, []
for line in open(sys.argv[1]):
    line = line.strip()
    if 'focus state' in line:
        states.append(line.split('OuroDiag:')[-1].strip())
        continue
    m = re.search(r'tracker conf=(\S+) pass=(\d+)ms grab=(\d+)ms(?: skip=(\d+))?', line)
    if not m:
        continue
    c, p, g = m.group(1), int(m.group(2)), int(m.group(3))
    if m.group(4) is not None:
        skip.append(int(m.group(4)))
    pas.append(p); grab.append(g)
    if c == 'null':
        nulls += 1
    else:
        conf.append(float(c))
def f(v, fmt='{:.0f}'):
    if not v: return 'n/a'
    return (fmt.format(min(v)) + ' / ' + fmt.format(statistics.median(v)) + ' / ' + fmt.format(max(v)))
print(f"tracker lines={len(pas)} conf-null={nulls}")
print(f"conf  min/med/max = {f(conf,'{:.2f}')}")
print(f"pass  min/med/max = {f(pas)} ms  (worker thread)")
print(f"grab  min/med/max = {f(grab)} ms  (main thread)")
print(f"skip  min/med/max = {f(skip)} ticks per logged second (0 = no new frame to read)")
print(f"pass mean = {(statistics.mean(pas) if pas else float('nan')):.1f} ms   grab mean = {(statistics.mean(grab) if grab else float('nan')):.1f} ms")
if states:
    print('state transitions: ' + ' | '.join(states))
PY
}

crash_scan() {
  local tag="$1" pid
  echo "=== crash scan: $tag ==="
  pid=$(pid_of)
  echo "pid after $tag: ${pid:-NONE}"
  adb logcat -d -b crash 2>/dev/null | tr -d '\r' | tail -40
  adb logcat -d 2>/dev/null | tr -d '\r' | grep -E 'FATAL EXCEPTION|AndroidRuntime: |am_crash|am_anr|ANR in|tracker pass failed|tick failed' | tail -20
  if [ -z "$pid" ]; then
    bad "the app process is gone after $tag"
    FAIL+=("$tag: process died")
  fi
  echo "=== end crash scan: $tag ==="
}

# the two zoom pill points, so the frame content actually changes while a track is held
zoom_points() {
  ui_dump || return 1
  python3 - /tmp/ui.xml <<'PY'
import re, sys, xml.etree.ElementTree as ET
try:
    root = ET.parse(sys.argv[1]).getroot()
except Exception:
    sys.exit(0)
for n in root.iter('node'):
    if (n.get('resource-id') or '').endswith(':id/zoom_pills'):
        m = re.match(r'\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]', n.get('bounds') or '')
        if not m:
            break
        x1, y1, x2, y2 = map(int, m.groups())
        cy = (y1 + y2) // 2
        w = x2 - x1
        print(x1 + w // 8, cy)
        print(x1 + w * 7 // 8, cy)
        break
PY
}

enter_object() {
  ensure_orientation portrait || true
  start_app
  local t
  t=$(tap_desc "Focus Object" || true)
  [ -z "$t" ] && t=$(tap_text "Object" || true)
  [ -z "$t" ] && t="913 1853"
  log "object chip tap: $t"
  adb shell input tap $t
  sleep 3
  ui_dump && grep -o 'content-desc="Focus [^"]*"[^>]*selected="[^"]*"' /tmp/ui.xml | head -5
}

start_track() {
  local t
  t=$(tap_id preview || true)
  [ -z "$t" ] && t="540 848"
  echo "$t" > /tmp/pv.txt
  log "track start tap on the preview at: $t"
  adb logcat -c >/dev/null 2>&1 || true
  adb shell input tap $t
  sleep 2
  diag_tracker | tail -3
}

pv_tap() {
  local t
  t=$(cat /tmp/pv.txt 2>/dev/null)
  [ -z "$t" ] && t="540 848"
  adb shell input tap $t
}

measure() {
  local tag="$1" apk="$2" inst
  log "===== build $tag ($apk) ====="
  adb uninstall "$PKG" >/dev/null 2>&1 || true
  sleep 2
  inst=$(adb install -r "$apk" 2>&1)
  echo "$inst" | sed "s/^/[$tag install] /"
  case "$inst" in
    *Success*) : ;;
    *) bad "$tag: install failed"; FAIL+=("$tag: install failed"); return 1 ;;
  esac
  grant_perms
  # The first launch after install shows a one-time intro dialog, and the flag that suppresses it is written the moment it is
  # shown. Launch once and throw the process away, so no later step can be blocked by a dialog a slow AVD's uiautomator cannot
  # see: that cost the marker lane a whole run before it was understood.
  adb shell am start -n "$ACT" >/dev/null 2>&1
  sleep 8
  adb shell am force-stop "$PKG" >/dev/null 2>&1
  sleep 2

  ensure_orientation portrait || true
  start_app
  shot "$tag-1-portrait.png"
  enter_object
  shot "$tag-2-object-mode.png"

  # ---- a track held for about 30 s: pass=/grab= and whether it still holds
  start_track
  sleep 2;  shot "$tag-3-track-t2.png"
  sleep 26; shot "$tag-4-track-t28.png"
  echo "--- OuroDiag tracker lines ($tag), last 40 ---"
  diag_tracker > /tmp/diag-$tag.txt
  tail -40 /tmp/diag-$tag.txt
  echo "--- tracker stats ($tag) ---"
  diag_stats /tmp/diag-$tag.txt
  echo "--- last diag line ($tag): $(tail -1 /tmp/diag-$tag.txt)"

  # ---- gfxinfo, track held, no input at all
  pv_tap; sleep 1
  adb shell dumpsys gfxinfo "$PKG" reset >/dev/null 2>&1
  sleep 20
  echo "--- gfxinfo HOLD window, 20 s, track held ($tag) ---"
  gfx_summary
  echo "--- diag during hold ($tag), last 5 ---"; diag_tracker | tail -5

  # ---- gfxinfo, track held while the frame content changes (zoom sweeps)
  local zp p1 p2 i
  zp=$(zoom_points || true)
  p1=$(echo "$zp" | sed -n 1p); p2=$(echo "$zp" | sed -n 2p)
  log "zoom points: [$p1] [$p2]"
  pv_tap; sleep 1
  adb shell dumpsys gfxinfo "$PKG" reset >/dev/null 2>&1
  for i in 1 2 3 4; do
    [ -n "$p1" ] && [ "$p1" != "$p2" ] && { adb shell input tap $p1; sleep 2; }
    [ -n "$p2" ] && [ "$p1" != "$p2" ] && { adb shell input tap $p2; sleep 2; }
  done
  echo "--- gfxinfo ZOOM window, 20 s of zoom sweeps with a track held ($tag) ---"
  gfx_summary
  echo "--- diag during zoom window ($tag), last 5 ---"; diag_tracker | tail -5
  shot "$tag-8-zoom-window.png"
}

crash_cases() {
  local tag="$1"
  log "===== crash cases ($tag) ====="

  # 1. rotate with a track held
  enter_object
  start_track
  sleep 2
  adb logcat -c >/dev/null 2>&1 || true
  log "rotating live with a track held: adb emu rotate"
  adb emu rotate 2>&1 | sed 's/^/[emu] /'
  sleep 10
  shot "$tag-5-rotate-with-track.png"
  crash_scan "rotate-with-track"
  echo "--- diag after rotate ($tag), last 10 ---"; diag_tracker | tail -10
  ensure_orientation portrait || true
  sleep 6
  shot "$tag-6-after-rotate-back.png"
  crash_scan "rotate-back-to-portrait"

  # 2. home mid-pass, then come back
  enter_object
  start_track
  sleep 1
  adb logcat -c >/dev/null 2>&1 || true
  log "pressing HOME with a track held"
  adb shell input keyevent KEYCODE_HOME
  sleep 6
  crash_scan "home-midpass-backgrounded"
  adb shell am start -W -n "$ACT" 2>&1 | sed 's/^/[start] /'
  sleep 8
  shot "$tag-7-after-home-return.png"
  crash_scan "home-midpass-returned"
  echo "--- diag after return ($tag), last 10 ---"; diag_tracker | tail -10
}

adb wait-for-device
for _ in $(seq 1 120); do
  [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = "1" ] && break
  sleep 2
done
log "boot_completed=$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')"

# patched first, baseline second: any warm-up advantage then sits with the baseline,
# so a patched win is not an artefact of running later on a warmer emulator
measure p13 "$APK_P13"
crash_cases p13
measure base "$APK_BASE"

echo "=== summary ==="
ls -la "$OUT"
if [ ${#FAIL[@]} -gt 0 ]; then
  echo "failures: ${FAIL[*]}"
  exit 1
fi
echo "no failures recorded"
