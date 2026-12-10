#!/usr/bin/env bash
# Renders the installed Ouro build and captures the preference dialogs the settings rows open into. Portrait only; nothing
# here changes a screen, and nothing here touches landscape.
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

# ---- helper: go from anywhere back to the viewfinder -----------------------------------------
on_viewfinder() {
  # The viewfinder itself. This build's uiautomator dump has no visible-to-user attribute, and the activity underneath a settings
  # page or dialog stays in the tree with its ids, so ids alone prove nothing. The viewfinder is: the shutter and mode bar are
  # in the dump AND nothing a settings page or a dialog draws (title, summary, dialog buttons, alert title) is.
  ui_dump || return 1
  grep -q 'id/take_photo"' /tmp/ui.xml || return 1
  grep -q 'id/mode_bar"' /tmp/ui.xml || return 1
  if grep -q 'resource-id="android:id/\(title\|summary\|button1\|button2\|alertTitle\|select_dialog_listview\)"' /tmp/ui.xml; then return 1; fi
  return 0
}

back_to_camera() {
  local i
  for i in 1 2 3 4 5 6 7 8; do
    clear_anr
    if on_viewfinder; then return 0; fi
    adb shell input keyevent BACK
    sleep 3
  done
  bad "could not get back to the viewfinder"
  return 1
}

open_settings() {
  local t ms
  t=$(tap_id top_tune || true)
  [ -z "${t:-}" ] && { log "audit: tune not in the view tree, tapping 975 340"; t="975 340"; }
  tap_xy $t; sleep 4
  ms=$(tap_text "More settings" || true)
  [ -z "${ms:-}" ] && { log "audit: More settings not in the view tree, tapping 540 2141"; ms="540 2141"; }
  tap_xy $ms; sleep 5
  ui_dump || true
}

# ---- the dialog sweep -----------------------------------------------------------------------
# Every preference row that opens a dialog rather than a page, one shot and one dump each, so the same question the page
# sweep asked can be asked of the dialogs: does a value land on a line of its own, is anything clipped, does a control
# lose its label. Rows are found by their title in the view tree, with a scroll-and-retry when the row is below the fold,
# so a row that moves on a later build does not silently become a void shot.

PAGE=""
open_page() {
  local want="$1" t try
  for try in 1 2 3; do
    back_to_camera || { bad "open_page $want: no viewfinder to start from"; return 1; }
    sleep 3
    open_settings || true
    t=$(tap_text "$want" || true)
    if [ -n "${t:-}" ]; then
      tap_xy $t; sleep 5
      PAGE="$want"; log "on $want (try $try)"
      return 0
    fi
    bad "open_page $want try $try: the row is not on the settings home, saving what is on screen"
    shot "void-open-$(echo $want | tr ' ' '-')-try$try"
    if ui_dump; then cp /tmp/ui.xml "$OUT/void-open-try$try.xml"; fi
    sleep 4
  done
  return 1
}

# find_row <title>: tap it, scrolling up to three times if it is below the fold.
find_row() {
  local title="$1" t i
  for i in 0 1 2 3; do
    t=$(tap_text "$title" || true)
    if [ -n "${t:-}" ]; then log "row '$title' at $t"; tap_xy $t; sleep 4; return 0; fi
    log "row '$title' is below the fold, scrolling"
    adb shell input swipe 540 1900 540 900 300; sleep 3
  done
  bad "row '$title' was never in the view tree on $PAGE"
  return 1
}

