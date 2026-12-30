package com.music.bitchord.data

import com.music.bitchord.data.DebugLog as Log
import com.music.bitchord.data.model.ArtistPage
import com.music.bitchord.data.model.ArtistRef
import com.music.bitchord.data.model.HomeShelf
import com.music.bitchord.data.model.ShelfItem
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.model.TopPick
import com.music.bitchord.data.model.TopPickKind
import com.music.bitchord.data.model.TopPickMood
import com.music.bitchord.data.model.WatchTarget
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.minutes
import kotlin.time.TimeSource
import com.music.bitchord.data.model.normalizedArtistName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.time.LocalDateTime
import java.util.Locale
import kotlin.random.Random

/**
 * Builds Home's "Top Picks for You" row out of what the account already tells
 * YouTube Music, and starts the queue behind a card when it is tapped.
 *
 * Every card comes from YouTube's own data:
 *  - the listener's top artists are ranked from their YouTube listening
 *    history (the feed Recents was just built from, so normally no request),
 *    with this app's own play counts as a second opinion;
 *  - the three top artists' landing pages (one request each, in parallel)
 *    supply the latest release, the artist photos, related artists, and the
 *    header's Mix and Shuffle queues;
 *  - My Supermix, Discover Mix and New Release Mix come off Home's Mixed for
 *    you shelf when it is already loaded, or the Mixed for you page if not;
 *  - a mood is a fixed category id, so it costs nothing until tapped.
 *
 * A card with nothing behind it is left out rather than filled with a
 * placeholder. Queues are fetched only on tap.
 */
/**
 * Whether a station settling is worth repainting the page for.
 *
 * A tile that already shows a cover keeps it for the whole build: the only
 * change published is art arriving where there was none. Anything else is the
 * page flickering through its own intermediate states, which is what "the
 * covers update more than twice" looks like from the outside.
 */
internal fun publishesArt(before: TopPick, after: TopPick, onlyFillEmpty: Boolean): Boolean {
    if (!onlyFillEmpty) return true
    return before.images.isEmpty() && after.images.isNotEmpty()
}

object TopPicks {

    /** How long a prepared station's covers are reused before asking again. */
    private val PREPARED_COVERS_TTL = 10.minutes

    /** Two stations are prepared at a time; the map only ever needs a few entries. */
    private const val MAX_PREPARED_COVERS = 8

    private const val TAG = "BitChord"

    /** How many stations are prepared at once — see [prepareStations]. */
    private const val STATION_FAN_OUT = 4

    /** How many artists get a page fetched — and so a card. */
    private const val ARTISTS = 3

    /**
     * How far down the listener's chart those artists are drawn from. Every
     * build draws afresh, weighted toward the top, so the row changes each
     * time it is built without leaving the listener's own taste.
     */
    private const val ARTIST_POOL = 10

    /**
     * How many artist pages are warmed from the phone's own chart while history
     * is still in flight. Two of the three the row draws: enough that the pages
     * it is waiting for are already on their way, few enough that a page the
     * ranking then does not pick is a small waste rather than a third of them.
     */
    private const val PREWARM_PAGES = 2

    /**
     * One stage's span, on the diagnostics clock and on its own log tag.
     *
     * [to] is when the stage actually finished, not when this is called: a
     * stage stamped at whatever line happens to follow it inherits the time of
     * every stage between, which is how the photo stage once read as the mixes
     * stage as well.
     */
    private fun timed(stage: String, since: Long, to: Long = System.currentTimeMillis(), detail: String = "") {
        TopPicksDiag.span(stage, since, to = to, detail = detail)
        Log.d("TopPicksTime", "$stage=${to - since}ms $detail".trim())
    }

    /**
     * Whether the row being built (or last built) lost a card to a timeout.
     * Read by the caller that saves the row, so a partial row is not kept for
     * the full day.
     */
    @Volatile
    var lastBuildPartial: Boolean = false
        private set

    /** Below this, a filtered station would be over before it got going; keep it unfiltered. */
    private const val MIN_FILTERED_QUEUE = 12

    /**
     * The listener's taste profile, handed over by the app when the Top Picks
     * row is built or the stored one is read back. Null until then — and a
     * mood queue built without it behaves exactly as it always has, steered
     * by region alone.
     */
    private data class BoundTaste(val generation: Long, val snapshot: Taste.Snapshot?)
    @Volatile
    private var boundTaste: BoundTaste? = null

    /** Every reader, including mood steering, checks the immutable binding. */
    fun currentTaste(): Taste.Snapshot? {
        val bound = boundTaste ?: return null
        return bound.snapshot.takeIf { bound.generation == com.music.bitchord.data.innertube.Innertube.listenerGeneration }
    }
    // Preserve the existing positive-profile steering defaults. Exact negatives
    // remain available to mood playback through the raw bound snapshot.
    private val taste: Taste.Snapshot? get() = currentTaste()?.takeUnless { it.isEmpty }

    fun updateTaste(snapshot: Taste.Snapshot?) = updateTaste(snapshot, com.music.bitchord.data.innertube.Innertube.listenerGeneration)

    fun updateTaste(snapshot: Taste.Snapshot?, generation: Long) {
        com.music.bitchord.data.innertube.Innertube.ifCurrentListener(generation) {
            boundTaste = BoundTaste(generation, snapshot)
        }
    }

    /** Exact track exclusions for local AutoPlay carrying a mood's provenance.
     * Session ratings override the cached profile, including an undone dislike.
     * Parties keep their shared policy; other Home stations and explicit radio
     * without inherited mood provenance are unchanged. No small-batch fallback.
     */
    fun moodAutoplayDislikedIds(seed: Song, inParty: Boolean): Set<String> {
        // A disliked track never comes back through any AutoPlay, not only a
        // mood's. Parties keep their shared policy.
        if (inParty) return emptySet()
        val bound = boundTaste
        if (bound != null && bound.generation != com.music.bitchord.data.innertube.Innertube.listenerGeneration) return emptySet()
        return moodDislikedIds(bound?.snapshot)
    }

    /** Carry known exact negatives into a same-listener profile rebuild. */
    fun knownMoodDislikedIds(): Set<String> {
        val bound = boundTaste
        if (bound != null && bound.generation != com.music.bitchord.data.innertube.Innertube.listenerGeneration) return emptySet()
        return moodDislikedIds(bound?.snapshot)
    }

    /** Re-read exact negatives at the final same-listener publication boundary. */
    fun reconcileTaste(snapshot: Taste.Snapshot, generation: Long): Taste.Snapshot? {
        var result: Taste.Snapshot? = null
        com.music.bitchord.data.innertube.Innertube.ifCurrentListener(generation) {
            val known = currentTaste()?.dislikedIds.orEmpty()
            result = snapshot.copy(dislikedIds = moodDislikedIds(
                snapshot.copy(dislikedIds = (snapshot.dislikedIds + known).distinct()),
            ).toList())
        }
        return result
    }

    /** Same-listener taste publication, not an arbitrary identity-lock callback. */
    fun publishTaste(snapshot: Taste.Snapshot, generation: Long): Taste.Snapshot? {
        var published: Taste.Snapshot? = null
        com.music.bitchord.data.innertube.Innertube.ifCurrentListener(generation) {
            reconcileTaste(snapshot, generation)?.let { latest ->
                boundTaste = BoundTaste(generation, latest)
                published = latest
            }
        }
        return published
    }

    /** Prepare off-lock; only the final same-directory atomic rename is fenced.
     * Ratings changed during preparation retry. LikeState is not serialized by
     * the identity lock: a rating concurrent with final rename remains a live
     * override and is captured on the next save, not promised durable here.
     * Existing destination is never deleted when preparation/publication fails.
     */
    suspend fun persistTaste(
        destination: java.io.File, listener: String?, snapshot: Taste.Snapshot, generation: Long,
    ): Boolean = withContext(Dispatchers.IO) {
        repeat(3) {
            currentCoroutineContext().ensureActive()
            val ratings = LikeState.overrides.value
            val baseline = currentTaste()
            val latest = reconcileTaste(snapshot, generation) ?: return@withContext false
            val temporary = java.io.File.createTempFile("taste-prepared-", ".json", destination.parentFile)
            try {
                temporary.writeText(encodeTaste(listener, latest))
                currentCoroutineContext().ensureActive()
                var installed = false
                com.music.bitchord.data.innertube.Innertube.ifCurrentListener(generation) {
                    if (ratings == LikeState.overrides.value && baseline == currentTaste()) {
                        java.nio.file.Files.move(temporary.toPath(), destination.toPath(),
                            java.nio.file.StandardCopyOption.ATOMIC_MOVE,
                            java.nio.file.StandardCopyOption.REPLACE_EXISTING)
                        boundTaste = BoundTaste(generation, latest)
                        installed = true
                    }
                }
                if (installed) return@withContext true
                if (generation != com.music.bitchord.data.innertube.Innertube.listenerGeneration)
                    return@withContext false
            } finally { temporary.delete() }
        }
        false
    }

    private fun moodDislikedIds(snapshot: Taste.Snapshot?): Set<String> {
        val excluded = snapshot?.dislikedIds.orEmpty().toMutableSet()
        excluded += LikeState.disliked.value
        LikeState.overrides.value.forEach { (id, rating) ->
            if (rating == com.music.bitchord.data.model.LikeStatus.DISLIKE) excluded += id
            else excluded -= id
        }
        return excluded
    }

    /**
     * The steering words a mood station built right now should carry — the
     * profile's scenes and genres when one is learned, null otherwise, so
     * the caller can fall back to [regionHints].
     */
    fun tasteHints(): List<String>? = taste?.hintWords()

    /**
     * The station behind the For you chip when the row has no Personal
     * Station card to offer — a radio off the track the listener's own
     * record says the most about, which is the same idea the card's fallback
     * builds. Null only when there is nothing at all to seed from.
     */
    suspend fun forYouStation(): TopPick? {
        val seed = taste?.topSongs?.firstOrNull()?.let { song ->
            WatchTarget(playlistId = "RDAMVM${song.videoId}", videoId = song.videoId)
        } ?: YtMusicRepository.recentHistory().getOrNull().orEmpty().firstOrNull()?.let { song ->
            WatchTarget(playlistId = "RDAMVM${song.videoId}", videoId = song.videoId)
        } ?: return null
        return TopPick(kind = TopPickKind.PERSONAL_STATION, watch = seed)
    }

