# Home covers: what the first screen loads, and what this patch changes

Lane: `perf/home-covers`, rebased onto `integration/perf-round-1` at
`5caca410`. Scope: the cover images on the Home feed. Nothing here touches
`artwork-speed`.

## The question

Measure time to the first cover and to every visible cover, count the requests,
and check two things: is a stored small copy ever used, and are visible cards
prioritised over off-screen ones?

## What this base already does

`integration/perf-round-1` carries the artwork-speed work, so three of the
things this lane would have added are already there and are **not** in this
patch:

- **Density-aware card sizes.** `TopPicksShelf` computes `cardPx` from the
  card's width and the screen's density, and `Models.kt` rounds every request
  onto one ladder (`COVER_PX_STEPS`, `coverStep`).
- **Top Picks prefetches its covers** the moment the row exists
  (`PREFETCH_COVERS`), at the size the cards will draw them.
- **Timing.** `LoadMarks.emit("topPicks.cover", …)` in `ReleaseArt` marks when
  the first card cover is actually drawn, and `ReleaseArt` no longer draws a
  blurred backdrop under the sleeve.

What is still missing is the thing this patch adds: **a cover already decoded
at row size is never used for a card that draws larger.**

## How covers are asked for

| surface | code | URL size | drawn size (Pixel 7, 2.625x) |
| --- | --- | --- | --- |
| Top Picks card | `ReleaseArt` / the featured-artist card in `TopPicksShelf.kt` | `cardPx` (720 on this screen) | ~647 px card |
| Recents row | `CompactTrackRow` | `ROW_ART_PX` 160 | 126 px |
| Shelf card | `ShelfCard` | `CARD_ART_PX` 480 | 394 px |

Every surface asks for the size it draws, which is right for quality: the bytes
of a 160 px copy never satisfy a 480 px card.

## What the transport actually does (checked against the source, not assumed)

1. **Coil 3 has no request priority.** `coil3/request/Priority.kt` does not
   exist at 3.0.4 and `ImageRequest` has no priority field. Whatever a screen
   composes first is fetched first.
2. **OkHttp serialises covers per host.** Coil's fetchers run on
   `Dispatchers.IO` with no parallelism cap, but every cover goes through one
   `OkHttpClient`, whose `Dispatcher` allows `maxRequestsPerHost = 5` and starts
   queued calls first-in-first-out. Covers arrive in waves of five, in
   composition order.
3. **`placeholderMemoryCacheKey` cannot bridge two sizes.** A memory-cache key
   carries the request's size (`MemoryCacheService.newCacheKey` adds
   `coil#size`, and `MemoryCache.Key` equality includes the extras), so a key
   built for the 160 px copy never matches an entry stored for a 480 px
   request.
4. **Compose already limits composition to the viewport.** A `LazyRow` composes
   the cards that intersect it; a `LazyColumn` composes the shelves that
   intersect it. Prefetch starts on the first scroll, not on first layout.

## Counts for one Home first screen

Modelled from those constants and the composition window (Pixel 7: 411x914 dp,
2.625x), with a feed of Top Picks (two visible cards), Recents (two columns of
four) and two shelf rows:

- **13 cards on screen, 13 cover requests, ~304 KB.**
- The two visible Top Picks covers at 720 px are 136 KB: **45% of the screen's
  bytes**, and the row asks for them first.
- Recents' eight covers are 9 KB each: **72 KB, 24%.**
- The three visible shelf cards are 32 KB each: **96 KB, 32%.**

On a 2 Mbps link (250 KB/s) those 304 KB are ~1.2 s of transfer before any
latency; on 25 Mbps it is ~0.1 s.

## Before / after

`python3 tools/coverbench/bench.py` reproduces this table (FIFO, five covers in
flight, bandwidth shared, link parameters at the top of the script):

Slow Wi-Fi, 2 Mbps, 120 ms RTT:

| state | wire requests | KB | cache reads | first cover | all cards painted | all sharp |
| --- | --- | --- | --- | --- | --- | --- |
| today | 13 | 304 | 0 | 0.30 s | **1.34 s** | 1.34 s |
| this patch, cold cache | 13 | 304 | 0 | 0.30 s | 1.34 s | 1.34 s |
| this patch, small copy stored | 13 | 304 | 5 | 0.26 s | **1.06 s** | 1.34 s |

Fast Wi-Fi, 25 Mbps, 25 ms RTT: 0.15 s → 0.12 s, same requests and bytes.

So: **no extra requests, no extra bytes, ever** — the stand-in is a cache-only
request — and on a slow link every card on the screen is painted 21% sooner
once the small copies are on the phone. On a cold cache nothing changes, which
is the honest answer for the first Home after an install (and after every app
update: `BitChordApplication` clears the image cache on a version change).

## What this patch changes

1. `sharedUi/.../components/CoverArt.kt` — `CoverImage(full, small)`: draws the
   card's own cover exactly as before, and if it is still loading after 250 ms
   adds the row-size copy of the same cover underneath, requested with
   `networkCachePolicy(DISABLED)` so it can only paint something already on the
   phone. An optional `onFullLoaded` keeps `ReleaseArt`'s `LoadMarks` mark on
   the moment the full cover lands.
2. `ShelfCard`, `ReleaseArt` and the featured-artist card use it.
3. `BitChordApplication` — `logger(DebugLogger())` in **debug builds only**, so
   a device run prints one line per image request (URL, size, bytes, duration,
   cache hit or miss). Release builds keep the silent loader.

## What is deliberately not changed

- **Off-screen cards.** Already handled: Compose does not compose a card that
  is not in the viewport, and a prefetched card is composed last, so it is
  enqueued behind the visible ones. No code change; the count above is the
  evidence.
- **The Top Picks covers leading the queue.** 45% of the screen's bytes go out
  first (and on this base the row prefetches them before its cards compose).
  Moving them behind the 480 px shelf covers was modelled and is *worse* on
  this base — 1.46 s to every card painted instead of 1.34 s, because the Top
  Picks cards are the first thing on screen — so it is not proposed.
- **Progressive covers (small first, then full).** Modelled in the same script:
  every card painted 0.62 s instead of 1.34 s on slow Wi-Fi, at +5 requests and
  +45 KB on a cold cache and a low-res moment on every card. A visible change,
  so it is his decision.
- **Collage and dial tiles** ask for several images each at card size; that is
  the artwork-speed ladder's business, not this lane's.

## Measuring it on a device

Debug build, Home open, then:

```bash
adb logcat -c
adb shell am force-stop app.spool.music
adb shell am start -n app.spool.music/.MainActivity
adb logcat -s System.out:V | grep -i RealImageLoader
```

Each line is one request with its size and duration; the first line that
mentions a Home cover is time-to-first-cover, the last one on the first screen
is time-to-every-visible-cover. `LoadMarks` still gives the first-cover mark on
its own.
