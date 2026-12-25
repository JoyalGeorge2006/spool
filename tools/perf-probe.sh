#!/usr/bin/env bash
# Where a launch's time goes, measured on the build people install.
#
# Installs the release APK from the artifact the workflow already downloaded,
# then starts it cold three times. Each run records:
#
#   - `am start -W`'s own numbers, which is what Android calls cold start
#   - every SpoolPerf mark, in milliseconds since the process started, so the
#     feed, the row and each batch of covers can be placed on one timeline
#   - frame timings for the launch from gfxinfo, which says whether the app is
#     missing frames while it waits
#
# Run it with the APKs in apk/ (unzipped from the release artifact).
set -euo pipefail
PKG=app.spool.music
OUT=frames
mkdir -p "$OUT"

APK=$(ls apk/*universal*.apk 2>/dev/null | head -1)
[ -n "${APK:-}" ] || APK=$(ls apk/*.apk 2>/dev/null | head -1)
if [ -z "${APK:-}" ]; then
  echo "no APK to install in apk/"
  exit 1
fi
echo "installing $APK"
adb install -r -g "$APK"
adb shell dumpsys package "$PKG" | grep -m1 versionName || true

for run in 1 2 3; do
  adb logcat -c || true
  adb shell am force-stop "$PKG"
  adb shell dumpsys gfxinfo "$PKG" reset >/dev/null 2>&1 || true
  sleep 2
  echo "=== run $run ==="
  adb shell am start -W -n "$PKG/com.music.bitchord.MainActivity" | tee "$OUT/start-$run.txt"
  # Long enough for the row to compose, the feed to land and the covers to draw.
  sleep 25
  adb logcat -d -s SpoolPerf:I > "$OUT/marks-$run.txt" || true
  cat "$OUT/marks-$run.txt"
  adb shell dumpsys gfxinfo "$PKG" > "$OUT/gfx-$run.txt" 2>&1 || true
  # The row as it ended up, so the numbers have a picture beside them.
  adb exec-out screencap -p > "$OUT/screen-$run.png" || true
done

echo "=== summary ==="
python3 - <<'PY'
import pathlib, re

out = pathlib.Path('frames')
for run in (1, 2, 3):
    start = out / f'start-{run}.txt'
    marks = out / f'marks-{run}.txt'
    if not start.exists():
        continue
    text = start.read_text(errors='replace')
    total = re.search(r'TotalTime:\s*(\d+)', text)
    wait = re.search(r'WaitTime:\s*(\d+)', text)
    print(f'run {run}: cold start TotalTime {total.group(1) if total else "?"} ms'
          f', WaitTime {wait.group(1) if wait else "?"} ms')
    if marks.exists():
        lines = [l.split('ms ', 1)[1].strip() for l in marks.read_text(errors='replace').splitlines() if 'ms ' in l]
        order = []
        seen = set()
        for l in lines:
            name = l.split(' ')[0] if l else ''
            if name and name not in seen:
                seen.add(name)
                order.append(name)
        print('   marks: ' + ', '.join(order))
PY