    /**
     * What this app knows about the listener's taste without asking YouTube:
     * its own Replay chart. Second to the account's history when signed in,
     * and all there is when signed out.
     */
    data class LocalTaste(
        val artists: List<ArtistRef> = emptyList(),
        val songs: List<Song> = emptyList(),
        val genres: List<String> = emptyList(),
    )

    /**
     * A row, and the faces still to come.
     *
     * [faces] runs the lookups that missed the photo deadline, with no one
     * waiting on them, and puts them into the cards already drawn for them: the
     * row is never rebuilt for this and nothing moves, an artist card that had
     * no face simply gets one.
     *
     * It is handed the row on screen, because that is the row a face belongs to
     * by then, and a callback it may publish through each time one lands: a
     * face is a pass of its own, so the card fills in when Apple answers rather
     * than when the slowest name does.
     */
    class Built(
        val picks: List<TopPick>,
        val faces: suspend (List<TopPick>, (suspend (List<TopPick>) -> Unit)?) -> List<TopPick>?,
    )

    suspend fun build(
        homeShelves: List<HomeShelf>,
        local: LocalTaste,
        now: LocalDateTime = LocalDateTime.now(),
        /**
         * Called with the row after each stage that can change it: the places
         * and moods first, then what history, the artist pages and the mixes
         * fill in. Every pass is the same nine places, so a pass can only put
         * something into a place, never move one.
         */
        onPass: (suspend (List<TopPick>) -> Unit)? = null,
    ): Built = coroutineScope {
        val slots = daySlots(now)
        // Signed out there is no history and no mixes to have, so their absence
        // is the row rather than a fault in it. See [incomplete].
        val signedIn = com.music.bitchord.data.innertube.Innertube.cookie != null
        onPass?.invoke(assembleSlots(slots))
        lastBuildPartial = false
        val startedAt = System.currentTimeMillis()
        val netBefore = Http.Counters.snapshot()
        val historyAnswer = async { YtMusicRepository.recentHistory() }
        // Stamped where the mixes actually finish, not where they are read.
        var mixesFinishedAt = 0L
        val mixesAnswer = async {
            findMixes(homeShelves).also { mixesFinishedAt = System.currentTimeMillis() }
        }

        // The artist pages are the longest wait in the build, and they used to
        // start only once history had landed. History is a request; the phone
        // already knows its own artists from its own chart, so the pages for
        // the artists it would pick from those start now, in parallel with
        // history, and the ranking settles onto whichever artists history
        // ranks when it arrives. A page is fetched once per artist either way:
        // the jobs are kept by browse id, so an artist who is in both rankings
        // is one request.
        val pageJobs = mutableMapOf<String, Deferred<ArtistPage?>>()
        fun pageFor(ref: ArtistRef): Deferred<ArtistPage?> = pageJobs.getOrPut(ref.browseId!!) {
            async {
                val from = System.currentTimeMillis()
                val id = ref.browseId!!
                val page = withTimeoutOrNull(ARTIST_PAGE_DEADLINE_MS) {
                    YtMusicRepository.artistLanding(id).getOrNull()
                }
                // hit or miss, because a page served from disk answers without
                // a request and would otherwise read as a faster network.
                TopPicksDiag.span(
                    "artist",
                    from,
                    detail = "$id ${ArtistPageCache.outcomeFor(id)}" + if (page == null) " timed-out" else "",
                )
                page
            }
        }
        val localRanked = weightedSample(rankFromLocal(local.artists).take(ARTIST_POOL), ARTISTS)
        // The first two, not all three: an artist the phone's own chart does not
        // share with history is a page fetched for a card that will not be drawn.
        localRanked.take(PREWARM_PAGES).forEach { pageFor(it) }

        val historyResult = historyAnswer.await()
        val history = historyResult.getOrNull().orEmpty()
        timed("history", startedAt)
        onPass?.invoke(assembleSlots(slots, history = history))
        // The header is printed by the caller, on both paths, so a saved-row
        // log says which case it is too. This line adds what only the build
        // knows: how much history the row was built from.
        TopPicksDiag.mark("build", "history=${history.size}")

        // Mood tiles never use YouTube's mood playlist art (it carries text and
        // colour washes). They take real song covers from the mood's own queue,
        // see [fillMoodArt], which the caller runs after the last pass.
        val moodArt: Map<TopPickMood, String?> = emptyMap()

        val cacheBefore = ArtistPageCache.counts()
        // The ranking history settles on. The pages for it are already in
        // flight where the phone's own ranking agreed with it, and start here
        // where it did not.
        val ranked = weightedSample(rankArtists(history, local.artists).take(ARTIST_POOL), ARTISTS)
        // A card is drawn the moment its own artist page answers, in the place
        // it already holds, instead of waiting for the slowest of the three.
        // Each page has its own ceiling: a browse that never answers used to
        // hold every artist card until the HTTP read timeout.
        val cards = arrayOfNulls<ArtistCard>(ranked.size)
        val publishLock = Mutex()
        val publish = onPass
        val pages = ranked.mapIndexed { index, artist ->
            async {
                val page = pageFor(artist).await()
                if (page != null) {
                    cards[index] = ArtistCard(page.copy(name = page.name ?: artist.name), artist.browseId!!)
                    // The two places that own an artist card are the first two
                    // artists; a pass with one of them fills that place. The
                    // release card waits for all three pages, as he asked, so
                    // the pass is built with it held back.
                    if (index < 2 && publish != null) {
                        publishLock.withLock {
                            publish(
                                assembleSlots(
                                    slots,
                                    cards.toList(),
                                    history = history,
                                    releaseAllowed = false,
                                ),
                            )
                        }
                    }
                }
                page
            }
        }.awaitAll()
        val cacheAfter = ArtistPageCache.counts()
        TopPicksDiag.mark(
            "artist-cache",
            detail = "build=${cacheAfter.hits - cacheBefore.hits}hit/" +
                "${cacheAfter.misses - cacheBefore.misses}miss " +
                "since-launch=${cacheAfter.hits}hit/${cacheAfter.misses}miss " +
                "bypass=${if (ArtistPageCache.isBypassing()) "on" else "off"}",
        )
        val artists = ranked.zip(pages).mapNotNull { (ref, page) ->
            page?.let { ArtistCard(it.copy(name = it.name ?: ref.name), ref.browseId!!) }
        }
            // One person can be two channels (an artist's own and a "Topic"
            // one, or a spelling of their name); two of them would be the
            // same face on two cards.
            .distinctBy { normalizedArtistName(it.name) }
        // Every artist face on the row is Apple Music's photo of them, not
        // YouTube's channel art: the artists themselves, and the people their
        // fans also play. Looked up together, a few at a time, and not worth
        // holding the row for either.
        // The photo stage starts after the artist pages, so its span is its own
        // and does not include the pages that fed it.
        // Faces are decoration and never block the paint: only the ones Apple
        // has already answered are used here, and the lookups run afterwards,
        // on the row that is already on screen.
        val photosStarted = System.currentTimeMillis()
        val photos = java.util.concurrent.ConcurrentHashMap<String, String>()
        drawnFaceNames(artists).forEach { name -> AppleArtistPhotos.known(name)?.let { photos[name] = it } }
        timed("artists-photos", photosStarted, detail = "known=${photos.size}")
        // The artist pages are in: the release and artist cards can be drawn,
        // with the YouTube art their pages brought.
        onPass?.invoke(assembleSlots(slots, artists, photos, history = history))
        val mixesResult = mixesAnswer.await()
        val mixes = mixesResult.getOrDefault(emptyMap())
        timed("mixes", startedAt, to = mixesFinishedAt.takeIf { it > 0L } ?: System.currentTimeMillis())
        Log.d(TAG, "topPicks: history=${history.size} artists=${artists.map { it.name }} mixes=${mixes.keys}")

        // The mood cards: the hour's own first, then the rest of the card
        // set — every one a real Find Your Mood station. Each asks its
        // category page for one real playlist cover; without one the card
        // paints the mood's own drawn art instead.
        // The dial is built now and its stations are prepared after it is on
        // screen. Preparing here meant the whole row waited for the slowest
        // station, up to its ceiling, before anything could be drawn: the grid
        // was gated on artwork rather than on the picks it already had. The
        // caller re-emits the prepared picks when they arrive.
        // The finished row is the first paint's places, filled: same kinds,
        // same order, so nothing the listener is looking at moves.
        val dial = assembleSlots(slots, artists, photos, mixes, history, local, moodArt)
        // Whether this row lost a card to a failure rather than to the account
        // not having one. The caller saves a row flagged this way and retries it
        // on the next foreground, so a page that timed out costs one open rather
        // than a day of a row that is missing a card.
        lastBuildPartial = incomplete(pages, historyResult, mixesResult, signedIn)
        timed("total", startedAt)
        // What the row cost, in requests and bytes, counted by the one client
        // every request goes through. The window is the build's own: anything
        // else the app fetched while it ran - a track streaming, a face from
        // Apple - is in these numbers too, which is why the line says so.
        val net = Http.Counters.snapshot() - netBefore
        TopPicksDiag.mark(
            "net",
            "requests=${net.requests} bytes=${net.bytes} failed=${net.failures} (whole app, build window)",
        )
        // Borrowed covers are real song and playlist art only. Mix thumbnails
        // (My Supermix and the like) carry text and are never borrowed.
        // Live covers first, then what this device has actually been shown
        // before: on a build where the catalogue is slow or signed out, the
        // remembered ones are the difference between real art and a flat tile.
        val coverPool = (
            dial.filter { it.isPreparedStation }.flatMap { it.images } +
                moodArt.values.filterNotNull() +
                DialCovers.recent.value
            ).filter { it.startsWith("http") }.distinct()
        val filled = fillCovers(dial, coverPool, DialCovers.nextOffset())
        // Remember what was drawn, not what was fetched: a tile that ended up
        // with a borrowed cover has shown it, and the next build can lend it on.
        DialCovers.remember(filled.flatMap { it.images })
        Built(filled, faces = { row, onFace ->
            val more = java.util.concurrent.ConcurrentHashMap<String, String>(photos)
            // One face landing is one pass: the card it belongs to fills in its
            // own time, in the place it already holds. Serialised, because the
            // lookups finish in whatever order the network gives them.
            val publish = Mutex()
            fun withFaces(): List<TopPick>? = row.map { pick ->
                when (pick.kind) {
                    TopPickKind.ARTIST_AND_SIMILAR ->
                        artists.firstOrNull { it.browseId == pick.artistBrowseId }?.let { andSimilar(it, more) } ?: pick
                    TopPickKind.FEATURED_ARTIST ->
                        artists.firstOrNull { it.browseId == pick.artistBrowseId }?.let { featured(it, more) } ?: pick
                    else -> pick
                }
            }.takeIf { it != row }
            val report = onFace
            applePhotos(artists, more, PHOTO_STAGE_DEADLINE_MS) {
                if (report != null) publish.withLock { withFaces()?.let { report(it) } }
            }
            withFaces()
        })
    }

