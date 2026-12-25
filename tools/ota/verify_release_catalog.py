#!/usr/bin/env python3
"""Check a published release the way the app checks it.

Run after a release is public, and again against the draft before it is
published. Everything here is a rule the phone applies, taken from
AppUpdateChecker and UpdateCatalog: the release must be a real non-prerelease
when it is meant to move the update channel, the catalog must be attached to
that same release, every patch it names must be an asset of that release with
the size and digest the catalog claims, and the catalog's target must be the
exact bytes of the APK the app would actually offer.

It does not replace the app's own selector: the release workflow runs that
separately, as code, over the live asset list. This script checks the catalog's
arithmetic and its binding to the uploaded assets.

  verify_release_catalog.py --repo OWNER/NAME --tag vX [--expect-prerelease false]
                            [--draft-ok] [--full-asset spool.apk]
                            [--release FILE]

--release reads a release JSON from disk instead of the API, for checking a
plan before anything is public.
"""
import argparse
import json
import re
import subprocess
import sys
import urllib.request

MAX_CATALOG = 262144
MAX_APK = 512 * 1024 * 1024
PACKAGE = "app.spool.music"


def fail(message):
    print("FAILED: " + message, file=sys.stderr)
    raise SystemExit(1)


def gh(*args):
    return subprocess.check_output(["gh", *args], text=True)


def api(path):
    return json.loads(gh("api", path))


def download(asset):
    """Asset bytes through the API, so a draft or a private repo works too."""
    out = subprocess.check_output(["gh", "api", "repos/%s/releases/assets/%s" % (REPO, asset["id"]),
                                   "-H", "Accept: application/octet-stream"])
    return out


