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
    return 0
  fi
  # on this slow AVD the launcher itself ANRs ("Input dispatching timed out") and its dialog then takes every tap meant for
  # the app. The app under test is not involved, so kill the launcher and let the system start it again.
  if adb shell dumpsys window 2>/dev/null | grep -qi "isn't responding"; then
    log "an ANR dialog is up but has no Wait button in the tree: killing the launcher's dialog"
    adb shell am force-stop com.google.android.apps.nexuslauncher >/dev/null 2>&1 || true
    adb shell input keyevent KEYCODE_ENTER >/dev/null 2>&1 || true
    sleep 4
  fi
  return 0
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

tap_xy() {
  # "$*", not "$1": callers pass the two coordinates as separate words, and "input tap 1443" alone is a shell error on the device
  local xy="$*"
  if [ -z "${xy:-}" ]; then bad "tap_xy: no point to tap"; return 1; fi
  if ! in_app; then
    bad "tap_xy: the app is not in front before tapping $xy, bringing it back"
    adb shell am start -n "$ACT" >/dev/null 2>&1
    sleep 6
    clear_anr
    if ! in_app; then bad "tap_xy: still not in front, the tap at $xy is void"; return 1; fi
  fi
  adb shell input tap $xy
}

shot() {
  local f="$OUT/$1.png"
  clear_anr
  if ! in_app; then
    bad "shot $1: the app is not in front ($(adb shell dumpsys window 2>/dev/null | grep -m1 mCurrentFocus | tr -s ' ')), bringing it back"
    adb shell am start -n "$ACT" >/dev/null 2>&1
    sleep 6
    clear_anr
    if ! in_app; then
      bad "shot $1: still not in front, the shot is void"
    fi
  fi
  if adb exec-out screencap -p > "$f" 2>/dev/null && [ -s "$f" ]; then
    log "shot $1: $(dims "$f") $(stat -c%s "$f") bytes"
  else
    bad "screencap failed for $1"
    rm -f "$f"
  fi
}

fast_shot() {
  # Bare screencap: no ANR check, no foreground check, no uiautomator dump. The caller has just confirmed the app is in front,
  # and this runs inside a window of about half a second (the auto marker is drawn about 1 s after the tap and hides at 1.5 s),
  # where clear_anr's uiautomator dump alone costs 10 s and the shot lands on an empty frame.
  local f="$OUT/$1.png"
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

audit_tree() {
  # the tree is not always ready when the app has just started or just rotated: retry until a control we know about is in
  # it, so a baseline is never silently empty.
  local attempt
  for attempt in 1 2 3 4; do
    clear_anr
    if ui_dump && grep -q "id/take_photo" /tmp/ui.xml; then
      break
    fi
    log "audit_tree $1: view tree not ready (attempt $attempt), waiting"
    sleep 4
  done
  ui_dump || { bad "audit_tree $1: no view tree"; return 1; }
  echo "--- control bounds $1 ---"
  for id in preview take_photo gallery switch_camera mode_bar zoom_pills focus_modes top_tune; do
    local line
    line=$(grep -o "<node[^>]*resource-id=\"$PKG:id/$id\"[^>]*>" /tmp/ui.xml | head -1)
    if [ -z "$line" ]; then
      echo "[$id] not in the view tree"
    else
      echo "[$id] $(echo "$line" | grep -o 'bounds="[^"]*"') $(echo "$line" | grep -o 'visible-to-user="[^"]*"')"
    fi
  done
  echo "mode chips: $(grep -o 'text="Photo"\|text="Video"\|text="Night"\|text="Pano"\|text="Pro"\|text="More"' /tmp/ui.xml | tr '\n' ' ')"
  echo "hdr pill: $(grep -c 'text="HDR' /tmp/ui.xml)"
  echo "app diag:"
  adb logcat -d -s OURO_DIAG:I 2>/dev/null | sed -E 's/^.*OURO_DIAG: //' | tail -n 30
  echo "--- end control bounds $1 ---"
}

# ============================================================================
# ouro-marker: where the focus marker lands, portrait and landscape, with a track held.
#   portrait track -> shot -> live rotate -> shot -> rotate back -> shot, with the
#   tracker and marker diagnostic lines dumped at each step.
#   $1 = APK
# ============================================================================
set -uo pipefail
APK="${1:?path to the debug APK}"
# which checks to run: "all", or a comma list of "track" (portrait track, live rotate, rotate back) and "tap" (landscape
# tap-to-focus). The tap check is re-runnable on its own because the auto marker hides after 1.5 s and a late screenshot
# catches an empty frame.
ONLY="${2:-all}"
want() { [ "$ONLY" = all ] && return 0; case ",$ONLY," in *",$1,"*) return 0;; esac; return 1; }
PKG=com.oreocamera.ouro
ACT=$PKG/net.sourceforge.opencamera.MainActivity
OUT="${RUNNER_TEMP:-/tmp}/shots"
mkdir -p "$OUT"
FAIL=()
log() { echo "[ouro-marker] $*"; }
bad() { echo "[ouro-marker] !! $*"; }

