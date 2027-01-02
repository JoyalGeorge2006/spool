package com.music.bitchord.dj

import java.time.Instant
import java.time.ZoneId
import java.util.Locale
import java.util.Random
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.roundToInt

/**
 * Chooses what the DJ plays, one set at a time.
 *
 * Two kinds of set. A **request** (typed, or "more of this") is followed literally: its songs are
 * the ones that match it, and a set may repeat an artist or an album when the listener asked for
 * exactly that. A **surprise** has no request, and is built to be listened to: a theme that fits the
 * time of day and the week, a mix of what the listener knows and what they have not heard, no artist
 * twice in a set, no artist again for two sets, and no album back to back. Coherence is by
 * construction in both: a set is made only of songs that obey its theme, and the words the DJ says
 * about it are true of every song in it.
 *
 * Nothing here touches disk, network or audio. Scoring reads the pool once per set.
 */
class DjPlanner(
    pool: List<DjTrack>,
    private val now: Long,
    seed: Long,
    private val blockSize: Int = DEFAULT_BLOCK_SIZE,
    request: DjRequest? = null,
    /** An artist's Last.fm genres, for reading a mood beyond the title. Empty when unknown. */
    private val genresOf: (String) -> List<String> = { emptyList() },
    /** Songs the DJ played recently, in earlier sessions too: chosen last, so a new session sounds new. */
    private val recently: Set<String> = emptySet(),
    /**
     * The same songs in the order they were played, oldest first: the nearer a song, the harder it is leaned
     * away from. Without it every song of [recently] is as good as the next to leave out.
     */
    recentOrder: List<String> = emptyList(),
    /** The [DjTheme.key]s of the sets of earlier sessions, oldest first: a theme heard lately comes round less. */
    private val pastThemes: List<String> = emptyList(),
    /** The songs earlier sets opened on, oldest first: the one song a set is announced with is not a repeat. */
    pastOpeners: List<String> = emptyList(),
    /**
     * A surprise draws on every kind of set the library can make — an artist, a genre, a decade, an album — and not only
     * on moods and playlists: for a library that is all the DJ has (offline), where playlists would otherwise be every set.
     */
    private val varied: Boolean = false,
    /**
     * What the phone knows about the moment: route, charger, what he plays at this hour, the place.
     * Unknown fields change nothing, which is what the phone with none of it gives.
     */
    private val context: DjContext = DjContext.NONE,
) {
    private val rng = Random(seed)
    private val pool = pool.toMutableList()
    private val nearRecent: Set<String> = recentOrder.takeLast(NEAR_RECENT).toSet()
    private val pastOpenerSet: Set<String> = pastOpeners.takeLast(OPENER_MEMORY).toSet()

    /** What the listener asked for; null on a surprise. [setRequest] changes it from the next set on. */
    var request: DjRequest? = request
        private set

    /** True when the ask named an artist the library holds nothing of: a miss, never a widening. */
    var missedArtist: Boolean = false
        private set

    /** Set when the request could not be met as asked, so the DJ can say so rather than pretend. */
    var relaxed: Boolean = false
        private set

    private var scope: List<DjTrack> = scoped(this.pool, request)
    private val used = HashSet<String>()
    private val recentThemes = ArrayDeque<DjTheme>()
    private val recentArtists = ArrayDeque<Set<String>>()
    private val bias = HashMap<String, Double>()
    private val avoidedArtists = HashSet<String>()
    private var previous: DjBlock? = null

    private val hour: Int = Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()).hour
    private val weekend: Boolean = Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()).dayOfWeek.value >= 6

    /** Company in the car or on a speaker: a longer set, and nothing new in it. */
    private val shared: Boolean = context.route == DjContext.Route.CAR || context.route == DjContext.Route.BLUETOOTH
    /** Headphones late at night: quiet, and room for something he has not heard. */
    private val quietNight: Boolean = context.route == DjContext.Route.HEADPHONES && (hour >= 21 || hour < 6)
    /** On the charger late at night: the phone is beside the bed, and the set is a wind-down. */
    private val windDown: Boolean = context.charging == true && (hour >= 21 || hour < 5)
    /** Skips in the first minute of the set now playing: the theme was wrong, not the songs. */
    private val earlyBar: Boolean get() = (context.earlySkips?.invoke() ?: 0) >= EARLY_SKIP_BAR
    /**
     * How many familiar songs sit between two new ones. Two, except where the moment is tolerant of the
     * unfamiliar: headphones late at night, or a place he mostly plays things he has not heard at. The
     * seven-in-ten mix is already the shape's own maximum, so wanting more new songs means this, not a
     * bigger number.
     */
    private val spacing: Int
        get() = if (quietNight || (context.placeFamiliar ?: 1.0) <= 0.3) 1 else 2

    /** The ask the sets are being chosen for. */
    val currentRequest: DjRequest? get() = request

    fun setRequest(next: DjRequest?) {
        request = next
        scope = scoped(pool, next)
        relaxed = false
    }

    /** Songs found on the radio of something the listener knows; they join the pool for surprises. */
    fun addDiscoveries(found: List<DjTrack>) {
        val known = pool.mapTo(HashSet()) { it.id }
        found.filter { it.id !in known }.forEach(pool::add)
        scope = scoped(pool, request)
    }

    /** Frees songs of a set that was planned but never reached, so they may be chosen again. */
    fun release(ids: Collection<String>) {
        used.removeAll(ids.toSet())
    }

    /** The listener wants more like [track]: its artist, genre and decade weigh more from here on. */
    fun more(track: DjTrack) {
        boost("artist:${track.leadArtist.lowercase(Locale.ROOT)}", 1.5)
        track.genreKey?.let { boost("genre:$it", 1.3) }
        track.decade?.let { boost("decade:$it", 1.2) }
    }

    /** The listener wants less like [track]: its artist leaves the session, its genre and decade weigh less. */
    fun less(track: DjTrack) {
        avoidedArtists += track.leadArtist.lowercase(Locale.ROOT)
        track.genreKey?.let { boost("genre:$it", 0.6) }
        track.decade?.let { boost("decade:$it", 0.8) }
    }

    private fun boost(key: String, factor: Double) { bias[key] = (bias[key] ?: 1.0) * factor }

    /** The next set, or null when the pool has nothing left that makes a set of at least [MIN_BLOCK]. */
    fun next(): DjBlock? {
        // The floor is here, not only in the session: a library of three songs cannot make a set at
        // all, and no theme, widening or mix may talk itself into one. Under four songs the DJ does
        // not start, which is the playbook's rule and the session's too.
        if (pool.size < MIN_BLOCK) return null
        // A set that has already run long finishes rather than starting another block on top of itself.
        // An ask is not another block in the same run: the listener has said what he wants to hear, so
        // the long set does not stand in its way.
        val running = context.elapsedMs?.invoke()
        if (running != null && running >= LONG_SET_MS && request?.understood != true) return null
        // A request the DJ did not understand is no reason to fall back on the most played: it is a surprise, drawn
        // across the library's families of sets, not weighted by plays (which put one artist in nearly every set).
        val surprise = request == null || !request!!.understood
        // Every theme this library can make, and the ones the four-set memory still leaves open. A
        // library with no theme at all, or one whose every theme the memory holds, has nothing to
        // play: those are the playbook's two honest endings, and neither is a reason to guess.
        val space = themes(surprise)
        val unheld = space.filter { it.key !in recentThemes.mapTo(HashSet()) { t -> t.key } }
        // Every theme this library can make is held by the four-set memory: that is the playbook's
        // second honest ending, and the one rule that never yields.
        if (unheld.isEmpty()) return null
        // The memory is a rule; "not the same family twice in a row" is not, so it is the one that
        // yields when the themes it left cannot make a set.
        var candidates = ladder(openThemes(space, surprise), surprise)
        if (candidates.isEmpty()) candidates = ladder(unheld, surprise)
        // A request that names a theme is followed literally: if the listener asked for their
        // favourites, the set is favourites, not the theme that scored best tonight.
        val asked = request?.takeIf { it.understood }
        if (asked != null) {
            val literal = candidates.filter { requestMatch(it.theme) >= 1.0 }
            if (literal.isNotEmpty()) candidates = literal
        }
        // An artist named outright is honoured down to a single song. The four-song floor is about a
        // library, not about a name: the listener said who, so a set of the two songs they have by them
        // is what was asked for, and widening to the whole library instead both ignores the ask and
        // claims a widening that did not happen. Only the artist case - every other theme keeps the floor.
        if (candidates.isEmpty() && asked?.artist != null) {
            val named = scope.filter { it.leadArtist.equals(asked.artist, ignoreCase = true) && it.id !in used }
            if (named.isNotEmpty()) {
                candidates = listOf(Candidate(DjTheme.ByArtist(asked.artist), named))
            } else {
                // The library holds nothing by that artist at all. That is a miss, not a widening: say so
                // by making no set, and let the session put the words up rather than play someone else.
                // Nothing was widened to get here, so the flag that says a set was stretched stays down.
                missedArtist = true
                relaxed = false
                return null
            }
        }
        // After early skips a widened, weaker set is not offered: the bar is a theme with room of its own.
        if (candidates.isEmpty() && !earlyBar) candidates = widened(unheld, surprise)
        if (candidates.isEmpty()) return null

        val scored = candidates.map { c -> c to scoreOf(c.theme, c.tracks) }
            .sortedByDescending { it.second }

        // A request: a weighted pick among the best three, the top theme most of the time, not every time. A
        // surprise chooses a family of sets first and a theme within it second, so a kind with many themes
        // (every playlist is one) is not more likely for having many.
        val chosen = if (earlyBar) {
            // Skips in the first minute of a set mean the theme was wrong, not the songs: the set that
            // follows takes the best theme rather than a good one.
            scored.first().first
        } else if (surprise) {
            pickByFamily(scored)
        } else {
            val top = scored.take(3)
            var roll = rng.nextDouble() * top.sumOf { it.second }
            var pick = top.first().first
            for ((candidate, score) in top) {
                roll -= score
                if (roll <= 0) { pick = candidate; break }
            }
            pick
        }

        val tracks = assemble(chosen.theme, chosen.tracks, surprise)
        used += tracks.map { it.id }
        recentThemes.addLast(chosen.theme)
        while (recentThemes.size > RECENT_THEMES) recentThemes.removeFirst()
        recentArtists.addLast(tracks.map { it.leadArtist.lowercase(Locale.ROOT) }.toSet())
        while (recentArtists.size > ARTIST_COOLDOWN_SETS) recentArtists.removeFirst()
        return DjBlock(chosen.theme, tracks).also { previous = it }
    }

    private class Candidate(val theme: DjTheme, val tracks: List<DjTrack>)

    /**
     * A surprise's theme: first its family — a mood, the favourites, the playlists, what is new — by how well the
     * family suits the moment, and then one theme of it, the better ones likelier. Chosen over the whole list, not
     * the best few: what the listener is offered should vary from one session to the next.
     */
    private fun pickByFamily(scored: List<Pair<Candidate, Double>>): Candidate {
        val byKind = scored.groupBy { it.first.theme.kind }
        val kinds = byKind.map { (kind, list) ->
            val ranked = list.sortedByDescending { it.second }
            val best = ranked.take(2).map { it.second }.average()
            // The moment weighs on the family as well as on the theme inside it: a theme the hour or the
            // place clearly favours would otherwise be diluted by the weak themes beside it.
            val moment = momentWeight(ranked.first().first.theme)
            kind to (familyWeight(kind) * best * moment).coerceAtLeast(1e-9)
        }
        var roll = rng.nextDouble() * kinds.sumOf { it.second }
        var kind = kinds.first().first
        for ((k, w) in kinds) {
            roll -= w
            if (roll <= 0) { kind = k; break }
        }
        val within = byKind.getValue(kind)
        // Squared: a clearly better theme of the family is clearly likelier, without being the only one.
        var inner = rng.nextDouble() * within.sumOf { it.second * it.second }.coerceAtLeast(1e-12)
        var out = within.first().first
        for ((candidate, s) in within) {
            inner -= s * s
            if (inner <= 0) { out = candidate; break }
        }
        return out
    }

    /** How much a family of sets is offered, before the moment and the listener's history have their say. */
    private fun familyWeight(kind: String): Double = when (kind) {
        "mood" -> 1.0
        "discover" -> 0.9
        "rediscover" -> 0.8
        "favorites" -> 0.7
        "fresh" -> 0.6
        // The listener's playlists are many, and a family of their own: a share, not the whole menu.
        "playlist" -> if (varied) 0.25 else 0.5
        "artist", "genre" -> if (varied) 0.9 else 0.8
        "decade", "album" -> if (varied) 0.7 else 0.8
        else -> 0.8
    }

    /**
     * A theme the last sessions already offered comes round less: the nearer, the less, and a session does not
     * open on the family the last one opened on. Never to nothing, because a small library has few themes.
     */
    private fun pastPenalty(theme: DjTheme): Double {
        if (pastThemes.isEmpty()) return 1.0
        val back = pastThemes.asReversed().indexOf(theme.key)
        var factor = when {
            back < 0 -> 1.0
            back == 0 -> 0.2
            back == 1 -> 0.3
            back == 2 -> 0.4
            back < 6 -> 0.55
            back < 12 -> 0.75
            else -> 1.0
        }
        if (previous == null && theme.kind == pastThemes.last().substringBefore(':')) factor *= 0.6
        return factor
    }

    /**
     * The widening ladder, in the playbook's order and one rung at a time: a theme with room for a set
     * and its artists resting, then the artist rest released, then the theme kept while its artists are
     * only as varied as the library allows, then both released. Each rung is a real widening, not a
     * preference: refusing to play a library that can make a set is worse than a set that has to widen
     * to say what it is, so a rung only comes back empty when the next one can do more.
     */
    private fun ladder(open: List<DjTheme>, surprise: Boolean): List<Candidate> {
        candidatesFor(open, surprise, allowResting = false, variety = true).let { if (it.isNotEmpty()) return it }
        candidatesFor(open, surprise, allowResting = true, variety = true).let { if (it.isNotEmpty()) return it }
        candidatesFor(open, surprise, allowResting = false, variety = false).let { if (it.isNotEmpty()) return it }
        return candidatesFor(open, surprise, allowResting = true, variety = false)
    }

    /**
     * Themes that can fill a set, each with the songs that fill it. [variety] asks a surprise for enough
     * different artists to give each one a place; that is a preference, not a rule, because twelve songs
     * by two artists still have a set in them and a DJ that refuses them plays nothing.
     */
    private fun candidatesFor(
        open: List<DjTheme>,
        surprise: Boolean,
        allowResting: Boolean,
        variety: Boolean,
    ): List<Candidate> =
        open.mapNotNull { theme ->
            val tracks = eligible(theme, surprise, allowResting)
            // The theme's own caps bound how long its set can be: six songs by one artist are two songs
            // of a favourites set, which is under the floor. Such a theme is passed over for one that
            // can fill a set, rather than played as a fragment.
            val room = capacity(theme, tracks)
            val enough = if (variety && surprise && !singleArtist(theme)) {
                room >= MIN_BLOCK && distinctArtists(tracks) >= MIN_BLOCK
            } else {
                room >= MIN_BLOCK
            }
            if (!enough) null else Candidate(theme, tracks)
        }

    /**
     * The theme, widened: the playbook's "under six eligible songs, widen the theme". A theme with some
     * songs but too few to fill a set takes in the rest of the library, and the set becomes a mix, because
     * it now holds songs the theme does not describe; the DJ says only what is true of every song in it, so
     * it stops claiming the theme. A library where no theme has a single song has nothing to widen from and
     * stops instead of inventing one.
     */
    private fun widened(open: List<DjTheme>, surprise: Boolean): List<Candidate> {
        if (recentThemes.any { it.key == DjTheme.Mix.key }) return emptyList()
        if (open.none { themeHasSongs(it) }) return emptyList()
        val tracks = eligible(DjTheme.Mix, surprise, allowResting = true)
        return if (tracks.size < MIN_BLOCK) emptyList() else listOf(Candidate(DjTheme.Mix, tracks))
    }

    /**
     * The longest set [tracks] can make under [theme]'s caps: at most two songs per artist and one per
     * album, except where the theme is the artist, the album or the whole library.
     */
    private fun capacity(theme: DjTheme, tracks: List<DjTrack>): Int {
        if (theme is DjTheme.ByArtist || theme is DjTheme.ByAlbum || theme is DjTheme.Mix) return tracks.size
        val byArtist = tracks.groupingBy { it.leadArtist.lowercase(Locale.ROOT) }.eachCount()
            .values.sumOf { minOf(it, 2) }
        // A song with no album is not held back by the album cap: only songs that name one are.
        val byAlbum = tracks.count { it.album.isNullOrBlank() } +
            tracks.filter { !it.album.isNullOrBlank() }.groupingBy { it.album!!.lowercase(Locale.ROOT) }
                .eachCount().values.sumOf { minOf(it, 1) }
        val capped = minOf(byArtist, byAlbum)
        // And the shape bounds it: a set opens on a familiar song and keeps two familiar songs between
        // new ones, so k familiar songs carry at most (k + 1) / 2 new ones. A theme with too few familiar
        // songs for that cannot reach the floor without breaking the shape, so it is widened instead of
        // played as a fragment. With nothing familiar at all there is no shape to keep.
        val familiar = tracks.count { isFamiliar(it) }
        return if (familiar == 0) capped else minOf(capped, familiar + familiar / spacing)
    }

    /** Whether [theme] still has a song free to play: the library can make this theme tonight. */
    private fun themeHasSongs(theme: DjTheme): Boolean = scope.any {
        it.id !in used && it.leadArtist.lowercase(Locale.ROOT) !in avoidedArtists && matches(theme, it)
    }

    // ── Themes ──────────────────────────────────────────────────────────────

    private fun themes(surprise: Boolean): List<DjTheme> {
        val out = ArrayList<DjTheme>()
        if (surprise) {
            // Moods and moments, not artists: a surprise is a feeling, and the listener's own history.
            DjMood.entries.forEach { out += DjTheme.ByMood(it) }
            out += DjTheme.Favorites
            out += DjTheme.Rediscover
            out += DjTheme.Fresh
            if (pool.any { it.discovery }) out += DjTheme.Discover
            // The listener's own playlists: a wide, personal source that is not just what they played most.
            scope.flatMap { it.playlists }.groupingBy { it }.eachCount()
                .forEach { (name, n) -> if (n >= MIN_BLOCK) out += DjTheme.ByPlaylist(name) }
            // A library whose only theme is "your favourites" has nothing to rotate through, and the
            // four-set memory then has to reuse what it excluded. So when the mood, playlist, fresh
            // and rediscover families cannot fill the memory on their own, the pool's own artists,
            // decades, genres and albums join the space: enough themes to honour the rule.
            if (varied || out.count { themeHasSongs(it) } < RECENT_THEMES) {
                scope.groupBy { it.leadArtist.lowercase(Locale.ROOT) }.forEach { (_, ts) ->
                    if (ts.size >= MIN_BLOCK) out += DjTheme.ByArtist(ts.first().leadArtist)
                }
                scope.mapNotNull { it.decade }.groupingBy { it }.eachCount().forEach { (d, n) -> if (n >= MIN_BLOCK) out += DjTheme.ByDecade(d) }
                scope.mapNotNull { it.genreKey }.groupingBy { it }.eachCount().forEach { (g, n) -> if (n >= MIN_BLOCK) out += DjTheme.ByGenre(g) }
                scope.filter { !it.album.isNullOrBlank() }.groupBy { it.album!!.lowercase(Locale.ROOT) to it.leadArtist.lowercase(Locale.ROOT) }
                    .forEach { (_, ts) -> if (ts.size >= MIN_BLOCK) out += DjTheme.ByAlbum(ts.first().album!!, ts.first().leadArtist) }
            }
        } else {
            scope.groupBy { it.leadArtist.lowercase(Locale.ROOT) }.forEach { (_, ts) ->
                if (ts.size >= MIN_BLOCK) out += DjTheme.ByArtist(ts.first().leadArtist)
            }
            scope.mapNotNull { it.decade }.groupingBy { it }.eachCount().forEach { (d, n) -> if (n >= MIN_BLOCK) out += DjTheme.ByDecade(d) }
            scope.mapNotNull { it.genreKey }.groupingBy { it }.eachCount().forEach { (g, n) -> if (n >= MIN_BLOCK) out += DjTheme.ByGenre(g) }
            DjMood.entries.forEach { mood -> if (scope.count { moodOf(it, mood) } >= MIN_BLOCK) out += DjTheme.ByMood(mood) }
            scope.filter { !it.album.isNullOrBlank() }.groupBy { it.album!!.lowercase(Locale.ROOT) to it.leadArtist.lowercase(Locale.ROOT) }
                .forEach { (_, ts) -> if (ts.size >= MIN_BLOCK) out += DjTheme.ByAlbum(ts.first().album!!, ts.first().leadArtist) }
            out += DjTheme.Favorites
            out += DjTheme.Rediscover
            out += DjTheme.Fresh
            // What the listener named that is not a field of every song: a playlist, discoveries.
            request?.playlist?.let { name -> if (scope.count { t -> t.playlists.any { it.equals(name, true) } } >= MIN_BLOCK) out += DjTheme.ByPlaylist(name) }
            if (request?.discover == true && scope.any { it.discovery }) out += DjTheme.Discover
        }
        return out
    }

    /**
     * The themes the memory still leaves open: no theme within the last four sets, and not the same
     * family back to back. Both are rules, not preferences, so a theme the memory holds is not offered
     * at all; when that leaves nothing the set is not made. The same-family rule is the only one that
     * yields, and only when the listener asked for something specific.
     */
    private fun openThemes(space: List<DjTheme>, surprise: Boolean): List<DjTheme> {
        val recent = recentThemes.mapTo(HashSet()) { it.key }
        val lastKind = previous?.theme?.kind
        val unheld = space.filter { it.key !in recent }
        val fresh = unheld.filter { it.kind != lastKind || (!surprise && request?.understood == true) }
        return fresh.ifEmpty { unheld }
    }

    /** A set that is one artist's (or one album's) by nature, even on a surprise, for a varied DJ. */
    private fun singleArtist(theme: DjTheme) = varied && (theme is DjTheme.ByArtist || theme is DjTheme.ByAlbum)

    private fun matches(theme: DjTheme, t: DjTrack): Boolean = when (theme) {
        is DjTheme.ByArtist -> t.leadArtist.equals(theme.artist, ignoreCase = true)
        is DjTheme.ByDecade -> t.decade == theme.decade
        is DjTheme.ByGenre -> t.genreKey == theme.genre
        is DjTheme.ByMood -> moodOf(t, theme.mood)
        is DjTheme.ByAlbum -> t.album.equals(theme.album, ignoreCase = true) && t.leadArtist.equals(theme.artist, ignoreCase = true)
        DjTheme.Favorites -> t.plays >= FAVORITE_MIN_PLAYS || t.liked
        DjTheme.Rediscover -> t.plays >= REDISCOVER_MIN_PLAYS && t.lastPlayedAt in 1 until now - REDISCOVER_AFTER_MS
        DjTheme.Fresh -> t.addedAt > 0 && now - t.addedAt <= FRESH_MS && t.localUri != null
        DjTheme.Discover -> t.discovery
        is DjTheme.ByPlaylist -> t.playlists.any { it.equals(theme.name, ignoreCase = true) }
        // No theme to obey: every song left in the pool is one of the mix.
        DjTheme.Mix -> true
        // Made by the session from a search, never chosen by the planner.
        is DjTheme.ByRequest -> false
    }

    /** The songs of [theme] still free to play; a surprise also leaves out artists of the last sets. */
    private fun eligible(theme: DjTheme, surprise: Boolean, allowResting: Boolean): List<DjTrack> {
        val base = scope.filter {
            it.id !in used && it.leadArtist.lowercase(Locale.ROOT) !in avoidedArtists && matches(theme, it)
        }
        if (!surprise) return base
        // One artist's set, or one album, has no variety of artists to rest.
        if (singleArtist(theme)) return base.filter { it.id !in recently }.takeIf { it.size >= MIN_BLOCK } ?: base
        // What the DJ played lately is left out while the theme has plenty else; with little, it stays in.
        val fresher = base.filter { it.id !in recently }
        val open = if (distinctArtists(fresher) >= 2 * MIN_BLOCK) fresher else base
        // A surprise rests its artists: two sets back if the theme can still make a varied set from
        // the rest, else one set back. With [allowResting] off, a theme that cannot is left out.
        val sets = recentArtists.toList()
        // Nothing has played yet this session, so no artist is resting and there is nothing to release.
        if (sets.isEmpty()) return open
        for (depth in sets.size downTo 1) {
            val resting = sets.takeLast(depth).flatten().toSet()
            val rested = open.filter { it.leadArtist.lowercase(Locale.ROOT) !in resting }
            if (distinctArtists(rested) >= MIN_BLOCK) return rested
        }
        return if (allowResting) open else emptyList()
    }

    // ── Scoring ─────────────────────────────────────────────────────────────

    /** How well [theme] suits this time of day and week. The one place the DJ's sense of the moment lives. */
    private fun prior(theme: DjTheme): Double {
        val morning = hour in 5..11
        val evening = hour in 19..22
        return when (theme) {
            is DjTheme.ByMood -> moodPrior(theme.mood, hour, weekend)
            DjTheme.Favorites -> 0.6
            DjTheme.Rediscover -> if (evening || hour !in 5..11) 0.9 else 0.4
            DjTheme.Fresh -> 0.6
            DjTheme.Discover -> 0.7
            is DjTheme.ByPlaylist -> if (varied) 0.6 else 0.9
            is DjTheme.ByRequest -> 0.0
            else -> 0.5
        }
    }

    /**
     * The playbook's score: artist affinity 0.35, time since last play 0.25, liked or in a playlist
     * 0.20, language 0.10, mood for the hour 0.10. The old novelty weight is gone, because the 7:3
     * mix in [assemble] already brings new songs in; the recency penalty stays, as a subtraction.
     */
    private fun scoreOf(theme: DjTheme, tracks: List<DjTrack>): Double {
        val artist = artistAffinity(tracks)
        val recency = recencyFit(theme, tracks)
        val liked = likedShare(tracks)
        val language = languageFit(tracks)
        val mood = prior(theme).coerceIn(0.0, 1.0)
        val base = 0.35 * artist + 0.25 * recency + 0.20 * liked + 0.10 * language + 0.10 * mood
        return base * (bias[theme.key] ?: 1.0) * artistBias(theme) * pastPenalty(theme) *
            momentWeight(theme) * (0.9 + 0.2 * rng.nextDouble())
    }

    /**
     * How much the moment weighs on a theme: what he plays at this hour on this weekday, the place he is
     * in, and what the phone says about the way he is listening. Every part is 1.0 when its signal is
     * unknown, so a phone with nothing to say scores exactly as it did before.
     */
    private fun momentWeight(theme: DjTheme): Double {
        var w = 1.0
        // What he actually played at this hour on this weekday, over the last several weeks: up to 1.8
        // for a theme he lives in, never less than what it had.
        val here = context.themesHere[theme.key] ?: 0
        if (here > 0) w *= 1.0 + 2.0 * minOf(here, 3) / 3.0
        // A place he only ever plays one kind of thing at. Strongest at home in the evening, which is
        // when a place says the most about what he wants.
        if (context.placeTheme == theme.key) w *= if (hour in 18..23) 3.0 else 2.0
        // In a car or on a speaker, the familiar wins: the quiet and the new belong to the headphones.
        if (shared && (theme is DjTheme.Fresh || theme is DjTheme.Discover)) w *= 0.4
        val mood = (theme as? DjTheme.ByMood)?.mood
        if (windDown) {
            // Charging late at night: soft and slow over whatever the hour would otherwise have chosen.
            w *= when (mood) {
                DjMood.SLEEP, DjMood.CHILL, DjMood.MELANCHOLY, DjMood.ACOUSTIC -> 2.0
                DjMood.ENERGY, DjMood.PARTY, DjMood.WORKOUT -> 0.3
                else -> 1.0
            }
        } else if (quietNight) {
            // Headphones late at night: quiet, without shutting out what he has not heard.
            w *= when (mood) {
                DjMood.SLEEP, DjMood.CHILL, DjMood.MELANCHOLY -> 1.6
                DjMood.ENERGY, DjMood.PARTY, DjMood.WORKOUT -> 0.4
                else -> 1.0
            }
        }
        return w
    }

    /**
     * How much of a set is in the language the settings are already in. No language on the songs or none
     * in settings is the neutral half it has always been, so the two settings change nothing until a
     * file carries a language tag. The region has no rule of its own and is not read here.
     */
    private fun languageFit(tracks: List<DjTrack>): Double {
        val want = context.language?.substringBefore('-')?.lowercase(Locale.ROOT)?.takeIf { it.isNotBlank() }
            ?: return LANGUAGE_FIT_UNKNOWN
        if (tracks.isEmpty()) return LANGUAGE_FIT_UNKNOWN
        val known = tracks.mapNotNull {
            it.language?.substringBefore('-')?.lowercase(Locale.ROOT)?.takeIf { l -> l.isNotBlank() }
        }
        if (known.isEmpty()) return LANGUAGE_FIT_UNKNOWN
        return known.count { it == want }.toDouble() / known.size
    }

    /** How much the listener has lived with the artists behind a set, capped so one giant cannot carry it. */
    private fun artistAffinity(tracks: List<DjTrack>): Double {
        val perArtist = tracks.groupBy { it.leadArtist.lowercase(Locale.ROOT) }
            .mapValues { (_, ts) -> ts.sumOf { it.plays } + 3 * ts.sumOf { it.plays30 } }
        if (perArtist.isEmpty()) return 0.0
        return perArtist.values.map { (it / AFFINITY_FULL).coerceIn(0.0, 1.0) }.average()
    }

    /** How well the set's songs sit with their theme's own idea of time: rediscover wants distance, fresh wants nearness. */
    private fun recencyFit(theme: DjTheme, tracks: List<DjTrack>): Double {
        if (tracks.isEmpty()) return 0.5
        fun daysSince(t: DjTrack): Double =
            if (t.lastPlayedAt <= 0L) 365.0 else ((now - t.lastPlayedAt).toDouble() / DAY_MS).coerceAtLeast(0.0)
        return when (theme) {
            DjTheme.Rediscover -> tracks.map { (daysSince(it) / 180.0).coerceIn(0.0, 1.0) }.average()
            DjTheme.Fresh -> tracks.map { t ->
                if (t.addedAt <= 0L) 0.5 else (1.0 - ((now - t.addedAt).toDouble() / (45.0 * DAY_MS))).coerceIn(0.0, 1.0)
            }.average()
            else -> tracks.map { (1.0 - (daysSince(it) / 30.0)).coerceIn(0.0, 1.0) }.average()
        }
    }

    /** The share of a set the listener has already said yes to, by a like or by keeping it in a list. */
    private fun likedShare(tracks: List<DjTrack>): Double {
        if (tracks.isEmpty()) return 0.0
        return tracks.count { it.liked || it.playlists.isNotEmpty() }.toDouble() / tracks.size
    }

    private fun fit(t: DjTrack): Double =
        ln(1.0 + t.plays) + 1.5 * ln(1.0 + t.plays30) + hourFit(t)

    /**
     * What he plays at this hour on this weekday, by artist: up to a full point of fit, which is enough
     * to lift a song into a set without outweighing what the listener has lived with. Zero when the
     * history is unknown.
     */
    private fun hourFit(t: DjTrack): Double {
        if (context.playedHere.isEmpty()) return 0.0
        val plays = context.playedHere[t.leadArtist.lowercase(Locale.ROOT)] ?: 0
        return if (plays <= 0) 0.0 else minOf(plays, 3) / 3.0
    }

    private fun novelty(theme: DjTheme): Double = if (theme.kind == previous?.theme?.kind) 0.4 else 1.0

    /** Overlap of artists, genres and decades with the set before: a neighbour sounds like a continuation. */
    private fun relatedness(tracks: List<DjTrack>): Double {
        val before = previous ?: return 0.5
        val a = attributes(before.tracks)
        val b = attributes(tracks)
        val union = (a + b).size.toDouble()
        return if (union == 0.0) 0.0 else a.intersect(b).size / union
    }

    private fun attributes(tracks: List<DjTrack>): Set<String> = buildSet {
        tracks.forEach {
            add("artist:${it.leadArtist.lowercase(Locale.ROOT)}")
            it.genreKey?.let { g -> add("genre:$g") }
            it.decade?.let { d -> add("decade:$d") }
        }
    }

    private fun requestMatch(theme: DjTheme): Double {
        val r = request ?: return 0.0
        return when (theme) {
            DjTheme.Favorites -> if (r.favorites) 1.0 else 0.0
            DjTheme.Fresh -> if (r.fresh) 1.0 else 0.0
            DjTheme.Rediscover -> if (r.rediscover) 1.0 else 0.0
            is DjTheme.ByArtist ->
                if (r.artist.equals(theme.artist, ignoreCase = true) || r.artists.any { it.equals(theme.artist, ignoreCase = true) }) 1.0 else 0.0
            is DjTheme.ByDecade -> if (theme.decade in r.allDecades) 1.0 else 0.0
            is DjTheme.ByGenre -> if (r.genre == theme.genre) 1.0 else 0.0
            is DjTheme.ByMood -> if (r.mood == theme.mood) 1.0 else 0.0
            is DjTheme.ByAlbum -> if (r.album.equals(theme.album, ignoreCase = true)) 1.0 else 0.0
            is DjTheme.ByPlaylist -> if (r.playlist.equals(theme.name, ignoreCase = true)) 1.0 else 0.0
            DjTheme.Discover -> if (r.discover) 1.0 else 0.0
            DjTheme.Mix -> 0.0
            is DjTheme.ByRequest -> 0.0
        }
    }

    private fun artistBias(theme: DjTheme): Double =
        if (theme is DjTheme.ByArtist) bias["artist:${theme.artist.lowercase(Locale.ROOT)}"] ?: 1.0 else 1.0

    // ── Assembling a set ────────────────────────────────────────────────────

    /** The set's length: company in a car or on a speaker gets a longer one, up to the biggest block. */
    private val setLength: Int
        get() = if (shared) (blockSize * 3 / 2).coerceAtMost(maxOf(blockSize, MAX_BLOCK)) else blockSize

    /**
     * How many of a set's songs are new to him. Seven in ten by default; none at all in a car or on a
     * speaker, where he cannot skip what he does not know and the company did not ask for a first
     * listen; one more with headphones late at night, where a new song is welcome; and two either way
     * for a place he mostly knows or mostly does not. Unknown place, route and hour leave it at 7:3.
     */
    private fun newTargetFor(n: Int): Int {
        if (shared) return 0
        var target = (n * 3 + 5) / 10
        if (quietNight) target += 1
        context.placeFamiliar?.let { share -> if (share >= 0.8) target -= 2 else if (share <= 0.3) target += 2 }
        return target.coerceIn(0, n)
    }

    /**
     * The songs of a set, in the playbook's shape.
     *
     * Length is the block size (12, 20 or 30 from settings). At most two songs per artist and one per
     * album, except in artist, album and mix sets where the theme is the artist or album. It opens on
     * something familiar, puts at least two familiar songs between new ones, and closes on something
     * familiar. Where there are too few familiar songs to hold that shape, it uses fewer new ones and
     * makes a shorter set rather than running new songs together. A library with nothing familiar in
     * it has no shape to hold, and plays what it has.
     *
     * No song appears twice in one set, which is the playbook's "never repeat a song within one
     * session": the opener is taken out of the list the rest of the set is drawn from.
     */
    private fun assemble(theme: DjTheme, eligible: List<DjTrack>, surprise: Boolean): List<DjTrack> {
        val n = minOf(setLength, eligible.size)
        if (n == 0) return emptyList()
        // An album plays in its own order; its caps are the album's shape, not ours.
        if (theme is DjTheme.ByAlbum) return eligible.sortedBy { it.trackNumber ?: Int.MAX_VALUE }.take(n)

        val capsExempt = theme is DjTheme.ByArtist || theme is DjTheme.Mix
        val perArtistCap = if (capsExempt) Int.MAX_VALUE else 2
        val perAlbumCap = if (capsExempt) Int.MAX_VALUE else 1

        val ranked = eligible
            .map { it to 0.3 * fit(it) + 1.3 * rng.nextGaussian() - recentPenalty(it.id) }
            .sortedByDescending { it.second }
            .map { it.first }
        val familiar = ranked.filter { isFamiliar(it) }
        val newer = ranked.filterNot { isFamiliar(it) }
        // Nothing familiar in the theme at all: there is no 7:3 shape to hold, only the songs there are.
        val shape = familiar.isNotEmpty()

        // Seven familiar to three new, moved by the moment, and never more new songs than the familiar
        // ones can separate.
        var newTarget = if (shape) newTargetFor(n) else 0
        newTarget = minOf(newTarget, newer.size)

        val left = ranked.toMutableList()
        val out = ArrayList<DjTrack>(n)
        val perArtist = HashMap<String, Int>()
        val perAlbum = HashMap<String, Int>()

        fun fits(t: DjTrack, relaxed: Boolean): Boolean {
            val artist = t.leadArtist.lowercase(Locale.ROOT)
            if ((perArtist[artist] ?: 0) >= perArtistCap) return false
            val album = t.album?.lowercase(Locale.ROOT)
            if (album != null && (perAlbum[album] ?: 0) >= perAlbumCap) return false
            // The same artist or album back to back is avoided where the theme allows it: only when no
            // song at all can follow without it, in an artist's own set or one artist's library, does
            // the order yield. Otherwise a one-artist theme could never play more than one song.
            if (relaxed) return true
            val last = out.lastOrNull() ?: return true
            if (last.leadArtist.equals(t.leadArtist, ignoreCase = true)) return false
            if (!last.album.isNullOrBlank() && last.album.equals(t.album, ignoreCase = true)) return false
            return true
        }

        var newLeft = newTarget
        var familiarRun = 2

        fun add(t: DjTrack) {
            out += t
            left.remove(t)
            val artist = t.leadArtist.lowercase(Locale.ROOT)
            perArtist[artist] = (perArtist[artist] ?: 0) + 1
            t.album?.lowercase(Locale.ROOT)?.let { a -> perAlbum[a] = (perAlbum[a] ?: 0) + 1 }
            if (isFamiliar(t)) familiarRun++ else { familiarRun = 0; newLeft-- }
        }

        /** The best song for the next slot, or null when the shape has nothing left to give it. */
        fun pickNext(relaxed: Boolean): DjTrack? {
            if (!shape) return left.firstOrNull { fits(it, relaxed) }
            if (newLeft > 0 && familiarRun >= spacing) {
                left.firstOrNull { !isFamiliar(it) && fits(it, relaxed) }?.let { return it }
            }
            left.firstOrNull { isFamiliar(it) && fits(it, relaxed) }?.let { return it }
            return null
        }

        // It opens on something familiar: the song a set is announced with is one the listener knows.
        pickOpener(familiar.ifEmpty { ranked })?.let { add(it) }

        while (out.size < n) {
            val next = pickNext(relaxed = false) ?: pickNext(relaxed = true) ?: break
            add(next)
        }

        // It closes on something familiar when the shape allows it.
        if (out.isNotEmpty() && !isFamiliar(out.last())) {
            val swap = familiar.lastOrNull { candidate -> candidate !in out }
            if (swap != null) {
                out.removeAt(out.lastIndex)
                out.add(swap)
            }
        }
        return out
    }

    /** Familiar means played at least once, or liked, or kept in a list. */
    private fun isFamiliar(t: DjTrack): Boolean = t.plays > 0 || t.liked || t.playlists.isNotEmpty()

    private fun fitPlus(t: DjTrack) = fit(t)

    /** How far a song is leaned away from for having been played lately: the nearer, the further. */
    private fun recentPenalty(id: String): Double = when {
        id in nearRecent -> 2 * RECENT_PENALTY
        id in recently -> RECENT_PENALTY
        else -> 0.0
    }

    /**
     * The song a set opens on, which is also the one it is announced with. The best-known song of the set most of
     * the time was every session's answer; now any of its songs may open it, the better known likelier, and one
     * that opened a recent set is passed over while there is another.
     */
    private fun pickOpener(tracks: List<DjTrack>): DjTrack {
        val open = tracks.filter { it.id !in pastOpenerSet }.ifEmpty { tracks }
        val weights = open.map { (fitPlus(it) + 1.0) * (if (it.id in nearRecent) 0.4 else 1.0) }
        var roll = rng.nextDouble() * weights.sum()
        for ((i, w) in weights.withIndex()) {
            roll -= w
            if (roll <= 0) return open[i]
        }
        return open.last()
    }

    private fun distinctArtists(tracks: List<DjTrack>): Int =
        tracks.mapTo(HashSet()) { it.leadArtist.lowercase(Locale.ROOT) }.size

    /**
     * Opens on one of its songs (see [pickOpener]), then walks to the nearest neighbour each time: never the same
     * album back to back, never the same artist back to back if there is any other way round, and a
     * tempo within reach when both are known.
     */
    private fun flow(tracks: List<DjTrack>, surprise: Boolean): List<DjTrack> {
        if (tracks.size <= 2) return tracks
        val left = tracks.toMutableList()
        val out = ArrayList<DjTrack>(tracks.size)
        out += left.removeAt(left.indexOf(pickOpener(left)))
        while (left.isNotEmpty()) {
            val last = out.last()
            val next = left.minByOrNull { distance(last, it, surprise) }!!
            left.remove(next)
            out += next
        }
        return out
    }

    private fun distance(a: DjTrack, b: DjTrack, surprise: Boolean): Double {
        var d = 0.0
        if (a.leadArtist.equals(b.leadArtist, ignoreCase = true)) d += if (surprise) 4.0 else 2.0
        if (!a.album.isNullOrBlank() && a.album.equals(b.album, ignoreCase = true)) d += if (surprise) 6.0 else 1.0
        if (a.bpm != null && b.bpm != null) d += abs(a.bpm - b.bpm) / 40.0
        return d + 0.01 * rng.nextDouble()
    }

    // ── The request ─────────────────────────────────────────────────────────

    private fun scoped(pool: List<DjTrack>, request: DjRequest?): List<DjTrack> {
        if (request == null || !request.understood) return pool
        // Hard filters in order of how much the listener would give up: the file requirement first,
        // then the mood, the genre, the decade. Each step relaxes one, and the DJ says so.
        // What the interpreter marked strict is never given up: the ask then falls short and the catalogue is searched
        // for the rest, instead of the DJ quietly playing something else.
        val keepMood = "mood" in request.strict
        val keepGenre = "genres" in request.strict || "genre" in request.strict
        val keepDecades = "decades" in request.strict || "decade" in request.strict
        val steps: List<(DjRequest) -> DjRequest> = listOf(
            { it },
            { it.copy(localOnly = false) },
            { it.copy(localOnly = false, mood = it.mood.takeIf { keepMood }) },
            { it.copy(localOnly = false, mood = it.mood.takeIf { keepMood }, genre = it.genre.takeIf { keepGenre }) },
            {
                it.copy(
                    localOnly = false, mood = it.mood.takeIf { keepMood }, genre = it.genre.takeIf { keepGenre },
                    decade = it.decade.takeIf { keepDecades }, decades = it.decades.takeIf { keepDecades }.orEmpty(),
                )
            },
        )
        for ((i, step) in steps.withIndex()) {
            val r = step(request)
            val filtered = pool.filter { passes(it, r) }
            if (filtered.size >= MIN_BLOCK) {
                relaxed = i > 0
                return filtered
            }
        }
        relaxed = true
        // Whatever the ask rules out stays out even when nothing else can be kept.
        val allowed = pool.filter { allowedBy(it, request) }
        return if (allowed.size >= MIN_BLOCK) allowed else pool
    }

    /** What the ask leaves out, as a hard rule: the artists and genres it said no to. */
    private fun allowedBy(t: DjTrack, r: DjRequest): Boolean {
        if (r.excludeArtists.isNotEmpty() && r.excludeArtists.any {
                t.leadArtist.equals(it, ignoreCase = true) || t.artist.contains(it, ignoreCase = true)
            }) return false
        if (r.excludeGenres.isNotEmpty()) {
            val own = listOfNotNull(t.genreKey) + genresOf(t.leadArtist).mapNotNull { DjTrack.normalizeGenre(it) }
            val folded = own.map { DjRequestParser.fold(it) }
            if (r.excludeGenres.any { ex -> folded.any { it == ex || it.contains(ex) } }) return false
        }
        return true
    }

    private fun passes(t: DjTrack, r: DjRequest): Boolean =
        allowedBy(t, r) &&
            (r.artist == null || t.leadArtist.equals(r.artist, ignoreCase = true)) &&
            (r.artists.isEmpty() || r.artists.any { t.leadArtist.equals(it, ignoreCase = true) }) &&
            (r.allDecades.isEmpty() || t.decade in r.allDecades) &&
            (r.genre == null || t.genreKey == r.genre) &&
            (r.mood == null || moodOf(t, r.mood)) &&
            (r.album == null || t.album.equals(r.album, ignoreCase = true)) &&
            (r.playlist == null || t.playlists.any { it.equals(r.playlist, ignoreCase = true) }) &&
            (!r.discover || t.discovery) &&
            (!r.localOnly || t.localUri != null)

    /** A track's mood from its title, album, genre tag, and the artist's Last.fm genres. */
    private fun moodOf(t: DjTrack, mood: DjMood): Boolean = matchesMood(t, mood, genresOf(t.leadArtist))

    companion object {
        /** Whether a track is of [mood]: its title, album and genre tag, and the artist's [genres]. */
        fun matchesMood(t: DjTrack, mood: DjMood, genres: List<String>): Boolean {
            val text = (listOfNotNull(t.genre, t.title, t.album) + genres).joinToString(" ").lowercase(Locale.ROOT)
            return mood.keywords.any { it in text }
        }

        /** How well [mood] suits an hour of the day and the week: the one place the DJ's sense of the moment lives. */
        fun moodPrior(mood: DjMood, hour: Int, weekend: Boolean): Double {
            val morning = hour in 5..11
            val afternoon = hour in 12..18
            val evening = hour in 19..22
            return when (mood) {
                DjMood.ENERGY -> when {
                    morning -> 1.0
                    afternoon -> if (weekend) 0.9 else 0.6
                    evening -> if (weekend) 0.9 else 0.5
                    else -> 0.2
                }
                DjMood.FOCUS -> when {
                    afternoon && !weekend -> 1.0
                    morning && !weekend -> 0.7
                    else -> 0.3
                }
                DjMood.CHILL -> when {
                    evening || hour !in 5..11 -> 1.0
                    else -> 0.5
                }
                DjMood.ACOUSTIC -> when {
                    evening || hour !in 5..11 -> 0.9
                    else -> 0.6
                }
                DjMood.PARTY -> when {
                    weekend && (evening || !(morning || afternoon)) -> 1.0
                    evening -> 0.5
                    else -> 0.15
                }
                DjMood.WORKOUT -> when {
                    morning -> if (weekend) 0.8 else 1.0
                    afternoon -> 0.8
                    evening -> 0.6
                    else -> 0.1
                }
                DjMood.ROMANTIC -> if (evening || hour !in 5..18) 1.0 else 0.4
                DjMood.MELANCHOLY -> when {
                    hour !in 5..22 -> 0.9
                    evening -> 0.8
                    else -> 0.35
                }
                DjMood.HAPPY -> when {
                    morning -> 1.0
                    afternoon -> 0.9
                    evening -> 0.6
                    else -> 0.2
                }
                DjMood.SLEEP -> when {
                    hour !in 5..22 -> 1.0
                    evening -> 0.6
                    else -> 0.1
                }
                DjMood.ROAD_TRIP -> when {
                    weekend -> 1.0
                    afternoon -> 0.6
                    else -> 0.4
                }
                DjMood.NOSTALGIC -> if (evening) 0.8 else 0.5
                DjMood.LATIN -> when {
                    weekend && evening -> 1.0
                    else -> 0.6
                }
                DjMood.NIGHT -> when {
                    hour !in 5..22 -> 1.0
                    evening -> 0.8
                    else -> 0.15
                }
                DjMood.COFFEE -> when {
                    morning -> 1.0
                    afternoon -> 0.7
                    else -> 0.3
                }
                DjMood.RAINY -> if (evening || hour !in 5..22) 0.7 else 0.4
            }
        }

        /** What counts as a fully known artist for the affinity term. */
        private const val AFFINITY_FULL = 20.0

        /** No language is recorded on a track, so the language term is a neutral half. */
        private const val LANGUAGE_FIT_UNKNOWN = 0.5

        private const val DAY_MS = 24L * 60 * 60 * 1000

        const val DEFAULT_BLOCK_SIZE = 20
        const val MIN_BLOCK = 4
        private const val RECENT_THEMES = 4
        private const val ARTIST_COOLDOWN_SETS = 2
        private const val RECENT_PENALTY = 3.0
        /** The last this many songs played count as "just now"; the rest of the memory as "lately". */
        private const val NEAR_RECENT = 60
        private const val OPENER_MEMORY = 40
        private const val FAMILIAR_SHARE = 0.7
        private const val FAVORITE_MIN_PLAYS = 3
        private const val REDISCOVER_MIN_PLAYS = 5
        private const val REDISCOVER_AFTER_MS = 90 * DAY_MS
        private const val FRESH_MS = 45 * DAY_MS
        /** A set that has run this long finishes rather than starting another block. */
        private const val LONG_SET_MS = 45L * 60 * 1000
        /** Skips this early in a set mean the theme is wrong, so the theme is not offered again yet. */
        private const val EARLY_SKIP_BAR = 2
        private const val MAX_BLOCK = 30
    }
}