    /**
     * The mood tiles' own art, fetched behind the row.
     *
     * A mood station's queue used to be fetched only on the tap, so the tile
     * could only ever draw its gradient. It is prepared here instead - after
     * the row is on screen and after the last pass, never in front of either -
     * and the first song's cover becomes the tile's picture. Only the moods
     * actually on the row, at most [MOOD_ART_LIMIT] of them, and a tile that
     * already has art keeps it, so nothing that is already drawn changes.
     */
    suspend fun fillMoodArt(row: List<TopPick>, ceilingMillis: Long = 8_000L): List<TopPick> = coroutineScope {
        val targets = row.withIndex()
            .filter { (_, pick) -> pick.missingMoodArt() }
            .take(MOOD_ART_LIMIT)
        if (targets.isEmpty()) return@coroutineScope row
        val covers = withTimeoutOrNull(ceilingMillis) {
            targets.map { (index, pick) ->
                async { index to moodCover(pick) }
            }.awaitAll()
        }.orEmpty().toMap()
        if (covers.isEmpty()) return@coroutineScope row
        row.mapIndexed { index, pick ->
            val cover = covers[index]
            if (cover != null && pick.images.isEmpty()) pick.copy(images = listOf(cover)) else pick
        }
    }

    /**
     * A mood tile that is still a bare gradient: drawn, and with no cover.
     *
     * The one tile a saved row can keep empty for its whole life, because its
     * art is only ever fetched during a build. The caller fills it behind the
     * paint, on the saved row as well as on a fresh one.
     */
    private fun TopPick.missingMoodArt(): Boolean =
        kind == TopPickKind.MOOD && !pending && images.isEmpty()

    /** Whether [row] has a mood tile still waiting on its cover. */
    fun moodTilesMissingArt(row: List<TopPick>): Boolean = row.any { it.missingMoodArt() }

    /** How many mood tiles are prepared behind the row: only the ones on it. */
    private const val MOOD_ART_LIMIT = 2

    /**
     * No tile is ever a flat icon: a dial with fewer covers than it shows (one
     * for a station or mood, four for a collage) borrows real covers from the
     * charts, mood playlists and mixes that did load, a different slice each.
     */
    internal fun fillCovers(picks: List<TopPick>, pool: List<String>, offset: Int = 0): List<TopPick> {
        if (pool.isEmpty()) return picks
        // Start the pool somewhere else on every build, so two refreshes with
        // the same catalogue give a different slice rather than the same row.
        val start = ((offset % pool.size) + pool.size) % pool.size
        val rotated = pool.drop(start) + pool.take(start)
        val filled = picks.mapIndexed { index, pick ->
            // A reserved place is drawn empty until its own card arrives:
            // lending it a cover would paint something that is not its card.
            if (pick.pending) return@mapIndexed pick
            val need = if (pick.kind.isSpeedDialQueue) 4 else 1
            if (pick.images.size >= need) pick else {
                val own = pick.images
                val extra = List(rotated.size) { rotated[(index * 3 + it) % rotated.size] }
                    .filter { it !in own }
                pick.copy(images = (own + extra).distinct().take(need))
            }
        }
        // No cover is lent to more than one tile while the pool still has an
        // unused one. When it does not — one source arrived, or a signed-out
        // load — the tile takes the cover that has gone longest without being
        // shown rather than giving up and drawing nothing. A blank tile is the
        // first thing the listener sees; a repeated cover is a smaller lie than
        // a hole, and the next build rotates it away.
        val used = LinkedHashSet<String>()
        return filled.mapIndexed { index, pick ->
            if (pick.images.isEmpty()) return@mapIndexed pick
            val borrowed = picks[index].images.size < pick.images.size
            val lead = pick.images.first()
            if (used.add(lead)) return@mapIndexed pick

            val free = rotated.filter { it !in used }
            val want = pick.images.size
            val take = when {
                free.size >= want -> free.take(want)
                else -> {
                    // Everything left, then the longest-unused covers to make
                    // up the difference.
                    val reuse = (want - free.size).coerceAtLeast(0)
                    val recycled = used.take(reuse)
                    recycled.forEach { used.remove(it) }
                    (free + recycled).distinct().take(want)
                }
            }
            take.forEach { used.add(it) }
            if (take.isEmpty()) pick else pick.copy(images = take)
        }.let { row -> dedupeCells(row, rotated) }
    }

    /**
     * Twelve cells, twelve covers, where the pool allows it.
     *
     * The pass above only guards each tile's first cover, so two collages could
     * still share three cells between them. This walks every cell in the row in
     * order and swaps a cover that is already showing for one nothing else is,
     * which is what "no two tiles share a cell" actually requires.
     */
    private fun dedupeCells(picks: List<TopPick>, pool: List<String>): List<TopPick> {
        if (pool.isEmpty()) return picks
        val used = HashSet<String>()
        var next = 0
        fun freeCover(): String? {
            while (next < pool.size) {
                val candidate = pool[next++]
                if (candidate !in used) return candidate
            }
            return null
        }
        return picks.map { pick ->
            if (pick.images.isEmpty()) return@map pick
            val kept = ArrayList<String>(pick.images.size)
            for (url in pick.images) {
                if (used.add(url)) {
                    kept += url
                } else {
                    val replacement = freeCover()
                    if (replacement != null) {
                        used += replacement
                        kept += replacement
                    } else {
                        kept += url
                    }
                }
            }
            if (kept == pick.images) pick else pick.copy(images = kept)
        }
    }

    /**
     * Station artwork prepared recently, keyed by the station.
     *
     * A rebuild of the feed makes fresh cards with no covers, so every refresh
     * asked YouTube for the same stations' queues again just to take four
     * thumbnails out of them. The covers are decorative and the station behind
     * them has not changed, so an answer is reused for [PREPARED_COVERS_TTL].
     * Written only after the fan-out below has finished, so the map is never
     * touched from two coroutines at once.
     */
    private val preparedCovers = mutableMapOf<String, Pair<TimeSource.Monotonic.ValueTimeMark, TopPick>>()

    /**
     * What identifies a station for the prepared-covers cache.
     *
     * The mood comes first because a mood station carries no playlist and no
     * title: keying on those alone gave every mood on the dial the same entry,
     * "MOOD:", so Party, Focus and Chill took one station's queue and one
     * station's cover between them.
     */
    /**
     * Where a track sits in the listener's own chart, or [Int.MAX_VALUE] when it
     * is not on it. The nearest thing this app has to a play count: the chart is
     * ordered by what they actually play, and a cover chosen from it is a cover
     * of something they like.
     */
    internal fun chartRank(videoId: String): Int {
        val songs = taste?.topSongs ?: return Int.MAX_VALUE
        val index = songs.indexOfFirst { it.videoId == videoId }
        return if (index < 0) Int.MAX_VALUE else index
    }

    internal fun stationKey(pick: TopPick): String =
        "${pick.kind.name}:${pick.mood?.name ?: pick.watch?.playlistId ?: pick.title}"

    /**
     * The [stationKey]s of the places at [indexes], for a caller that knows which
     * cards are on screen rather than which stations exist.
     */
    fun prepareKeysFor(row: List<TopPick>, indexes: Collection<Int>): Set<String> =
        indexes.filter { it in row.indices }.mapTo(mutableSetOf()) { stationKey(row[it]) }

    /**
     * At most the two personal/discovery metadata queues, in parallel, bounded per request.
     *
     * [ceilingMillis] is how long one station may hold up the row. The caller
     * runs a second pass with a long ceiling for whatever missed the first, so
     * a slow station is filled when its art lands rather than abandoned.
     */
    suspend fun prepareStations(
        picks: List<TopPick>,
        ceilingMillis: Long = 2_500L,
        /**
         * Called with the whole row each time a station settles. The row is
         * published tile by tile rather than all at once at the end, so the
         * tiles that answered first are the ones that show first.
         */
        onProgress: (suspend (List<TopPick>) -> Unit)? = null,
        /**
         * Publish a tile only when it had no art and now has some.
         *
         * A tile that already shows a cover keeps it: publishing the pass as it
         * goes would repaint it with the same picture's second stage, or with a
         * neighbour's borrowed one, and the page would flicker through three
         * versions of itself on every cold start. What is on screen changes
         * once per build at most, and only from the saved row to the built one.
         */
        onlyFillEmpty: Boolean = false,
        /**
         * The places to prepare, by [stationKey]: the cards on screen and the
         * ones about to be, never the whole row.
         *
         * Preparing every station at once spent a queue request per card, most
         * of them for places nobody had scrolled to. Null prepares the row
         * (the saved-row fill path, which has no scroll position to go by).
         */
        keys: Set<String>? = null,
    ): List<TopPick> = coroutineScope {
        val fresh = picks.map { pick ->
            preparedCovers[stationKey(pick)]
                ?.takeIf { (marked, cached) -> cached.images.isNotEmpty() && marked.elapsedNow() < PREPARED_COVERS_TTL }
                ?.second
        }
        // Only a few stations are prepared at a time. All nine at once put up to
        // thirty requests in the air at the same moment as Home's own shelves,
        // and everything on the page waited behind them.
        val gate = Semaphore(STATION_FAN_OUT)
        val prepared = picks.mapIndexed { index, pick -> async {
            val hit = fresh[index]
            when {
                hit != null -> pick.copy(images = hit.images, preparedSongs = hit.preparedSongs)
                // A mood tile draws its own artwork — see [MoodArt] — so a cover
                // fetched here was never shown. The queue behind it is fetched on
                // the tap, where the listener actually asked for it; preparing
                // three of them cost a category page and three playlist queues
                // each, for a picture nothing draws.
                pick.kind == TopPickKind.MOOD -> pick
                !pick.isPreparedStation || pick.preparedSongs.isNotEmpty() -> pick
                keys != null && stationKey(pick) !in keys -> pick
                // A station that misses the ceiling keeps whatever cover the
                // row already lent it. Dropping to an empty tile is what left
                // nine grey squares on a slow connection.
                else -> gate.withPermit {
                    withTimeoutOrNull(ceilingMillis) { prepareStationArtwork(pick) { queue(it) } } ?: pick
                }
            }
        } }.awaitAll()
        prepared.forEachIndexed { index, pick ->
            if (pick !== picks[index] && pick.images.isNotEmpty()) {
                if (preparedCovers.size >= MAX_PREPARED_COVERS) preparedCovers.clear()
                preparedCovers[stationKey(pick)] = TimeSource.Monotonic.markNow() to pick
            }
        }
        val deduped = prepared.let(::distinctCovers)
        // Whatever this pass could not resolve is filled from what it did
        // resolve plus the covers already remembered, so no tile waits for the
        // next build to have art.
        val pool = (deduped.flatMap { it.images } + DialCovers.recent.value)
            .filter { it.startsWith("http") }.distinct()
        val filled = fillCovers(deduped, pool, DialCovers.rotation)
        DialCovers.remember(filled.flatMap { it.images })
        // One publish per pass, not one per tile. Each tile that answered used
        // to repaint the whole row, and those repaints were what a tap landed
        // behind. The row is published when the pass settles.
        if (filled != picks) onProgress?.invoke(filled)
        filled
    }

