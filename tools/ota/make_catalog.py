#!/usr/bin/env python3
"""Build the OTA catalog for one release out of the APKs it replaces.

Two stages, because a patch's asset id only exists once the patch is uploaded:

  generate   --target APK --out DIR --base APK [--base APK ...] [--tag vX]
             one patch per base, written to DIR, plus DIR/patch-plan.json

  finalize   --plan DIR/patch-plan.json --out DIR --release RELEASE.json
             fills each patch's asset id from the release that now holds it
             and writes DIR/spool-ota-v1.json

Nothing is typed in by hand. The package, version code, version name and
minimum SDK come out of the APKs themselves with aapt, and a base whose package
or code does not fit is refused rather than patched. This script generates and
records; it does not certify. The workflow still has to rebuild every patch
through the app's own decoder before the catalog may be written, and re-read the
uploaded catalog before the release may be published.

Exit codes: 0 wrote what was asked, 2 refused something it could prove was
wrong. Nothing is written when it exits 2.
"""
import argparse
import hashlib
import json
import pathlib
import re
import subprocess
import sys

HERE = pathlib.Path(__file__).resolve().parent
MAKE_DELTA = HERE / "make_delta.py"
ABI = "arm64-v8a"
MAX_PATCHES = 32
MAX_APK = 512 * 1024 * 1024


def refuse(message):
    print("refused: " + message, file=sys.stderr)
    raise SystemExit(2)


def sha256(path):
    digest = hashlib.sha256()
    with open(path, "rb") as handle:
        for chunk in iter(lambda: handle.read(1 << 20), b""):
            digest.update(chunk)
    return digest.hexdigest()


def badging(aapt, apk):
    """The facts the catalog must agree with, read from the APK itself."""
    out = subprocess.check_output(
        [aapt, "dump", "badging", str(apk)], text=True, stderr=subprocess.STDOUT
    )
    package = re.search(r"^package: name='([^']+)' versionCode='(\d+)' versionName='([^']*)'", out, re.M)
    if not package:
        refuse("no package line in " + str(apk))
    sdk = re.search(r"^sdkVersion:'(\d+)'", out, re.M)
    if not sdk:
        refuse("no sdkVersion line in " + str(apk))
    return {
        "package": package.group(1),
        "code": int(package.group(2)),
        "version": package.group(3),
        "min_sdk": int(sdk.group(1)),
        "size": pathlib.Path(apk).stat().st_size,
        "sha256": sha256(apk),
    }


def generate(args):
    out = pathlib.Path(args.out)
    out.mkdir(parents=True, exist_ok=True)
    target = badging(args.aapt, args.target)
    if not 0 < target["size"] <= MAX_APK:
        refuse("target size out of bounds: %d" % target["size"])
    if args.tag:
        named = args.tag[1:] if args.tag.startswith("v") else args.tag
        if named != target["version"]:
            refuse("tag %s names version %s, the APK says %s" % (args.tag, named, target["version"]))
    print("target %s code %d, %s, %d bytes, %s"
          % (target["version"], target["code"], target["package"], target["size"], target["sha256"]))

    # Badge every base before writing anything, so the patch names can be made
    # unique first. A name is a path: two published builds can carry the same
    # version code (a beta and its artwork test are both 103), and the second
    # write under a shared name replaces the first patch while the plan still
    # names it, which is a catalog pointing at a file nobody rebuilt. A code
    # carried by more than one base is disambiguated with that base's own
    # digest, for every base on that code rather than only the later one, so the
    # names do not depend on the order the bases were given in.
    bases = []
    for base_path in args.base:
        base = badging(args.aapt, base_path)
        if base["package"] != target["package"]:
            refuse("%s is %s, not %s" % (base_path, base["package"], target["package"]))
        if not 0 < base["code"] < target["code"]:
            print("skip %s: code %d does not come before %d" % (base_path, base["code"], target["code"]))
            continue
        if any(base["sha256"] == other["sha256"] for _, other in bases):
            print("skip %s: same bytes as a base already patched" % base_path)
            continue
        bases.append((base_path, base))
    shared = {base["code"] for _, base in bases
              if sum(1 for _, other in bases if other["code"] == base["code"]) > 1}

    patches = []
    for base_path, base in bases:
        stem = str(base["code"]) + ("-" + base["sha256"][:8] if base["code"] in shared else "")
        name = "spool-%s-%s-to-%d.spdelta" % (stem, ABI.split("-")[0], target["code"])
        patch = out / name
        subprocess.run([sys.executable, str(MAKE_DELTA), str(base_path), str(args.target), str(patch)],
                       check=True)
        size = patch.stat().st_size
        if not 0 < size <= MAX_APK:
            refuse("patch size out of bounds: %s" % name)
        if size >= target["size"]:
            print("skip %s: patch is %d bytes, no smaller than the %d-byte target" % (name, size, target["size"]))
            patch.unlink()
            continue
        patches.append({
            "format": "spdelta-1",
            "layout": "standalone",
            "package": target["package"],
            "target_version": target["version"],
            "target_code": target["code"],
            "target_size": target["size"],
            "target_sha256": target["sha256"],
            "base_code": base["code"],
            "base_size": base["size"],
            "base_sha256": base["sha256"],
            "min_sdk": base["min_sdk"],
            "abi": ABI,
            "patch_size": size,
            "patch_sha256": sha256(patch),
            "name": name,
            "base_file": str(base_path),
        })
        print("patched %d -> %d: %s, %d bytes" % (base["code"], target["code"], name, size))

    if not patches:
        refuse("no usable base produced a patch")
    if len({entry["name"] for entry in patches}) != len(patches):
        refuse("two patches would be written under one name")
    # Newest base first, so the same inputs always write the same file.
    patches.sort(key=lambda entry: entry["base_code"], reverse=True)
    if len(patches) > MAX_PATCHES:
        refuse("%d patches, the app accepts at most %d" % (len(patches), MAX_PATCHES))
    plan = {"target": target, "patches": patches}
    (out / "patch-plan.json").write_text(json.dumps(plan, indent=2) + "\n")
    print("plan: %s" % (out / "patch-plan.json"))


