#!/usr/bin/env python3
"""The Downloads page's two costs, counted and timed on a real folder.

This is not the app. It is the shape of the two loops the app runs -- the
folder scan behind the Downloads page, and the record writes that scan
triggers when files have gone -- with the Android types replaced by what they
stand on. What it buys is a number for the part that is the same anywhere: how
many times each file is read, how long the reads take, and what the writes cost.

What it cannot buy is anything inside Android -- a ContentResolver round trip,
a MediaItem bundle, a SharedPreferences fsync -- so those are counted here and
timed on a device by the probe in .github/workflows/spool-downloads-probe.yml.

Every phase runs over a real directory of real files, so the reads are real
stat(2) calls and the writes are real file writes. The JSON encoder is
json.dumps over the same field names: it is C-backed, so the app's
kotlinx-serialization will be slower than this, which makes every "before"
figure here a floor rather than a ceiling.

    python3 bench.py [downloads] [repeats]
"""
import json
import os
import shutil
import statistics
import sys
import tempfile
import time

THUMB = "https://lh3.googleusercontent.com/abc123=w544-h544-l90-rj"


def build_record(folder, downloads):
    """The record the app keeps: id -> uri, and id -> what the row needs."""
    os.makedirs(folder, exist_ok=True)
    saved, metadata = {}, {}
    for i in range(downloads):
        vid = "vid%08d" % i
        name = "Artist %d - Title %d.m4a" % (i % 40, i)
        path = os.path.join(folder, name)
        if not os.path.exists(path):
            with open(path, "w", encoding="utf-8") as handle:
                handle.write("x" * 2048)
        meta = {
            "videoId": vid,
            "title": "Title %d" % i,
            "artist": "Artist %d" % (i % 40),
            "thumbnailUrl": THUMB,
            "durationText": "3:45",
            "albumName": "An Album Name",
            "uri": name,
            "downloadFormat": "AAC - 256 kbps",
            "dateAddedSeconds": 1700000000 + i,
        }
        saved[vid] = name
        metadata[vid] = meta
        # A tenth of the folder is a music video filed under two ids: the case
        # the alias grouping exists for.
        if i % 10 == 0:
            alias = vid + "-video"
            saved[alias] = name
            metadata[alias] = dict(meta, videoId=alias)
    return saved, metadata


def write_record(saved, metadata):
    """record(): encode both maps and hand them to the preferences."""
    payload = json.dumps(saved) + json.dumps(metadata)
    with open(os.path.join(tempfile.gettempdir(), "bench-prefs.xml"), "w", encoding="utf-8") as handle:
        handle.write(payload)


def scan_before(folder, saved, metadata):
    """The page before the fix: two reads per file, and a vanished file costs a
    pass over the whole record plus a full write of both maps -- per alias."""
    result, seen, stats, comparisons, writes = [], set(), 0, 0, 0
    for vid, meta in metadata.items():
        if meta["uri"] in seen:
            continue
        seen.add(meta["uri"])
        path = os.path.join(folder, meta["uri"])
        stats += 1                      # DownloadStore.exists
        if os.path.exists(path):
            stats += 1                  # File.lastModified
            os.path.getmtime(path)
            result.append(vid)
        else:
            aliases = [key for key, other in metadata.items() if other["uri"] == meta["uri"]]
            comparisons += len(metadata)
            for _ in aliases:
                write_record(saved, metadata)
                writes += 1
    return result, stats, comparisons, writes


def aliases_by_uri(metadata):
    aliases = {}
    for vid, meta in metadata.items():
        aliases.setdefault(meta["uri"], []).append(vid)
    return aliases


def scan_after(folder, saved, metadata):
    """The page after the fix: one read per file, and a vanished file's aliases
    collected in one pass and written once."""
    aliases = aliases_by_uri(metadata)
    result, seen, missing, stats, writes = [], set(), set(), 0, 0
    for vid, meta in metadata.items():
        if meta["uri"] in seen:
            continue
        seen.add(meta["uri"])
        path = os.path.join(folder, meta["uri"])
        stats += 1                      # DownloadStore.stat: existence and mtime together
        try:
            modified = os.path.getmtime(path)
        except OSError:
            modified = 0
        if modified <= 0:
            missing.update(aliases.get(meta["uri"], []))
            continue
        result.append(vid)
    if missing:
        write_record(saved, metadata)
        writes += 1
    return result, stats, 0, writes