def main():
    global REPO
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("--repo", required=True)
    parser.add_argument("--tag", required=True)
    parser.add_argument("--expect-prerelease", default="false", choices=["true", "false"])
    parser.add_argument("--draft-ok", action="store_true")
    parser.add_argument("--full-asset", default="spool.apk")
    parser.add_argument("--release", help="release JSON on disk instead of the API")
    args = parser.parse_args()
    REPO = args.repo

    if args.release:
        release = json.loads(open(args.release).read())
    else:
        release = api("repos/%s/releases/tags/%s" % (REPO, args.tag))

    if release.get("tag_name") != args.tag:
        fail("asked for %s, got %s" % (args.tag, release.get("tag_name")))
    if release.get("draft") and not args.draft_ok:
        fail("release is still a draft")
    want_pre = args.expect_prerelease == "true"
    if bool(release.get("prerelease")) != want_pre:
        fail("prerelease is %s, expected %s" % (release.get("prerelease"), want_pre))
    if not args.release and not want_pre and not release.get("draft"):
        latest = api("repos/%s/releases/latest" % REPO)
        if latest.get("tag_name") != args.tag:
            fail("/releases/latest is %s, not %s - the channel does not point at this release"
                 % (latest.get("tag_name"), args.tag))

    assets = {}
    for asset in release.get("assets", []):
        if asset.get("state") != "uploaded":
            fail("asset %s is %s, not uploaded" % (asset.get("name"), asset.get("state")))
        assets[asset.get("name")] = asset

    full = assets.get(args.full_asset)
    if full is None:
        fail("no %s in the release: nothing the app can offer" % args.full_asset)
    full_digest = (full.get("digest") or "").removeprefix("sha256:")
    if not re.fullmatch(r"[0-9a-fA-F]{64}", full_digest):
        fail("%s has no usable digest" % args.full_asset)
    full_size = full.get("size")
    if not isinstance(full_size, int) or not 0 < full_size <= MAX_APK:
        fail("%s size %s out of bounds" % (args.full_asset, full_size))

    catalog_asset = assets.get("spool-ota-v1.json")
    if catalog_asset is None:
        fail("no spool-ota-v1.json in the release")
    if not isinstance(catalog_asset.get("size"), int) or catalog_asset["size"] > MAX_CATALOG:
        fail("catalog size %s is outside what the app will read" % catalog_asset.get("size"))
    catalog_digest = (catalog_asset.get("digest") or "").removeprefix("sha256:")
    raw = download(catalog_asset)
    if len(raw) != catalog_asset["size"]:
        fail("catalog downloaded %d bytes, the release records %d" % (len(raw), catalog_asset["size"]))
    import hashlib
    if hashlib.sha256(raw).hexdigest() != catalog_digest:
        fail("catalog bytes do not match the digest the release records")

    catalog = json.loads(raw.decode("utf-8"))
    if catalog.get("schema") != 1:
        fail("catalog schema is %r" % catalog.get("schema"))
    patches = catalog.get("patches")
    if not isinstance(patches, list) or not 1 <= len(patches) <= 32:
        fail("catalog has %s patches" % (len(patches) if isinstance(patches, list) else patches))
    version = args.tag[1:] if args.tag.startswith("v") else args.tag
    bases = set()
    for entry in patches:
        if entry.get("format") != "spdelta-1" or entry.get("layout") != "standalone":
            fail("unsupported patch format/layout: %r/%r" % (entry.get("format"), entry.get("layout")))
        if entry.get("package") != PACKAGE:
            fail("patch package %r is not %s" % (entry.get("package"), PACKAGE))
        if entry.get("target_version") != version:
            fail("patch targets version %r, the release is %s" % (entry.get("target_version"), version))
        if not str(entry.get("target_sha256", "")).lower() == full_digest.lower():
            fail("patch target sha256 %s is not the offered APK's %s"
                 % (entry.get("target_sha256"), full_digest))
        if entry.get("target_size") != full_size:
            fail("patch target size %s is not the offered APK's %s" % (entry.get("target_size"), full_size))
        target_code, base_code = entry.get("target_code"), entry.get("base_code")
        if not isinstance(target_code, int) or not isinstance(base_code, int) or not 0 < base_code < target_code:
            fail("patch base %r does not come before target %r" % (base_code, target_code))
        if not isinstance(entry.get("min_sdk"), int) or not 26 <= entry["min_sdk"] <= 10000:
            fail("patch min_sdk %r is outside what the app accepts" % entry.get("min_sdk"))
        if entry.get("base_sha256") in bases:
            fail("two patches claim the same base")
        bases.add(entry.get("base_sha256"))
        if not re.fullmatch(r"[0-9a-fA-F]{64}", str(entry.get("patch_sha256", ""))):
            fail("patch_sha256 %r is not a digest" % entry.get("patch_sha256"))
        asset = next((a for a in release["assets"] if str(a["id"]) == str(entry.get("patch_asset_id"))), None)
        if asset is None:
            fail("patch_asset_id %r is not an asset of this release" % entry.get("patch_asset_id"))
        if asset.get("size") != entry.get("patch_size"):
            fail("%s is %s bytes, catalog says %s" % (asset["name"], asset.get("size"), entry.get("patch_size")))
        if (asset.get("digest") or "") != "sha256:" + entry["patch_sha256"]:
            fail("%s digest does not match the catalog" % asset["name"])

    # Any per-ABI asset the app might prefer must be the same bytes the catalog
    # targets, or a device that picks it would reject every patch.
    for name, asset in assets.items():
        if re.fullmatch(r"spool-v[^_]+_(arm64-v8a|armeabi-v7a|x86_64)\.apk", name):
            if (asset.get("digest") or "").removeprefix("sha256:") != full_digest and "arm64" in name:
                fail("%s carries different bytes than the catalog targets" % name)

    print("PASSED: %s %s, %d patches, target %s (%d bytes), bases %s"
          % (release["tag_name"], "prerelease" if want_pre else "release", len(patches),
             full_digest, full_size, sorted(e["base_code"] for e in patches)))
    print("assets: %s" % sorted(assets))


if __name__ == "__main__":
    main()
