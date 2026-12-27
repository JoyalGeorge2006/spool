#!/bin/bash
# One attempt at signing Spool in with the test YouTube account.
#
# The app signs in through its own WebView on accounts.google.com
# (YtMusicLoginScreen, LOGIN_URL with continue=music.youtube.com). This drives
# that page with adb: email, Next, password, Next, then it watches for the
# session to be captured or for Google to refuse.
#
# One attempt means one attempt. Any challenge screen ends the run with a
# screenshot and the exact wording; nothing here retries a submission, changes
# the device profile, or clears cookies to try again.
#
# Needs YT_EMAIL and YT_PASSWORD in the environment. Prints a single verdict
# line, "SIGNIN-OK" or "SIGNIN-BLOCKED: ..." or "SIGNIN-SKIP: ...", and exits
# 0, 3 or 2 respectively.
set -uo pipefail
OUT=${OUT:-proof}; mkdir -p "$OUT"
PKG=app.spool.music.dev
ACT=$PKG/com.music.bitchord.MainActivity
SER=${SER:-emulator-5554}
ADB="adb -s $SER"
EMAIL=${YT_EMAIL:-}
PASS=${YT_PASSWORD:-}
LOG=$OUT/signin.log

note() { echo "$*" | tee -a "$LOG"; }
verdict() { note "SIGNIN-$1"; exit "$2"; }

[ -n "$EMAIL" ] && [ -n "$PASS" ] || verdict "SKIP: no credentials in the environment" 2

dump() {
  $ADB shell uiautomator dump /sdcard/s.xml >/dev/null 2>&1
  $ADB exec-out cat /sdcard/s.xml > "$OUT/$1.xml" 2>/dev/null
}
shot() { $ADB exec-out screencap -p > "$OUT/$1.png" 2>/dev/null; }
find_node() { python3 test-harness/ui.py "$OUT/$1.xml" "$2" 2>/dev/null; }

# The refusal screens Google shows a WebView. Any of these ends the attempt.
CHALLENGE_RE='couldn.t sign you in|couldn.t find your google account|this browser or app may not be secure|verify it.s you|2-step verification|enter a verification code|tap yes|unusual activity|captcha|try again|something went wrong|account recovery|google couldn.t verify'

scan_challenges() {
  local page=$1 hit
  hit=$(python3 test-harness/ui.py "$OUT/$page.xml" text 2>/dev/null \
    | grep -i -m1 -E "$CHALLENGE_RE" || true)
  if [ -n "$hit" ]; then
    shot "signin-blocked"
    dump "signin-blocked"
    note "challenge on screen: $hit"
    verdict "BLOCKED: $hit (screen: signin-blocked.png)" 3
  fi
}

tap_xy() { [ -n "$1" ] && $ADB shell input tap "$1" "$2" >/dev/null 2>&1; }