bounds_of() { # <id>
  ui_dump || return 1
  grep -o "<node[^>]*resource-id=\"$PKG:id/$1\"[^>]*>" /tmp/ui.xml | head -1 | grep -o 'bounds="[^"]*"'
}

diag() {
  echo "--- diag: tracker and marker ($1) ---"
  adb logcat -d -s OuroDiag:* 2>/dev/null | tr -d '\r' | grep -E 'tracker conf|marker box' | tail -10
  echo "--- end diag ($1) ---"
}

adb wait-for-device
for _ in $(seq 1 120); do
  [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = "1" ] && break
  sleep 2
done
adb shell pm disable-user --user 0 com.google.android.calendar >/dev/null 2>&1 || true
adb shell am force-stop com.google.android.calendar >/dev/null 2>&1 || true
log "boot_completed=$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')"

INSTALL=$(adb install -r "$APK" 2>&1); echo "$INSTALL" | sed 's/^/[install] /'
case "$INSTALL" in *Success*) : ;; *) bad "install did not report Success"; exit 1;; esac
for p in android.permission.CAMERA android.permission.RECORD_AUDIO \
         android.permission.ACCESS_FINE_LOCATION android.permission.ACCESS_COARSE_LOCATION \
         android.permission.READ_MEDIA_IMAGES android.permission.POST_NOTIFICATIONS \
         android.permission.WRITE_EXTERNAL_STORAGE; do
  adb shell pm grant "$PKG" "$p" >/dev/null 2>&1 || true
done

# The first launch after install shows a one-time intro dialog, and the flag that suppresses it is written the moment it is
# shown. Launch once and throw the process away, so a later step cannot be blocked by a dialog that a slow AVD's uiautomator
# cannot see: the tap check lost a run to exactly that.
adb shell am start -n "$ACT" >/dev/null 2>&1
sleep 8
adb shell am force-stop "$PKG" >/dev/null 2>&1
sleep 2

ensure_orientation portrait || true
start_app
audit_tree cold-portrait
echo "marker view: $(bounds_of focus_marker)"
echo "preview view: $(bounds_of preview)"

if want track; then
O=$(tap_text "Object" || true)
[ -z "${O:-}" ] && { log "audit: Object not in the view tree, tapping its verified portrait point 905 1853"; O="905 1853"; }
log "object chip tap: $O"
tap_xy $O; sleep 4

PV=$(tap_id preview || true)
[ -z "${PV:-}" ] && PV="540 848"
log "track start tap on the preview at: $PV"
tap_xy $PV; sleep 7
echo "=== portrait, track held ==="
diag portrait
echo "preview view: $(bounds_of preview)"
shot marker-portrait

echo "=== rotating live with the track held ==="
ensure_orientation landscape || true
sleep 8
diag landscape
echo "preview view: $(bounds_of preview)"
shot marker-landscape

echo "=== rotating back ==="
ensure_orientation portrait || true
sleep 8
diag portrait-back
shot marker-portrait-back
fi