# probe <shot-name> <page> <row>: open the row's dialog, shoot it, dump it, close it
probe() {
  local name="$1" page="$2" row="$3"
  if ! open_page "$page"; then bad "$name: could not open $page, the shot is void"; shot "void-$name"; return 1; fi
  if ! find_row "$row"; then bad "$name: could not reach the row, the shot is void"; return 1; fi
  clear_anr
  # a dialog, not the page: its buttons are in the dump. Wait, then tap the row again once, before shooting.
  local k got=0
  for k in 1 2 3; do
    ui_dump || true
    if grep -q 'resource-id="android:id/button[12]"' /tmp/ui.xml; then got=1; break; fi
    sleep 3
    if [ "$k" = 2 ]; then t=$(tap_text "$row" || true); [ -n "${t:-}" ] && { log "re-tapping $row at $t"; tap_xy $t; sleep 4; }; fi
  done
  [ "$got" = 1 ] || bad "$name: no dialog buttons in the dump, the picture is of the page and will be named void"
  [ "$got" = 1 ] || name="void-$name"
  shot "$name"
  if ui_dump; then cp /tmp/ui.xml "$OUT/$name.xml"; else bad "$name: no view tree for the dialog"; fi
  echo "--- dialog text $name ---"
  grep -o 'text="[^"]*"' /tmp/ui.xml 2>/dev/null | sed 's/text="//;s/"$//' | grep -v '^$' | head -30
  echo "--- end dialog text $name ---"
  adb shell input keyevent BACK; sleep 3
  return 0
}

ensure_orientation portrait || true
clear_anr
start_app


# ---- proof that recovery works from an open dialog ---------------------------------------------
RECOVERED=0
if open_page "Photo settings" && find_row "Image quality"; then
  shot 49a-recovery-before-dialog-open
  if back_to_camera; then
    RECOVERED=1; log "recovery proof: back on the viewfinder from an open dialog"
    shot 49b-recovery-after-viewfinder
  else
    bad "recovery proof FAILED: saving the actual screen and stopping every later probe"
    shot 49b-recovery-FAILED-actual-screen
    if ui_dump; then cp /tmp/ui.xml "$OUT/49b-recovery-FAILED.xml"; fi
  fi
else
  bad "recovery proof: could not open the dialog to recover from"
  shot 49-recovery-setup-void
fi

if [ "$RECOVERED" -eq 1 ]; then
# ---- Pro tabs ---------------------------------------------------------------------------------
P=$(tap_text "Pro" || true)
[ -z "${P:-}" ] && P="816 2011"
log "pro chip tap: $P"
tap_xy $P; sleep 6
shot 43-pro-iso
for pair in "Shutter 341 720" "EV 539 720" "Focus 739 720" "WB 937 720"; do
  set -- $pair
  log "pro tab $1 tap: $2 $3 (coordinates read off the ISO shot, the labels are not in the view tree)"
  tap_xy $2 $3; sleep 4
  shot "44-pro-$(echo $1 | tr 'A-Z' 'a-z')"
done
if ui_dump; then cp /tmp/ui.xml "$OUT/44-pro.xml"; fi
back_to_camera || bad "not back on the viewfinder after the Pro tabs"

probe 50-dialog-image-quality      "Photo settings"       "Image quality"
probe 51-dialog-video-gamma        "Video settings"       "Video gamma value"
probe 52-dialog-ghost-opacity      "Camera preview"       "Ghost image opacity"
probe 53-dialog-audio-sensitivity  "More camera controls" "Audio control sensitivity"
probe 54-dialog-save-location      "More camera controls" "Save location"
probe 55-dialog-camera-resolution  "Photo settings"       "Camera resolution"

fi

echo "=== process ==="
adb shell pidof "$PKG" || bad "app is NOT running"
echo "=== anr ==="
adb logcat -d -b events 2>/dev/null | grep -i 'am_anr' | tail -10
echo "=== crashes ==="
adb logcat -d -b crash 2>/dev/null | tail -40
echo "=== summary ==="
missing=0
for n in 43-pro-iso 44-pro-shutter 44-pro-ev 44-pro-focus 44-pro-wb 50-dialog-image-quality 51-dialog-video-gamma 52-dialog-ghost-opacity 53-dialog-audio-sensitivity; do
  f="$OUT/$n.png"
  if [ -s "$f" ]; then echo "$n.png $(dims "$f") $(stat -c%s "$f") bytes"; else echo "$n.png MISSING"; missing=$((missing + 1)); fi
done
for n in 54-dialog-save-location 55-dialog-camera-resolution; do
  f="$OUT/$n.png"
  if [ -s "$f" ]; then echo "$n.png $(dims "$f") $(stat -c%s "$f") bytes"; else echo "$n.png not captured (optional)"; fi
done
[ "$missing" -eq 0 ] || { bad "$missing required shot(s) missing"; exit 1; }
log "all required shots captured"
