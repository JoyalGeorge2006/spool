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
# ouro-coverage: the audit states that have never had a shot.
#   1. the selfie camera's other focus modes: Eye, then Object (Face is already shot)
#   2. Video / Night / Pano / Pro in landscape, and the More sheet in landscape
#   3. the state right after a capture (there is no review screen in this build)
#   4. the review path a user has: open the captured photo from the thumbnail, then come back
#   5. capture in landscape: does the thumbnail land, does the photo open upright
#   $1 = APK (0.2.6)
# ============================================================================
set -uo pipefail
APK="${1:?path to the debug APK}"
# which steps to run: "all", or a comma list of 1 (selfie focus modes), 2 (landscape modes), 3 (review). A re-shoot of one
# step should not re-shoot frames that are already valid.
STEPS="${2:-all}"
want() { [ "$STEPS" = all ] && return 0; case ",$STEPS," in *",$1,"*) return 0;; esac; return 1; }
PKG=com.oreocamera.ouro
ACT=$PKG/net.sourceforge.opencamera.MainActivity
OUT="${RUNNER_TEMP:-/tmp}/shots"
mkdir -p "$OUT"
FAIL=()
log() { echo "[ouro-cov] $*"; }
bad() { echo "[ouro-cov] !! $*"; }

# mode chips in landscape: the row is x 1136-2230 at y 912, six chips, for when the dump has no text for them
land_chip() {
  case "$1" in
    Photo) echo "1227 912";;
    Video) echo "1409 912";;
    Night) echo "1591 912";;
    Pano)  echo "1773 912";;
    Pro)   echo "1955 912";;
    More)  echo "2137 912";;
  esac
}

