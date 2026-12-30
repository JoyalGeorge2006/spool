package com.music.bitchord.data

import com.music.bitchord.data.model.KeyedMix
import com.music.bitchord.data.model.ShelfItem
import com.music.bitchord.data.model.Song
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The sixth dial on the Radio page is Spool's own Replay Mix.
 *
 * The account's "Mixed for you" page does not return one for him, so it is
 * built from this phone's most played and added to the page's own list - but
 * only when the page brought none, so an account that has YouTube's Replay Mix
 * never sees two.
 */
class ReplayMixTest {

    private fun page(): List<KeyedMix> = listOf(
        "My Supermix", "Discover Mix", "New Release Mix", "Liked Music",
    ).map { title ->
        KeyedMix(
            item = ShelfItem(title = title, subtitle = "", thumbnailUrl = null, videoId = null, browseId = "VL$title"),
            englishTitle = title,
        )
    }

    private fun songs(count: Int): List<Song> = (1..count).map { index ->
        Song(
            videoId = "vid$index",
            title = "Song $index",
            artist = "Artist",
            thumbnailUrl = "https://example.com/cover/$index.jpg",
        )
    }

    @Test
    fun theTileIsAddedWhenThePageHasNoReplayMix() {
        val withMix = ReplayMix.withReplayMix(page(), songs(3))

        assertEquals(5, withMix.size)
        val tile = withMix.last()
        assertEquals(ReplayMix.TITLE, tile.englishTitle)
        assertTrue(ReplayMix.isReplayMix(tile.item.browseId))
        assertEquals("https://example.com/cover/1.jpg", tile.item.thumbnailUrl)
    }

    @Test
    fun thePagesOwnReplayMixIsNotDuplicated() {
        val page = page() + KeyedMix(
            item = ShelfItem(title = "Replay Mix", subtitle = "", thumbnailUrl = null, videoId = null, browseId = "VLreplay"),
            englishTitle = "Replay Mix",
        )

        val withMix = ReplayMix.withReplayMix(page, songs(3))

        assertEquals(5, withMix.size)
        assertEquals(1, withMix.count { it.englishTitle.equals("Replay Mix", ignoreCase = true) })
        assertTrue(withMix.none { ReplayMix.isReplayMix(it.item.browseId) })
    }

    @Test
    fun noRecordMeansNoTile() {
        assertEquals(page(), ReplayMix.withReplayMix(page(), emptyList()))
    }
}
