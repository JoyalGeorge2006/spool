#!/usr/bin/env python3
"""Home cover loading: what the first screen asks for, and what it costs.

A model, not a device measurement. It replays the request plan that Home's
first screen produces, in composition order, through the transport the app
actually uses:

  * Coil 3.0.4 has no per-request priority (Priority.kt was removed after Coil
    2.x), so a cover is fetched in the order it was composed.
  * Coil's fetchers run on Dispatchers.IO with no parallelism cap, but every
    cover goes through one OkHttpClient, whose Dispatcher allows 5 requests in
    flight per host (OkHttp 4.12 Dispatcher.maxRequestsPerHost = 5) and starts
    queued calls first-in-first-out. So covers are fetched in waves of five,
    in composition order.
  * Compose composes only the items inside a LazyRow/LazyColumn viewport, so
    the plan is "what fits on screen", not "every item in the feed".

The counts (requests, bytes, which cards ask for a second URL) come from the
layout constants in the app; the timings come from the link parameters below.
Both are inputs — change them and re-run:

    python3 tools/coverbench/bench.py
    python3 tools/coverbench/bench.py --link fast-wifi

Where the numbers come from:
  * card widths/heights: sharedUi .../components/Common.kt (PAGE_GUTTER,
    SHELF_CARD_WIDTH), TopPicksShelf.kt (TOP_PICK_FRACTION, TOP_PICK_MAX_WIDTH,
    TOP_PICK_RATIO), HomeScreen.kt (RECENT_TRACKS_PER_COLUMN).
  * cover sizes: shared .../data/model/Models.kt (ROW_ART_PX 160, CARD_ART_PX
    480, HEADER_ART_PX 720).
  * bytes per size: measured on 2026-12-26 against i.ytimg.com JPEGs
    (320x180 10.3-14.5 KB, 480x360 21.0-25.9 KB, 1280x720 65.3-82.3 KB); album
    art is square and a little heavier, so the table below rounds up.

Three states are modelled:
  single       one URL per card, at the size it draws (today's build).
  fallback     the card's own copy first; the stored small copy joins it only
               if it is still loading after the timer (this branch's CoverImage).
  progressive  the small copy first, the full-size copy queued behind it — the
               option that paints every card low-res first, at the cost of one
               extra request per card.
"""

from __future__ import annotations

import argparse
from dataclasses import dataclass, field

# ---- screen and layout (dp) -------------------------------------------------

SCREEN_W, SCREEN_H = 411.0, 914.0          # Pixel 7 window, dp
SCALE = 2.625                              # Pixel 7 density
GUTTER = 16.0
SHELF_CARD = 150.0
SHELF_SPACING = 14.0
TOP_PICK_W = min(SCREEN_W * 0.60, 280.0)   # 246.6 dp
TOP_PICK_H = TOP_PICK_W / 0.75
RECENT_COL = min((SCREEN_W - 2 * GUTTER) * 0.88, 400.0)
RECENT_SPACING = 12.0
ROW_ART_DP = 48.0
RECENT_ROWS_PER_COL = 4

# ---- cover sizes and bytes (measured, see module docstring) -----------------

BYTES = {160: 9_000, 480: 32_000, 720: 68_000}   # w160-h160, w480-h480, w720-h720


def bytes_for(px: int) -> int:
    if px in BYTES:
        return BYTES[px]
    lo = max(k for k in BYTES if k <= px)
    hi = min(k for k in BYTES if k >= px)
    if lo == hi:
        return BYTES[lo]
    t = (px - lo) / (hi - lo)
    return int(BYTES[lo] + t * (BYTES[hi] - BYTES[lo]))


# ---- links -----------------------------------------------------------------

@dataclass
class Link:
    name: str
    rtt_ms: float        # per request, before the first byte
    kbps: float          # effective throughput, shared between transfers

    @property
    def bps(self) -> float:
        return self.kbps * 1000 / 8


