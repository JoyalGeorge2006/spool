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

# The emulator is x86_64, so an arm64-only APK will not install on it at all:
# "install failed" after ninety seconds, which is what the last run did. Its own
# split is the right one to measure - 90 MB against 153 for the universal, the
# same code and the same startup path a phone runs.
APK=$(ls apk/*x86_64*.apk 2>/dev/null | head -1)
[ -n "${APK:-}" ] || APK=$(ls apk/*universal*.apk 2>/dev/null | head -1)
[ -n "${APK:-}" ] || APK=$(ls apk/*.apk 2>/dev/null | head -1)
if [ -z "${APK:-}" ]; then
  echo "no APK to install in apk/"
  exit 1
fi

# The app writes its startup marks to its own external files directory, which
# the shell user can read: no root, and the same path on any device. The internal
# diagnostics log stays internal, and a phone in someone's hand needs no
# debugger for this to work.
marks() {
  for path in \
    "/sdcard/Android/data/$PKG/files/diag/startup.txt" \
    "/storage/emulated/0/Android/data/$PKG/files/diag/startup.txt"; do
    out=$(adb shell cat "$path" 2>/dev/null | tr -d '\r')
    if [ -n "${out:-}" ]; then
      echo "--- $path"
      echo "$out"
      return 0
    fi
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
# The app's own clock, measured on the state that is actually different.
# am's WaitTime above is where the tool stops waiting for the activity to
# report itself drawn - on a loaded emulator that is a give-up time, not a
# first frame, and the two were being read as the same number. The app
# writes the first frame itself, at the draw, into the same file phase 2
# reads. Wait for the file rather than sampling at a fixed moment: an empty
# read would look like "no marks" when the truth is "not yet".
for wait in $(seq 1 20); do
  adb shell test -s "/sdcard/Android/data/$PKG/files/diag/startup.txt" >/dev/null 2>&1 && break
  sleep 1
done
marks > "$OUT/fresh-marks.txt" 2>&1 || true
# Long enough for an ANR to be raised and written down, if one is coming.
sleep 20
adb exec-out screencap -p > "$OUT/fresh-screen.png" || true
# The app writes the file a second time twelve seconds after the first
# frame, which is when the load marks (cache, feed, covers) are in it.
marks > "$OUT/fresh-marks-late.txt" 2>&1 || true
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
  # The app writes its trace at the first frame, and on a cold start that is
  # fifteen seconds in on this emulator - longer than the sampling above. Wait for
  # the file itself rather than reading at the moment the loop happens to end: an
  # empty marks file reads as "no data" when the truth is "not yet".
  for wait in $(seq 1 15); do
    adb shell test -s "/sdcard/Android/data/$PKG/files/diag/startup.txt" >/dev/null 2>&1 && break
    sleep 2
  done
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
            if re.match(r'^[a-z0-9._-]+=\d+ms$', line.strip()):
                print('   ' + line.strip())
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

# The clean install's own numbers. Until this existed, the only clean-install
# figure was am's WaitTime, which is a give-up time on a loaded host and was
# being compared against the used install's first frame as if it were the same
# measurement. This prints the app's own first frame beside the splits, so the
# two states can be read against each other.
fresh_marks = out / 'fresh-marks-late.txt'
if not fresh_marks.exists() or fresh_marks.stat().st_size == 0:
    fresh_marks = out / 'fresh-marks.txt'
if fresh_marks.exists():
    lines = fresh_marks.read_text(errors='replace').splitlines()
    wanted = ('first.frame', 'oncreate.end', 'compose.start', 'activity.start',
              'authstore', 'settings', 'load.cold.start')
    found = [line.strip() for line in lines
             if any(line.strip().startswith(w + '=') for w in wanted)]
    if found:
        print('fresh install, the app\'s own marks:')
        for line in found:
            print('   ' + line)
    else:
        print('fresh install: no marks in the trace file (the app did not reach a first frame)')
PY
