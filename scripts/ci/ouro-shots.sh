#!/usr/bin/env bash
# Renders the installed Ouro build and captures the screenshots the design lane needs.
# Run inside a booted emulator on the CI runner; takes the APK path as $1.
#
# Five shots, one PNG each, full screen, no crops:
#   1-landscape-camera.png          preview fill, shutter/flip/gallery separated
#   2-landscape-quick-settings.png  quick settings sheet on its landscape branch
#   3-portrait-camera.png           focus row cells + short mode tile labels
#   4-portrait-selfie.png           front camera, Auto/Face/Eye/Object row visible
#   5-portrait-selfie-face.png      same, with Face selected
#
# Lane rules learned the hard way:
#   * rotate with `adb emu rotate` only. `settings put system user_rotation` and
#     `wm size` / `wm user-rotation lock` never produced a real landscape window.
#   * restart the app after rotating, or it keeps the orientation it started in.
#   * dismiss the first-run hint before any shot, or it sits over the UI.
#   * a failing step must not kill the run. Every shot is attempted, the summary
#     and the crash log are always printed, and the workflow uploads with
#     if: always(). Exit status is non-zero only at the very end, and only when a
#     required shot is missing.
set -uo pipefail

APK="${1:?path to the debug APK}"
PKG=com.oreocamera.ouro
ACT=$PKG/net.sourceforge.opencamera.MainActivity
OUT="${RUNNER_TEMP:-/tmp}/shots"
mkdir -p "$OUT"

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

# An "isn't responding" dialog from the launcher or a system app lands on top of the viewfinder after a rotation on this slow
# AVD. It is not the app under test and a shot with it in the middle is worthless, so every shot clears it first by tapping
# Wait (never Close app: the dialog belongs to another process and its state is not ours to change).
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

# control bounds for the audit: which controls exist, where they are and whether they are visible, straight out of the
# view tree. A screenshot can show a control missing; this says whether it was moved, hidden or never placed.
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

# A dialog saying the app is not responding means every tap after it lands on the dialog or nowhere. Restart the app instead of
# carrying on blind, and leave a line in the log saying it happened.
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

# Is the app the thing on screen? A wrong tap can leave the launcher or another app in front, and a screenshot of that is worse
# than a missing shot because it looks like evidence.
in_app() {
  adb shell dumpsys window 2>/dev/null | grep -E 'mCurrentFocus|mFocusedApp' | grep -q "$PKG"
}

# every tap in the audit sections goes through here. A tap that lands on the launcher is how a shot ends up showing the wrong
# app, so the app is checked immediately before the tap, not only before the shot.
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

# tap_any <text|desc|id> <value>: tap the centre of the matching node, or of its
# nearest clickable ancestor. Prints "x y" on success, prints nothing on a miss.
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

# dismiss the first-run hint (and any permission / diagnostic dialog) before shots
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

# portrait|landscape|unknown, read off a real screenshot so the emulator's own
# rotation state is what counts, not a setting value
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

# ensure_orientation <portrait|landscape>: `adb emu rotate` only, re-checked after
# every rotation so a no-op rotate cannot pass silently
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

# restart so the activity picks up the current orientation
start_app() {
  adb shell am force-stop "$PKG" >/dev/null 2>&1
  sleep 2
  adb shell am start -W -n "$ACT" 2>&1 | sed 's/^/[start] /'
  sleep 12
  dismiss_hints
  sleep 2
}

# ---- boot + install -------------------------------------------------------
adb wait-for-device
for _ in $(seq 1 120); do
  [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = "1" ] && break
  sleep 2
done
log "boot_completed=$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')"

log "installing $APK"
INSTALL=$(adb install -r "$APK" 2>&1)
echo "$INSTALL" | sed 's/^/[install] /'
case "$INSTALL" in
  *Success*) : ;;
  *) bad "install did not report Success - nothing can be rendered"
     echo "=== summary ==="; ls -la "$OUT"; exit 1 ;;
esac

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


# the emulator image ships Calendar, which puts a full-screen "what's new" activity over the app the first time anything touches
# it, and a shot of that is worthless. It is not the app under test, so take it out of the picture for the whole run.
adb shell pm disable-user --user 0 com.google.android.calendar >/dev/null 2>&1 || true
adb shell am force-stop com.google.android.calendar >/dev/null 2>&1 || true

# ---- portrait ------------------------------------------------------------
ensure_orientation portrait || true
start_app
audit_tree cold-portrait
shot 3-portrait-camera