LINKS = {
    "slow-wifi": Link("slow Wi-Fi (2 Mbps, 120 ms RTT)", rtt_ms=120, kbps=2000),
    "fast-wifi": Link("fast Wi-Fi (25 Mbps, 25 ms RTT)", rtt_ms=25, kbps=25000),
}


# ---- the first screen's request plan --------------------------------------

@dataclass
class Request:
    row: str
    px: int
    order: int
    kind: str            # "full" or "small"
    cache: str           # "memory", "disk" or "network"
    gate: int = -1       # order of the request that must finish first

    @property
    def bytes(self) -> int:
        return bytes_for(self.px)


@dataclass
class Plan:
    requests: list[Request] = field(default_factory=list)
    cards: list[str] = field(default_factory=list)   # one entry per card drawn


def first_screen_plan(mode: str, cached: bool) -> Plan:
    """What Home asks for when it first paints, in composition order.

    Rows are laid out top to bottom; a row's cards are composed left to right;
    only what intersects the viewport is composed. Nothing is prefetched on
    first layout — Compose's prefetch runs on scroll.
    """
    plan = Plan()
    order = 0
    y = 0.0
    small_cache = "disk" if cached else "network"

    def card(name: str, full_px: int) -> None:
        nonlocal order
        plan.cards.append(name)
        if mode == "progressive":
            small = Request(name, 160, order, "small", small_cache)
            plan.requests.append(small)
            order += 1
            plan.requests.append(Request(name, full_px, order, "full", "network",
                                         gate=small.order))
            order += 1
            return
        plan.requests.append(Request(name, full_px, order, "full", "network"))
        order += 1
        if mode == "fallback" and cached:
            # Cache-only: it paints a copy that is already on the phone or
            # costs nothing. With nothing stored there is no request at all,
            # so a cold cache behaves exactly like the single-request build.
            plan.requests.append(Request(name, 160, order, "small", "disk"))
            order += 1

    # -- Top Picks: 7 cards, the first two visible (246.6 + 14 + 133 dp).
    #    A station, mood or dial card draws itself and asks for nothing; a
    #    release or a featured artist asks for one cover at the size its card
    #    draws (`cardPx`, from the card's width and the screen's density,
    #    rounded to COVER_PX_STEPS). Assume the row opens on two releases.
    y += 44.0  # section header
    visible = 0
    x = GUTTER
    while x < SCREEN_W and visible < 2:
        visible += 1
        card(f"top-pick-{visible}", 720)
        x += TOP_PICK_W + 14.0
    y += TOP_PICK_H + 26.0

    # -- Recents: 4 rows to a column, 1.1 columns across. These rows are the
    #    small copy, so nothing changes for them in any mode.
    y += 44.0
    cols = 0
    x = GUTTER
    while x < SCREEN_W and cols < 2:
        cols += 1
        for r in range(RECENT_ROWS_PER_COL):
            name = f"recents-{cols}-{r}"
            plan.cards.append(name)
            plan.requests.append(Request(name, 160, order, "full", "network"))
            order += 1
        x += RECENT_COL + RECENT_SPACING
    y += RECENT_ROWS_PER_COL * (ROW_ART_DP + 8) + 26.0

    # -- Shelf rows: 2.5 cards each, composed while the row intersects the
    #    viewport.
    while y < SCREEN_H:
        y += 44.0
        cards = 0
        x = GUTTER
        while x < SCREEN_W:
            cards += 1
            card(f"shelf{int(y)}-{cards}", 480)
            x += SHELF_CARD + SHELF_SPACING
        y += SHELF_CARD + 40.0
    return plan


# ---- the queue -------------------------------------------------------------

PER_HOST = 5          # OkHttp Dispatcher.maxRequestsPerHost
DT_MS = 2.0           # simulation step
STAND_IN_AFTER_MS = 250.0


