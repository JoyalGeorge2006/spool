#!/usr/bin/env bash
# Where a launch's time goes, and what holds the main thread, on the build
# people install.
#
# Two phases in one run, because the second is the one a listener lives in:
#
#   fresh  - a clean install, started cold, exactly what every new user gets.
#            The ANR trace is collected here: if the app blocks its main thread
#            on onboarding, this is where Android writes down what it was doing.
#   used   - onboarding driven once, then three cold starts behind it, with the
#            app's own load marks, memory sampled through each launch, frame
#            timings, and Android's own storage accounting.
#
# Run it with the release APKs in apk/ (unzipped from the release artifact).
set -uo pipefail
PKG=app.spool.music
OUT=frames
mkdir -p "$OUT"

APK=$(ls apk/*universal*.apk 2>/dev/null | head -1)
[ -n "${APK:-}" ] || APK=$(ls apk/*.apk 2>/dev/null | head -1)
if [ -z "${APK:-}" ]; then
  echo "no APK to install in apk/"
  exit 1
fi

# Root, so a release build's own files - the diagnostics log the load marks go
# to - can be read. The emulator image allows it; a phone does not, which is
# why this is a probe and not something the app does.
adb root >/dev/null 2>&1 || true
sleep 3
adb wait-for-device

marks() {
  # The app's own diagnostics file, wherever it keeps it.
  adb shell "find /data/data/$PKG -name '*diagnostic*' -o -name '*track*' -o -name '*crash*'" 2>/dev/null | tr -d '\r' | while read -r f; do
    [ -n "$f" ] || continue
    echo "--- $f"
    adb shell cat "$f" 2>/dev/null
  done
}

echo "installing $APK (clean)"
adb uninstall "$PKG" >/dev/null 2>&1 || true
adb install -r -g "$APK" || { echo "install failed"; exit 1; }

echo "=== phase 1: a fresh install, cold ==="
adb logcat -c || true
adb shell am force-stop "$PKG"
sleep 2
adb shell am start -W -n "$PKG/com.music.bitchord.MainActivity" > "$OUT/fresh-start.txt" 2>&1
cat "$OUT/fresh-start.txt"
# Long enough for an ANR to be raised and written down, if one is coming.
sleep 20
adb exec-out screencap -p > "$OUT/fresh-screen.png" || true
adb logcat -d > "$OUT/fresh-logcat.txt" 2>/dev/null || true
grep -n -A40 "ANR in" "$OUT/fresh-logcat.txt" | head -80 || true
# Android's own record of what the main thread was doing when it stopped
# answering. This is the evidence, not a suspicion.
adb shell ls /data/anr/ 2>/dev/null | tr -d '\r' | while read -r trace; do
  [ -n "$trace" ] || continue
  adb shell cat "/data/anr/$trace" > "$OUT/anr-$trace.txt" 2>/dev/null || true
done
adb shell dumpsys dropbox --print data_app_anr > "$OUT/dropbox-anr.txt" 2>/dev/null || true
adb shell dumpsys activity processes > "$OUT/processes-fresh.txt" 2>/dev/null || true

echo "=== onboarding, driven once ==="
for tap in 1 2 3; do
  # The Next button sits at the foot of the onboarding page.
  adb shell input tap 160 590 || true
  sleep 6
done
adb shell input keyevent 4 >/dev/null 2>&1 || true
sleep 8
adb exec-out screencap -p > "$OUT/after-onboarding.png" || true

echo "=== phase 2: three cold starts of the used install ==="
for run in 1 2 3; do
  adb logcat -c || true
  adb shell am force-stop "$PKG"
  adb shell dumpsys gfxinfo "$PKG" reset >/dev/null 2>&1 || true
  sleep 2
  echo "--- run $run"
  adb shell am start -W -n "$PKG/com.music.bitchord.MainActivity" | tee "$OUT/start-$run.txt"
  : > "$OUT/mem-$run.txt"
  for sample in $(seq 1 10); do
    adb shell dumpsys meminfo "$PKG" 2>/dev/null \
      | awk '/TOTAL PSS:/{print $3; exit} /^ *TOTAL +[0-9]+/{print $2; exit}' >> "$OUT/mem-$run.txt" || true
    sleep 2
  done
  sleep 6
  adb exec-out screencap -p > "$OUT/screen-$run.png" || true
  adb shell dumpsys gfxinfo "$PKG" > "$OUT/gfx-$run.txt" 2>&1 || true
  adb shell dumpsys diskstats > "$OUT/diskstats-$run.txt" 2>&1 || true
  marks > "$OUT/marks-$run.txt" 2>&1 || true
done

echo "=== summary ==="
python3 - <<'PY'
import pathlib, re

out = pathlib.Path('frames')
for run in (1, 2, 3):
    start = out / f'start-{run}.txt'
    if not start.exists():
        continue
    text = start.read_text(errors='replace')
    total = re.search(r'TotalTime:\s*(\d+)', text)
    wait = re.search(r'WaitTime:\s*(\d+)', text)
    status = re.search(r'Status:\s*(\w+)', text)
    print(f'run {run}: {status.group(1) if status else "?"}'
          f', TotalTime {total.group(1) if total else "none"} ms'
          f', WaitTime {wait.group(1) if wait else "?"} ms')
    marks = out / f'marks-{run}.txt'
    if marks.exists():
        for line in marks.read_text(errors='replace').splitlines():
            if 'SpoolLoad: ' in line or 'SpoolStorage: ' in line:
                print('   ' + line.split('SpoolLoad: ')[-1].split('SpoolStorage: ')[-1].strip())
    mem = out / f'mem-{run}.txt'
    if mem.exists():
        values = [int(v) for v in re.findall(r'\d+', mem.read_text(errors='replace'))]
        if values:
            print(f'   memory: peak {max(values) // 1024} MB, ended {values[-1] // 1024} MB')

fresh = out / 'fresh-start.txt'
if fresh.exists():
    text = fresh.read_text(errors='replace')
    status = re.search(r'Status:\s*(\w+)', text)
    wait = re.search(r'WaitTime:\s*(\d+)', text)
    print(f'fresh install: {status.group(1) if status else "?"}'
          f', WaitTime {wait.group(1) if wait else "?"} ms')
PY