def row_work(rows):
    """What one row does on its way into a queue: the cover URL resized, title
    and artist encoded, the URI assembled, the entry filed.

    A proxy for the JVM-side work around Song.toMediaItem, not for the
    MediaItem, MediaMetadata and Bundle built inside it.
    """
    entries = {}
    for meta in rows:
        sized = THUMB.replace("w544-h544", "w544-h544")
        uri = "bitchord://watch?v=%s&n=%s&a=%s&d=%d" % (
            meta["videoId"],
            meta["title"].replace(" ", "%20"),
            meta["artist"].replace(" ", "%20"),
            225,
        )
        entries[meta["videoId"]] = uri
        _ = sized
    return len(entries)


def median_ms(samples):
    return statistics.median(samples) * 1000.0


def main():
    downloads = int(sys.argv[1]) if len(sys.argv) > 1 else 300
    repeats = int(sys.argv[2]) if len(sys.argv) > 2 else 5
    root = tempfile.mkdtemp(prefix="downloads-bench-")
    folder = os.path.join(root, "music")
    try:
        saved, metadata = build_record(folder, downloads)
        files = len(os.listdir(folder))
        print("folder: %d files, %d recorded ids (a tenth are music videos filed twice)"
              % (files, len(metadata)))

        before, after, warm = [], [], []
        before_stats = after_stats = 0
        for _ in range(repeats):
            saved, metadata = build_record(folder, downloads)
            start = time.perf_counter()
            _, before_stats, _, _ = scan_before(folder, saved, metadata)
            before.append(time.perf_counter() - start)

            saved, metadata = build_record(folder, downloads)
            start = time.perf_counter()
            listing, after_stats, _, _ = scan_after(folder, saved, metadata)
            after.append(time.perf_counter() - start)

            # A second open inside the trust window: the listing is handed back.
            start = time.perf_counter()
            reused = listing
            if not reused:
                raise AssertionError
            warm.append(time.perf_counter() - start)

        print("page open, files present:")
        print("  before  %6.2f ms  %d file reads" % (median_ms(before), before_stats))
        print("  after   %6.2f ms  %d file reads" % (median_ms(after), after_stats))
        print("  warm    %6.4f ms  0 file reads (listing reused)" % median_ms(warm))

        # The folder emptied from a file manager.
        for name in os.listdir(folder):
            os.remove(os.path.join(folder, name))
        saved, metadata = build_record(folder, 0)
        saved, metadata = build_record(folder, downloads)
        for name in os.listdir(folder):
            os.remove(os.path.join(folder, name))

        start = time.perf_counter()
        _, _, comparisons, writes = scan_before(folder, saved, metadata)
        before_wiped = time.perf_counter() - start
        print("page open, folder deleted from a file manager:")
        print("  before  %8.2f ms  %d record writes, %d comparisons over the record"
              % (before_wiped * 1000.0, writes, comparisons))

        start = time.perf_counter()
        _, _, _, writes = scan_after(folder, saved, metadata)
        after_wiped = time.perf_counter() - start
        print("  after   %8.2f ms  %d record writes" % (after_wiped * 1000.0, writes))

        # The per-row work behind starting a track from the page.
        rows = list(metadata.values())
        item_before, item_after = [], []
        for _ in range(repeats):
            start = time.perf_counter()
            row_work(rows)
            row_work(rows)
            item_before.append(time.perf_counter() - start)

            start = time.perf_counter()
            row_work(rows)
            item_after.append(time.perf_counter() - start)
        print("queue build, the per-row work outside Android:")
        print("  before  %6.2f ms  %d rows built" % (median_ms(item_before), len(rows) * 2))
        print("  after   %6.2f ms  %d rows built" % (median_ms(item_after), len(rows)))
    finally:
        shutil.rmtree(root, ignore_errors=True)


if __name__ == "__main__":
    main()
