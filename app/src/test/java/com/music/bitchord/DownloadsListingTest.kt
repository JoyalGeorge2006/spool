package com.music.bitchord

import com.music.bitchord.download.Downloads
import com.music.bitchord.download.SavedSongMetadata
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The two decisions that keep the Downloads page from re-reading the folder it
 * does not need to: which ids a vanished file takes with it, and when a listing
 * already in hand still answers.
 *
 * Both fail silently. Forgetting one alias leaves the other claiming a file that
 * is gone, so the menu offers to delete nothing and the row comes back on the
 * next open; a listing trusted for too long shows rows for files deleted from a
 * file manager, and one trusted too briefly re-reads a folder of hundreds for
 * every track of a batch download.
 */
class DownloadsListingTest {

    private fun meta(id: String, uri: String) =
        SavedSongMetadata(videoId = id, title = "Title", artist = "Artist", uri = uri)

    @Test
    fun `one file is filed under every id that names it`() {
        val aliases = Downloads.aliasesByUri(
            mapOf(
                "videoId" to meta("videoId", "file:///music/Artist - Title.m4a"),
                "catalogueId" to meta("catalogueId", "file:///music/Artist - Title.m4a"),
                "other" to meta("other", "file:///music/Other.m4a"),
            ),
        )

        assertEquals(
            listOf("videoId", "catalogueId"),
            aliases["file:///music/Artist - Title.m4a"],
        )
        assertEquals(listOf("other"), aliases["file:///music/Other.m4a"])
    }

    @Test
    fun `a listing is reused while both records are the ones it was taken from`() {
        val saved = mapOf("a" to "file:///a.m4a")
        val metadata = mapOf("a" to meta("a", "file:///a.m4a"))

        assertTrue(Downloads.listingStillValid(saved, metadata, saved, metadata, ageNanos = 0))
    }

    @Test
    fun `a listing is taken again as soon as either record is replaced`() {
        val saved = mapOf("a" to "file:///a.m4a")
        val metadata = mapOf("a" to meta("a", "file:///a.m4a"))
        val newer = saved + ("b" to "file:///b.m4a")

        assertFalse(Downloads.listingStillValid(saved, metadata, newer, metadata, ageNanos = 0))
        assertFalse(Downloads.listingStillValid(saved, metadata, saved, metadata + ("b" to meta("b", "file:///b.m4a")), 0))
    }

    @Test
    fun `a listing is taken again once it is old enough for the folder to have changed`() {
        val saved = mapOf("a" to "file:///a.m4a")
        val metadata = mapOf("a" to meta("a", "file:///a.m4a"))

        // Two seconds is the trust window; a nanosecond past it is a re-read.
        assertTrue(Downloads.listingStillValid(saved, metadata, saved, metadata, 1_999_000_000L))
        assertFalse(Downloads.listingStillValid(saved, metadata, saved, metadata, 2_000_000_001L))
    }
}
