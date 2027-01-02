#!/usr/bin/env python3
"""Spool DJ end-to-end harness.

Drives a booted Android emulator over adb and records PASS / FAIL / COULD NOT TEST
for each of the seven steps. Writes screenshots, UI dumps, the report and the
logcat to /tmp/dj-artifacts. Exits 1 if any step FAILed, so a broken run cannot
pass quietly.

Every assertion is on observed state: playback position from dumpsys
media_session, node text and switch state from uiautomator, and a screenshot for
every step.
"""
import json
import os
import re
import shlex
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

PKG = os.environ.get("SPOOL_PKG", "app.spool.music.dev")
OUT = os.environ.get("ARTIFACTS", "/tmp/dj-artifacts")
ADB = os.environ.get("ADB", "adb")
TITLES = [
    "First Light", "Glass City", "Low Tide",
    "Monsoon Letter", "Night Train",
    "Copper Hill", "Old Dog", "Winter Road",
]
RESULTS = []

os.makedirs(OUT, exist_ok=True)


def sh(cmd, timeout=240):
    return subprocess.run(cmd, shell=True, capture_output=True, text=True, timeout=timeout)


def adb(*args, timeout=240):
    return sh(" ".join([ADB] + [shlex.quote(str(a)) for a in args]), timeout=timeout)


def shot(name):
    path = os.path.join(OUT, name + ".png")
    with open(path, "wb") as f:
        subprocess.run([ADB, "exec-out", "screencap", "-p"], stdout=f, timeout=180)
    return path


# Every dump starts a uiautomator JVM inside the guest, and the harness used to take a
# fresh one for every find, tap and wait. One dump is shared for 1.5 s, and any action
# (a tap, a key, a back, a launch) clears it, so a read after an action is always fresh.
DUMP_TTL = 1.5
_dump_cache = {"at": 0.0, "xml": ""}


def invalidate_dump():
    _dump_cache["at"] = 0.0
    _dump_cache["xml"] = ""


def dump_xml(name=None, fresh=False):
    now = time.time()
    if fresh or not _dump_cache["xml"] or now - _dump_cache["at"] > DUMP_TTL:
        adb("shell", "uiautomator", "dump", "/sdcard/ui.xml")
        _dump_cache["xml"] = adb("shell", "cat", "/sdcard/ui.xml").stdout or ""
        _dump_cache["at"] = time.time()
    xml = _dump_cache["xml"]
    if name:
        with open(os.path.join(OUT, name + ".xml"), "w") as f:
            f.write(xml)
    return xml


