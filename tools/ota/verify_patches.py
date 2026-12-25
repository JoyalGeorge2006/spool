#!/usr/bin/env python3
"""Rebuild every patch through the app's own decoder and compare it to the target.

A patch the generator believes in but the decoder refuses is worse than no patch:
the phone would find out instead of the build. This runs the compiled SpoolDelta
(the same source the APK ships) over each base and patch, then checks the result
against the target's size and sha256 - both, because a patch that lands the right
length and the wrong bytes is exactly the failure worth catching.

The decoder is tools/ota/DeltaApply.java, and it takes three paths: the base, the
patch and the output. It reads the base size, target size and both sha256s out of
the patch's own header, so the bytes the phone would trust decide what a valid
patch is; handing it the plan's numbers as well would only give a second, weaker
opinion of the same facts.

Before the decoder runs, each patch file is checked against the plan entry the
catalog will be written from - size, sha256 and header - so a patch that is not
the file the plan describes is refused here instead of being catalogued and
discovered by a phone. Two builds can share a version code, and a patch written
under a name that already exists replaces the earlier one; the header check is
what makes that visible.

Needs /tmp/delta-classes on the classpath, built by the workflow step before it.

Exit codes: 0 every patch rebuilt the target, 2 refused something it could prove
was wrong.
"""
import hashlib
import json
import pathlib
import struct
import subprocess
import sys

CLASSES = "/tmp/delta-classes"
OUT = pathlib.Path("/tmp/rebuilt.apk")
MAGIC = b"SPDELTA\x01"
HEADER = 8 + 8 + 8 + 32 + 32


def refuse(message):
    print("refused: " + message, file=sys.stderr)
    return 2


def sha256(path):
    digest = hashlib.sha256()
    with open(path, "rb") as handle:
        for chunk in iter(lambda: handle.read(1 << 20), b""):
            digest.update(chunk)
    return digest.hexdigest()


def header(path):
    """The facts the decoder will read out of the patch itself."""
    with open(path, "rb") as handle:
        raw = handle.read(HEADER)
    if len(raw) != HEADER or raw[:8] != MAGIC:
        return None
    base_size, target_size = struct.unpack(">QQ", raw[8:24])
    return {
        "base_size": base_size,
        "target_size": target_size,
        "base_sha256": raw[24:56].hex(),
        "target_sha256": raw[56:88].hex(),
    }


def main(argv):
    if len(argv) != 2:
        print("usage: verify_patches.py PATCH-PLAN.json", file=sys.stderr)
        return 2
    plan_path = pathlib.Path(argv[1])
    plan = json.loads(plan_path.read_text())
    target = plan["target"]
    if not plan.get("patches"):
        return refuse("the plan has no patches")
    for entry in plan["patches"]:
        patch = plan_path.parent / entry["name"]
        base = pathlib.Path(entry["base_file"])
        if not patch.is_file():
            return refuse("%s is in the plan but not on disk" % entry["name"])
        if not base.is_file():
            return refuse("%s is in the plan but not on disk" % entry["base_file"])
        size = patch.stat().st_size
        if size != entry["patch_size"]:
            return refuse("%s is %d bytes on disk, the plan says %d"
                          % (entry["name"], size, entry["patch_size"]))
        digest = sha256(patch)
        if digest != entry["patch_sha256"]:
            return refuse("%s is sha256 %s on disk, the plan says %s"
                          % (entry["name"], digest, entry["patch_sha256"]))
        if base.stat().st_size != entry["base_size"] or sha256(base) != entry["base_sha256"]:
            return refuse("%s is not the base %s was built against" % (entry["base_file"], entry["name"]))
        found = header(patch)
        if found is None:
            return refuse("%s is not an SPDELTA patch" % entry["name"])
        expected = {
            "base_size": entry["base_size"],
            "target_size": target["size"],
            "base_sha256": entry["base_sha256"],
            "target_sha256": target["sha256"],
        }
        if found != expected:
            return refuse("%s carries header %r, the plan says %r" % (entry["name"], found, expected))
        if OUT.exists():
            OUT.unlink()
        try:
            output = subprocess.check_output(
                ["java", "-Xmx512m", "-cp", CLASSES, "DeltaApply",
                 str(base), str(patch), str(OUT)],
                text=True, stderr=subprocess.STDOUT,
            ).strip()
        except subprocess.CalledProcessError as failure:
            return refuse("%s did not rebuild: the decoder exited %d: %s"
                          % (entry["name"], failure.returncode, (failure.output or "").strip()))
        if not OUT.exists():
            return refuse("%s produced no output" % entry["name"])
        rebuilt_size = OUT.stat().st_size
        rebuilt = sha256(OUT)
        if rebuilt_size != target["size"] or rebuilt != target["sha256"]:
            return refuse("%s rebuilt %d bytes / %s, target is %d / %s"
                          % (entry["name"], rebuilt_size, rebuilt, target["size"], target["sha256"]))
        print("%s rebuilds the target exactly (%d bytes, %s)" % (entry["name"], rebuilt_size, rebuilt))
        if output and output.split()[0].lower() != rebuilt:
            return refuse("%s rebuilt %s, the decoder reported %s" % (entry["name"], rebuilt, output))
    print("%d patches verified against the target sha256 %s" % (len(plan["patches"]), target["sha256"]))
    return 0


if __name__ == "__main__":
    raise SystemExit(main(sys.argv))
