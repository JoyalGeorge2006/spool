#!/usr/bin/env bash
# Screenshot pull + failure diagnostics for the Batch A pixel workflow.
# Runs inside the android-emulator-runner step (that runner executes one line
# of the workflow script per shell, so this logic lives in a real script).
# Every adb call is time-boxed: when the emulator dies mid-run an unwrapped
# `adb logcat -d` waits for a device forever and burns the whole job timeout.
set -uo pipefail
mkdir -p emulator-screens
timeout 60 adb -s emulator-5554 pull /sdcard/Android/data/app.spool.music.dev/files emulator-screens/files || true
ls -l emulator-screens/files 2>/dev/null || true
echo '=== failing test XML ==='
find app/build/outputs/androidTest-results -name 'TEST-*.xml' 2>/dev/null | while read -r f; do
  if grep -q '<failure\|<error' "$f"; then echo "--- $f"; head -c 12000 "$f"; echo; fi
done
echo '=== final screencap ==='
timeout 30 adb -s emulator-5554 exec-out screencap -p > emulator-screens/suite-final-screen.png 2>/dev/null || true
ls -l emulator-screens/suite-final-screen.png 2>/dev/null || true
echo '=== logcat tail ==='
timeout 45 adb -s emulator-5554 logcat -d -t 3000 2>/dev/null | grep -E 'ReportProblem|AndroidRuntime|FATAL|SHOT-|BOOTMEM|bitchord|System.out' | tail -80 || true
exit 0
