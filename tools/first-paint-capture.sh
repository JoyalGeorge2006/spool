#!/bin/sh
# Cold-start capture for the Listen page.
#
# Runs inside an emulator that is already booted (the workflow boots it and
# waits for the package service first). Every line of the workflow's script is
# executed in its own shell, so anything that needs state - a variable, a loop -
# has to live in a file like this one.
#
# For each launch: force-stop, clear logcat, start the app, then take a
# timestamped screenshot every few hundred milliseconds and keep the logcat.
# The screenshot's file name is the milliseconds since the launch command, so
# the frames can be read against the same clock the app reports its own marks on.
set -x

APK=$(ls apk/app-prod-x86_64-release.apk apk/app-prod-universal-release.apk 2>/dev/null | head -1)
echo "=== installing $APK"
adb shell settings put system screen_off_timeout 1800000 || true
adb uninstall app.spool.music || true
adb install -r "$APK" || { sleep 30; adb install -r "$APK"; } || echo "INSTALL FAILED"
adb shell pm path app.spool.music || echo "NOT INSTALLED"

for n in 1 2; do
  echo "=== cold start $n"
  adb shell am force-stop app.spool.music || true
  sleep 3
  adb logcat -c || true
  mkdir -p "frames/launch$n"
  START=$(date +%s%3N)
  adb shell am start -W -n app.spool.music/com.music.bitchord.MainActivity || echo "LAUNCH FAILED"
  i=0
  while [ $i -lt 70 ]; do
    T=$(( $(date +%s%3N) - START ))
    adb exec-out screencap -p > "frames/launch$n/frame-$(printf '%05d' $T).png" || true
    i=$((i + 1))
    sleep 0.1
  done
  adb logcat -d -v threadtime > "frames/launch$n/logcat.txt" || true
  echo "=== SpoolLoad marks, launch $n"
  grep -E "SpoolLoad" "frames/launch$n/logcat.txt" || echo "no SpoolLoad marks"
  sleep 5
done

adb shell pidof app.spool.music || echo "process not running"
du -sh frames || true
