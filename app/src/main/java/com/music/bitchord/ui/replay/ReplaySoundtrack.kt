package com.music.bitchord.ui.replay

import com.music.bitchord.data.model.Song
import com.music.bitchord.data.stats.ReplaySummary

/** One card's song, and how long that card runs for. */
data class ReplayClip(
    val page: ReplayStoryPage,
    val song: Song,
    val durationMs: Long,
)

/**
 * Which song each card plays, and for how long.
 *
 * The ranking is the Replay's own song list, which is ordered by plays with
 * minutes as the tie-break. The SONGS card takes the first song and every other
 * card takes the next one in rank order, so no song is heard twice and the
 * number one track is heard where it belongs rather than on the first card.
 *
 * A card with no song is silent rather than repeating one: eight cards and
 * three songs means five cards without a clip, which is the honest answer and
 * the one the spec asks for. Silent cards still keep their own reading time.
 */
object ReplaySoundtrack {

    /**
     * The rank each card takes, 1-based.
     *
     * SONGS is first because the number one song belongs on the card about
     * songs; the rest follow in the order the cards are shown, so the story
     * never doubles back on itself to reach a song it skipped.
     */
    private val RANK: Map<ReplayStoryPage, Int> = mapOf(
        ReplayStoryPage.SONGS to 1,
        ReplayStoryPage.INTRO to 2,
        ReplayStoryPage.MINUTES to 3,
        ReplayStoryPage.ARTISTS to 4,
        ReplayStoryPage.ALBUMS to 5,
        ReplayStoryPage.GENRES to 6,
        ReplayStoryPage.HABITS to 7,
        ReplayStoryPage.SUMMARY to 8,
    )

    /** The card the number one song is heard on. */
    val LEAD_PAGE = ReplayStoryPage.SONGS

    /** The number one song's card, and every other card. */
    const val LEAD_MILLIS = 18_000L
    const val REST_MILLIS = 14_000L

    /**
     * The clip each of [pages] plays, by card. A card missing from the result
     * is silent, either because its rank is past the end of the song list or
     * because it has no rank at all.
     */
    fun clips(summary: ReplaySummary, pages: List<ReplayStoryPage>): Map<ReplayStoryPage, ReplayClip> {
        val out = LinkedHashMap<ReplayStoryPage, ReplayClip>(pages.size)
        pages.forEach { page ->
            val rank = RANK[page] ?: return@forEach
            val ranked = summary.songs.getOrNull(rank - 1) ?: return@forEach
            out[page] = ReplayClip(
                page = page,
                song = ranked.song,
                durationMs = durationMs(page, hasClip = true),
            )
        }
        return out
    }

    /**
     * How long [page] stays on screen.
     *
     * The card's own time and its clip's time are the same number on purpose: a
     * card that outlives its clip leaves the story running in silence, and a
     * clip that outlives its card is cut off mid-phrase.
     */
    fun durationMs(page: ReplayStoryPage, hasClip: Boolean): Long =
        if (hasClip && page == LEAD_PAGE) LEAD_MILLIS else REST_MILLIS
}