    /**
     * [count] of [ranked] at random, the higher an artist sits the likelier —
     * the top of the chart turns up most builds, the rest often enough to
     * keep the row moving.
     */
    private fun <T> weightedSample(ranked: List<T>, count: Int): List<T> {
        val pool = ranked.withIndex().toMutableList()
        val picked = mutableListOf<T>()
        while (picked.size < count && pool.isNotEmpty()) {
            val weights = pool.map { (ranked.size - it.index).toDouble() }
            var roll = Random.nextDouble() * weights.sum()
            val index = weights.indexOfFirst { roll -= it; roll <= 0 }.coerceAtLeast(0)
            picked += pool.removeAt(index).value
        }
        return picked
    }

    /** The queue a card starts. Never called for [TopPickKind.LATEST_RELEASE], which opens a page. */
    suspend fun queue(pick: TopPick): Result<List<Song>> {
        if (pick.isPreparedStation && pick.preparedSongs.isNotEmpty()) {
            // Random Daily, the moods, Fresh and Replay Daily start on a different
            // song every tap: the same songs, reshuffled. Daily keeps its one
            // set per day and the stations are already endless radio.
            return Result.success(
                if (pick.kind.shufflesOnTap) pick.preparedSongs.shuffled() else pick.preparedSongs,
            )
        }
        if (pick.kind == TopPickKind.MOOD) return moodQueue(pick)
        if (pick.kind == TopPickKind.DAILY || pick.kind == TopPickKind.RANDOM_DAILY ||
            pick.kind == TopPickKind.FRESH || pick.kind == TopPickKind.REPLAY_DAILY
        ) return dialQueue(pick)
        val target = pick.watch ?: return Result.failure(IllegalStateException("no queue behind ${pick.kind}"))
        if (pick.kind == TopPickKind.PERSONAL_STATION || pick.kind == TopPickKind.DISCOVERY_STATION) {
            return freshStation(pick, target)
        }
        return YtMusicRepository.watchQueue(target)
    }

    /**
     * A Made for You station that sounds different on every tap.
     *
     * My Supermix and Discover Mix are rebuilt by YouTube about once a day
     * and come back in the same order every time they're asked for, so
     * played as they are, the station opened on the same songs every time.
     * Here the mix is the core — a random half of it — blended with the
     * radios of a few tracks drawn at random from the listener's history, and
     * the whole thing shuffled.
     *
     * A Discovery Station leaves out everything already in that history (and
     * the seed artist, when it's built off an artist's Mix rather than
     * Discover Mix), so what it adds stays new to the listener.
     */
    private suspend fun freshStation(pick: TopPick, target: WatchTarget): Result<List<Song>> = coroutineScope {
        val mixAsync = async { sharedWatchQueue(target) }
        val history = YtMusicRepository.recentHistory().getOrNull().orEmpty()
        val seeds = history.take(SEED_POOL).shuffled().take(SEED_RADIOS)
        val radios = seeds.map { seed ->
            async {
                YtMusicRepository.watchQueue(WatchTarget(playlistId = "RDAMVM${seed.videoId}", videoId = seed.videoId))
                    .getOrNull().orEmpty()
            }
        }
        val mix = mixAsync.await().getOrElse { failure ->
            if (seeds.isEmpty()) return@coroutineScope Result.failure(failure)
            emptyList()
        }
        val around = radios.awaitAll().flatten()

        val discovery = pick.kind == TopPickKind.DISCOVERY_STATION
        val heard = if (discovery) history.mapTo(HashSet()) { it.videoId } + pick.exclude else emptySet()
        val seedArtist = pick.artistName?.takeIf { discovery }?.lowercase(Locale.ROOT)
        fun keep(song: Song): Boolean =
            song.videoId !in heard &&
                (seedArtist == null || !song.artist.lowercase(Locale.ROOT).contains(seedArtist))
        val core = mix.filter(::keep).shuffled().take(STATION_FROM_MIX)
        val coreIds = core.mapTo(HashSet()) { it.videoId }
        val extra = around.filter { keep(it) && it.videoId !in coreIds }
            .distinctBy { it.videoId }
            .shuffled()
            .take(STATION_SIZE - core.size)
        val station = (core + extra).shuffled()
        Log.d(TAG, "station ${pick.kind}: mix=${mix.size} core=${core.size} radios=${seeds.size} extra=${extra.size}")
        when {
            station.size >= MIN_FILTERED_QUEUE -> Result.success(station)
            mix.isNotEmpty() -> Result.success(mix.shuffled())
            else -> Result.failure(IllegalStateException("${pick.kind} came back empty"))
        }
    }

    // ---- Speed dial queues ----------------------------------------------------

    private fun notDisliked(songs: List<Song>): List<Song> {
        val blocked = moodDislikedIds(taste)
        return songs.filter { it.videoId !in blocked }
    }

    private fun todaySeed(): Long = java.time.LocalDate.now().toEpochDay()

    /**
     * Whether a build lost a card to a failure rather than to the account not
     * having one.
     *
     * An artist page that did not answer is a card missing from the row, and so
     * is history or the mixes failing on a signed-in account. Signed out there
     * is no history and no mixes to have, so their absence is the row itself and
     * rebuilding it would only produce the same row again.
     *
     * A row built this way is saved flagged and retried on the next foreground,
     * see [TopPicksFreshness.RETRY_BACKOFF_MS]: a timeout costs one open, not a
     * day of a row that is missing a card.
     */
    internal fun incomplete(
        pages: List<ArtistPage?>,
        history: Result<*>,
        mixes: Result<*>,
        signedIn: Boolean,
    ): Boolean = pages.any { it == null } || (signedIn && (history.isFailure || mixes.isFailure))

    /**
     * One place in the row. Fixed for the day, so the row looks the same on
     * every open today and cannot shift under a card that lands late: a slot's
     * kind and its position never change, only its contents do.
     */
    data class Slot(val kind: TopPickKind, val mood: TopPickMood? = null)

    /**
     * The row, built from its nine places.
     *
     * A place whose data has not arrived is a pending pick of that kind: the
     * tile is drawn and empty, and the same place is filled in when its data
     * lands. A place's kind and position never change, which is what keeps the
     * row from moving under the listener as cards arrive.
     */
    internal fun assembleSlots(
        slots: List<Slot>,
        /**
         * One card per artist place, highest ranked first. A null is a place
         * whose artist page has not answered yet: the place stays reserved, and
         * the ones behind it do not slide forward into it.
         */
        artists: List<ArtistCard?> = emptyList(),
        photos: Map<String, String> = emptyMap(),
        mixes: Map<Mix, ShelfItem> = emptyMap(),
        history: List<Song> = emptyList(),
        local: LocalTaste = LocalTaste(),
        moodArt: Map<TopPickMood, String?> = emptyMap(),
        /**
         * Whether the release card may be drawn. A pass that lands before all
         * three artist pages are in holds it back: the release is chosen from
         * every page, and he asked that it never paint provisionally.
         */
        releaseAllowed: Boolean = true,
    ): List<TopPick> {
        val drawn = artists.filterNotNull()
        val personal = personalStation(mixes, history, local)
        val discovery = discoveryStation(mixes, drawn, history)
        val fallbackWatch = personal?.watch ?: discovery?.watch
            ?: mixes.values.firstNotNullOfOrNull { it.watchTarget() }
        val freshWatch = mixes[Mix.DISCOVER]?.watchTarget() ?: fallbackWatch
        val release = latestRelease(drawn).takeIf { releaseAllowed }
        return slots.map { slot ->
            when (slot.kind) {
                TopPickKind.MOOD -> {
                    val mood = slot.mood ?: TopPickMood.FEEL_GOOD
                    moodPick(mood, local).copy(images = listOfNotNull(moodArt[mood]))
                }
                TopPickKind.LATEST_RELEASE -> release ?: TopPick(kind = slot.kind, pending = true)
                TopPickKind.PERSONAL_STATION -> personal ?: TopPick(kind = slot.kind, pending = true)
                TopPickKind.NEW_RELEASE_MIX ->
                    mixes[Mix.NEW_RELEASE]?.let { mix ->
                        TopPick(
                            kind = slot.kind,
                            title = mix.title,
                            subtitle = mix.subtitle,
                            images = listOfNotNull(mix.thumbnailUrl),
                            watch = mix.watchTarget(),
                        )
                    } ?: TopPick(kind = slot.kind, pending = true)
                TopPickKind.DISCOVERY_STATION -> discovery ?: TopPick(kind = slot.kind, pending = true)
                TopPickKind.ARTIST_AND_SIMILAR ->
                    artists.getOrNull(0)?.let { andSimilar(it, photos) } ?: TopPick(kind = slot.kind, pending = true)
                TopPickKind.FEATURED_ARTIST ->
                    artists.getOrNull(1)?.let { featured(it, photos) } ?: TopPick(kind = slot.kind, pending = true)
                TopPickKind.DAILY, TopPickKind.REPLAY_DAILY ->
                    TopPick(kind = slot.kind, watch = fallbackWatch)
                TopPickKind.FRESH -> TopPick(kind = slot.kind, watch = freshWatch)
                TopPickKind.RANDOM_DAILY -> TopPick(kind = slot.kind, watch = fallbackWatch)
            }
        }
    }

