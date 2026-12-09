package com.music.bitchord

import com.music.bitchord.data.model.HomeShelf
import com.music.bitchord.data.model.ShelfItem
import com.music.bitchord.data.model.ShelfLayout
import com.music.bitchord.data.model.withoutVideoShelves
import org.junit.Assert.assertEquals
import org.junit.Test

class MusicVideosRowFilterTest {
    private fun item(title: String, isVideo: Boolean = false) =
        ShelfItem(title, "", null, title, null, isVideo = isVideo)

    @Test
    fun theVideoLaidOutRowGoesAndOtherRowsStayWhole() {
        val videos = HomeShelf("Music videos", listOf(item("v1", true), item("v2", true)), layout = ShelfLayout.VIDEO)
        val mixed = HomeShelf("Quick picks", listOf(item("song"), item("clip", true)))
        val albums = HomeShelf("New releases", listOf(item("album")))
        val out = listOf(albums, videos, mixed).withoutVideoShelves()
        assertEquals(listOf("New releases", "Quick picks"), out.map { it.title })
        assertEquals(2, out.last().items.size)
    }

    @Test
    fun noVideoRowMeansNothingChanges() {
        val shelves = listOf(HomeShelf("For you", listOf(item("a"))))
        assertEquals(shelves, shelves.withoutVideoShelves())
    }
}
