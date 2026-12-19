#!/usr/bin/env python3
"""Drives the widget proof on a booted emulator.

What it does, in order, and it prints each step so a failed run still says where
it stopped:

  1. seeds the widget's stored playback state, so the widgets have a track and a
     real cover URL to draw without needing a signed-in account or a working
     stream;
  2. puts all three widgets on the home screen through the launcher's own widget
     picker, the way a person does;
  3. screenshots all three with the track loaded (this is the cover fix);
  4. changes the state and screenshots all three again after each change, so the
     three can be compared for the same glyph at the same moment;
  5. taps the play/pause control on one widget and screenshots the rest, to see
     whether one tap moves all of them.

Every screenshot and every UI dump is kept under proof/ so the run leaves its own
evidence behind.
"""

import os
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

OUT = "proof"
W, H = 1080, 2400  # replaced from `wm size` at start


def run(cmd, check=False, quiet=True):
    r = subprocess.run(cmd, shell=True, capture_output=True, text=True)
    if not quiet:
        print("$", cmd)
        print(r.stdout[-4000:], r.stderr[-2000:])
    if check and r.returncode != 0:
        print("FAILED:", cmd, r.returncode, r.stderr[-800:])
        raise SystemExit(1)
    return r.stdout.strip()


def adb(cmd, check=False):
    return run("adb " + cmd, check=check)


def shot(name):
    path = f"{OUT}/{name}.png"
    adb(f"exec-out screencap -p > {path}")
    print("  shot:", path, os.path.getsize(path) if os.path.exists(path) else "MISSING")


