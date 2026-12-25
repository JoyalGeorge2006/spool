#!/usr/bin/env python3
"""Rebuild every patch through the app's own decoder and compare it to the target.

A patch the generator believes in but the decoder refuses is worse than no patch:
the phone would find out instead of the build. This runs the compiled SpoolDelta
(the same source the APK ships) over each base and patch, then checks the result
against the target's size and sha256 - both, because a patch that lands the right
length and the wrong bytes is exactly the failure worth catching.

Needs /tmp/delta-classes on the classpath, built by the workflow step before it.
"""
import hashlib
import json
import pathlib
import subprocess
import sys

CLASSES = "/tmp/delta-classes"
OUT = pathlib.Path("/tmp/rebuilt.apk")


def sha256(path):
    digest = hashlib.sha256()
    with open(path, "rb") as handle:
        for chunk in iter(lambda: handle.read(1 << 20), b""):
            digest.update(chunk)
    return digest.hexdigest()


def main(argv):
    if len(argv) != 2:
        print("usage: verify_patches.py PATCH-PLAN.json", file=sys.stderr)
        return 2
    plan = json.loads(pathlib.Path(argv[1]).read_text())
    target = plan["target"]
    if not plan.get("patches"):
        print("refused: the plan has no patches", file=sys.stderr)
        return 2
    for entry in plan["patches"]:
        base = pathlib.Path(entry["base_file"])
        patch = pathlib.Path("ota") / entry["name"]
        if OUT.exists():
            OUT.unlink()
        print(subprocess.check_output(
            ["java", "-Xmx512m", "-cp", CLASSES, "DeltaApply",
             str(base), str(patch), str(OUT),
             str(entry["base_size"]), str(target["size"]),
             entry["base_sha256"], target["sha256"]],
            text=True,
        ).strip())
        if not OUT.exists():
            print("refused: %s produced no output" % patch.name, file=sys.stderr)
            return 2
        size = OUT.stat().st_size
        digest = sha256(OUT)
        if size != target["size"] or digest != target["sha256"]:
            print("refused: %s rebuilt %d bytes / %s, target is %d / %s"
                  % (patch.name, size, digest, target["size"], target["sha256"]), file=sys.stderr)
            return 2
        print("%s rebuilds the target exactly (%d bytes)" % (patch.name, size))
    print("%d patches verified against the target sha256" % len(plan["patches"]))
    return 0


if __name__ == "__main__":
    raise SystemExit(main(sys.argv))
