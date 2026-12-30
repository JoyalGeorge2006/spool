package com.music.bitchord.data

import com.music.bitchord.data.model.KeyedMix
import com.music.bitchord.data.model.ShelfItem
import com.music.bitchord.data.model.Song

/**
 * The Replay Mix: Spool's own, built from this phone's most played.
 *
 * The account's "Mixed for you" page does not return a Replay Mix, so the
 * sixth dial on the Radio page is built here instead of waited for. It is a mix
 * like the others on that page: its own tile, a real cover from its own queue,
 * and a queue built on the tap.
 *
 * It is only ever added when the page did not bring one, so an account that
 * does get YouTube's own Replay Mix never sees two.
 */
object ReplayMix {

    /**
     * Not a playlist id: nothing on YouTube has this, and nothing asks YouTube
     * for it. The tile and the tap both recognise it by this string.
     */
    const val ID = "spool:replay"

    const val TITLE = "Replay Mix"

    /** What the tile says under its name: where its songs come from. */
    const val SUBTITLE = "Your most played"

    fun isReplayMix(browseId: String?): Boolean = browseId == ID

    /** The tile, carrying the first song's cover so the grid has one before its queue is built. */
    fun item(songs: List<Song>): ShelfItem = ShelfItem(
        title = TITLE,
        subtitle = SUBTITLE,
        thumbnailUrl = songs.firstOrNull()?.thumbnailUrl,
        videoId = null,
        browseId = ID,
    )

    /**
     * [mixes] with the Replay Mix added when the page brought none.
     *
     * The page's own Replay Mix is recognised by its English title, the same
     * name the grid's fixed order uses, so the two cannot both be shown
     * whichever language the page is read in.
     */
    fun withReplayMix(mixes: List<KeyedMix>, songs: List<Song>): List<KeyedMix> {
        if (songs.isEmpty()) return mixes
        val alreadyThere = mixes.any { it.englishTitle.trim().equals(TITLE, ignoreCase = true) }
        if (alreadyThere) return mixes
        return mixes + KeyedMix(item = item(songs), englishTitle = TITLE)
    }
}