def dump(name):
    """The launcher's view hierarchy, saved and returned as (text, bounds) nodes.

    Read on stdout rather than through a file and a pull: on this image the file
    route produced no output at all, and a silent empty dump is worse than a
    loud one.
    """
    xml = adb("exec-out uiautomator dump /dev/tty")
    if "<hierarchy" not in xml:
        print("  uiautomator said:", xml.strip()[:300])
        said = adb("shell uiautomator dump /sdcard/ui.xml")
        print("  file route said:", said.strip()[:300])
        xml = adb("exec-out cat /sdcard/ui.xml")
    if "<hierarchy" not in xml:
        print("  no hierarchy at all; first 300 characters:", xml.strip()[:300])
        return []
    open(f"{OUT}/{name}.xml", "w").write(xml)
    nodes = []
    try:
        root = ET.fromstring(xml[xml.index("<"):])
    except ET.ParseError as e:
        print("  dump did not parse:", e)
        return []
    for n in root.iter("node"):
        label = (n.get("text") or "") + "|" + (n.get("content-desc") or "")
        m = re.match(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", n.get("bounds") or "")
        if not m:
            continue
        x1, y1, x2, y2 = map(int, m.groups())
        nodes.append({"label": label, "cx": (x1 + x2) // 2, "cy": (y1 + y2) // 2,
                      "w": x2 - x1, "h": y2 - y1})
    print(f"  {name}: {len(nodes)} nodes")
    return nodes


def find(nodes, needle, min_size=0):
    needle = needle.lower()
    for n in nodes:
        if needle in n["label"].lower() and n["w"] >= min_size and n["h"] >= min_size:
            return n
    return None


def tap(x, y):
    adb(f"shell input tap {x} {y}")
    time.sleep(1.5)


def long_press(x, y, ms=1200):
    adb(f"shell input swipe {x} {y} {x} {y} {ms}")
    time.sleep(1.5)


def drag(x1, y1, x2, y2, ms=1500):
    adb(f"shell input draganddrop {x1} {y1} {x2} {y2} {ms}")
    time.sleep(2.0)


TRACKS = [
    ("dQw4w9WgXcQ", "Never Gonna Give You Up", "Rick Astley"),
    ("djV11Xbc914", "Take On Me", "a-ha"),
]

SEED = """<?xml version='1.0' encoding='utf-8' standalone='yes' ?>
<map>
    <string name="media_id">{video_id}</string>
    <string name="title">{title}</string>
    <string name="artist">{artist}</string>
    <string name="artwork">https://i.ytimg.com/vi/{video_id}/hqdefault.jpg</string>
    <boolean name="playing" value="{playing}" />
    <boolean name="has_previous" value="true" />
    <boolean name="has_next" value="true" />
    <boolean name="liked" value="false" />
    <boolean name="can_like" value="true" />
    <boolean name="shuffle" value="false" />
</map>
"""

PKG = "app.spool.music"
PREFS = f"/data/data/{PKG}/shared_prefs/bitchord_widget.xml"


def seed(playing, track=0):
    video_id, title, artist = TRACKS[track]
    local = "/tmp/bitchord_widget.xml"
    open(local, "w").write(SEED.format(
        video_id=video_id, title=title, artist=artist,
        playing="true" if playing else "false",
    ))
    adb(f"push {local} /data/local/tmp/bitchord_widget.xml")
    adb(f"shell mkdir -p /data/data/{PKG}/shared_prefs")
    adb(f"shell 'cat /data/local/tmp/bitchord_widget.xml > {PREFS}'")
    adb(f"shell 'chown $(stat -c %u:%g /data/data/{PKG}) /data/data/{PKG}/shared_prefs {PREFS}'")
    adb(f"shell chmod 771 /data/data/{PKG}/shared_prefs")
    adb(f"shell chmod 660 {PREFS}")
    adb(f"shell restorecon -R /data/data/{PKG}/shared_prefs")
    print(f"  seeded track {track} ({TRACKS[track][1]}), playing = {playing}")


def wait_for_launcher(limit=12):
    """The emulator boots to a blank or locked screen; nothing is placed until
    the launcher itself is the focused window."""
    for i in range(limit):
        focus = adb("shell dumpsys window | grep -E 'mCurrentFocus' | head -1")
        print(f"  focus {i}: {focus.strip()[:120]}")
        if "launcher" in focus.lower():
            return True
        adb("shell input keyevent KEYCODE_WAKEUP")
        adb("shell wm dismiss-keyguard")
        adb("shell input keyevent KEYCODE_HOME")
        time.sleep(5)
    print("  THE LAUNCHER NEVER CAME UP")
    return False


def wait_ready(limit=40):
    """The package service comes up minutes after boot on an emulated CPU."""
    for i in range(limit):
        r = subprocess.run("adb shell cmd package list packages", shell=True,
                           capture_output=True, text=True)
        if r.returncode == 0 and "package:" in r.stdout:
            print(f"  package service up after about {i * 10}s")
            return True
        time.sleep(10)
    print("  PACKAGE SERVICE NEVER CAME UP")
    return False


def install(apk):
    for attempt in range(3):
        r = subprocess.run(f"adb install -r {apk}", shell=True, capture_output=True, text=True)
        out = (r.stdout + r.stderr).strip()
        print(f"  install attempt {attempt + 1}: {out[:400]}")
        if r.returncode == 0 and "Success" in r.stdout:
            return True
        time.sleep(30)
    return False


def widget_count():
    """How many widget instances the system currently has bound."""
    out = adb("shell dumpsys appwidget")
    return out.count("appWidgetId=") or out.count("appWidgetId")


def refresh_all():
    """Asks each provider to redraw, which is what a state change does.

    Sent as root, which is allowed to reach a provider that is not exported —
    the launcher is the only other thing that may.
    """
    for provider in ("MediaWidgetSquare", "MediaWidgetWide", "MediaWidgetPill"):
        adb(f"shell am broadcast -a android.appwidget.action.APPWIDGET_UPDATE "
            f"-n {PKG}/com.music.bitchord.widget.{provider} --user 0")
    time.sleep(4)


def place_widgets():
    """All three, through the launcher's widget picker."""
    adb("shell input keyevent KEYCODE_HOME")
    time.sleep(3)
    shot("00-home-empty")
    time.sleep(3)
    shot("00b-home-again")
    a = os.path.getsize(f"{OUT}/00-home-empty.png") if os.path.exists(f"{OUT}/00-home-empty.png") else 0
    b = os.path.getsize(f"{OUT}/00b-home-again.png") if os.path.exists(f"{OUT}/00b-home-again.png") else 0
    print(f"  framebuffer: {a} bytes then {b} bytes")
    if a == b and a < 30000:
        print("  SCREEN IS STATIC — the display is almost certainly off or blank")

    nodes = dump("01-home")
    print("  home nodes:", len(nodes))
    long_press(W // 2, H // 2)
    shot("02-home-longpress")
    nodes = dump("02-home-longpress")
    widgets = find(nodes, "widget")
    if not widgets:
        print("  no Widgets entry; dumping labels:")
        for n in nodes[:40]:
            print("   ", n["label"][:60], n["cx"], n["cy"])
        return False
    tap(widgets["cx"], widgets["cy"])
    time.sleep(2)
    shot("03-widget-picker")
    nodes = dump("03-widget-picker")

    spool = find(nodes, "spool")
    if not spool:
        # The picker lists apps; scroll down looking for Spool.
        for i in range(6):
            adb(f"shell input swipe {W // 2} {int(H * 0.75)} {W // 2} {int(H * 0.35)} 400")
            time.sleep(1.2)
            nodes = dump(f"03-widget-picker-{i}")
            spool = find(nodes, "spool")
            if spool:
                break
    if not spool:
        print("  Spool not in the picker; labels were:")
        for n in nodes[:60]:
            print("   ", n["label"][:60], n["cx"], n["cy"])
        shot("03-widget-picker-missing")
        return False
    tap(spool["cx"], spool["cy"])
    time.sleep(2)
    shot("04-spool-widgets")
    nodes = dump("04-spool-widgets")

    placed = 0
    for want, drop in (("4x2", (int(W * 0.5), int(H * 0.30))),
                       ("2x2", (int(W * 0.25), int(H * 0.55))),
                       ("4x1", (int(W * 0.5), int(H * 0.72)))):
        nodes = dump(f"05-before-{want}")
        target = None
        for n in nodes:
            label = n["label"].lower()
            if "now playing" in label and want.replace("x", "") in label.replace("×", "").replace("x", ""):
                target = n
                break
        if not target:
            for n in nodes:
                if "now playing" in n["label"].lower():
                    target = n
                    break
        if not target:
            print(f"  no preview for {want}; labels were:")
            for n in nodes[:60]:
                print("   ", n["label"][:60], n["cx"], n["cy"])
            continue
        before = widget_count()
        # Some launchers add the widget on a tap; most want a drag. Try the tap
        # first because it cannot leave a widget half-placed.
        tap(target["cx"], target["cy"])
        time.sleep(2)
        if widget_count() > before:
            placed += 1
            shot(f"07-placed-{want}")
            adb("shell input keyevent KEYCODE_HOME")
            time.sleep(2)
            continue
        long_press(target["cx"], target["cy"])
        shot(f"06-dragging-{want}")
        drag(target["cx"], target["cy"], drop[0], drop[1])
        if widget_count() > before:
            placed += 1
        shot(f"07-placed-{want}")
        time.sleep(1)
    print("  placed", placed, "widgets; the system counts", widget_count())
    return placed > 0


def main():
    global W, H
    size = adb("shell wm size")
    m = re.search(r"(\d+)x(\d+)", size)
    if m:
        W, H = int(m.group(1)), int(m.group(2))
    print("screen", W, H)
    os.makedirs(OUT, exist_ok=True)

    if not wait_ready():
        return 1
    # The default AOSP image boots at 320x640, which has no room for a 4x2
    # widget, so the job asks the runner for a phone-sized AVD profile instead.
    # Overriding the size here with `wm size` was tried and is not used: on this
    # image the override leaves the display without a colour buffer, and every
    # screencap comes back as an identical black frame (12504 bytes each, one
    # for every step) while the widgets are still placed behind it. If the
    # screen is already phone-sized, leave it alone.
    if W < 720:
        print("  screen is", W, "wide: asking for a phone-sized one")
        adb("shell wm size 1080x2400")
        adb("shell wm density 420")
        time.sleep(5)
        size = adb("shell wm size")
        m = re.search(r"(\d+)x(\d+)", size)
        if m:
            W, H = int(m.group(1)), int(m.group(2))
        print("  screen now", W, H)
    # The screen has to be on and stay on: a black framebuffer cannot be aimed
    # at, and every screenshot would be the same solid frame.
    adb("shell svc power stayon true")
    adb("shell settings put system screen_off_timeout 2147483647")
    adb("shell input keyevent 224")
    print("  power:", adb("shell dumpsys power | grep -E 'mWakefulness|Display Power' | head -3"))
    adb("shell input keyevent KEYCODE_WAKEUP")
    adb("shell wm dismiss-keyguard")
    adb("shell input keyevent KEYCODE_HOME")
    time.sleep(5)
    if not wait_for_launcher():
        print("LAUNCHER NEVER CAME UP")
        return 1
    adb("root")
    time.sleep(5)
    adb("wait-for-device")
    print("whoami:", adb("shell whoami"))
    if not install("apk/target.apk"):
        print("INSTALL FAILED")
        return 1
    print("packages:", adb(f"shell pm path {PKG}"))
    print("version:", adb(f"shell dumpsys package {PKG} | grep -E 'versionCode|versionName' | head -2"))

    seed(False, 0)
    placed = place_widgets()
    refresh_all()
    shot("10-paused-track-one")

    seed(True, 0)
    refresh_all()
    shot("11-playing-track-one")

    # A different track, still playing: every instance has to move to it, or one
    # of them is left showing the track before.
    seed(True, 1)
    refresh_all()
    shot("12-playing-track-two")

    seed(False, 1)
    refresh_all()
    shot("13-paused-track-two")

    print("=== widget instances the system knows about")
    print(adb("shell dumpsys appwidget | grep -E 'provider=|appWidgetId|package' | head -40"))

    if placed:
        # One tap on one widget: the widget binds the session and the service
        # republishes, which is the path that has to move all three.
        shot("14-before-tap")
        tap(int(W * 0.5), int(H * 0.62))
        time.sleep(6)
        shot("15-after-tap")
    print("done")
    return 0


if __name__ == "__main__":
    sys.exit(main() or 0)