    /**
     * The row as it can be drawn before a single request returns: the moods it
     * will show, and a reserved place for every card still to come.
     *
     * This is the first paint. Its places are the same ones the finished row
     * fills, in the same order, which is what lets a card land without the row
     * moving under the listener.
     */
    fun reservedRow(now: LocalDateTime = LocalDateTime.now()): List<TopPick> = assembleSlots(daySlots(now))

    /**
     * The row's nine places, chosen from what the phone knows before any
     * request returns: the hour's mood, one more mood, then the day's order of
     * the cards that need data, and Random Daily last.
     *
     * Every one of these kinds can be decided without the network. What each
     * one shows is a separate question: a mood card is complete immediately, a
     * dial card is a real tile whose queue arrives later, an artist or mix card
     * is a reserved place until its page or the feed answers.
     */
    fun daySlots(now: LocalDateTime = LocalDateTime.now()): List<Slot> {
        val hour = moodFor(now)
        val daySeed = now.toLocalDate().toEpochDay()
        // A mood the listener pinned on the dial comes first among the others:
        // a pin is a promise, and the row this replaced kept it too.
        val pinned = com.music.bitchord.data.DialPins.keys.value
            .filter { it.startsWith("MOOD:") }
            .mapNotNull { key -> TopPickMood.entries.firstOrNull { it.name == key.removePrefix("MOOD:") } }
        val cardMoods = (pinned + MOOD_CARD_SET).distinct()
        // The second mood is the day's own pick, and the rotation below is the
        // day's too: the nine places have to be the same nine all day, and the
        // hour's mood already moves through the day on its own. Picking either
        // of them from the hour made the row's shape change with the clock.
        val others = cardMoods.filter { it != hour }
        val second = others.getOrNull(Random(daySeed).nextInt(maxOf(1, others.size))) ?: hour
        val rotatable = listOf(
            Slot(TopPickKind.LATEST_RELEASE),
            Slot(TopPickKind.PERSONAL_STATION),
            Slot(TopPickKind.NEW_RELEASE_MIX),
            Slot(TopPickKind.DISCOVERY_STATION),
            Slot(TopPickKind.DAILY),
            Slot(TopPickKind.FRESH),
            Slot(TopPickKind.REPLAY_DAILY),
            Slot(TopPickKind.ARTIST_AND_SIMILAR),
            Slot(TopPickKind.FEATURED_ARTIST),
        ) + cardMoods.take((cardMoods.size - 2).coerceAtLeast(0)).map { Slot(TopPickKind.MOOD, it) }
        // One seed for the day, so the same nine come back all day and a new
        // nine arrive tomorrow: variety between days, not between opens.
        val order = rotatable.shuffled(Random(daySeed))
        val nine = listOf(Slot(TopPickKind.MOOD, hour), Slot(TopPickKind.MOOD, second)) +
            order.take(6) +
            Slot(TopPickKind.RANDOM_DAILY)
        // One mood per place: two moods are fixed above, so at most the rest may
        // rotate, and a rotating mood place takes a mood the row is not already
        // showing, in the day's own order.
        val pool = cardMoods.filter { it != hour && it != second }.toMutableList()
        return nine.mapIndexed { index, slot ->
            if (index < 2 || slot.kind != TopPickKind.MOOD) slot
            else slot.copy(mood = pool.removeFirstOrNull() ?: slot.mood)
        }
    }