def finalize(args):
    plan = json.loads(pathlib.Path(args.plan).read_text())
    release = json.loads(pathlib.Path(args.release).read_text())
    assets = {a.get("name"): a for a in release.get("assets", [])}
    patches = []
    for entry in plan["patches"]:
        name = entry["name"]
        asset = assets.get(name)
        if asset is None:
            refuse("release %s has no asset %s" % (release.get("tag_name"), name))
        if asset.get("state") != "uploaded":
            refuse("%s is %s, not uploaded" % (name, asset.get("state")))
        if asset.get("size") != entry["patch_size"]:
            refuse("%s is %s bytes on the release, %s in the plan"
                   % (name, asset.get("size"), entry["patch_size"]))
        if asset.get("digest") != "sha256:" + entry["patch_sha256"]:
            refuse("%s digest %s, plan says %s" % (name, asset.get("digest"), entry["patch_sha256"]))
        record = {k: v for k, v in entry.items() if k not in ("name", "base_file")}
        record["patch_asset_id"] = str(asset["id"])
        patches.append(record)
    if not patches:
        refuse("no patch reached the release")
    patches.sort(key=lambda entry: entry["base_code"], reverse=True)
    if len({p["base_sha256"] for p in patches}) != len(patches):
        refuse("two patches claim the same base")
    catalog = {"schema": 1, "patches": patches}
    out = pathlib.Path(args.out)
    out.mkdir(parents=True, exist_ok=True)
    path = out / "spool-ota-v1.json"
    path.write_text(json.dumps(catalog, indent=2) + "\n")
    print("catalog: %s, %d patches, target %s (%s)"
          % (path, len(patches), patches[0]["target_version"], patches[0]["target_sha256"]))


def main():
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    sub = parser.add_subparsers(dest="stage", required=True)

    gen = sub.add_parser("generate")
    gen.add_argument("--target", required=True, help="the signed arm64 APK this release ships")
    gen.add_argument("--base", action="append", default=[], help="an APK a listener may be running")
    gen.add_argument("--out", required=True)
    gen.add_argument("--tag", help="release tag, to prove it names the APK's own version")
    gen.add_argument("--aapt", default="aapt")
    gen.set_defaults(func=generate)

    fin = sub.add_parser("finalize")
    fin.add_argument("--plan", required=True)
    fin.add_argument("--release", required=True, help="the release JSON, as the API returns it")
    fin.add_argument("--out", required=True)
    fin.set_defaults(func=finalize)

    args = parser.parse_args()
    args.func(args)


if __name__ == "__main__":
    main()