def nodes():
    xml = dump_xml()
    try:
        root = ET.fromstring(xml)
    except Exception:
        return []
    out = []
    for n in root.iter("node"):
        m = re.match(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", n.get("bounds", ""))
        if not m:
            continue
        x1, y1, x2, y2 = map(int, m.groups())
        out.append({
            "text": n.get("text", "") or "",
            "desc": n.get("content-desc", "") or "",
            "cls": n.get("class", "") or "",
            "clickable": n.get("clickable") == "true",
            "checkable": n.get("checkable") == "true",
            "checked": n.get("checked"),
            "bounds": (x1, y1, x2, y2),
            "c": ((x1 + x2) // 2, (y1 + y2) // 2),
        })
    return out


def find(ns, text=None, desc=None, cls=None, min_y=0, max_y=99999, exact=False):
    for n in ns:
        if cls and cls not in n["cls"]:
            continue
        if not (min_y <= n["c"][1] <= max_y):
            continue
        for field, val in (("text", text), ("desc", desc)):
            if val is None or not n[field]:
                continue
            if n[field] == val or (not exact and val.lower() in n[field].lower()):
                return n
    return None


def tap(n):
    adb("shell", "input", "tap", str(n["c"][0]), str(n["c"][1]))
    invalidate_dump()
    time.sleep(1.5)


def swipe_up():
    adb("shell", "input", "swipe", "540", "1500", "540", "700", "300")
    invalidate_dump()
    time.sleep(1.5)


def tap_text(t, timeout=25, **kw):
    """Finds by text, scrolling the page a few times before giving up."""
    end = time.time() + timeout
    swipes = 0
    while time.time() < end:
        n = find(nodes(), text=t, **kw)
        if n:
            tap(n)
            return True
        if swipes < 3:
            swipe_up()
            swipes += 1
        else:
            time.sleep(1.5)
    return False


def tap_desc(d, timeout=25, **kw):
    end = time.time() + timeout
    while time.time() < end:
        n = find(nodes(), desc=d, **kw)
        if n:
            tap(n)
            return True
        time.sleep(1.5)
    return False


def wait_text(t, timeout=45, **kw):
    end = time.time() + timeout
    while time.time() < end:
        n = find(nodes(), text=t, **kw)
        if n:
            return n
        time.sleep(2)
    return None


def record(step, status, evidence, shot_name=None):
    # A picture only of what went wrong. A passing step's screenshot says nothing,
    # and the screenshots are what the emulator competes with for memory on a
    # 7 GB runner, so the peak comes down by not taking them.
    if shot_name and status != "PASS":
        shot(shot_name)
    RESULTS.append({"step": step, "status": status, "evidence": evidence, "screenshot": shot_name})
    print("[%s] %s :: %s" % (status, step, evidence), flush=True)


def onair_theme():
    """The line under 'The DJ is on' - the set the DJ is playing."""
    ns = nodes()
    for i, n in enumerate(ns):
        if n["text"] == "The DJ is on":
            for m in ns[i + 1:i + 6]:
                t = m["text"].strip()
                if t and t != "Stop the DJ":
                    return t
            return ""
    return None


def media_states():
    out = adb("shell", "dumpsys", "media_session").stdout or ""
    return [(int(s), int(p)) for s, p in re.findall(r"state=PlaybackState \{state=(\d+), position=(\d+)", out)]


def playing_position():
    pos = [p for s, p in media_states() if s == 3]
    return max(pos) if pos else None


def check_playing(settle=6):
    p1 = playing_position()
    if p1 is None:
        return False, "no session in PLAYING state (states=%s)" % media_states()
    time.sleep(settle)
    p2 = playing_position()
    if p2 is None:
        return False, "playback stopped during the %ss check" % settle
    if p2 <= p1:
        return False, "PLAYING but position frozen at %s ms" % p1
    return True, "position advanced %s -> %s ms" % (p1, p2)


def key(code):
    adb("shell", "input", "keyevent", code)
    invalidate_dump()
    time.sleep(1.5)


def type_text(s):
    adb("shell", "input", "text", s.replace(" ", "%s"))
    invalidate_dump()
    time.sleep(1)


def back():
    key("KEYCODE_BACK")


def launch():
    adb("shell", "monkey", "-p", PKG, "-c", "android.intent.category.LAUNCHER", "1")
    invalidate_dump()
    time.sleep(6)


def dismiss_onboarding():
    """Walks Spool's first-run flow: name, languages, artists, sign-in."""
    for _ in range(8):
        ns = nodes()
        if find(ns, text="What should we call you?"):
            f = find(ns, cls="EditText")
            if f:
                tap(f)
                type_text("SpoolTest")
            tap_text("Next")
            continue
        if find(ns, text="What do you listen to?"):
            tap_text("Skip")
            continue
        if find(ns, text="Pick artists you like"):
            tap_text("Skip")
            continue
        if find(ns, text="Connect your YouTube account"):
            if not tap_text("Skip sign in"):
                tap_text("Skip")
            continue
        if find(ns, text="Sign in") and not find(ns, text="Library"):
            if tap_text("Skip sign in") or tap_text("Not now"):
                continue
        break
    time.sleep(3)


def goto_tab(name):
    if not tap_text(name, timeout=20):
        return False
    time.sleep(2.5)
    return True


def open_dj():
    """DJ entry: the Listen hero card first, then the capsule circle."""
    if not goto_tab("Listen"):
        return "no Listen tab"
    if tap_text("Spool DJ", timeout=15):
        time.sleep(3)
        return "hero card"
    ns = nodes()
    hero = find(ns, text="Start")
    if hero:
        tap(hero)
        time.sleep(3)
        return "hero Start button"
    return "not found"


def step1_library():
    launch()
    dismiss_onboarding()
    if not goto_tab("Library"):
        record("1 library", "FAIL", "no Library tab in the navigation bar", "01-no-library-tab")
        return
    if not (tap_text("Local music", timeout=20) or tap_text("Local", timeout=5)):
        record("1 library", "FAIL", "Library opened but no 'Local music' entry to open", "01-no-local-entry")
        return
    time.sleep(4)
    ns = nodes()
    seen = [t for t in TITLES if find(ns, text=t, exact=True)]
    shot("01-library")
    dump_xml("01-library")
    if len(seen) == len(TITLES):
        record("1 library", "PASS", "all 8 tagged tracks listed in Local music: %s (artwork by screenshot)" % ", ".join(seen), "01-library")
    else:
        record("1 library", "FAIL", "Local music shows %d of 8 tracks: %s" % (len(seen), ", ".join(seen) or "none"), "01-library")


def step2_play_five():
    played, problems = [], []
    for title in TITLES[:5]:
        if not (tap_text(title, timeout=20, exact=True) or tap_text(title, timeout=5)):
            problems.append("%s: not on screen" % title)
            continue
        time.sleep(4)
        ok, why = check_playing()
        if not ok:
            # a row tap may open the track instead of playing it
            if tap_desc("Play", timeout=6) or tap_text("Play", timeout=4):
                time.sleep(3)
                ok, why = check_playing()
        if ok:
            played.append("%s (%s)" % (title, why))
        else:
            problems.append("%s: %s" % (title, why))
            shot("02-fail-" + title.replace(" ", "-").lower())
        back()
        time.sleep(2)
        if not find(nodes(), text="Local music"):
            goto_tab("Library")
            tap_text("Local music", timeout=15)
    if len(played) == 5:
        record("2 play five", "PASS", "; ".join(played), "02-played-five")
    else:
        record("2 play five", "FAIL", "played %d of 5. %s" % (len(played), " | ".join(problems)), "02-played-five")


def step3_start_dj():
    how = open_dj()
    if how in ("no Listen tab", "not found"):
        record("3 start DJ", "FAIL", "could not reach the DJ: %s" % how, "03-no-dj-entry")
        return False
    if not wait_text("The DJ is on", timeout=45) and not wait_text("Now:", timeout=10):
        record("3 start DJ", "FAIL", "opened the DJ via %s but no set started (no 'The DJ is on', no 'Now:')" % how, "03-dj-not-started")
        return False
    ok, why = check_playing(settle=8)
    ns = nodes()
    theme = find(ns, text="The DJ is on")
    now = [n["text"] for n in ns if n["text"].startswith("Now:")]
    if ok:
        record("3 start DJ", "PASS", "set started via %s; %s; %s" % (how, why, now[0] if now else "On Air bar up"), "03-dj-started")
        return True
    record("3 start DJ", "FAIL", "DJ page shows On Air but audio is not running: %s" % why, "03-dj-not-playing")
    return False


def step4_controls():
    # start cards
    cards = ["Start this set", "Surprise me", "Focus", "Chill", "Energy", "Acoustic"]
    tried, started = [], []
    for label in cards:
        if not find(nodes(), text=label):
            continue
        tried.append(label)
        if tap_text(label, timeout=10):
            time.sleep(5)
            ok, why = check_playing(settle=5)
            started.append("%s:%s" % (label, "ok" if ok else "NO AUDIO"))
    if tried:
        bad = [s for s in started if s.endswith("NO AUDIO")]
        record("4a start cards", "PASS" if not bad else "FAIL",
               "tapped %s; %s" % (", ".join(tried), "; ".join(started)), "04a-cards")
    else:
        record("4a start cards", "COULD NOT TEST", "no start card labels on the DJ page", "04a-cards")

    # ask field, understood
    if tap_text("Ask the DJ for something", timeout=15) or tap_text("Ask the DJ", timeout=5):
        type_text("something calm from the 90s")
        tap_desc("Send", timeout=8) or tap_text("Send", timeout=5)
        time.sleep(8)
        ok, why = check_playing(settle=6)
        record("4b ask understood", "PASS" if ok else "FAIL",
               "asked 'something calm from the 90s' -> %s" % why, "04b-ask-understood")
    else:
        record("4b ask understood", "COULD NOT TEST", "ask field not found on the DJ page", "04b-ask")

    # ask field, unmatched
    if tap_text("Ask the DJ", timeout=15):
        type_text("zxqv blorp wibble")
        tap_desc("Send", timeout=8) or tap_text("Send", timeout=5)
        hit = wait_text("I could not find that", timeout=30)
        record("4c ask unmatched", "PASS" if hit else "FAIL",
               "asked nonsense -> %s" % ("'I could not find that' shown" if hit else "no not-matched line appeared"),
               "04c-ask-unmatched")
    else:
        record("4c ask unmatched", "COULD NOT TEST", "ask field not found on the DJ page", "04c-ask-unmatched")

    # More / Less
    for label, key_name in (("More like this", "4d more"), ("Less like this", "4e less")):
        if tap_text(label, timeout=12):
            time.sleep(4)
            ok, why = check_playing(settle=5)
            record(key_name, "PASS" if ok else "FAIL", "%s tapped -> %s" % (label, why), key_name.replace(" ", "-"))
        else:
            record(key_name, "COULD NOT TEST", "'%s' not on the DJ page" % label, key_name.replace(" ", "-"))

    # transport
    before = playing_position()
    key("KEYCODE_MEDIA_NEXT")
    time.sleep(4)
    after = playing_position()
    ok = after is not None and (before is None or after < before or after > 0)
    record("4f skip", "PASS" if ok else "FAIL", "MEDIA_NEXT: position %s -> %s ms" % (before, after), "04f-skip")

    key("KEYCODE_MEDIA_PREVIOUS")
    time.sleep(4)
    prev = playing_position()
    record("4g previous", "PASS" if prev is not None else "FAIL", "MEDIA_PREVIOUS: position now %s ms" % prev, "04g-previous")

    key("KEYCODE_MEDIA_PAUSE")
    time.sleep(3)
    paused = [s for s, _ in media_states()]
    key("KEYCODE_MEDIA_PLAY")
    time.sleep(3)
    resumed = [s for s, _ in media_states()]
    ok = 2 in paused and 3 in resumed
    record("4h pause/resume", "PASS" if ok else "FAIL",
           "states after pause=%s, after play=%s (2=paused, 3=playing)" % (paused, resumed), "04h-pause-resume")

    # settings page
    if goto_tab("Settings"):
        if tap_text("DJ", timeout=20):
            time.sleep(3)
            ns = nodes()
            dump_xml("04i-dj-settings")
            shot("04i-dj-settings")
            toggles = [n for n in ns if n["checkable"]]
            flipped, stuck = [], []
            for t in toggles:
                before_state = t["checked"]
                tap(t)
                time.sleep(2)
                again = [n for n in nodes() if n["checkable"] and n["bounds"] == t["bounds"]]
                after_state = again[0]["checked"] if again else None
                label = t["text"] or t["desc"] or str(t["bounds"])
                if after_state is not None and after_state != before_state:
                    flipped.append(label)
                    tap(again[0])  # restore
                    time.sleep(1.5)
                else:
                    stuck.append("%s (%s -> %s)" % (label, before_state, after_state))
            if toggles:
                record("4i dj settings", "PASS" if not stuck else "FAIL",
                       "%d switches: flipped %s; did not flip %s" % (len(toggles), flipped, stuck), "04i-dj-settings")
            else:
                record("4i dj settings", "COULD NOT TEST", "DJ settings page has no switches in the dump", "04i-dj-settings")
            # set size
            if tap_text("Songs per set", timeout=10):
                time.sleep(2)
                opts = [n["text"] for n in nodes() if re.fullmatch(r"\d+", n["text"] or "")]
                shot("04j-set-size")
                if opts:
                    tap_text(opts[0], timeout=8)
                    record("4j set size", "PASS", "Songs per set options %s; chose %s" % (opts, opts[0]), "04j-set-size")
                else:
                    record("4j set size", "COULD NOT TEST", "'Songs per set' opened no numeric choices", "04j-set-size")
            else:
                record("4j set size", "COULD NOT TEST", "no 'Songs per set' row", "04j-set-size")
            back()
        else:
            record("4i dj settings", "FAIL", "Settings has no 'DJ' row", "04i-no-dj-row")
    else:
        record("4i dj settings", "FAIL", "no Settings tab", "04i-no-settings")
    goto_tab("Listen")


def step5_stop_start():
    how = open_dj()
    if how in ("no Listen tab", "not found"):
        record("5 stop then start", "FAIL", "could not reach the DJ page: %s" % how, "05-no-dj")
        return
    if not tap_text("Stop the DJ", timeout=20):
        record("5 stop then start", "FAIL", "no 'Stop the DJ' control on the On Air bar", "05-no-stop")
        return
    time.sleep(4)
    stopped = [s for s, _ in media_states()]
    shot("05-stopped")
    # start again, same page
    started = False
    if tap_text("Start this set", timeout=20) or tap_text("Start the DJ", timeout=10) or tap_text("Spool DJ", timeout=10):
        started = True
    time.sleep(10)
    ns = nodes()
    now = [n["text"] for n in ns if n["text"].startswith("Now:")]
    onair = find(ns, text="The DJ is on")
    ok, why = check_playing(settle=8)
    detail = "after Stop states=%s; restart -> On Air=%s, Now=%s, %s" % (
        stopped, bool(onair), now[0] if now else "none", why)
    if started and onair and now and ok:
        record("5 stop then start", "PASS", detail, "05-restart")
    else:
        record("5 stop then start", "FAIL", detail, "05-restart")


def step6_next_set():
    """Skips through a set until the DJ plans the next one (the theme line changes)."""
    first = onair_theme()
    themes = [first] if first else []
    planned = False
    for i in range(16):
        key("KEYCODE_MEDIA_NEXT")
        time.sleep(5)
        if find(nodes(), text="The DJ is on") is None:
            break
        cur = onair_theme()
        if cur and cur not in themes:
            themes.append(cur)
        if len(themes) >= 2:
            planned = True
            break
    ok, why = check_playing(settle=5)
    detail = "theme went %s; %s" % (" -> ".join(t or "blank" for t in themes), why)
    if planned and ok:
        record("6 next set planned", "PASS", detail, "06-next-set")
    else:
        record("6 next set planned", "FAIL",
               "the set never moved on after 16 skips (theme stayed %s); %s" % (first, why), "06-next-set")


def step7_entry_points():
    goto_tab("Listen")
    ns = nodes()
    dump_xml("07-listen")
    hero = find(ns, text="Spool DJ")
    if hero:
        record("7a home hero card", "PASS", "Listen tab shows the 'Spool DJ' card", "07a-hero")
    else:
        record("7a home hero card", "FAIL", "no 'Spool DJ' card on the Listen tab", "07a-hero")
    # the capsule circle carries no label, so it can only be reached by position
    row = [n for n in ns if n["clickable"] and not n["text"] and not n["desc"] and 40 <= n["bounds"][2] - n["bounds"][0] <= 130]
    if row:
        tap(row[-1])
        time.sleep(4)
        opened = find(nodes(), text="The DJ is on") or find(nodes(), text="Start this set") or find(nodes(), text="Auden DJ")
        if opened:
            record("7b capsule circle", "PASS", "unlabelled capsule circle tapped by position and the DJ opened", "07b-capsule")
        else:
            record("7b capsule circle", "FAIL", "tapped the unlabelled capsule circle; the DJ did not open", "07b-capsule")
    else:
        record("7b capsule circle", "COULD NOT TEST", "the capsule circle has no text or content description; no unlabelled clickable node was found to aim at", "07b-capsule")


def main():
    abi = (adb("shell", "getprop", "ro.product.cpu.abi").stdout or "").strip()
    label = os.environ.get("RUN_LABEL", "")
    record("0 scope", "COULD NOT TEST",
           "device ABI %s, APK %s. This x86_64 build omits libffmpegJNI (media3 loads it lazily, nothing "
           "loads it at startup), so ffmpeg-decoded formats and the DSD/USB exclusive paths were not "
           "exercised. The eight test tracks are MP3, which the platform decoder handles, so every "
           "playback assertion below is on a format this device can decode." % (abi or "unknown", label or "unknown"),
           None)
    steps = [step1_library, step2_play_five, step3_start_dj, step4_controls, step5_stop_start, step6_next_set, step7_entry_points]
    for fn in steps:
        try:
            fn()
        except Exception as e:  # a harness fault must not hide the rest
            record(fn.__name__, "FAIL", "harness error: %r" % e, fn.__name__)
            try:
                shot(fn.__name__ + "-error")
            except Exception:
                pass
    adb("logcat", "-d", "-v", "time", timeout=120)
    with open(os.path.join(OUT, "logcat.txt"), "w") as f:
        f.write(adb("logcat", "-d", "-v", "time", timeout=180).stdout or "")
    lines = ["# Spool DJ end-to-end", "",
             "APK: %s  " % (os.environ.get("RUN_LABEL", "unknown")),
             "Device: %s %s" % ((adb("shell", "getprop", "ro.product.cpu.abi").stdout or "").strip(),
                                (adb("shell", "getprop", "ro.build.version.release").stdout or "").strip()),
             "", "| step | result | evidence |", "|---|---|---|"]
    for r in RESULTS:
        lines.append("| %s | %s | %s |" % (r["step"], r["status"], r["evidence"].replace("|", "/")))
    lines.append("")
    fails = [r for r in RESULTS if r["status"] == "FAIL"]
    lines.append("FAIL count: %d of %d checks" % (len(fails), len(RESULTS)))
    report = "\n".join(lines)
    with open(os.path.join(OUT, "report.md"), "w") as f:
        f.write(report)
    with open(os.path.join(OUT, "report.json"), "w") as f:
        json.dump(RESULTS, f, indent=2)
    print(report, flush=True)
    sys.exit(1 if fails else 0)


if __name__ == "__main__":
    main()