def simulate(plan: Plan, link: Link) -> dict:
    """FIFO admission, five covers in flight, bandwidth shared between them.

    A request pays the link's round trip, then its bytes at whatever share of
    the link it has while other transfers run. A gated request (a full-size
    cover behind its small copy) becomes eligible when its gate finishes. In
    fallback mode the small copy is queued only if its card's full copy is
    still outstanding when the timer fires, and it goes to the front of the
    queue — that card is on screen and waiting — unless it is a network fetch,
    in which case it queues like any other.
    """
    queue = [r for r in plan.requests if r.gate < 0]
    gated = [r for r in plan.requests if r.gate >= 0]
    held = sorted((r for r in plan.requests
                   if r.kind == "small" and any(
                       x.row == r.row and x.kind == "full" for x in plan.requests)),
                  key=lambda r: r.order)
    active: list[dict] = []
    done: dict[int, float] = {}
    t = 0.0

    def start(r: Request) -> dict:
        if r.cache == "memory":
            return {"r": r, "rtt": 0.0, "left": 0.0}
        if r.cache == "disk":
            return {"r": r, "rtt": 6.0, "left": 0.0}
        return {"r": r, "rtt": link.rtt_ms, "left": float(r.bytes)}

    while queue or active or gated or held:
        queue.sort(key=lambda r: r.order)
        for r in list(gated):
            if r.gate in done:
                gated.remove(r)
                queue.append(r)
        while queue and len(active) < PER_HOST:
            active.append(start(queue.pop(0)))
        sharing = sum(1 for a in active if a["rtt"] <= 0 and a["left"] > 0)
        per = link.bps * DT_MS / 1000.0 / sharing if sharing else 0.0
        for a in list(active):
            if a["rtt"] > 0:
                a["rtt"] -= DT_MS
                if a["rtt"] < 0:
                    a["rtt"] = 0.0
                continue
            a["left"] -= per
            if a["left"] <= 0:
                done[a["r"].order] = t + DT_MS
                active.remove(a)
        t += DT_MS
        if held and t >= STAND_IN_AFTER_MS:
            r = held.pop(0)
            card_full = max((x for x in plan.requests
                             if x.row == r.row and x.kind == "full"),
                            key=lambda x: x.px)
            if card_full.order not in done:
                if r.cache == "network":
                    queue.insert(0, r)
                else:
                    done[r.order] = t + (2.0 if r.cache == "memory" else 6.0)

    def when(order: int) -> float:
        return done.get(order, float("inf"))

    painted: dict[str, float] = {}
    for r in plan.requests:
        painted[r.row] = min(painted.get(r.row, float("inf")), when(r.order))
    return {
        "requests": sum(1 for r in plan.requests if r.cache == "network"),
        "cache_reads": sum(1 for r in plan.requests if r.cache != "network"),
        "cards": len(plan.cards),
        "bytes": sum(r.bytes for r in plan.requests if r.cache == "network"),
        "first": min(painted.values()),
        "all_cards_painted": max(painted.values()),
        "all_full": max(when(r.order) for r in plan.requests if r.kind == "full"),
    }


def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("--link", choices=sorted(LINKS), default=None)
    args = ap.parse_args()

    links = [LINKS[args.link]] if args.link else list(LINKS.values())
    for link in links:
        print(f"\n== {link.name} ==")
        print(f"{'':34}{'reqs':>6}{'KB':>8}{'cache':>7}{'1st cover':>12}"
              f"{'all cards':>12}{'all sharp':>12}")
        for label, mode, cached in (
            ("single (today)", "single", False),
            ("fallback, cold cache", "fallback", False),
            ("fallback, stored small copy", "fallback", True),
            ("progressive, cold cache", "progressive", False),
            ("progressive, stored small copy", "progressive", True),
        ):
            plan = first_screen_plan(mode, cached)
            r = simulate(plan, link)
            print(f"{label:34}{r['requests']:6d}{r['bytes']/1000:8.0f}"
                  f"{r['cache_reads']:7d}"
                  f"{r['first']/1000:11.2f}s{r['all_cards_painted']/1000:11.2f}s"
                  f"{r['all_full']/1000:11.2f}s")
        print(f"  cards on the first screen: "
              f"{len(first_screen_plan('single', False).cards)}")


if __name__ == "__main__":
    main()