# adb's input text eats spaces and some punctuation; %s is the space escape.
type_text() {
  local s=${1// /%s}
  $ADB shell "input text '$s'" >/dev/null 2>&1
}

clear_field() {
  local n=${1:-40} i=0
  $ADB shell input keyevent KEYCODE_MOVE_END >/dev/null 2>&1
  while [ "$i" -lt "$n" ]; do
    $ADB shell input keyevent KEYCODE_DEL >/dev/null 2>&1
    i=$((i + 1))
  done
}

# --- 1. Open the sign-in page -------------------------------------------------
$ADB logcat -c >/dev/null 2>&1 || true
$ADB shell am force-stop $PKG >/dev/null 2>&1; sleep 2
$ADB shell am start -n $ACT >/dev/null 2>&1
sleep 12
# The app's own update notice sits over everything if it appears.
for label in "Later" "Remind Me Later" "Not now" "Close"; do
  dump ctx
  xy=$(find_node ctx "$label" 2>/dev/null || true)
  [ -n "$xy" ] && tap_xy $xy && note "cleared the update notice ($label)" && sleep 2 && break
done

dump signin-home
xy=$(find_node signin-home signin)
[ -n "$xy" ] || { shot "signin-nostart"; verdict "BLOCKED: no 'Sign in with Google' on Home (see signin-nostart.png)" 3; }
tap_xy $xy
note "tapped Sign in with Google"
sleep 10
dump signin-page
scan_challenges signin-page

# --- 2. Email -----------------------------------------------------------------
xy=$(find_node signin-page email)
[ -n "$xy" ] || { shot "signin-noemail"; scan_challenges signin-page; verdict "BLOCKED: no email field on the sign-in page (see signin-noemail.png)" 3; }
tap_xy $xy
sleep 2
type_text "$EMAIL"
sleep 2
dump signin-typed
# The field must read back as the address before anything is submitted.
python3 test-harness/ui.py "$OUT/signin-typed.xml" text 2>/dev/null | grep -qiF "$EMAIL" \
  || { clear_field 64; type_text "$EMAIL"; sleep 2; dump signin-typed; }
python3 test-harness/ui.py "$OUT/signin-typed.xml" text 2>/dev/null | grep -qiF "$EMAIL" \
  || { shot "signin-emailwrong"; verdict "BLOCKED: the email field did not take the address (see signin-emailwrong.png)" 3; }
note "email typed and read back"

xy=$(find_node signin-typed next)
[ -n "$xy" ] || { shot "signin-nonext"; verdict "BLOCKED: no Next after the email (see signin-nonext.png)" 3; }
tap_xy $xy
note "submitted the email"
sleep 10
dump signin-after-email
scan_challenges signin-after-email

# --- 3. Password --------------------------------------------------------------
xy=$(find_node signin-after-email password)
[ -n "$xy" ] || { shot "signin-nopassword"; verdict "BLOCKED: no password field after the email (see signin-nopassword.png)" 3; }
tap_xy $xy
sleep 2
type_text "$PASS"
sleep 2
dump signin-password
# A password field reads back as bullets; count them against the real length.
dots=$(python3 test-harness/ui.py "$OUT/signin-password.xml" text 2>/dev/null | grep -c '^[•*.]\{2,\}$' || true)
note "password field shows $dots masked line(s) for ${#PASS} characters"
xy=$(find_node signin-password next)
[ -n "$xy" ] || { shot "signin-nonext2"; verdict "BLOCKED: no Next after the password (see signin-nonext2.png)" 3; }
tap_xy $xy
note "submitted the password"

# --- 4. Watch what comes back -------------------------------------------------
waited=0
while [ "$waited" -lt 120 ]; do
  sleep 5
  waited=$((waited + 5))
  dump "signin-wait-$waited"
  scan_challenges "signin-wait-$waited"
  if $ADB logcat -d -s BitChord 2>/dev/null | grep -q 'signedIn=true'; then
    shot "signin-ok"
    dump "signin-ok"
    note "signedIn=true in the app log after ${waited}s"
    verdict "OK (signed in after ${waited}s; see signin-ok.png)" 0
  fi
  if python3 test-harness/ui.py "$OUT/signin-wait-$waited.xml" text 2>/dev/null | grep -qiE 'use this profile|choose a channel|continue as'; then
    shot "signin-profile"
    note "the app is asking which profile to use"
    xy=$(find_node "signin-wait-$waited" next)
    [ -n "$xy" ] && tap_xy $xy && sleep 6
    $ADB logcat -d -s BitChord 2>/dev/null | grep -q 'signedIn=true' && verdict "OK (profile confirmed; see signin-profile.png)" 0
  fi
done

shot "signin-timeout"
dump "signin-timeout"
note "last screen text: $(python3 test-harness/ui.py "$OUT/signin-timeout.xml" text 2>/dev/null | head -6 | tr '\n' '|')"
verdict "BLOCKED: no capture and no challenge within 120s (see signin-timeout.png)" 3