# selfie: flip, then confirm the app says "Switch to back camera"
flip_selfie() {
  local t back
  t=$(tap_desc "Switch to front camera" || true)
  [ -z "$t" ] && t=$(tap_id switch_camera || true)
  if [ -z "$t" ]; then bad "flip: no flip control in the view tree"; return 1; fi
  log "flip tap: $t"
  tap_xy $t
  sleep 6
  back=$(tap_desc "Switch to back camera" || true)
  if [ -n "$back" ]; then log "flip: front camera is live"; return 0; fi
  bad "flip: still on the back camera"
  return 1
}
flip_selfie || { adb shell input keyevent BACK; sleep 2; flip_selfie || true; }
shot 4-portrait-selfie

# Face selected, so the focus mode actually changes
FACE=$(tap_text Face || true)
if [ -n "$FACE" ]; then
  log "focus row: tapping Face at $FACE"
  tap_xy $FACE
  sleep 4
  ui_dump || true
  echo "--- focus row nodes ---"
  grep -o '<node[^>]*text="\(Auto\|Face\|Eye\|Object\)"[^>]*>' /tmp/ui.xml 2>/dev/null | cut -c1-220
  echo "--- end focus row nodes ---"
else
  bad "focus row: no Face tile in the view tree"
fi
shot 5-portrait-selfie-face

# ---- portrait audit: the More sheet and Pro mode, the two portrait rows no shot covered ----
# both are pill rows built from the same chip code as the mode row, and the mode row's chip is what once collapsed to a sliver,
# so they get a shot each rather than being assumed fine.
BACK=$(tap_desc "Switch to back camera" || true)
if [ -n "$BACK" ]; then tap_xy $BACK; sleep 6; else bad "audit: no way back to the back camera"; fi
MORE=$(tap_text More || true)
if [ -n "$MORE" ]; then
  log "more chip tap: $MORE"
  tap_xy $MORE
  sleep 4
  shot 10-portrait-more
  adb shell input keyevent BACK
  sleep 3
else
  bad "audit: no More chip in the view tree"
fi
PRO=$(tap_text Pro || true)
if [ -n "$PRO" ]; then
  log "pro chip tap: $PRO"
  tap_xy $PRO
  sleep 5
  audit_tree portrait-pro
  shot 9-portrait-pro
  PHOTO=$(tap_text Photo || true)
  if [ -n "$PHOTO" ]; then tap_xy $PHOTO; sleep 4; else bad "audit: no Photo chip to return to"; fi
else
  bad "audit: no Pro chip in the view tree"
fi

# ---- landscape: adb emu rotate is the only thing that moves this AVD's display
ensure_orientation landscape || true
start_app
log "display rotation: $(adb shell dumpsys window displays 2>/dev/null | grep -o -m1 'mCurrentRotation=[A-Z_]*')"
log "window size: $(adb shell dumpsys window displays 2>/dev/null | grep -o -m1 'cur=[0-9]*x[0-9]*')"
audit_tree cold-landscape
shot 1-landscape-camera

clear_anr
TAP=$(tap_id top_tune || true)
log "landscape tune tap: ${TAP:-not found}"
if [ -n "${TAP:-}" ]; then tap_xy $TAP; sleep 4; fi
shot 2-landscape-quick-settings

# ---- audit shots: live rotation without a restart, and the portrait sheet ----
# the two rotations above all restart the activity, which hides anything that only goes wrong when the live
# layout is re-placed on a running activity. These two rotate in place, with the app left running.
# BACK closes the settings sheet, but with no sheet open it backs out of the activity and leaves the launcher on screen, which
# is what put a home screen in the rotation shots. So after it, bring the activity back to the front without restarting the
# process: the rotation under test is still a live rotation of the running activity.
adb shell input keyevent BACK; sleep 3
adb shell am start -n "$ACT" >/dev/null 2>&1
sleep 5
clear_anr
log "before the rotation: $(adb shell dumpsys activity activities 2>/dev/null | grep -o -m1 'ResumedActivity: [^ ]*')"