tap_chip() { # <label>
  local t
  t=$(tap_text "$1" || true)
  if [ -z "${t:-}" ]; then
    t=$(land_chip "$1")
    log "chip: $1 not in the view tree, tapping its measured landscape point $t"
  fi
  log "chip tap: $1 at $t"
  tap_xy $t
  sleep 5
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
# shown. Launch once and throw the process away, so no later step can be blocked by a dialog a slow AVD's uiautomator cannot
# see: that cost the marker lane a whole run before it was understood.
adb shell am start -n "$ACT" >/dev/null 2>&1
sleep 8
adb shell am force-stop "$PKG" >/dev/null 2>&1
sleep 2


# ---- 1: selfie focus modes -------------------------------------------------
if want 1; then
log "===== 1: selfie Eye and Object ====="
ensure_orientation portrait || true
start_app
F=$(tap_desc "Switch to front camera" || true)
[ -z "${F:-}" ] && F=$(tap_id switch_camera || true)
log "flip tap: ${F:-none}"
[ -n "${F:-}" ] && { tap_xy $F; sleep 6; }
if [ -n "$(tap_desc "Switch to back camera" || true)" ]; then
  log "front camera is live"
else
  bad "1: the front camera did not come up; the selfie shots will be void"
fi
for m in Eye Object; do
  t=$(tap_text "$m" || true)
  if [ -z "${t:-}" ]; then
    bad "1: $m chip not in the view tree"
  else
    log "focus chip: $m at $t"
    tap_xy $t; sleep 4
    ui_dump || true
    echo "--- focus row after tapping $m ---"
    grep -o 'content-desc="Focus [^"]*"[^>]*selected="[^"]*"' /tmp/ui.xml | head -5
  fi
  shot "cov-selfie-$(echo $m | tr 'A-Z' 'a-z')"
done

# ---- 2: landscape modes ----------------------------------------------------
fi
if want 2; then
log "===== 2: landscape modes ====="
ensure_orientation landscape || true
start_app
for m in Video Night Pano Pro; do
  tap_chip "$m"
  audit_tree "landscape-$m"
  shot "cov-landscape-$(echo $m | tr 'A-Z' 'a-z')"
done
tap_chip More
shot cov-landscape-more-sheet
adb shell input keyevent BACK; sleep 3

fi
# ---- 3: the review screen after a capture ---------------------------------
if want 3; then
log "===== 3: review after a capture ====="
ensure_orientation portrait || true
start_app
# The selected mode survives a cold start, so the camera comes back in whatever the landscape pass left it in (Pano), and
# then the shutter starts a panorama instead of taking a picture. Put Photo back explicitly before touching the shutter.
pick_photo() {
  local p
  p=$(tap_text "Photo" || true)
  [ -z "${p:-}" ] && p="124 2011"
  log "photo chip tap: $p"
  tap_xy $p; sleep 5
}
pick_photo
audit_tree before-review
echo "--- mode row selection ---"
python3 - /tmp/ui.xml <<'PY2' || true
import sys, xml.etree.ElementTree as ET
try:
    root = ET.parse(sys.argv[1]).getroot()
except Exception:
    sys.exit(0)
for n in root.iter('node'):
    if (n.get('text') or '') in ('Photo','Video','Night','Pano','Pro','More'):
        print(f"  {n.get('text')}: selected={n.get('selected')}")
PY2
for attempt in 1 2; do
  S=$(tap_id take_photo || true)
  [ -z "${S:-}" ] && S="540 2205"
  log "shutter tap $attempt: $S"
  tap_xy $S
  sleep 8
  if ui_dump && grep -q 'Move slowly' /tmp/ui.xml; then
    bad "audit: a panorama capture started instead of a still (attempt $attempt)"
    adb shell input keyevent BACK; sleep 3
    pick_photo
    continue
  fi
  break
done
ui_dump || true
echo "--- activity after the capture ---"
adb shell dumpsys window 2>/dev/null | grep -E 'mCurrentFocus|mFocusedApp' | head -3
echo "--- review markers in the view tree ---"
grep -o 'package="[^"]*"' /tmp/ui.xml | sort -u
shot cov-review
fi

# ---- 4: the review path a user actually has: open the captured photo from the thumbnail, then come back ----
if want 4; then
log "===== 4: gallery open and return, portrait ====="
ensure_orientation portrait || true
start_app
pick_photo
S=$(tap_id take_photo || true)
[ -z "${S:-}" ] && S="540 2205"
log "shutter tap: $S"
tap_xy $S; sleep 8
shot cov-thumb-portrait
G=$(tap_id gallery || true)
[ -z "${G:-}" ] && G="163 2205"
log "gallery tap: $G"
tap_xy $G; sleep 9
echo "--- activity after the gallery tap ---"
adb shell dumpsys window 2>/dev/null | grep -E 'mCurrentFocus|mFocusedApp' | head -3
shot cov-gallery-open
adb shell input keyevent BACK; sleep 6
if ! in_app; then
  log "audit: the app is not in front after BACK from the viewer, starting it"
  adb shell am start -n "$ACT" >/dev/null 2>&1; sleep 8
fi
shot cov-gallery-back
echo "--- mode row after returning ---"
ui_dump && python3 - /tmp/ui.xml <<'PY3' || true
import sys, xml.etree.ElementTree as ET
try:
    root = ET.parse(sys.argv[1]).getroot()
except Exception:
    sys.exit(0)
for n in root.iter('node'):
    if (n.get('text') or '') in ('Photo','Video','Night','Pano','Pro','More'):
        print(f"  {n.get('text')}: selected={n.get('selected')}")
PY3
fi

# ---- 5: capture in landscape: does the thumbnail land, and does the photo open upright ----
if want 5; then
log "===== 5: landscape capture, thumbnail and upright ====="
ensure_orientation landscape || true
start_app
audit_tree landscape-before-capture
S=$(tap_id take_photo || true)
[ -z "${S:-}" ] && S="320 843"
log "landscape shutter tap: $S"
tap_xy $S; sleep 9
audit_tree landscape-after-capture
shot cov-landscape-thumb
G=$(tap_id gallery || true)
[ -z "${G:-}" ] && G="536 844"
log "landscape gallery tap: $G"
tap_xy $G; sleep 9
echo "--- activity after the landscape gallery tap ---"
adb shell dumpsys window 2>/dev/null | grep -E 'mCurrentFocus|mFocusedApp' | head -3
shot cov-landscape-gallery-open
adb shell input keyevent BACK; sleep 6
shot cov-landscape-gallery-back
fi

echo "=== process ==="; adb shell pidof "$PKG" || bad "app is NOT running"
echo "=== anr ==="; adb logcat -d -b events 2>/dev/null | grep -i 'am_anr' | tail -5
echo "=== crashes ==="; adb logcat -d -b crash 2>/dev/null | tail -20
echo "=== summary ==="
ls -la "$OUT"