    /**
     * Daily and Random Daily play the account's own station; Fresh plays only
     * what was never heard; Replay Daily plays what the listener plays most.
     * Disliked songs are out of all four. A queue too short to stand on its
     * own fails rather than being padded with songs the dial promises to avoid.
     */
    private suspend fun dialQueue(pick: TopPick): Result<List<Song>> {
        val result: Result<List<Song>> = when (pick.kind) {
            TopPickKind.DAILY -> {
                // The same day always shuffles the same way: one set per day.
                val songs = notDisliked(dialSource(pick).getOrNull().orEmpty())
                    .distinctBy { it.videoId }
                    .shuffled(Random(todaySeed())).take(STATION_SIZE)
                if (songs.size >= MIN_FILTERED_QUEUE) Result.success(songs) else {
                    // Its own queue came back short or empty — a signed-in
                    // account's station is one request that can answer with
                    // little or nothing. Top it up from the feel-good playlist,
                    // the way Replay Daily does, instead of leaving this the one
                    // tile that dies with "could not load these tracks".
                    // Cancellation is the caller going away, not a miss.
                    val topUp = try {
                        moodQueue(moodStation(TopPickMood.FEEL_GOOD)).getOrNull().orEmpty()
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (miss: Throwable) {
                        emptyList()
                    }
                    val all = notDisliked(songs + topUp).distinctBy { it.videoId }
                        .shuffled(Random(todaySeed())).take(STATION_SIZE)
                    if (all.size >= MIN_FILTERED_QUEUE) Result.success(all)
                    else Result.failure(IllegalStateException("DAILY found too few songs"))
                }
            }
            TopPickKind.RANDOM_DAILY -> {
                val target = pick.watch
                if (target != null) freshStation(pick, target).map { notDisliked(it) }
                else dialSource(pick).map { notDisliked(it).distinctBy { s -> s.videoId }.shuffled().take(STATION_SIZE) }
            }
            TopPickKind.FRESH -> freshOnly(pick)
            else -> replayDaily(pick)
        }
        return result.mapCatching { songs ->
            if (songs.size < MIN_FILTERED_QUEUE) throw IllegalStateException("${pick.kind} found too few songs")
            songs
        }
    }

    /** Songs the listener has never played: nothing from Spool's own heard list or the account's history. */
    private suspend fun freshOnly(pick: TopPick): Result<List<Song>> = coroutineScope {
        val mixAsync = async { dialSource(pick).getOrNull().orEmpty() }
        val deepAsync = async { YtMusicRepository.history().getOrNull().orEmpty() }
        val recent = YtMusicRepository.recentHistory().getOrNull().orEmpty()
        val radios = recent.take(SEED_POOL).shuffled().take(SEED_RADIOS).map { seed ->
            async {
                YtMusicRepository.watchQueue(WatchTarget(playlistId = "RDAMVM${seed.videoId}", videoId = seed.videoId))
                    .getOrNull().orEmpty()
            }
        }
        val heard = HashSet<String>()
        heard += com.music.bitchord.data.HeardTracks.ids.value
        deepAsync.await().forEach { heard += it.videoId }
        recent.forEach { heard += it.videoId }
        taste?.topSongs?.forEach { heard += it.videoId }
        taste?.likedIds?.let { heard += it }
        val pool = mixAsync.await() + radios.awaitAll().flatten()
        val fresh = notDisliked(pool).filter { it.videoId !in heard }.distinctBy { it.videoId }.shuffled().take(STATION_SIZE)
        Result.success(fresh)
    }

    private val flights = java.util.concurrent.ConcurrentHashMap<String, Pair<Long, kotlinx.coroutines.CompletableDeferred<Result<List<Song>>>>>()

    /**
     * One fetch of a watch queue shared by every tile that wants it. Daily,
     * Random Daily, Replay Daily, Fresh and the personal station all read the
     * same Supermix, which used to be requested once per tile.
     */
    private suspend fun sharedWatchQueue(target: WatchTarget): Result<List<Song>> {
        val key = target.toString()
        val now = System.currentTimeMillis()
        flights[key]?.let { (at, pending) -> if (now - at < FLIGHT_TTL_MS) return pending.await() }
        val mine = kotlinx.coroutines.CompletableDeferred<Result<List<Song>>>()
        val entry = now to mine
        flights[key] = entry
        return try {
            YtMusicRepository.watchQueue(target).also { result ->
                mine.complete(result)
                if (result.isFailure) flights.remove(key, entry)
            }
        } catch (e: Throwable) {
            mine.complete(Result.failure(e))
            flights.remove(key, entry)
            throw e
        }
    }

    /** The songs a dial draws from: its watch target, or with none (signed out) a feel-good mood playlist. */
    private suspend fun dialSource(pick: TopPick): Result<List<Song>> {
        val target = pick.watch
        return if (target != null) sharedWatchQueue(target)
        else moodQueue(moodStation(TopPickMood.FEEL_GOOD))
    }

    /** The listener's most played songs, a different order each day. */
    private suspend fun replayDaily(pick: TopPick): Result<List<Song>> {
        val top = taste?.topSongs.orEmpty().map { t ->
            Song(videoId = t.videoId, title = t.title, artist = t.artist, thumbnailUrl = t.thumbnailUrl)
        }
        val recent = YtMusicRepository.recentHistory().getOrNull().orEmpty()
        val songs = notDisliked(top + recent).distinctBy { it.videoId }
            .shuffled(Random(todaySeed() + 7)).take(STATION_SIZE)
        if (songs.size >= MIN_FILTERED_QUEUE) return Result.success(songs)
        // No history yet: play today's shuffle of what is trending instead of nothing.
        return dialSource(pick).map { mix ->
            notDisliked(songs + mix).distinctBy { it.videoId }.shuffled(Random(todaySeed() + 7)).take(STATION_SIZE)
        }
    }

    /** History tracks a station's extra radios are seeded from: the recent end of it. */
    private const val SEED_POOL = 40
    private const val SEED_RADIOS = 3
    private const val STATION_FROM_MIX = 30
    private const val STATION_SIZE = 60
    private const val FLIGHT_TTL_MS = 120_000L

    // ---- Cards --------------------------------------------------------------

    internal class ArtistCard(val page: ArtistPage, val browseId: String) {
        val name: String get() = page.name.orEmpty()

        /**
         * The page's "Fans might also like", by name, without the artist
         * themselves — YouTube can list a second channel of the same person
         * there — and without repeats. A few more than a card shows, so an
         * artist Apple has no photo of can be passed over.
         */
        val relatedNames: List<String> get() = related.keys.toList()

        /** [relatedNames] → each one's channel, which their Apple photo is checked against. */
        val related: Map<String, String> by lazy {
            val own = normalizedArtistName(name)
            page.sections
                .firstOrNull { shelf -> shelf.items.isNotEmpty() && shelf.items.all { it.browseId?.startsWith("UC") == true } }
                ?.items.orEmpty()
                .filter { it.browseId != browseId }
                .filter { normalizedArtistName(it.title).let { key -> key.isNotEmpty() && key != own } }
                .distinctBy { normalizedArtistName(it.title) }
                .take(RELATED_CANDIDATES)
                .associate { it.title to it.browseId!! }
        }
    }

    private const val RELATED_CANDIDATES = 4
    private const val PHOTO_LOOKUPS_AT_ONCE = 4

    /**
     * How long one artist's whole photo chain may take: the search that finds
     * them, the title check that proves it is them, and the picture.
     *
     * Each of those requests has its own ceiling, but three in a row under a
     * slow answer still held a lookup slot for as long as Apple took. A name
     * that cannot answer inside this proves nothing, and no face is the safe
     * answer.
     */
    /**
     * How long one artist's landing page may take.
     *
     * The row's artist, mix and release cards are built from these pages, and a
     * browse that never answers used to hold all of them until the HTTP read
     * timeout. A page that misses this proves nothing, so no card for that
     * artist this build, and the row is flagged incomplete and retried.
     */
    private const val ARTIST_PAGE_DEADLINE_MS = 3_000L

    private const val PHOTO_NAME_DEADLINE_MS = 3_000L

    /**
     * How long the whole face stage may run.
     *
     * Nobody waits on it: the artist cards paint with what they have and this
     * stage fills the faces in behind them, pass by pass. The ceiling is what
     * stops a slow Apple from keeping a lookup - and its requests - alive long
     * after the row it decorates is on screen.
     */
    private const val PHOTO_STAGE_DEADLINE_MS = 20_000L

    /**
     * Apple Music photos for [artists] and the people their fans also play, by
     * name; an artist Apple has none of (or none provably theirs) is left out.
     * A card's own artist is checked against the page already in hand; a
     * related one's page is fetched only if their photo isn't known yet.
     */
    /**
     * The faces the row can draw: each artist's own, and the two related names
     * that artist card shows as circles (see [andSimilar]). Every related name
     * used to be looked up, up to twelve of them, for faces no card ever shows.
     */
    private fun drawnFaceNames(artists: List<ArtistCard>): List<String> {
        val drawn = LinkedHashSet<String>()
        artists.forEachIndexed { index, artist ->
            drawn.add(artist.name)
            if (index == 0 || index == 2) artist.relatedNames.take(2).forEach(drawn::add)
        }
        return drawn.toList()
    }

    private suspend fun applePhotos(
        artists: List<ArtistCard>,
        into: MutableMap<String, String>,
        deadlineMillis: Long,
        /**
         * Called once per face that lands, so the row can be published as each
         * one arrives instead of once at the end of the stage.
         */
        onLanded: (suspend () -> Unit)? = null,
    ): Map<String, String> = coroutineScope {
        val catalogues = LinkedHashMap<String, suspend () -> Collection<String>>()
        // Only the faces the row actually draws: each artist's own, and the two
        // related names that artist card shows as circles (see [andSimilar]).
        // Every related name used to be looked up, up to twelve of them, for
        // faces no card ever showed.
        drawnFaceNames(artists).forEach { name ->
            val own = artists.firstOrNull { it.name == name }
            val channel = artists.firstNotNullOfOrNull { it.related[name] }
            catalogues.putIfAbsent(name) {
                if (own != null) AppleCatalogue.titlesOf(own.page)
                else channel?.let { YtMusicRepository.artistLanding(it).getOrNull()?.let(AppleCatalogue::titlesOf) }
                    .orEmpty()
            }
        }
        val limiter = Semaphore(PHOTO_LOOKUPS_AT_ONCE)
        // Whatever lands before the deadline is kept, even when the rest is cut
        // off: the row uses those faces and the later pass asks for the others.
        val landed = java.util.concurrent.ConcurrentHashMap<String, String>()
        val jobs = catalogues.map { (name, catalogue) ->
            async {
                // A name's own ceiling over its whole chain: one request that
                // never answers must not hold its slot for the stage.
                val photo = limiter.withPermit {
                    withTimeoutOrNull(PHOTO_NAME_DEADLINE_MS) {
                        AppleArtistPhotos.photoFor(name, catalogue)
                    }
                }
                if (photo != null) {
                    landed[name] = photo
                    onLanded?.invoke()
                }
            }
        }
        withTimeoutOrNull(deadlineMillis) { jobs.awaitAll() }
        into.putAll(landed)
        into.toMap()
    }

    private fun latestRelease(artists: List<ArtistCard>): TopPick? {
        data class Candidate(val rank: Int, val artist: ArtistCard, val item: ShelfItem, val year: Int, val single: Boolean)
        val candidates = artists.flatMapIndexed { rank, artist ->
            // The release shelves are the ones of albums (MPRE… pages). Each is
            // newest first, so only its lead card is a candidate.
            artist.page.sections
                .mapNotNull { shelf -> shelf.items.firstOrNull()?.takeIf { it.browseId?.startsWith("MPRE") == true } }
                .map { item ->
                    Candidate(rank, artist, item, yearOf(item.subtitle), SINGLE.containsMatchIn(item.subtitle))
                }
        }
        // Newest year first. Within a year a single wins: a bare-year "album"
        // on a big artist's page is as often one of YouTube's auto-made
        // compilations as a real record, and a single never is.
        val pickedAt = System.currentTimeMillis()
        val best = candidates.maxWithOrNull(
            compareBy<Candidate> { it.year }.thenBy { it.single }.thenByDescending { it.rank },
        ) ?: return null
        TopPicksDiag.mark("release-card", detail = best.item.title)
        return TopPick(
            kind = TopPickKind.LATEST_RELEASE,
            title = best.item.title,
            subtitle = best.item.subtitle,
            artistName = best.artist.name,
            images = listOfNotNull(best.item.thumbnailUrl),
            browseId = best.item.browseId,
        )
    }

    private fun personalStation(mixes: Map<Mix, ShelfItem>, history: List<Song>, local: LocalTaste): TopPick? {
        val watch = mixes[Mix.SUPERMIX]?.watchTarget()
            // No Supermix (signed out, or a feed without one): a radio off the
            // track the listener plays most, which is the same idea built by hand.
            ?: (local.songs.firstOrNull() ?: history.firstOrNull())?.let { song ->
                WatchTarget(playlistId = "RDAMVM${song.videoId}", videoId = song.videoId)
            }
            ?: return null
        return TopPick(kind = TopPickKind.PERSONAL_STATION, watch = watch)
    }

    private fun moodPick(mood: TopPickMood, local: LocalTaste): TopPick =
        TopPick(
            kind = TopPickKind.MOOD,
            mood = mood,
            hints = moodHints(local),
        )

    /**
     * What steers a mood shelf toward the listener: their own profile's
     * scenes and genres when one has been learned, the month's Replay genres
     * and the phone's region when it hasn't.
     */
    private fun moodHints(local: LocalTaste): List<String> =
        taste?.hintWords()
            ?: (local.genres.map { it.lowercase(Locale.ROOT) } + regionHints()).distinct()

    private fun andSimilar(artist: ArtistCard, photos: Map<String, String>): TopPick? {
        val radio = artist.page.radio ?: return null
        // The card exists without its face: the face is decoration, and it is
        // filled in when Apple answers, or never.
        val face = photos[artist.name]
        val related = artist.relatedNames
            .mapNotNull { photos[it] }
            // Two names can share one photo; one face per circle.
            .filter { it != face }
            .distinct()
            .take(2)
        return TopPick(
            kind = TopPickKind.ARTIST_AND_SIMILAR,
            title = artist.name,
            artistName = artist.name,
            artistBrowseId = artist.browseId,
            images = listOfNotNull(face) + related,
            watch = radio,
        )
    }

    private fun featured(artist: ArtistCard, photos: Map<String, String>): TopPick? {
        val shuffle = artist.page.shuffle ?: artist.page.radio ?: return null
        // As with [andSimilar]: no face yet is not no card.
        val face = photos[artist.name]
        return TopPick(
            kind = TopPickKind.FEATURED_ARTIST,
            title = artist.name,
            subtitle = artist.page.monthlyListenerCount ?: artist.page.subscriberCountText.orEmpty(),
            artistName = artist.name,
            artistBrowseId = artist.browseId,
            images = listOfNotNull(face),
            watch = shuffle,
        )
    }

    private fun discoveryStation(
        mixes: Map<Mix, ShelfItem>,
        artists: List<ArtistCard>,
        history: List<Song>,
    ): TopPick? {
        mixes[Mix.DISCOVER]?.watchTarget()?.let { watch ->
            return TopPick(kind = TopPickKind.DISCOVERY_STATION, watch = watch)
        }
        // No Discover Mix: the top artist's Mix with everything already heard
        // filtered out at play time — see [queue].
        val seed = artists.firstOrNull() ?: return null
        val radio = seed.page.radio ?: return null
        return TopPick(
            kind = TopPickKind.DISCOVERY_STATION,
            artistName = seed.name,
            watch = radio,
            exclude = history.take(200).map { it.videoId },
        )
    }

    /**
     * Deep Cuts: a station seeded on an artist he plays, with everything this
     * phone has a record of playing kept out of the queue it builds.
     *
     * "Never played once" can only mean "no record of it on this phone": the
     * recent history it fetched, the plays it recorded, and the taste it keeps.
     * A track he played on another device, or before this install, can still
     * turn up, which is the same limit every tile on that page has, because
     * every one of them is built from what this phone knows.
     *
     * It is a radio, not a fixed list: the exclusion is applied to the queue the
     * station builds, so the songs reshuffle per open the way the other stations
     * do. The kind is [TopPickKind.DISCOVERY_STATION] on purpose - that is the
     * queue path that takes a radio and an exclusion list, and this is one.
     */
    suspend fun deepCuts(local: LocalTaste): TopPick? {
        val history = YtMusicRepository.recentHistory().getOrNull().orEmpty()
        // The one artist he plays most, ranked exactly as the row ranks its
        // faces: no sampling, because this station names the artist it is for.
        val top = rankArtists(history, local.artists).firstOrNull() ?: return null
        val browseId = top.browseId ?: return null
        val page = YtMusicRepository.artistLanding(browseId).getOrNull() ?: return null
        val radio = page.radio ?: return null
        val heard = (history.map { it.videoId } + local.songs.map { it.videoId })
            .filter { it.isNotBlank() }
            .distinct()
        return TopPick(
            kind = TopPickKind.DISCOVERY_STATION,
            title = "Deep Cuts",
            subtitle = "Artists you play, tracks you have not",
            artistName = page.name ?: top.name,
            watch = radio,
            exclude = heard,
        )
    }

    // ---- Artists ------------------------------------------------------------

    /**
     * The listener's artists, best first. Each history row counts once, with
     * a little extra the more recent it is; the app's own chart adds a smaller
     * share by position. Only artists with a channel id take part — a card
     * needs the page, and a bare name would need a search to find one.
     */
    /**
     * The ranking from the phone's own artists alone, before history lands.
     *
     * The chart on this device is already in memory; history is a request. This
     * is what the row would pick if history never came, and it is what the
     * artist pages are warmed from while history is still in flight.
     */
    internal fun rankFromLocal(local: List<ArtistRef>): List<ArtistRef> = rankArtists(emptyList(), local)

    private fun rankArtists(history: List<Song>, local: List<ArtistRef>): List<ArtistRef> {
        val scores = LinkedHashMap<String, Pair<String, Double>>()
        fun credit(id: String?, name: String, weight: Double) {
            if (id == null || !id.startsWith("UC") || name.isBlank()) return
            if (name.equals("Various Artists", ignoreCase = true)) return
            val (_, score) = scores[id] ?: (name to 0.0)
            scores[id] = name to score + weight
        }
        history.forEachIndexed { index, song ->
            val recency = 1.0 - index.toDouble() / history.size.coerceAtLeast(1)
            val lead = song.artists.firstOrNull { it.browseId != null }
            if (lead != null) credit(lead.browseId, lead.name, 1.0 + recency * 0.5)
            else credit(song.artistId, song.artist, 1.0 + recency * 0.5)
        }
        local.forEachIndexed { index, artist ->
            credit(artist.browseId, artist.name, (local.size - index).toDouble() * 0.5)
        }
        return scores.entries
            .sortedByDescending { it.value.second }
            .map { ArtistRef(name = it.value.first, browseId = it.key) }
    }

    // ---- Mixes --------------------------------------------------------------

    internal enum class Mix { SUPERMIX, DISCOVER, NEW_RELEASE }

    /**
     * The account's mixes. All of them are `RDTMAK…` playlists, so the id says
     * "a mix" but not which; the title does, in English. In another interface
     * language only the Supermix is placed, as the lead mix, which is where
     * YouTube puts it.
     */
    private suspend fun findMixes(homeShelves: List<HomeShelf>): Result<Map<Mix, ShelfItem>> {
        val onHome = homeShelves.flatMap { it.items }.filter { it.isMix() }
        // A feed without the mixes is not a failure; a call that failed is, and
        // the row it builds is missing the mix cards because of it.
        val mixes = onHome.takeIf { it.isNotEmpty() }
            ?: YtMusicRepository.mixedForYou().getOrElse { return Result.failure(it) }
                .filter { it.isMix() }
        if (mixes.isEmpty()) return Result.success(emptyMap())
        val found = mutableMapOf<Mix, ShelfItem>()
        mixes.forEach { item ->
            val title = item.title.lowercase(Locale.ROOT)
            val kind = when {
                "supermix" in title -> Mix.SUPERMIX
                "discover" in title -> Mix.DISCOVER
                "new release" in title -> Mix.NEW_RELEASE
                else -> null
            }
            if (kind != null) found.putIfAbsent(kind, item)
        }
        if (found.isEmpty()) found[Mix.SUPERMIX] = mixes.first()
        return Result.success(found)
    }

    private fun ShelfItem.isMix(): Boolean =
        browseId?.removePrefix("VL")?.startsWith("RDTMAK") == true

    private fun ShelfItem.watchTarget(): WatchTarget? =
        browseId?.removePrefix("VL")?.let { WatchTarget(playlistId = it) }

    // ---- Moods --------------------------------------------------------------

    /**
     * A mood at random, leaning on the hour: most of the time one that suits
     * it (Focus mid-morning, Love late in the evening), sometimes any of
     * them. Only Apple's seven Find Your Mood moods, as on Apple Music's own
     * Top Picks — the activities live in Find Your Mood's Show all.
     */
    fun moodFor(now: LocalDateTime): TopPickMood {
        val suited = when (now.hour) {
            in 5..8 -> listOf(TopPickMood.ENERGY, TopPickMood.FEEL_GOOD, TopPickMood.FOCUS)
            in 9..11 -> listOf(TopPickMood.FOCUS, TopPickMood.FEEL_GOOD, TopPickMood.ENERGY)
            in 12..16 -> listOf(TopPickMood.FEEL_GOOD, TopPickMood.FOCUS, TopPickMood.ENERGY, TopPickMood.RELAX)
            in 17..19 -> listOf(TopPickMood.ENERGY, TopPickMood.FEEL_GOOD, TopPickMood.RELAX)
            in 20..22 -> listOf(TopPickMood.LOVE, TopPickMood.RELAX, TopPickMood.HEARTBREAK, TopPickMood.FEEL_GOOD)
            else -> listOf(TopPickMood.RELAX, TopPickMood.FEELING_BLUE, TopPickMood.HEARTBREAK, TopPickMood.LOVE)
        }
        return if (Random.nextFloat() < 0.7f) suited.random()
        else TopPickMood.entries.filter { it.isCoreMood }.random()
    }

    /**
     * A mood's queue: the mood's own playlists, played as they are and
     * shuffled together. Not a playlist *radio* — a radio wanders off to
     * whatever sounds like the seed, and a Love station drifted into plain
     * feel-good pop within a few tracks.
     *
     * The category is shelves of playlists by scene ("Romantic Bollywood &
     * Indian", "Pop romance", …). A shelf naming the listener's own scene
     * wins; two of its playlists are drawn at random and mixed.
     */
    /**
     * The shelf a mood draws its playlists from, and whether it is one in the
     * listener's own languages.
     *
     * Shared by the queue and by the tile's picture: both pick the same shelf,
     * so a mood's tile shows a cover from the mood's own queue rather than from
     * somewhere else in the catalogue.
     */
    private data class MoodShelf(val shelf: HomeShelf?, val inLanguage: Boolean)

    private fun moodShelf(
        shelves: List<HomeShelf>,
        mood: TopPickMood,
        hints: List<String>,
        langs: List<MusicRegion.Language>,
    ): MoodShelf {
        val candidates = shelves.filter { shelf -> moodPlaylists(shelf, emptyList()).isNotEmpty() }
        val score = { shelf: HomeShelf ->
            Taste.shelfScore(shelf.title, mood, hints) + MusicRegion.shelfBonus(shelf.title, mood, langs)
        }
        val best = candidates.maxOfOrNull(score)
        val bestShelves = best?.let { b -> candidates.filter { score(it) == b } }.orEmpty()
        // A language shelf exists when the best one names a chosen language
        // (or, with no language to serve, whatever scored best will do).
        val languageShelf = if (langs.isEmpty()) bestShelves.firstOrNull()
        else bestShelves.firstOrNull { MusicRegion.languageMatches(it.title, langs) > 0 }
        return MoodShelf(languageShelf ?: bestShelves.randomOrNull(), languageShelf != null)
    }

    /**
     * A shelf's playlists, the ones naming the listener's languages first, and
     * no more than eight of them: past that a mood is drawing from a list it
     * will never play.
     */
    internal fun moodPlaylists(shelf: HomeShelf, langs: List<MusicRegion.Language>): List<ShelfItem> =
        shelf.items.filter { it.browseId?.startsWith("VL") == true }
            .take(8).shuffled()
            .sortedByDescending { MusicRegion.languageMatches(it.title, langs) }

    /**
     * One picture for a mood tile: the first cover of one of the mood's own
     * playlists.
     *
     * The tile needs a cover and nothing else, so it asks one playlist for its
     * queue rather than building the whole mood queue - a category page and up
     * to three playlist queues - which is what used to time out inside the
     * tile's ceiling and leave it a bare gradient. A tap still builds the full
     * queue; this is only what the tile draws.
     */
    private suspend fun moodCover(pick: TopPick): String? = coroutineScope {
        val mood = pick.mood ?: return@coroutineScope null
        val from = System.currentTimeMillis()
        val langs = MusicRegion.steeringLanguages()
        val shelves = YtMusicRepository.moodGenreShelves(
            TopPickMood.CATEGORY_BROWSE_ID,
            mood.params,
            MusicRegion.country,
        ).getOrNull().orEmpty()
        val shelf = moodShelf(shelves, mood, pick.hints, langs).shelf
        val playlist = shelf?.let { moodPlaylists(it, langs).firstOrNull() }
        val cover = playlist?.browseId?.let { id ->
            val songs = YtMusicRepository.playlistAsAudio(id.removePrefix("VL")).getOrNull().orEmpty()
                .ifEmpty { YtMusicRepository.browseSongs(id).getOrNull()?.songs.orEmpty() }
            songs.firstNotNullOfOrNull { song -> song.thumbnailUrl?.takeIf { it.startsWith("http") } }
        }
        TopPicksDiag.span("mood-cover", from, detail = "${mood.name} ${if (cover == null) "none" else "art"}")
        cover
    }

    private suspend fun moodQueue(pick: TopPick): Result<List<Song>> {
        val from = System.currentTimeMillis()
        val result = moodQueueUnbounded(pick)
        TopPicksDiag.span("mood-search", from, detail = pick.mood?.name.orEmpty())
        return result
    }

    private suspend fun moodQueueUnbounded(pick: TopPick): Result<List<Song>> = coroutineScope {
        val generation = com.music.bitchord.data.innertube.Innertube.listenerGeneration
        val mood = pick.mood ?: return@coroutineScope Result.failure(IllegalStateException("mood card without a mood"))
        // The listener's country and languages: shelves are asked for in their
        // country, and a shelf or playlist that names one of their languages
        // outranks one that does not.
        val region = MusicRegion.country
        val langs = MusicRegion.steeringLanguages()
        val shelves = YtMusicRepository.moodGenreShelves(TopPickMood.CATEGORY_BROWSE_ID, mood.params, region)
            .getOrElse { return@coroutineScope Result.failure(it) }
        val chosenShelf = moodShelf(shelves, mood, pick.hints, langs)
        val searched = if (!chosenShelf.inLanguage && langs.isNotEmpty()) languageSearchQueue(mood, langs) else emptyList()
        val fetched = if (searched.isNotEmpty()) searched else {
            val shelf = chosenShelf.shelf
                ?: return@coroutineScope Result.failure(IllegalStateException("no playlists for $mood"))
            val chosen = moodPlaylists(shelf, langs).take(MOOD_PLAYLISTS)
            chosen.map { item ->
                async {
                    val playlistId = item.browseId!!.removePrefix("VL")
                    // As a watch queue, so YouTube hands over each official video's
                    // song version directly; the playlist page only lists videos.
                    YtMusicRepository.playlistAsAudio(playlistId).getOrNull()?.takeIf { it.isNotEmpty() }
                        ?: YtMusicRepository.browseSongs(item.browseId!!).getOrNull()?.songs.orEmpty()
                }
            }.awaitAll().flatten()
                // A row YouTube couldn't pair stays the video, and plays as one;
                // the player menu's version switch turns it into the song.
                .distinctBy { it.videoId }
                .let { all ->
                    // Songs written in a language the listener didn't choose go,
                    // unless that would leave too few to play.
                    val fitting = all.filter { MusicRegion.fitsLanguages(it.title, it.artist) }
                    if (fitting.size >= MIN_FILTERED_QUEUE) fitting else all
                }
                .let { all ->
                    if (mood == TopPickMood.SLEEP && langs.isNotEmpty())
                        MusicRegion.preferSongs(all, MIN_SEARCHED_QUEUE, { it.title }, { it.artist }) else all
                }
                .shuffled()
                .take(MOOD_QUEUE)
        }
        if (fetched.isEmpty()) return@coroutineScope Result.failure(IllegalStateException("$mood playlists were empty"))
        // The mood picked; now make it theirs. Blend in a few of their own
        // chart toppers the mood already carries, open on their artists and
        // likes, and sink what they keep skipping — all of it fail-closed
        // back to the queue as fetched.
        if (generation != com.music.bitchord.data.innertube.Innertube.listenerGeneration)
            return@coroutineScope Result.failure(IllegalStateException("Listener changed while mood loaded"))
        val snapshot = currentTaste()
        val effective = (snapshot ?: Taste.Snapshot()).copy(dislikedIds = moodDislikedIds(snapshot).toList())
        val personalized = Taste.personalizeMood(fetched, effective)
        if (personalized.isEmpty()) Result.failure(IllegalStateException("$mood has no permitted tracks"))
        else Result.success(personalized)
    }

    /**
     * Songs for a mood in the listener's languages when YouTube's mood shelves
     * name none of them: a search per language ("Malayalam relaxing songs"),
     * the languages' results mixed. Empty when too little comes back to be
     * worth playing, so the shelves stay the answer.
     */
    private suspend fun languageSearchQueue(
        mood: TopPickMood,
        langs: List<MusicRegion.Language>,
    ): List<Song> = coroutineScope {
        val songs = langs.take(3).map { lang ->
            async {
                YtMusicRepository.search(MusicRegion.searchQuery(lang, mood), com.music.bitchord.data.model.SearchFilter.SONGS)
                    .getOrNull().orEmpty()
                    .mapNotNull { row ->
                        when (row) {
                            is com.music.bitchord.data.model.SearchResult.Track -> row.song
                            is com.music.bitchord.data.model.SearchResult.TopTrack -> row.song
                            else -> null
                        }
                    }
                    .filterNot { it.isVideo }
                    .let { all ->
                        if (mood == TopPickMood.SLEEP)
                            MusicRegion.preferSongs(all, MIN_SEARCHED_QUEUE, { it.title }, { it.artist }) else all
                    }
                    .take(MOOD_QUEUE)
            }
        }.awaitAll().flatten().distinctBy { it.videoId }.shuffled().take(MOOD_QUEUE)
        if (songs.size >= MIN_SEARCHED_QUEUE) songs else emptyList()
    }

    private const val MIN_SEARCHED_QUEUE = 12
    private const val MOOD_PLAYLISTS = 3
    private const val MOOD_QUEUE = 60

    /** The Home mood cards offered after the hour's own mood. */
    private val MOOD_CARD_SET = listOf(
        TopPickMood.FOCUS,
        TopPickMood.CHILL,
        TopPickMood.PARTY,
        TopPickMood.SLEEP,
    )

    /** A mood card's cover lookup never holds the row back. */
    private const val MOOD_ART_TIMEOUT_MS = 4_000L

    /**
     * A mood station for a Find Your Mood tile — the same queue the Mood for
     * You card plays, steered toward the listener's scene by [hints].
     */
    fun moodStation(mood: TopPickMood, hints: List<String> = regionHints()): TopPick =
        TopPick(kind = TopPickKind.MOOD, mood = mood, hints = hints)

    fun regionHints(): List<String> = when (Locale.getDefault().country) {
        // The south-Indian scenes are here too: an Indian phone is as often a
        // Malayalam or Tamil listener as a Bollywood one. This is the fallback
        // for a listener with no profile yet, never a claim about their taste.
        "IN" -> listOf(
            "bollywood", "indian", "hindi", "punjabi", "desi",
            "malayalam", "tamil", "telugu", "kannada",
        )
        "PK" -> listOf("pakistani", "urdu", "punjabi")
        "KR" -> listOf("k-pop", "korean")
        "JP" -> listOf("j-pop", "japanese")
        "BR" -> listOf("brazil", "sertanejo", "funk")
        "MX", "ES", "AR", "CO", "CL", "PE" -> listOf("latin", "latino", "reggaeton")
        else -> emptyList()
    }

    private val YEAR = Regex("""\b(19|20)\d{2}\b""")
    private val SINGLE = Regex("""\b(Single|EP)\b""")

    private fun yearOf(subtitle: String): Int =
        YEAR.findAll(subtitle).lastOrNull()?.value?.toIntOrNull() ?: 0

    // ---- Storage ------------------------------------------------------------

    /** A day's row as stored on disk, so Home can paint it before any request. */
    @Serializable
    data class Stored(
        val listener: String?,
        /** The hour it was built in, e.g. `2026-10-21T15`. */
        val day: String,
        val picks: List<TopPick>,
        /** [AppleArtistPhotos]' answers, misses included, so the next build doesn't ask again. */
        val photos: Map<String, String> = emptyMap(),
        /**
         * Which rules built these covers.
         *
         * A saved row is only the art a cold open paints, and it is worthless
         * the moment the rules that chose its covers change: the row that the
         * old shared mood key wrote kept painting one cover across three tiles
         * long after the key was fixed, because nothing said the file was
         * stale. Bump [ROW_VERSION] whenever the covers a row would be built
         * with change, and an old file is thrown away instead of trusted.
         */
        val version: Int = 0,
        /**
         * When this row was saved, in epoch milliseconds. Zero on a file from
         * before the row was timestamped, which is never treated as fresh.
         */
        val at: Long = 0L,
        /** True when this row was built with a card missing (an artist timed out). */
        val partial: Boolean = false,
    )

    /** A naked legacy snapshot cannot prove which listener it belongs to. */
    @Serializable
    data class StoredTaste(val listener: String?, val snapshot: Taste.Snapshot)

    fun encodeTaste(listener: String?, snapshot: Taste.Snapshot): String =
        json.encodeToString(StoredTaste.serializer(), StoredTaste(listener, snapshot))

    fun decodeTaste(text: String, listener: String?): Taste.Snapshot? = runCatching {
        json.decodeFromString(StoredTaste.serializer(), text)
            .takeIf { it.listener == listener }?.snapshot
    }.getOrNull()

    private val json = Json { ignoreUnknownKeys = true }

    fun encode(stored: Stored): String = json.encodeToString(Stored.serializer(), stored)

    /**
     * The rules this build chooses covers by. A row saved under another value
     * is discarded: its covers were chosen by logic that no longer exists, so
     * keeping them would paint the bug they were built by.
     *
     * 2: covers chosen by album, artist, chart and palette; one station per
     *    mood; cells deduped across the row.
     * 3: the row's nine places are fixed for the day and filled in place, and
     *    the mood and dial tiles draw their own song's cover rather than a
     *    gradient.
     */
    const val ROW_VERSION = 3

    /**
     * Why there is or is not a row to paint, for the diagnosis log: one word,
     * no guessing. "usable" means the caller still has to check the age.
     */
    fun diagnose(text: String?, listener: String?): String {
        if (text.isNullOrBlank()) return "none"
        val stored = runCatching { json.decodeFromString(Stored.serializer(), text) }.getOrNull()
            ?: return "unreadable"
        if (stored.version != ROW_VERSION) return "older-rules"
        if (stored.listener != listener) return "another-account"
        return "usable"
    }

    fun decode(text: String): Stored? = runCatching {
        // The covers the row was saved with are kept. They are the only art a
        // cold open has before the catalogue answers, and a cover is
        // decorative: last hour's mood art is a better first paint than a
        // grey tile that waits on the network for the same picture. That holds
        // only while the rules that chose them still stand, which is what
        // [ROW_VERSION] checks.
        json.decodeFromString(Stored.serializer(), text)
            .takeIf { it.version == ROW_VERSION }
    }.getOrNull()
}