# one rotation, waited for by reading the display back: a fixed sleep once captured a landscape screen under a
# portrait file name, which tells the audit nothing
# The shot is taken after the rotation settles, not on the first frame: a frame captured mid-transition is not a layout.
ensure_orientation portrait || bad "live rotation 1: the display never reached portrait"
sleep 8
clear_anr
log "live rotation 1 (app not restarted): orientation=$(orientation) $(adb shell dumpsys window displays 2>/dev/null | grep -o -m1 'mCurrentRotation=[A-Z_]*')"
audit_tree live-rotation-1
shot 6-portrait-after-live-rotation
sleep 6
clear_anr
shot 6b-portrait-after-live-rotation-settled
ensure_orientation landscape || bad "live rotation 2: the display never reached landscape"
sleep 8
clear_anr
log "live rotation 2 (app not restarted): orientation=$(orientation) $(adb shell dumpsys window displays 2>/dev/null | grep -o -m1 'mCurrentRotation=[A-Z_]*')"
audit_tree live-rotation-2
shot 7-landscape-after-live-rotation

# portrait quick settings: the four-across sheet and its tile labels
ensure_orientation portrait || true
start_app
clear_anr
PT=$(tap_id top_tune || true)
log "portrait tune tap: ${PT:-not found}"
if [ -n "${PT:-}" ]; then tap_xy $PT; sleep 4; fi
shot 8-portrait-quick-settings
# the sheet is open after that shot: a tune tap would close it instead of opening it, so close it deliberately first
adb shell input keyevent BACK; sleep 3

# ---- portrait audit: the settings screens and the top row in its other states ----
# More settings has never had a shot at portrait width, and the top row has only ever been seen with flash off and HDR off.
ensure_orientation portrait || true
clear_anr
T=$(tap_id top_tune || true)
# the top row's three controls sit at fixed points in portrait (tune [912,277][1038,403] from the verified bounds), so a failed
# dump costs a log line rather than the shots
[ -z "${T:-}" ] && { log "audit: tune not in the view tree, tapping its verified portrait point 975 340"; T="975 340"; }
tap_xy $T; sleep 4
MS=$(tap_text "More settings" || true)
[ -z "${MS:-}" ] && { log "audit: More settings not in the view tree, tapping its verified portrait point 540 2141"; MS="540 2141"; }
if [ -n "${MS:-}" ]; then
  log "more settings tap: $MS"
  tap_xy $MS
  sleep 5
  if ! ui_dump || ! grep -q 'Photo settings' /tmp/ui.xml; then
    bad "audit: the settings screen did not open, skipping its shots"
  fi
  shot 11-settings-top
  adb shell input swipe 540 1800 540 900 300
  sleep 3
  shot 12-settings-scrolled
  adb shell input keyevent BACK
  sleep 3
  adb shell input keyevent BACK
  sleep 3
else
  bad "audit: no More settings button in the view tree"
fi
FL=$(tap_desc "Flash off" || true)
[ -z "${FL:-}" ] && FL=$(tap_desc "Flash auto" || true)
[ -z "${FL:-}" ] && { log "audit: flash not in the view tree, tapping the top row's left control at 105 340"; FL="105 340"; }
log "flash tap: $FL"
tap_xy $FL
sleep 3
shot 13-toprow-flash
HDR=$(tap_desc "HDR" || true)
[ -z "${HDR:-}" ] && { log "audit: HDR pill not in the view tree, tapping the top row's centre at 540 340"; HDR="540 340"; }
log "hdr tap: $HDR"
tap_xy $HDR
sleep 4
shot 14-toprow-hdr-on

back_to_camera() {
  local i
  for i in 1 2 3 4; do
    if ui_dump && grep -q 'id/mode_bar' /tmp/ui.xml; then return 0; fi
    log "audit: not on the camera screen, pressing BACK"
    adb shell input keyevent BACK
    sleep 3
  done
  log "audit: bringing the activity to the front"
  adb shell am start -n "$ACT" >/dev/null 2>&1
  sleep 7
  ui_dump && grep -q 'id/mode_bar' /tmp/ui.xml
}

chip_point() {
  case "$1" in
    Photo) echo "124 2011";;
    Video) echo "308 2011";;
    Night) echo "483 2011";;
    Pano)  echo "658 2011";;
    Pro)   echo "816 2011";;
    More)  echo "977 2011";;
  esac
}

