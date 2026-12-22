package com.music.bitchord.data

import com.music.bitchord.data.model.HomeShelf
import com.music.bitchord.data.model.ShelfItem
import com.music.bitchord.data.model.ShelfLayout
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * The feed painted on open is last session's, so it has to be this listener's
 * and it has to still be worth showing. See [HomeFeedCache].
 */
class HomeFeedCacheTest {

    private fun shelf(title: String) = HomeShelf(
        title = title,
        items = listOf(ShelfItem("Song", "Artist", "https://example.test/a.jpg", "vid1", null)),
        subtitle = "sub",
        layout = ShelfLayout.LIST,
    )

    private fun tempFile() = Files.createTempFile("home-feed", ".json").toFile().also { it.delete() }

    @Test
    fun roundTripsTheFeedForTheSameListener() {
        val file = tempFile()
        try {
            HomeFeedCache.write(file, "listener-a", listOf(shelf("Listen again")))

            val read = HomeFeedCache.read(file, "listener-a")

            assertEquals(1, read?.size)
            assertEquals("Listen again", read?.first()?.title)
            assertEquals("vid1", read?.first()?.items?.first()?.videoId)
            assertEquals(ShelfLayout.LIST, read?.first()?.layout)
        } finally {
            file.delete()
        }
    }

    @Test
    fun neverPaintsAnotherListenersFeed() {
        val file = tempFile()
        try {
            HomeFeedCache.write(file, "listener-a", listOf(shelf("Mine")))
            assertNull(HomeFeedCache.read(file, "listener-b"))
        } finally {
            file.delete()
        }
    }

    @Test
    fun ignoresAFeedThatIsTooOld() {
        val file = tempFile()
        try {
            HomeFeedCache.write(file, "a", listOf(shelf("Old")))
            assertNull(HomeFeedCache.read(file, "a", maxAgeMs = -1))
        } finally {
            file.delete()
        }
    }

    @Test
    fun aMissingFileIsNotAFeed() {
        assertNull(HomeFeedCache.read(tempFile(), "a"))
    }
}
