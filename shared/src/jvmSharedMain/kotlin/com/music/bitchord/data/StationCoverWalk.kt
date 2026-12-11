package com.music.bitchord.data

/**
 * How long one station cover request may run before the tile gives up on it and
 * tries the next cover.
 *
 * Long enough that a cover still arriving on a slow link finishes: the bug this
 * replaces threw covers away at eight seconds, which on a 2G-class connection is
 * a cover barely started, and a station tile was doing it three times over. Short
 * enough that a request which has stopped making progress cannot leave a tile
 * loading for the rest of the session, which is what removing the timer entirely
 * would do. It applies per cover, and a tile carries at most three, so the
 * longest a tile can spend trying is this times the number of covers it was
 * given. Nothing on screen goes blank while it happens: the last cover that did
 * load stays up underneath.
 */
const val STATION_COVER_DEADLINE_MS: Long = 20_000L

/**
 * One station tile's walk through its covers, as plain data, so what the tile
 * does on a slow cover, a failed one and a deadline can be tested without a
 * clock or a screen.
 *
 * Every cover request gets its own [attempt], and a result or a deadline is
 * acted on only by the attempt that asked for it. An attempt is compared by
 * reference, never by value: a late answer from a cover the tile has already
 * left behind changes nothing, even when the same URL comes round again after a
 * refresh.
 *
 * [lastGood] is deliberately not cleared by anything here. It is the cover that
 * was on screen a moment ago, which is what keeps a slow or failing request from
 * putting a tile that already had artwork back to the plain note.
 */
data class StationCoverWalk(
    val index: Int = 0,
    /** Identity of the request the tile is waiting on. Replaced on every move. */
    val attempt: Any = Any(),
    val loaded: Boolean = false,
    val lastGood: String? = null,
    val gaveUp: Boolean = false,
) {
    /** The cover being requested, or null when there is none to request. */
    fun url(images: List<String>, enabled: Boolean = true): String? =
        images.getOrNull(index).takeIf { enabled && !gaveUp }

    /** The cover to keep on screen under the one being requested. */
    fun held(images: List<String>, enabled: Boolean = true): String? =
        if (!enabled) null else lastGood?.takeIf { it != url(images) }

    fun onLoaded(from: Any, url: String): StationCoverWalk =
        if (from !== attempt) this else copy(loaded = true, lastGood = url)

    fun onFailed(images: List<String>, from: Any): StationCoverWalk =
        if (from !== attempt) this else advance(images)

    /**
     * A cover that is merely slow keeps its deadline until it either lands or
     * runs out; one that has already loaded has nothing left to time out.
     */
    fun onDeadline(images: List<String>, from: Any): StationCoverWalk =
        if (from !== attempt || loaded) this else advance(images)

    private fun advance(images: List<String>): StationCoverWalk {
        val next = nextStationCoverIndex(images, index)
        return if (next == null) copy(gaveUp = true)
        else copy(index = next, attempt = Any(), loaded = false, gaveUp = false)
    }
}