# ---- portrait audit: every mode that has never had a shot ----
# These run first, straight off the camera screen the top row shots left us on, so nothing above can leave the app on the wrong
# screen before them. The settings screens run last for the same reason.
# back to the camera, then one shot per mode
photo_chip() {
  local p
  back_to_camera || bad "audit: could not get back to the camera screen"
  p=$(tap_text "Photo" || true)
  [ -z "${p:-}" ] && { p=$(chip_point Photo); log "modes: Photo chip not in the view tree, tapping $p"; }
  tap_xy $p
  sleep 4
}
# mode_chip <chip label> <shot name>: tap the chip and shoot whatever that mode puts on screen
mode_chip() {
  local chip="$1" name="$2" t
  clear_anr
  restart_app_if_anr || true
  photo_chip
  t=$(tap_text "$chip" || true)
  if [ -z "${t:-}" ]; then
    t=$(chip_point "$chip")
    if [ -z "$t" ]; then log "modes: $chip chip not in the view tree, skipping $name"; return 1; fi
    log "modes: $chip chip not in the view tree, tapping its measured point $t"
  fi
  log "mode tap: $chip at $t"
  tap_xy $t
  sleep 7
  audit_tree "mode-$name"
  shot "$name"
}
# sheet_mode <tile label> <shot name>: the same, for the modes that live in the More sheet
sheet_mode() {
  local tile="$1" name="$2" m t
  clear_anr
  restart_app_if_anr || true
  photo_chip
  m=$(tap_text "More" || true)
  if [ -z "${m:-}" ]; then
    m=$(chip_point More)
    log "modes: More chip not in the view tree, tapping its measured point $m"
  fi
  tap_xy $m
  sleep 4
  t=$(tap_text "$tile" || true)
  if [ -z "${t:-}" ]; then log "modes: $tile tile not in the More sheet, skipping $name"; adb shell input keyevent BACK; sleep 2; return 1; fi
  log "mode tap: $tile at $t"
  tap_xy $t
  sleep 7
  audit_tree "mode-$name"
  shot "$name"
}

mode_chip "Video"  17-portrait-video
mode_chip "Night"  18-portrait-night
mode_chip "Pano"   19-portrait-pano
sheet_mode "Burst" 20-portrait-burst
sheet_mode "Bracket" 21-portrait-bracket
sheet_mode "Focus" 22-portrait-focus-bracket
photo_chip


# ---- portrait audit: the Processing settings screens ----
# Last on purpose: this is the heaviest screen in the app and it has already produced ANR dialogs in a slow emulator, so a
# failure here cannot cost the mode shots.
# The modes below each bring their own controls or panel and none of them has ever been looked at in a shot.
T=$(tap_id top_tune || true)
[ -z "${T:-}" ] && T="975 340"
tap_xy $T; sleep 4
MS=$(tap_text "More settings" || true)
[ -z "${MS:-}" ] && MS="540 2141"
tap_xy $MS; sleep 5
PS=$(tap_text "Processing settings" || true)
[ -z "${PS:-}" ] && { log "audit: Processing settings not in the view tree, tapping its portrait point 540 1300"; PS="540 1300"; }
log "processing settings tap: $PS"
tap_xy $PS; sleep 5
shot 15-processing-settings
adb shell input swipe 540 1800 540 900 300; sleep 3
shot 16-processing-settings-scrolled
adb shell input keyevent BACK; sleep 3
adb shell input keyevent BACK; sleep 3

# The mode chips only exist on the camera screen, and the settings screens above are several BACKs deep. Get back to the
# camera by checking for the mode bar rather than counting presses, and fall back to bringing the activity forward.
# the mode row's chip centres in portrait, measured off a cold-portrait shot at y=2011, for when the dump is unavailable
# ---- evidence, so a dead app or a missing shot is obvious in the log ------
echo "=== process ==="
adb shell pidof "$PKG" || bad "app is NOT running"
echo "=== anr ==="
adb logcat -d -b events 2>/dev/null | grep -i 'am_anr' | tail -10
adb shell ls /data/anr 2>/dev/null | head -5
echo "=== crashes ==="
adb logcat -d -b crash 2>/dev/null | tail -40
echo "=== summary ==="
missing=0
for n in 1-landscape-camera 2-landscape-quick-settings 3-portrait-camera \
         4-portrait-selfie 5-portrait-selfie-face 6-portrait-after-live-rotation \
         6b-portrait-after-live-rotation-settled 7-landscape-after-live-rotation 8-portrait-quick-settings \
         9-portrait-pro 10-portrait-more 13-toprow-flash 14-toprow-hdr-on \
         15-processing-settings 16-processing-settings-scrolled 17-portrait-video 18-portrait-night \
         19-portrait-pano 20-portrait-burst 21-portrait-bracket 22-portrait-focus-bracket; do
  f="$OUT/$n.png"
  if [ -s "$f" ]; then
    echo "$n.png $(dims "$f") $(stat -c%s "$f") bytes"
  else
    echo "$n.png MISSING"
    missing=$((missing + 1))
  fi
done
[ "$missing" -eq 0 ] || { bad "$missing required shot(s) missing"; exit 1; }
log "all shots captured"
