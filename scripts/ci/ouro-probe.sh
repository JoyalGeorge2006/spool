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
# ouro-probe: two questions in one emulator run.
#   A. the diagnostic build: what the object-mode grab costs, split into
#      readback, pixel copy and greyscale, plus a full-resolution readback.
#   B. 0.2.6: zoom 1x / 2x / 5x in portrait and in landscape, on the static
#      emulated scene, to see where the banding in the landscape zoom shot
#      comes from: zoom, landscape, or a live rotation.
#   $1 = diagnostic APK   $2 = 0.2.6 APK
# ============================================================================
set -uo pipefail
APK_DIAG="${1:?diag APK}"
APK_BASE="${2:?base APK}"
PKG=com.oreocamera.ouro
ACT=$PKG/net.sourceforge.opencamera.MainActivity
OUT="${RUNNER_TEMP:-/tmp}/shots"
mkdir -p "$OUT"
FAIL=()
log() { echo "[ouro-probe] $*"; }
bad() { echo "[ouro-probe] !! $*"; }

grant_perms() {
  for p in android.permission.CAMERA android.permission.RECORD_AUDIO \
           android.permission.ACCESS_FINE_LOCATION android.permission.ACCESS_COARSE_LOCATION \
           android.permission.READ_MEDIA_IMAGES android.permission.POST_NOTIFICATIONS \
           android.permission.WRITE_EXTERNAL_STORAGE; do
    adb shell pm grant "$PKG" "$p" >/dev/null 2>&1 || true
  done
}

install_apk() {
  local tag="$1" apk="$2" out
  adb uninstall "$PKG" >/dev/null 2>&1 || true
  sleep 2
  out=$(adb install -r "$apk" 2>&1)
  echo "$out" | sed "s/^/[$tag install] /"
  case "$out" in *Success*) return 0;; *) bad "$tag: install failed"; return 1;; esac
  # The first launch after install shows a one-time intro dialog, and the flag that suppresses it is written the moment it is
  # shown. Launch once and throw the process away, so no later step can be blocked by a dialog a slow AVD's uiautomator cannot
  # see: that cost the marker lane a whole run before it was understood.
  adb shell am start -n "$ACT" >/dev/null 2>&1
  sleep 8
  adb shell am force-stop "$PKG" >/dev/null 2>&1
  sleep 2

}

enter_object() {
  ensure_orientation portrait || true
  start_app
  local t
  t=$(tap_desc "Focus Object" || true)
  [ -z "$t" ] && t=$(tap_text "Object" || true)
  [ -z "$t" ] && t="905 1853"
  log "object chip tap: $t"
  adb shell input tap $t
  sleep 3
}

# zoom_tap <1x|2x|5x>: the chip by name, or its measured centre when the dump has no text for it
zoom_tap() {
  local label="$1" t orient
  t=$(tap_text "$label" || true)
  if [ -z "$t" ]; then
    orient=$(orientation)
    case "$orient:$label" in
      portrait:1x)  t="373 1695";;
      portrait:2x)  t="540 1695";;
      portrait:5x)  t="706 1695";;
      landscape:1x) t="1860 765";;
      landscape:2x) t="2008 765";;
      landscape:5x) t="2156 765";;
    esac
    log "zoom: $label not in the view tree, tapping its measured $orient point $t"
  fi
  adb shell input tap $t
  sleep 3
  log "zoom now $label (tap $t)"
}

adb wait-for-device
for _ in $(seq 1 120); do
  [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = "1" ] && break
  sleep 2
done
adb shell pm disable-user --user 0 com.google.android.calendar >/dev/null 2>&1 || true
adb shell am force-stop com.google.android.calendar >/dev/null 2>&1 || true
log "boot_completed=$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')"

# ---- A: what the grab costs -------------------------------------------------
log "===== A: grab cost (diagnostic build) ====="
if install_apk diag "$APK_DIAG"; then
  grant_perms
  ensure_orientation portrait || true
  start_app
  enter_object
  PV=$(tap_id preview || true); [ -z "${PV:-}" ] && PV="540 848"
  log "track start tap on the preview at: $PV"
  adb logcat -c >/dev/null 2>&1 || true
  adb shell input tap $PV
  sleep 30
  echo "--- grabdiag lines ---"
  adb logcat -d -s OuroDiag:* 2>/dev/null | tr -d '\r' | grep -E 'grabdiag|tracker conf' | tail -40
  echo "--- end grabdiag ---"
fi

# ---- B: zoom in both orientations ------------------------------------------
log "===== B: zoom 1x/2x/5x, portrait and landscape (0.2.6) ====="
if install_apk base "$APK_BASE"; then
  grant_perms
  ensure_orientation portrait || true
  start_app
  zoom_tap 1x; shot zoom-portrait-1x
  zoom_tap 2x; shot zoom-portrait-2x
  zoom_tap 5x; shot zoom-portrait-5x

  ensure_orientation landscape || true
  start_app
  zoom_tap 1x; shot zoom-landscape-1x
  zoom_tap 2x; shot zoom-landscape-2x
  zoom_tap 5x; shot zoom-landscape-5x

  # the same two states reached by a live rotation instead of a restart, which is
  # how the banded shot was produced
  ensure_orientation portrait || true
  sleep 5
  zoom_tap 5x; shot live-portrait-5x
  adb emu rotate 2>&1 | sed 's/^/[emu] /'
  sleep 8
  zoom_tap 5x; shot live-landscape-5x
  echo "=== process ==="; adb shell pidof "$PKG" || bad "app is NOT running"
  echo "=== anr ==="; adb logcat -d -b events 2>/dev/null | grep -i 'am_anr' | tail -5
  echo "=== crashes ==="; adb logcat -d -b crash 2>/dev/null | tail -20
fi

echo "=== summary ==="
ls -la "$OUT"
if [ ${#FAIL[@]} -gt 0 ]; then echo "failures: ${FAIL[*]}"; exit 1; fi
echo "no failures recorded"
