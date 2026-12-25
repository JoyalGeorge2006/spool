#!/usr/bin/env python3
"""Pick the previous releases to patch from, newest first.

A base is a published release that carries an arm64 APK and is not the release
being catalogued. Nothing is hardcoded: the list comes from the API response the
workflow already fetched, so a new release becomes a base the moment it exists.
"""
import json
import pathlib
import sys


def main(argv):
    if len(argv) != 4:
        print("usage: pick_bases.py RELEASES.json TARGET_TAG HOW_MANY", file=sys.stderr)
        return 2
    releases = json.loads(pathlib.Path(argv[1]).read_text())
    target = argv[2]
    want = int(argv[3])
    out = []
    for release in releases:
        if release.get("draft") or release.get("tag_name") == target:
            continue
        apks = [a for a in release.get("assets", []) if a["name"].lower().endswith(".apk")]
        arm = [a for a in apks if "arm64" in a["name"].lower()] or [
            a for a in apks if a["name"] == "spool.apk"
        ]
        if not arm:
            continue
        out.append((release["tag_name"], arm[0]["name"]))
        if len(out) >= want:
            break
    for tag, name in out:
        print("%s\t%s" % (tag, name))
    return 0 if out else 2


if __name__ == "__main__":
    raise SystemExit(main(sys.argv))