if want tap; then
echo "=== landscape tap-to-focus: the square must land on the tap ==="
ensure_orientation landscape || true
sleep 4
A=$(tap_text "Auto" || true)
[ -z "${A:-}" ] && { log "audit: Auto not in the view tree, tapping its measured landscape point 1600 600"; A="1600 600"; }
log "auto chip tap: $A"
tap_xy $A; sleep 3
log "preview tap at 700 400 (the marker must be drawn at 700,400)"
# The auto marker is drawn about 1 s after the tap on this AVD and hides at 1.5 s, so the visible window is a handful of
# frames. Record the screen across the tap so the frames inside that window survive, and take two bare screencaps as well.
adb shell rm -f /sdcard/tap.mp4 /sdcard/tapraw1.raw /sdcard/tapraw2.raw /sdcard/tapraw3.raw /sdcard/tapraw4.raw /sdcard/tapraw5.raw /sdcard/tapraw6.raw >/dev/null 2>&1 || true
adb shell screenrecord --time-limit 14 --bit-rate 4000000 /sdcard/tap.mp4 >/dev/null 2>&1 &
REC=$!
sleep 2
if ! in_app; then bad "the app is not in front before the tap at 700 400, the tap is void"; fi
# One device-side shell for the tap and the grabs, because a host round trip per step costs more than the window itself. The
# grabs are raw framebuffer dumps, not PNG: on this AVD PNG encoding takes seconds, so a second PNG grab always landed after
# the marker had hidden, and screencap reads the framebuffer at the moment it starts. Three grabs from 0.9 s after the tap
# cover the ~1 s it takes the marker to appear and the 1.5 s it lives.
# A single tap leaves the marker up for about 1.5 s from the touch, and on this AVD a raw grab costs about a second, so one tap
# and one grab raced the marker's own fade and lost three times. Each tap re-shows the marker at the same point, so tap and
# grab in a loop: the marker is up for the whole train and the grabs cannot all miss it.
adb shell 'for i in 1 2 3 4 5 6; do input tap 700 400; screencap /sdcard/tapraw$i.raw; done' 2>&1 | sed 's/^/[tap] /'
for i in 1 2 3 4 5 6; do
  if adb pull /sdcard/tapraw$i.raw "$OUT/tapraw$i.raw" >/dev/null 2>&1 && [ -s "$OUT/tapraw$i.raw" ]; then
    log "raw $i: $(stat -c%s "$OUT/tapraw$i.raw") bytes"
  else
    bad "raw $i did not pull"
  fi
done
wait $REC || true
if adb pull /sdcard/tap.mp4 "$OUT/marker-landscape-tap.mp4" >/dev/null 2>&1 && [ -s "$OUT/marker-landscape-tap.mp4" ]; then
  log "recording: $(stat -c%s "$OUT/marker-landscape-tap.mp4") bytes"
else
  bad "screenrecord produced nothing to pull"
fi
diag landscape-tap
fi

echo "=== process ==="; adb shell pidof "$PKG" || bad "app is NOT running"
echo "=== anr ==="; adb logcat -d -b events 2>/dev/null | grep -i 'am_anr' | tail -5
echo "=== crashes ==="; adb logcat -d -b crash 2>/dev/null | tail -20
echo "=== summary ==="
EXPECT=""
want track && EXPECT="$EXPECT marker-portrait marker-landscape marker-portrait-back"
want tap && EXPECT="$EXPECT tapraw1.raw tapraw2.raw tapraw3.raw tapraw4.raw tapraw5.raw tapraw6.raw"
for n in $EXPECT; do
  case "$n" in
    *.raw) f="$OUT/$n" ;;
    *) f="$OUT/$n.png" ;;
  esac
  if [ -s "$f" ]; then echo "$n.png $(dims "$f") $(stat -c%s "$f") bytes"; else echo "$n.png MISSING"; FAIL+=("$n missing"); fi
done
if [ ${#FAIL[@]} -gt 0 ]; then echo "failures: ${FAIL[*]}"; exit 1; fi
echo "all captured"
